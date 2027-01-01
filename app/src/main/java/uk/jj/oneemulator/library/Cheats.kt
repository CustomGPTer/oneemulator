package uk.jj.oneemulator.library

import android.content.Context
import kotlinx.serialization.Serializable
import org.tukaani.xz.XZInputStream
import uk.jj.oneemulator.core.JsonStore
import uk.jj.oneemulator.emu.Saves
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.GZIPInputStream

/** One cheat: what it does, and its code (or "!" and where to write in the machine's memory). [mine]: typed by the player. */
@Serializable
data class Cheat(val name: String, val code: String, val mine: Boolean = false) { val key get() = "$name\t$code" }

/** What's switched on for a game, and the player's own. Kept with its saves. */
@Serializable
data class CheatSheet(val on: List<Cheat> = emptyList(), val mine: List<Cheat> = emptyList())

/**
 * Cheats: a built-in list (from libretro-database, CC BY-SA 4.0, packed by tools/build_cheats.py) and the player's own.
 * Everything's in the app, so nothing about what's played is sent anywhere.
 */
object Cheats {
    /** A list made for one version of a game. [fits]: it's for the version being played, as far as the names say. */
    class Sheet(val name: String, val fits: Boolean, val cheats: List<Cheat>)

    /** How codes are typed for each system: what they're called and what one looks like. Systems that aren't here have no cheats. */
    private val kinds = mapOf(
        "nes" to ("Game Genie, Pro Action Replay" to "SXIOPO"), "snes" to ("Game Genie, Pro Action Replay" to "7E0DBE63"), "n64" to ("GameShark" to "8033B21E 0008"),
        "gb" to ("GameShark, Game Genie" to "010138CD"), "gbc" to ("GameShark, Game Genie" to "010138CD"), "gba" to ("CodeBreaker, GameShark" to "82025BCC 0063"), "nds" to ("Action Replay" to "02000000 00000063"),
        "sg" to ("Pro Action Replay" to "00C0-0063"), "sms" to ("Pro Action Replay, Game Genie" to "00C0-0063"), "gg" to ("Pro Action Replay, Game Genie" to "00C0-0063"), "md" to ("Game Genie, Action Replay" to "FFFE12:0009"),
        "mcd" to ("Action Replay" to "FFFE12:0009"), "s32x" to ("Action Replay" to "FFFE12:0009"), "ps1" to ("GameShark" to "80012345 0063"), "psp" to ("CWCheat" to "_L 0x20012344 0x00000063"),
        "pce" to ("" to "1F0012:63"), "ws" to ("" to "00123:63"), "zx" to ("POKE" to "M 8 35899 0 0"),
        "dc" to ("" to "012345:63"), "arcade" to ("" to "0123:63"), "a26" to ("" to "12:63"), "a78" to ("" to "0123:63"), "lynx" to ("" to "0123:63"),
    )
    /** Systems whose engine has no cheats of its own: codes are places in memory, written by the app. */
    private val direct = setOf("dc", "arcade", "a26", "a78", "lynx")

    fun offered(system: String) = system in kinds
    /** "CodeBreaker and GameShark", in the phone's language. */
    fun kind(system: String): String = kinds[system]?.first?.ifEmpty { null }?.let { android.icu.text.ListFormatter.getInstance().format(it.split(", ")) } ?: ""
    fun example(system: String) = kinds[system]?.second ?: ""

    /** A typed code as the engine wants it, or null when it can't be one. */
    fun tidy(system: String, typed: String): String? {
        val t = typed.trim().uppercase().replace("0X", "0x"); if (t.isEmpty()) return null
        val lines = t.lines().map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }
        return when (system) {
            in direct -> lines.flatMap { it.split('+', ' ') }.filter { it.isNotEmpty() }.map { l ->
                val m = Regex("^([0-9A-F]{1,8})[:=]([0-9A-F]{1,8})$").find(l) ?: return null; val v = m.groupValues[2]
                val size = if (v.length <= 2) 3 else if (v.length <= 4) 4 else 5
                "!1,$size,0,${m.groupValues[1].toLong(16)},${v.toLong(16)},1,0,0,0"
            }.singleOrNull()
            "psp" -> lines.joinToString(" ") { if (it.startsWith("_L") || it.startsWith("_M")) it else "_L $it" }.takeIf { Regex("^(_[LM] 0x[0-9A-F]{8} 0x[0-9A-F]{8} ?)+$").matches(it) }
            "zx" -> lines.joinToString("\\n").takeIf { Regex("^[MZ] \\d+ \\d+ \\d+ \\d+(\\\\n[MZ] \\d+ \\d+ \\d+ \\d+)*$").matches(it) }
            "ps1", "gba", "nds" -> lines.joinToString("+").replace(' ', '+').replace(Regex("\\++"), "+").takeIf { Regex("^[0-9A-F+]{12,}$").matches(it) && it.split('+').size % 2 == 0 }
            "n64" -> lines.joinToString("+").takeIf { Regex("^([0-9A-F]{8} [0-9A-F]{4}\\+?)+$").matches(it) }
            else -> lines.joinToString("+").replace(' ', '+').takeIf { Regex("^[0-9A-Z:?+\\-]{4,}$").matches(it) }
        }
    }

    // ------------------------------------------------------------------ the built-in list
    private class Row(val key: String, val name: String, val block: Int, val at: Int, val len: Int)
    private class Index(val blocks: List<Pair<Long, Int>>, val rows: Map<String, List<Row>>)
    private val indexes = HashMap<String, Index?>()

    @Synchronized private fun index(c: Context, system: String): Index? = indexes.getOrPut(system) {
        runCatching {
            val blocks = ArrayList<Pair<Long, Int>>(); val rows = HashMap<String, MutableList<Row>>()
            GZIPInputStream(c.assets.open("cheats/$system.idx")).bufferedReader().useLines { ls -> ls.forEach { l ->
                val f = l.split('\t')
                if (l.startsWith("#")) blocks += f[0].substring(1).toLong() to f[1].toInt()
                else if (f.size == 5) rows.getOrPut(f[0]) { ArrayList(2) } += Row(f[0], f[1], f[2].toInt(), f[3].toInt(), f[4].toInt())
            } }
            Index(blocks, rows)
        }.getOrNull()
    }

    private val places = setOf("usa", "europe", "japan", "world", "korea", "brazil", "australia", "germany", "france", "spain", "italy", "asia", "china", "taiwan", "uk", "netherlands", "sweden", "canada")
    private fun places(name: String) = Titles.tags(name).filter { it in places }.map { if (it == "uk") "europe" else it }.toSet()

    /** The built-in lists for a game, the ones for its own version first. Not on the screen's thread. */
    fun find(c: Context, g: Game): List<Sheet> {
        val ix = index(c, g.system) ?: return emptyList()
        val key = if (g.system == "arcade") Titles.stripExt(g.fileName.ifEmpty { g.location.substringAfterLast('/') }).lowercase() else Titles.key(g.fullName)
        val rows = ix.rows[key] ?: return emptyList(); val here = places(g.fullName)
        val open = HashMap<Int, ByteArray>()
        return rows.mapNotNull { r ->
            runCatching {
                val raw = open.getOrPut(r.block) { val (at, len) = ix.blocks[r.block]; c.assets.openFd("cheats/${g.system}.bin").use { fd -> fd.createInputStream().use { i -> var skip = at; while (skip > 0) { val n = i.skip(skip); check(n > 0); skip -= n }; val b = ByteArray(len); var got = 0; while (got < len) { val n = i.read(b, got, len - got); check(n > 0); got += n }; XZInputStream(ByteArrayInputStream(b)).readBytes() } } }
                val there = places(r.name)
                Sheet(r.name, there.isEmpty() || here.isEmpty() || "world" in there || "world" in here || there.any { it in here },
                    String(raw, r.at, r.len).lines().mapNotNull { l -> val t = l.indexOf('\t'); if (t <= 0) null else Cheat(l.substring(0, t), l.substring(t + 1)) })
            }.getOrNull()
        }.sortedWith(compareBy({ !it.fits }, { it.name }))
    }

    // ------------------------------------------------------------------ what's on
    /** A game's own sheet: made only when a cheat's switched on or typed. */
    fun sheet(g: Game): JsonStore<CheatSheet> = JsonStore(File(Saves.dir(g), "cheats.json"), CheatSheet.serializer()) { CheatSheet() }
}
