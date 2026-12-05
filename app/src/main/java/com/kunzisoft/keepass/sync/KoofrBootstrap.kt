package com.kunzisoft.keepass.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class KoofrBootstrap(
    private val activity: AppCompatActivity,
    private val onOpen: (Uri) -> Unit,
    private val onCreate: (Uri) -> Unit
) {
    private var done = false

    private val local get() = File(activity.filesDir, "master.keepass.kdbx")
    private val state get() = activity.getSharedPreferences("koofr_state", Context.MODE_PRIVATE)

    private val picker = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) done = false
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) import(uri)
    }

    fun check() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || done) return
        val provider = provider() ?: return
        done = true
        run {
            KoofrSync.watch(activity)
            if (local.exists()) {
                try {
                    withTimeoutOrNull(8000) { KoofrSync.sync(activity, allowPull = true) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SyncException.BadLogin) {
                    throw e
                } catch (e: Exception) {
                    toast("Offline or sync failed. Opening local copy.")
                }
                onOpen(Uri.fromFile(local))
            } else {
                val hash = provider.remoteVersion(DefaultDatabase.PATH)
                if (hash == null) ask()
                else {
                    store(provider.download(DefaultDatabase.PATH))
                    remember(hash)
                    onOpen(Uri.fromFile(local))
                }
            }
        }
    }

    fun uploadPending() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) KoofrSync.requestSync(activity)
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private fun provider(): KoofrRestProvider? =
        KoofrCredentialStore(activity).load()?.let { KoofrRestProvider(it.email, it.appPassword, it.mountId) }

    private fun ask() {
        AlertDialog.Builder(activity)
            .setTitle("No database on Koofr yet")
            .setMessage(DefaultDatabase.PATH)
            .setCancelable(false)
            .setPositiveButton("Create empty") { _, _ -> onCreate(Uri.fromFile(local)) }
            .setNeutralButton("From phone") { _, _ -> picker.launch(arrayOf("*/*")) }
            .setNegativeButton("Not now", null)
            .show()
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private fun import(uri: Uri) {
        val provider = provider() ?: return
        run {
            val data = withContext(Dispatchers.IO) {
                activity.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            }
            val magic = byteArrayOf(0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte())
            if (data.size < 4 || !data.copyOf(4).contentEquals(magic)) {
                toast("That is not a KeePass database")
                ask()
            } else {
                val hash = provider.create(DefaultDatabase.PATH, data)
                store(data)
                hash?.let { remember(it) }
                onOpen(Uri.fromFile(local))
            }
        }
    }

    private suspend fun store(data: ByteArray) = withContext(Dispatchers.IO) {
        val temp = File(activity.filesDir, "master.tmp")
        temp.writeBytes(data)
        check(temp.renameTo(local)) { "Could not save the local copy" }
    }

    private fun remember(hash: String) = state.edit().putString("hash", hash).apply()

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()

    private fun run(block: suspend () -> Unit) {
        activity.lifecycleScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncException.BadLogin) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    KoofrCredentialStore(activity).clear()
                    done = false
                    activity.startActivity(Intent(activity, KoofrLoginActivity::class.java))
                }
            } catch (e: Exception) {
                toast("Koofr: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }
}
