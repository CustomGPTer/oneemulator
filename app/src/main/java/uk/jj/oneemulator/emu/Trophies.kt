package uk.jj.oneemulator.emu

import android.content.Context
import android.util.Log
import uk.jj.oneemulator.core.Account
import uk.jj.oneemulator.core.Accounts
import uk.jj.oneemulator.core.Secret
import uk.jj.oneemulator.library.Game
import java.io.File
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** One achievement, as RetroAchievements lists it. [progress]: "12/50" for those that count something. */
data class Trophy(val id: Int, val title: String, val words: String, val points: Int, val picture: String, val won: Boolean = false, val unsure: Boolean = false, val progress: String = "", val percent: Int = 0)

/**
 * Achievements while a game is played, for players who have signed in. The library in the game host watches the game's
 * memory; this carries its messages to and from RetroAchievements.org and hands over what the player should see.
 */
class Trophies(private val c: Context, private val news: (News) -> Unit) {
    sealed interface News {
        data class Ready(val won: Int, val all: Int) : News
        data class Won(val t: Trophy) : News
        data class Progress(val t: Trophy) : News
        data object All : News
        /** "none" (this version of the game isn't there), "signin" (sign in again), "failed", "offline" or "online". */
        data class State(val what: String) : News
    }
    /** What there is to say about this game: "wait", "ready", "none", "signin", "failed" or "offline". */
    @Volatile var state = "wait"; private set
    private val work = Executors.newFixedThreadPool(3) { r -> Thread(r, "achievements").apply { isDaemon = true } }
    @Volatile private var on = false

    /** Works out which game it is and starts watching it. On the drawing thread, once the game's running. */
    fun start(g: Game, path: String, a: Account): Boolean {
        val k = console(g) ?: return false; val token = Secret.openOrNull(a.token)?.takeIf { it.isNotEmpty() } ?: run { state = "signin"; news(News.State(state)); return true }
        val hash = runCatching { Native.trophyHash(k, path) }.getOrNull()
        if (hash.isNullOrEmpty()) { state = "none"; news(News.State(state)); return true }
        Native.trophyStart(a.user, token, hash, k); on = true
        Thread(::carry, "achievements").apply { isDaemon = true }.start(); return true
    }

    private fun carry() {
        while (on) {
            var quiet = true
            Native.trophyRequest()?.let { quiet = false; ask(it) }
            Native.trophyEvent()?.let { quiet = false; heard(it) }
            if (quiet) Thread.sleep(60)
        }
    }
    private fun ask(r: String) {
        val f = r.split("\n", limit = 4); val n = f[0].toIntOrNull() ?: return; val url = f.getOrElse(1) { "" }; val kind = f.getOrElse(2) { "" }.ifEmpty { "application/x-www-form-urlencoded" }; val body = f.getOrElse(3) { "" }
        work.execute {
            val a = runCatching { check(ours(url)) { "not their address" }; Accounts.post(url, kind, body.takeIf { it.isNotEmpty() }?.toByteArray()) }.onFailure { Log.w("Trophies", "ask: ${it.message}") }.getOrNull()
            // No answer at all: the library keeps what was won and sends it again.
            if (on) Native.trophyReply(n, a?.first ?: AGAIN, a?.second)
        }
    }
    private fun heard(line: String) {
        val f = line.split('\t'); fun trophy(won: Boolean) = Trophy(f.getOrNull(1)?.toIntOrNull() ?: 0, f.getOrElse(2) { "" }, f.getOrElse(3) { "" }, f.getOrNull(4)?.toIntOrNull() ?: 0, f.getOrElse(5) { "" }, won, progress = if (won) "" else f.getOrElse(6) { "" })
        when (f[0]) {
            "ready" -> { state = "ready"; news(News.Ready(f.getOrNull(3)?.toIntOrNull() ?: 0, f.getOrNull(4)?.toIntOrNull() ?: 0)) }
            "won" -> news(News.Won(trophy(true))); "progress" -> news(News.Progress(trophy(false))); "all" -> news(News.All)
            "none", "signin", "failed" -> { state = f[0]; news(News.State(f[0])) }
            "offline", "online" -> news(News.State(f[0]))
        }
    }

    /** Every achievement of this game, the ones won first. On the drawing thread. */
    fun list(): List<Trophy> = (Native.trophyList() ?: "").lines().drop(1).mapNotNull { l ->
        val f = l.split('\t'); if (f.size < 6) null else Trophy(f[1].toIntOrNull() ?: 0, f[2], f[3], f[4].toIntOrNull() ?: 0, f[5], f[0] == "1", f[0] == "2", f.getOrElse(6) { "" }, f.getOrNull(7)?.toIntOrNull() ?: 0)
    }.sortedByDescending { it.won }

    /** An achievement's picture, fetched once and kept in the cache. Null until it's here. */
    fun picture(url: String, ready: () -> Unit): File? {
        val f = File(File(c.cacheDir, "badges").apply { mkdirs() }, url.substringAfterLast('/').filter { it.isLetterOrDigit() || it in "._-" }.ifEmpty { return null })
        if (f.length() > 0) return f
        synchronized(asked) { if (!asked.add(url)) return null }
        runCatching { work.execute { runCatching { check(ours(url)); val (s, b) = Accounts.post(url, "", null); if (s == 200 && b.size > 60) { val t = File(f.path + ".part"); t.writeBytes(b); t.renameTo(f); ready() } } } }
        return null
    }
    private val asked = HashSet<String>()

    /** Stops, giving anything just won a moment to be sent. */
    fun stop() { if (!on) return; val end = System.currentTimeMillis() + 1500; while (System.currentTimeMillis() < end) { val r = Native.trophyRequest() ?: break; ask(r) }; on = false; work.shutdown(); runCatching { work.awaitTermination(2, TimeUnit.SECONDS) } }

    companion object {
        /** The library's own word for "couldn't be asked just now, try again". */
        private const val AGAIN = -2
        /** Only their own site is ever talked to. */
        internal fun ours(url: String) = runCatching { URI(url).let { u -> u.scheme == "https" && (u.host == "retroachievements.org" || u.host.endsWith(".retroachievements.org")) } }.getOrDefault(false)

        private val consoles = mapOf("nes" to 7, "snes" to 3, "n64" to 2, "gb" to 4, "gbc" to 6, "gba" to 5, "nds" to 18, "sg" to 33, "sms" to 11, "gg" to 15, "md" to 1, "mcd" to 9, "s32x" to 10, "dc" to 40, "ps1" to 12, "psp" to 41, "pce" to 8, "ngp" to 14, "ws" to 53, "arcade" to 27, "a26" to 25, "a78" to 51, "lynx" to 13)
        /** Their number for the machine a game is for, or null for the ones they don't cover. */
        fun console(g: Game): Int? { val ext = g.fileName.substringAfterLast('.', "").lowercase(); return when { g.system == "nes" && ext == "fds" -> 81; g.system == "pce" && ext in setOf("cue", "chd", "m3u", "ccd") -> 76; else -> consoles[g.system] } }
    }
}
