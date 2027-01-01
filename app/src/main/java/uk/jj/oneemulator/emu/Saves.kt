package uk.jj.oneemulator.emu

import android.content.Context
import uk.jj.oneemulator.library.Game
import java.io.File

/**
 * Where saves live: in-game saves (battery memory, and a cartridge's clock where it has one),
 * the automatic resume point and nine numbered slots, each with a picture of the moment it was made.
 */
object Saves {
    /** The numbered slots every screen offers. (Older versions could make a tenth; it's still shown where it exists.) */
    val SLOTS = 1..9
    private const val LEGACY_SLOT = 10

    /** Everything is kept one folder down, so another player could be added one day without moving anything. */
    private const val ME = "me"

    private lateinit var root: File
    fun init(c: Context) { root = File(c.filesDir, "saves").apply { mkdirs() } }

    /** A game's folder. It's only made when something is saved, so looking at a game never leaves an empty one behind. */
    fun dir(g: Game): File = File(root, "$ME/${g.system}/${g.id}")
    fun sram(g: Game): File = File(dir(g), "game.srm")
    fun rtc(g: Game): File = File(dir(g), "game.rtc")
    fun resume(g: Game): File = File(dir(g), "resume.state")
    /** A moment kept while the game is in the background, so it can carry on if the phone closes it or throws its picture away; used once. */
    fun recover(g: Game): File = File(dir(g), "recover.state")
    /** Marks a resume point that was made before automatic resume was switched off: it's only used if asked for. */
    private fun staleMark(g: Game): File = File(dir(g), "resume.stale")
    fun resumeShot(g: Game): File? = File(dir(g), "resume.png").takeIf { it.exists() && resume(g).exists() }
    fun slot(g: Game, n: Int): File = File(dir(g), "slot$n.state")
    fun slotShot(g: Game, n: Int): File = File(dir(g), "slot$n.png")
    fun hasResume(g: Game): Boolean = resume(g).exists()
    /** A resume point that Play may use by itself (not one left from before resume was switched off). */
    fun freshResume(g: Game): Boolean = hasResume(g) && !staleMark(g).exists()
    fun markResumeStale(g: Game) { if (hasResume(g)) runCatching { staleMark(g).createNewFile() } }
    fun clearStale(g: Game) { staleMark(g).delete() }

    /** The slot numbers to show: the nine, plus an older tenth if one exists. */
    fun slotNumbers(g: Game): List<Int> = SLOTS.toList() + (if (slot(g, LEGACY_SLOT).exists()) listOf(LEGACY_SLOT) else emptyList())

    /** All slots in use, newest first. */
    fun slots(g: Game): List<Pair<Int, Long>> = slotNumbers(g).mapNotNull { n -> slot(g, n).takeIf { it.exists() }?.let { n to it.lastModified() } }.sortedByDescending { it.second }

    fun clearResume(g: Game) { resume(g).delete(); File(dir(g), "resume.png").delete(); staleMark(g).delete(); File(resume(g).path + ".prev").delete() }

    /**
     * Moves a save that couldn't be read out of the way (kept beside it, never deleted), so nothing new is written
     * over it. Returns the kept copy.
     */
    fun quarantine(f: File): File? {
        if (!f.exists()) return null
        val to = File(f.parentFile, f.name + ".unreadable-" + System.currentTimeMillis())
        return if (f.renameTo(to)) to else null
    }

    /**
     * Writes [bytes] to [f] safely: a temporary file first, the previous copy kept as [f].prev, then swapped in.
     * Either the old file or the complete new one is there afterwards, never a part.
     */
    fun writeSafely(f: File, bytes: ByteArray): Boolean = runCatching {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        java.io.FileOutputStream(tmp).use { o -> o.write(bytes); o.fd.sync() }
        if (tmp.length() != bytes.size.toLong()) { tmp.delete(); error("short write") }
        if (f.exists()) {
            val prev = File(f.path + ".prev")
            prev.delete()
            if (!f.renameTo(prev)) { tmp.delete(); error("couldn't keep the previous copy") }
        }
        if (!tmp.renameTo(f)) {
            // Put the previous copy back so the slot isn't left empty.
            File(f.path + ".prev").renameTo(f); tmp.delete(); error("rename failed")
        }
    }.isSuccess

    /**
     * Moves the saves of games whose identity had to change, Each move is "system/id" to
     * "system/id". Two games can swap identities, so when one's new place is another's old one, all are lifted out
     * first. Saves already in the new place are never mixed with others or replaced: the moved ones then stay put.
     */
    fun moveAll(moves: List<Pair<String, String>>) {
        val real = moves.filter { it.first != it.second }.distinctBy { it.first }
        val from = real.map { it.first }.toSet()
        val swapping = real.any { it.second in from }
        root.listFiles()?.filter { it.isDirectory }?.forEach { prof ->
            val lifted = real.mapNotNull { (o, n) ->
                val f = File(prof, o).takeIf { it.isDirectory } ?: return@mapNotNull null
                if (!swapping) return@mapNotNull Triple(f, f, File(prof, n))
                val up = File(f.path + ".moving")
                if (f.renameTo(up)) Triple(f, up, File(prof, n)) else null
            }
            for ((old, now, to) in lifted) {
                val free = to.list().isNullOrEmpty()
                if (free) { to.parentFile?.mkdirs(); to.delete() }
                if (!(free && now.renameTo(to)) && now != old) now.renameTo(old)
            }
        }
    }

    /** Whether anything is saved for [g]. */
    fun any(g: Game): Boolean = dir(g).list()?.isNotEmpty() == true

    /** Deletes everything saved for one game: the resume point, slots and in-game saves. */
    fun deleteGame(g: Game): Boolean = dir(g).deleteRecursively()

    /**
     * After leaving a game with everything saved: the moment kept for recovery goes, and of the resume points an engine
     * refused only the two newest stay. In-game saves are never touched here, whatever they're called.
     */
    fun tidy(g: Game) {
        val r = recover(g); r.delete(); File(r.path + ".prev").delete(); File(r.path + ".tmp").delete()
        dir(g).listFiles()?.filter { it.name.startsWith("resume.state") && ".unreadable-" in it.name }
            ?.sortedByDescending { it.name.substringAfterLast('-').toLongOrNull() ?: 0 }?.drop(2)?.forEach { it.delete() }
    }

    /** Every game folder with something in it, as "system/id". */
    fun dirs(): List<Pair<String, File>> = (File(root, ME).listFiles() ?: emptyArray()).filter { it.isDirectory }.flatMap { s -> (s.listFiles() ?: emptyArray()).filter { it.isDirectory && !it.name.endsWith(".moving") && !it.list().isNullOrEmpty() }.map { "${s.name}/${it.name}" to it } }

    /** Puts a game's saves back from a backup: each file is swapped in whole, with the one it replaces kept as .prev. Resume points and slots that aren't in the backup stay. */
    fun put(game: String, from: File) {
        val to = File(File(root, ME), game)
        from.walkTopDown().filter { it.isFile }.forEach { f ->
            val t = File(to, f.relativeTo(from).path); val b = f.readBytes()
            if (t.exists() && t.length() == b.size.toLong() && t.readBytes().contentEquals(b)) return@forEach
            if (writeSafely(t, b)) t.setLastModified(f.lastModified())
        }
        // Otherwise a mark left from before could hide the resume point that's just been put back.
        if (File(from, "resume.state").exists() && !File(from, "resume.stale").exists()) File(to, "resume.stale").delete()
    }

    fun bytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
