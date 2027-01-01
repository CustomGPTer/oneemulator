package uk.jj.oneemulator

import java.net.HttpURLConnection
import java.net.URL

/** Links to torusapps.com (opened in the browser only when tapped) and the update check against its signed list. Sends nothing about the user. */
object TorusLinks {
    const val SLUG = "oneemulator"
    const val HOME = "https://torusapps.com/"
    const val PAGE = "https://torusapps.com/oneemulator/"
    const val PRIVACY = "https://torusapps.com/oneemulator/privacy/"
    const val TERMS = "https://torusapps.com/oneemulator/terms/"
    const val EMAIL = "hello@torusapps.com"
    private const val CATALOGUE = "https://torusapps.com/catalogue.json"
    private const val KEY = "w0UBOBm/Y9AEHf0UmYVuuedWubQzc2T6RRHzhpZuSYM="
    fun app(slug: String) = "$HOME$slug/"

    /** The newest version's name and number, or null if the list couldn't be read or its seal is wrong. Only run when asked for. */
    fun newest(): Pair<String, Long>? = runCatching {
        val body = get(CATALOGUE)
        val sig = android.util.Base64.decode(String(get("$CATALOGUE.sig"), Charsets.US_ASCII).trim(), android.util.Base64.DEFAULT)
        if (!Ed25519Verify.verify(android.util.Base64.decode(KEY, android.util.Base64.DEFAULT), body, sig)) return null
        val apps = org.json.JSONObject(String(body, Charsets.UTF_8)).getJSONArray("apps")
        (0 until apps.length()).map { apps.getJSONObject(it) }.firstOrNull { it.optString("id") == SLUG }?.let { it.getString("version") to it.optLong("version_code") }
            ?: (BuildConfig.VERSION_NAME to BuildConfig.VERSION_CODE.toLong())
    }.getOrNull()

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        try { check(c.responseCode == 200); return c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }
}
