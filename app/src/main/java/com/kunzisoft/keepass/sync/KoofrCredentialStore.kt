package com.kunzisoft.keepass.sync

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class KoofrCredentials(val email: String, val appPassword: String, val mountId: String)

@RequiresApi(Build.VERSION_CODES.M)
class KoofrCredentialStore(context: Context) {

    private val prefs = context.getSharedPreferences("koofr_sync", Context.MODE_PRIVATE)
    private val alias = "koofr_sync_key"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun save(credentials: KoofrCredentials) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(credentials.appPassword.toByteArray())
        prefs.edit()
            .putString("email", credentials.email)
            .putString("mount", credentials.mountId)
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("password", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun load(): KoofrCredentials? = try {
        val iv = Base64.decode(prefs.getString("iv", null)!!, Base64.NO_WRAP)
        val encrypted = Base64.decode(prefs.getString("password", null)!!, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        KoofrCredentials(
            prefs.getString("email", null)!!,
            String(cipher.doFinal(encrypted)),
            prefs.getString("mount", null)!!
        )
    } catch (e: Exception) {
        null // nothing saved, or unreadable: ask the user to log in again
    }

    fun clear() = prefs.edit().clear().apply()
}
