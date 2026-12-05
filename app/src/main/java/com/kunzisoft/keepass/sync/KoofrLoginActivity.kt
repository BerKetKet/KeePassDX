package com.kunzisoft.keepass.sync

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

@RequiresApi(Build.VERSION_CODES.M)
class KoofrLoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val title = TextView(this).apply { text = "Connect to Koofr"; textSize = 24f }
        val email = EditText(this).apply {
            hint = "Koofr email"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val password = EditText(this).apply {
            hint = "App password (not your account password)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val status = TextView(this)
        val connect = Button(this).apply { text = "Connect" }
        val skip = Button(this).apply { text = "Skip for now" }
        val never = Button(this).apply { text = "Don't ask me about Koofr" }
        listOf(title, email, password, status, connect, skip, never).forEach { layout.addView(it) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(layout) })

        connect.setOnClickListener {
            val user = email.text.toString().trim()
            val secret = password.text.toString().replace(" ", "")
            if (user.isEmpty() || secret.isEmpty()) {
                status.text = "Fill in both fields"
                return@setOnClickListener
            }
            connect.isEnabled = false
            status.text = "Connecting..."
            lifecycleScope.launch {
                try {
                    KoofrCredentialStore(applicationContext).save(koofrLogin(user, secret))
                    finish()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpException) {
                    status.text = when (e.code()) {
                        401 -> "Wrong email or app password"
                        429 -> "Too many tries. Wait a while."
                        else -> "Koofr error ${e.code()}"
                    }
                } catch (e: IOException) {
                    status.text = "Can't reach Koofr. Check your internet."
                } catch (e: Exception) {
                    status.text = "Login failed: ${e.javaClass.simpleName}"
                }
                connect.isEnabled = true
            }
        }
        skip.setOnClickListener { finish() }
        never.setOnClickListener {
            prefs(this).edit().putBoolean("never_ask", true).apply()
            finish()
        }
    }

    companion object {
        private var shownThisRun = false

        private fun prefs(context: Context) =
            context.getSharedPreferences("koofr_setup", Context.MODE_PRIVATE)

        fun maybeShow(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || shownThisRun) return
            if (prefs(context).getBoolean("never_ask", false)) return
            if (KoofrCredentialStore(context).load() != null) return
            shownThisRun = true
            context.startActivity(Intent(context, KoofrLoginActivity::class.java))
        }
    }
}
