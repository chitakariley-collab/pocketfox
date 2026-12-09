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

/** A deleted login is kept as a tombstone (deleted = true) so deletes can sync too. */
data class Login(
    val id: String,
    val site: String,
    val user: String,
    val password: String,
    val updated: Long = 0L,
    val deleted: Boolean = false
) {
    fun tombstone() = Login(id, "", "", "", System.currentTimeMillis(), true)

    companion object {
        fun create(site: String, user: String, password: String) =
            Login(UUID.randomUUID().toString(), site, user, password, System.currentTimeMillis())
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

    /** Encrypts bytes with the Keystore key; returns base64(iv + ciphertext). */
    fun wrap(bytes: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
    }

    fun unwrap(stored: String): ByteArray? = try {
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        cipher.doFinal(raw, 12, raw.size - 12)
    } catch (e: Exception) {
        null
    }

    fun toJson(items: List<Login>): String {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("site", it.site).put("user", it.user)
                    .put("password", it.password).put("updated", it.updated).put("deleted", it.deleted)
            )
        }
        return arr.toString()
    }

    fun fromJson(json: String): MutableList<Login> {
        val arr = JSONArray(json)
        return MutableList(arr.length()) {
            val o = arr.getJSONObject(it)
            Login(
                o.getString("id"), o.optString("site"), o.optString("user"), o.optString("password"),
                o.optLong("updated", 0L), o.optBoolean("deleted", false)
            )
        }
    }

    /** Everything, including deleted tombstones (used for syncing). */
    fun loadAll(c: Context): MutableList<Login> {
        val stored = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf()
        val plain = unwrap(stored) ?: return mutableListOf()
        return try {
            fromJson(String(plain, Charsets.UTF_8))
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun load(c: Context): MutableList<Login> = loadAll(c).filter { !it.deleted }.toMutableList()

    fun save(c: Context, items: List<Login>) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, wrap(toJson(items).toByteArray(Charsets.UTF_8))).apply()
    }
}
