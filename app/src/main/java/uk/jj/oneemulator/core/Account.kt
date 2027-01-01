package uk.jj.oneemulator.core

import android.content.Context
import kotlinx.serialization.Serializable
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The player's RetroAchievements account. Empty until they sign in, and nothing is ever sent there before that. */
@Serializable
data class Account(val user: String = "", /** What their site gives in place of the password, sealed with the phone's key store. */ val token: String = "", val points: Int = 0) { val on get() = user.isNotEmpty() && token.isNotEmpty() }

/** Signing in to RetroAchievements.org. The password goes to them once, over a secure connection, and isn't kept. */
object Accounts {
    lateinit var store: JsonStore<Account>; private set
    fun init(c: Context) { store = JsonStore(File(c.filesDir, "account.json"), Account.serializer()) { Account() } }

    const val SITE = "https://retroachievements.org/"
    const val JOIN = "https://retroachievements.org/createaccount.php"
    val agent = "OneEmulator/${uk.jj.oneemulator.BuildConfig.VERSION_NAME} (Android ${android.os.Build.VERSION.RELEASE}) rcheevos/12.5"

    enum class Result { IN, WRONG, OFFLINE }
    /** Not on the screen's thread. */
    fun signIn(user: String, password: String): Result {
        fun e(s: String) = URLEncoder.encode(s, "UTF-8")
        val body = runCatching { post(SITE + "dorequest.php", "application/x-www-form-urlencoded", "r=login2&u=${e(user)}&p=${e(password)}".toByteArray()) }.getOrNull() ?: return Result.OFFLINE
        if (body.first in 500..599) return Result.OFFLINE
        val j = runCatching { JSONObject(String(body.second)) }.getOrNull() ?: return Result.OFFLINE
        val token = j.optString("Token"); if (!j.optBoolean("Success") || token.isEmpty()) return Result.WRONG
        store.set(Account(j.optString("User").ifEmpty { user }, Secret.seal(token), j.optInt("SoftcoreScore", 0) + j.optInt("Score", 0))); store.flush()
        return Result.IN
    }
    fun signOut() { store.set(Account()); store.flush() }

    /** Sends one request and returns the answer's status and contents, whatever the status. */
    fun post(url: String, kind: String, body: ByteArray?): Pair<Int, ByteArray> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000; c.instanceFollowRedirects = false; c.setRequestProperty("User-Agent", agent)
        try {
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", kind); c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            val code = c.responseCode; return code to ((if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0))
        } finally { c.disconnect() }
    }
}
