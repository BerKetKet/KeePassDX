package com.kunzisoft.keepass.sync

import android.content.Context
import android.net.Uri
import androidx.lifecycle.Lifecycle
import com.kunzisoft.keepass.activities.legacy.DatabaseLockActivity
import java.lang.ref.WeakReference
import android.os.Build
import android.os.FileObserver
import android.widget.Toast
import androidx.annotation.RequiresApi
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest

@RequiresApi(Build.VERSION_CODES.M)
object KoofrSync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var observer: FileObserver? = null
    private var waiting: Job? = null
    private var pullDone = false
    private var target: WeakReference<DatabaseLockActivity>? = null
    private var pending: String? = null
    private var pendingSince = 0L
    private var tried: String? = null
    private var attempts = 0
    private var lastResume = 0L

    private fun incoming(context: Context) = File(context.cacheDir, "koofr-incoming.kdbx")

    /** Called whenever an open database screen comes to the front. */
    fun attach(activity: DatabaseLockActivity) {
        target = WeakReference(activity)
        val now = System.currentTimeMillis()
        if (now - lastResume > 30_000) {
            lastResume = now
            requestSync(activity)
        }
    }

    /** Called only after a merge task has succeeded and saved. */
    fun merged(context: Context, source: Uri?) {
        android.util.Log.i("KoofrSync", "merge task succeeded source=$source pending=$pending")
        if (source != Uri.fromFile(incoming(context))) return
        val hash = pending ?: return
        pending = null
        context.getSharedPreferences("koofr_state", Context.MODE_PRIVATE).edit().putString("hash", hash).apply()
        requestSync(context)
    }

    private suspend fun requestMerge(app: Context, provider: KoofrRestProvider, remote: String): Boolean {
        if (tried != remote) { tried = remote; attempts = 0 }
        if (attempts >= 2) return false
        val activity = target?.get() ?: return false
        android.util.Log.i("KoofrSync", "want merge of $remote attempt=$attempts")
        val mine = Uri.fromFile(localFile(app))
        val ready = withContext(Dispatchers.Main) {
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && activity.koofrCanMerge(mine)
        }
        if (!ready) return false
        android.util.Log.i("KoofrSync", "screen ready, starting merge")
        val data = provider.download(DefaultDatabase.PATH)
        check(md5(data) == remote) { "Download changed midway, try again" }
        val file = incoming(app)
        file.writeBytes(data)
        attempts++
        pending = remote
        pendingSince = System.currentTimeMillis()
        scope.launch { delay(61_000); requestSync(app) } // retry if the merge never reports back
        withContext(Dispatchers.Main) { activity.koofrMerge(Uri.fromFile(file)) }
        return true
    }

    fun localFile(context: Context) = File(context.filesDir, "master.keepass.kdbx")

    fun watch(context: Context) {
        if (observer != null) return
        val app = context.applicationContext
        @Suppress("DEPRECATION")
        observer = object : FileObserver(app.filesDir.path, CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) {
                if (path == localFile(app).name) requestSync(app)
            }
        }.also { it.startWatching() }
    }

    @Synchronized
    fun requestSync(context: Context) {
        val app = context.applicationContext
        waiting?.cancel()
        waiting = scope.launch {
            delay(1500)
            scope.launch {
                try {
                    sync(app, allowPull = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(app, "Not synced: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    suspend fun sync(context: Context, allowPull: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock {
            val app = context.applicationContext
            val login = KoofrCredentialStore(app).load() ?: return@withLock
            val local = localFile(app)
            if (!local.exists()) return@withLock
            if (pending != null && System.currentTimeMillis() - pendingSince < 60_000) {
                android.util.Log.i("KoofrSync", "merge in progress, waiting")
                return@withLock
            }
            val provider = KoofrRestProvider(login.email, login.appPassword, login.mountId)
            val state = app.getSharedPreferences("koofr_state", Context.MODE_PRIVATE)
            // Only pull at app start, before the database can be open in memory
            val mayPull = allowPull && !pullDone
            if (allowPull) pullDone = true

            val data = local.readBytes()
            val mine = md5(data)
            val base = state.getString("hash", null)
            val remote = provider.remoteVersion(DefaultDatabase.PATH)
            android.util.Log.i("KoofrSync", "check mine=$mine base=$base remote=$remote mayPull=$mayPull")
            fun remember(hash: String) = state.edit().putString("hash", hash).apply()

            when {
                remote == mine -> remember(mine)
                remote == null && base == null -> {
                    provider.create(DefaultDatabase.PATH, data)?.let { remember(it) }
                    toast(app, "Uploaded to Koofr")
                }
                remote == null -> toast(app, "Database is missing on Koofr. Not synced.")
                remote == base -> {
                    provider.upload(DefaultDatabase.PATH, data, base)?.let { remember(it) }
                    toast(app, "Synced to Koofr")
                }
                mine == base && mayPull -> {
                    val fresh = provider.download(DefaultDatabase.PATH)
                    check(md5(fresh) == remote) { "Download changed midway, try again" }
                    check(md5(local.readBytes()) == mine) { "Local file changed, try again" }
                    val temp = File(app.filesDir, "master.tmp")
                    temp.writeBytes(fresh)
                    check(temp.renameTo(local)) { "Could not replace local copy" }
                    remember(remote)
                    toast(app, "Updated from Koofr")
                }
                requestMerge(app, provider, remote) -> toast(app, "Merging changes from Koofr")
                mine == base -> toast(app, "Koofr is newer. Not merged yet.")
                state.getString("conflict", null) != mine -> {
                    val path = DefaultDatabase.PATH.removeSuffix(".kdbx") +
                        ".conflict-${System.currentTimeMillis()}.kdbx"
                    provider.create(path, data)
                    state.edit().putString("conflict", mine).apply()
                    toast(app, "Conflict: your version was saved as a copy on Koofr")
                }
                else -> toast(app, "Conflict still unresolved")
            }
        }
    }

    private fun md5(data: ByteArray) = MessageDigest.getInstance("MD5")
        .digest(data).joinToString("") { "%02x".format(it) }

    private suspend fun toast(context: Context, text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}
