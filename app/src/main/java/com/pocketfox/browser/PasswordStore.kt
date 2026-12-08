package com.pocketfox.browser

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Login(val id: String, val site: String, val user: String, val password: String) {
    companion object {
        fun create(site: String, user: String, password: String) =
            Login(UUID.randomUUID().toString(), site, user, password)
    }
}

/** Logins are stored as one AES-256-GCM blob; the key lives in the Android Keystore. */
object PasswordStore {
    private const val ALIAS = "pocketfox_vault_key"
    private const val PREFS = "pocketfox_vault"
    private const val KEY = "vault"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun load(c: Context): MutableList<Login> {
        val stored = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf()
        return try {
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            val arr = JSONArray(String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8))
            MutableList(arr.length()) {
                val o = arr.getJSONObject(it)
                Login(o.getString("id"), o.getString("site"), o.getString("user"), o.getString("password"))
            }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun save(c: Context, items: List<Login>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("site", it.site)
                    .put("user", it.user).put("password", it.password)
            )
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(arr.toString().toByteArray(Charsets.UTF_8))
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, Base64.encodeToString(out, Base64.NO_WRAP)).apply()
    }
}
