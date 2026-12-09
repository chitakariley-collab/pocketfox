package com.pocketfox.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Email/password sync through Firebase's REST APIs (no Google SDK).
 * Saved passwords are encrypted on the phone with a key derived from the account
 * password, so Firebase only ever stores scrambled data.
 */
object SyncManager {

    data class Result(val ok: Boolean, val message: String, val needsReset: Boolean = false)

    private class ApiException(val code: String, val http: Int) : Exception(code)
    private class Remote(val salt: ByteArray, val data: String)
    private class Pending(
        val uid: String, val refresh: String, val email: String,
        val password: String, val token: String, val expiry: Long
    )

    private const val PREFS = "pocketfox_sync"
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    private var idToken: String? = null
    private var idExpiry = 0L
    private var pending: Pending? = null

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun configured() = BuildConfig.FIREBASE_API_KEY.isNotEmpty() && BuildConfig.FIREBASE_PROJECT_ID.isNotEmpty()
    fun isSignedIn(c: Context) = sp(c).getString("refresh", null) != null
    fun email(c: Context): String = sp(c).getString("email", "") ?: ""
    fun lastSync(c: Context): Long = sp(c).getLong("last_sync", 0L)

    // ---------------------------------------------------------------- public API

    fun signIn(c: Context, email: String, password: String, create: Boolean, cb: (Result) -> Unit) {
        background(cb) {
            val r = authCall(
                if (create) "accounts:signUp" else "accounts:signInWithPassword",
                JSONObject().put("email", email).put("password", password).put("returnSecureToken", true)
            )
            finishSignIn(c, email, password, r)
        }
    }

    /** Google sign-in: [secret] is the sync passphrase that protects the saved passwords. */
    fun signInWithGoogle(c: Context, googleIdToken: String, passphrase: String, cb: (Result) -> Unit) {
        background(cb) {
            val r = authCall(
                "accounts:signInWithIdp",
                JSONObject()
                    .put("postBody", "id_token=" + URLEncoder.encode(googleIdToken, "UTF-8") + "&providerId=google.com")
                    .put("requestUri", "http://localhost")
                    .put("returnIdpCredential", true)
                    .put("returnSecureToken", true)
            )
            finishSignIn(c, r.optString("email", "Google account"), passphrase, r)
        }
    }

    /** [secret] is the account password (email sign-in) or the sync passphrase (Google sign-in). */
    private fun finishSignIn(c: Context, email: String, secret: String, r: JSONObject): Result {
        val token = r.getString("idToken")
        val refresh = r.getString("refreshToken")
        val uid = r.getString("localId")
        val expiry = System.currentTimeMillis() + r.getString("expiresIn").toLong() * 1000
        val remote = fetchRemote(token, uid)
        if (remote == null) {
            val salt = newSalt()
            val key = derive(secret, salt)
            persist(c, email, uid, refresh, key, salt, token, expiry)
            syncWith(c, token, uid, key, salt)
            return Result(true, "Signed in and synced.")
        }
        val key = derive(secret, remote.salt)
        if (open(key, remote.data) == null) {
            pending = Pending(uid, refresh, email, secret, token, expiry)
            return Result(
                false,
                "The passwords saved in your cloud were encrypted with a different password or passphrase.",
                needsReset = true
            )
        }
        persist(c, email, uid, refresh, key, remote.salt, token, expiry)
        syncWith(c, token, uid, key, remote.salt)
        return Result(true, "Signed in and synced.")
    }

    /** Replaces the cloud copy with this phone's passwords (after a key mismatch). */
    fun resetCloud(c: Context, cb: (Result) -> Unit) {
        background(cb) {
            val p = pending ?: return@background Result(false, "Session expired. Please sign in again.")
            val salt = newSalt()
            val key = derive(p.password, salt)
            persist(c, p.email, p.uid, p.refresh, key, salt, p.token, p.expiry)
            val blob = seal(key, PasswordStore.toJson(PasswordStore.loadAll(c)).toByteArray(Charsets.UTF_8))
            upload(p.token, p.uid, salt, blob)
            sp(c).edit().putLong("last_sync", System.currentTimeMillis()).apply()
            pending = null
            Result(true, "Cloud copy replaced with the passwords on this phone.")
        }
    }

    fun syncNow(c: Context, cb: (Result) -> Unit) {
        background(cb) {
            val (token, uid) = sessionToken(c)
            val key = sp(c).getString("key", null)?.let { PasswordStore.unwrap(it) }
                ?: throw ApiException("SESSION", 0)
            val salt = Base64.decode(sp(c).getString("salt", "") ?: "", Base64.NO_WRAP)
            syncWith(c, token, uid, key, salt)
            Result(true, "Synced.")
        }
    }

    fun forgotPassword(email: String, cb: (Result) -> Unit) {
        background(cb) {
            authCall("accounts:sendOobCode", JSONObject().put("requestType", "PASSWORD_RESET").put("email", email))
            Result(true, "Password reset email sent to $email.")
        }
    }

    fun signOut(c: Context) {
        sp(c).edit().clear().apply()
        idToken = null
        pending = null
    }

    // ---------------------------------------------------------------- internals

    private fun background(cb: (Result) -> Unit, work: () -> Result) {
        io.execute {
            val r = try {
                work()
            } catch (e: ApiException) {
                Result(false, friendly(e))
            } catch (e: Exception) {
                Result(false, "Couldn't reach the server. Check your connection and try again.")
            }
            ui.post { cb(r) }
        }
    }

    private fun persist(
        c: Context, email: String, uid: String, refresh: String,
        key: ByteArray, salt: ByteArray, token: String, expiry: Long
    ) {
        idToken = token
        idExpiry = expiry
        sp(c).edit()
            .putString("email", email)
            .putString("uid", uid)
            .putString("refresh", PasswordStore.wrap(refresh.toByteArray(Charsets.UTF_8)))
            .putString("key", PasswordStore.wrap(key))
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .apply()
    }

    private fun sessionToken(c: Context): Pair<String, String> {
        val uid = sp(c).getString("uid", null) ?: throw ApiException("SESSION", 0)
        val cached = idToken
        if (cached != null && System.currentTimeMillis() < idExpiry - 60_000) return cached to uid
        val refresh = sp(c).getString("refresh", null)?.let { PasswordStore.unwrap(it) }
            ?.toString(Charsets.UTF_8) ?: throw ApiException("SESSION", 0)
        val url = "https://securetoken.googleapis.com/v1/token?key=${BuildConfig.FIREBASE_API_KEY}"
        val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8")
        val (code, obj) = request("POST", url, form, "application/x-www-form-urlencoded", null)
        check(code, obj)
        val o = obj!!
        idToken = o.getString("id_token")
        idExpiry = System.currentTimeMillis() + o.getString("expires_in").toLong() * 1000
        sp(c).edit().putString("refresh", PasswordStore.wrap(o.getString("refresh_token").toByteArray(Charsets.UTF_8))).apply()
        return idToken!! to uid
    }

    private fun syncWith(c: Context, token: String, uid: String, key: ByteArray, salt: ByteArray) {
        val remote = fetchRemote(token, uid)
        var remoteList: List<Login> = emptyList()
        if (remote != null) {
            val plain = open(key, remote.data) ?: throw ApiException("BAD_KEY", 0)
            remoteList = PasswordStore.fromJson(String(plain, Charsets.UTF_8))
        }
        val merged = merge(PasswordStore.loadAll(c), remoteList)
        PasswordStore.save(c, merged)
        upload(token, uid, salt, seal(key, PasswordStore.toJson(merged).toByteArray(Charsets.UTF_8)))
        sp(c).edit().putLong("last_sync", System.currentTimeMillis()).apply()
    }

    /** Per login, the most recently changed version wins (deletes included). */
    private fun merge(local: List<Login>, remote: List<Login>): MutableList<Login> {
        val map = HashMap<String, Login>()
        (local + remote).forEach { l ->
            val cur = map[l.id]
            if (cur == null || l.updated > cur.updated) map[l.id] = l
        }
        return map.values.toMutableList()
    }

    // ---------------------------------------------------------------- crypto

    private fun newSalt() = ByteArray(16).also { SecureRandom().nextBytes(it) }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 150_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun seal(key: ByteArray, plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return Base64.encodeToString(cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)
    }

    private fun open(key: ByteArray, b64: String): ByteArray? = try {
        val raw = Base64.decode(b64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        cipher.doFinal(raw, 12, raw.size - 12)
    } catch (e: Exception) {
        null
    }

    // ---------------------------------------------------------------- Firebase REST

    private fun authCall(path: String, body: JSONObject): JSONObject {
        val url = "https://identitytoolkit.googleapis.com/v1/$path?key=${BuildConfig.FIREBASE_API_KEY}"
        val (code, obj) = request("POST", url, body.toString(), "application/json", null)
        check(code, obj)
        return obj!!
    }

    private fun docUrl(uid: String) =
        "https://firestore.googleapis.com/v1/projects/${BuildConfig.FIREBASE_PROJECT_ID}" +
            "/databases/(default)/documents/users/$uid/vault/main"

    private fun fetchRemote(token: String, uid: String): Remote? {
        val (code, obj) = request("GET", docUrl(uid), null, "application/json", token)
        if (code == 404) {
            val msg = obj?.optJSONObject("error")?.optString("message").orEmpty()
            if (!msg.contains("document", ignoreCase = true)) throw ApiException("NO_DATABASE", 404)
            return null
        }
        check(code, obj)
        val f = obj!!.getJSONObject("fields")
        return Remote(
            Base64.decode(f.getJSONObject("salt").getString("stringValue"), Base64.NO_WRAP),
            f.getJSONObject("data").getString("stringValue")
        )
    }

    private fun upload(token: String, uid: String, salt: ByteArray, blob: String) {
        val url = docUrl(uid) +
            "?updateMask.fieldPaths=data&updateMask.fieldPaths=salt&updateMask.fieldPaths=updated"
        val body = JSONObject().put(
            "fields", JSONObject()
                .put("data", JSONObject().put("stringValue", blob))
                .put("salt", JSONObject().put("stringValue", Base64.encodeToString(salt, Base64.NO_WRAP)))
                .put("updated", JSONObject().put("integerValue", System.currentTimeMillis().toString()))
        )
        val (code, obj) = request("PATCH", url, body.toString(), "application/json", token)
        check(code, obj)
    }

    private fun request(
        method: String, url: String, body: String?, type: String, bearer: String?
    ): Pair<Int, JSONObject?> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 25_000
            conn.setRequestProperty("Content-Type", type)
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val obj = try { JSONObject(text) } catch (e: Exception) { null }
            return code to obj
        } finally {
            conn.disconnect()
        }
    }

    private fun check(code: Int, obj: JSONObject?) {
        if (code in 200..299) return
        val err = obj?.optJSONObject("error")
        val msg = err?.optString("message").orEmpty()
        val status = err?.optString("status").orEmpty()
        throw ApiException(if (status.isNotEmpty()) "$status|$msg" else msg.substringBefore(" :"), code)
    }

    private fun friendly(e: ApiException): String {
        val c = e.code
        return when {
            c.startsWith("EMAIL_EXISTS") -> "That email already has an account. Tap Sign in instead."
            c.startsWith("EMAIL_NOT_FOUND") || c.startsWith("INVALID_PASSWORD") ||
                c.startsWith("INVALID_LOGIN_CREDENTIALS") -> "Wrong email or password."
            c.startsWith("WEAK_PASSWORD") -> "Password must be at least 6 characters."
            c.startsWith("INVALID_EMAIL") || c.startsWith("MISSING_EMAIL") -> "That doesn't look like a valid email."
            c.startsWith("TOO_MANY_ATTEMPTS") -> "Too many attempts. Try again later."
            c.startsWith("OPERATION_NOT_ALLOWED") || c.startsWith("CONFIGURATION_NOT_FOUND") ->
                "Email sign-in isn't switched on in Firebase yet (Authentication > Email/Password)."
            c.startsWith("PERMISSION_DENIED") ->
                "Firestore refused access. Create the database and publish the rules."
            c == "NO_DATABASE" -> "The Firestore database hasn't been created yet."
            c == "BAD_KEY" ->
                "Your cloud passwords were encrypted with a different password. Sign out and sign in again with the same password or passphrase."
            c == "SESSION" || c.contains("TOKEN", ignoreCase = true) -> "Your session expired. Please sign in again."
            c.contains("API key", ignoreCase = true) || c.startsWith("API_KEY") -> "Firebase rejected the API key."
            else -> "Sync failed (${c.take(80)})."
        }
    }
}
