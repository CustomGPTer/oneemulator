package uk.jj.oneemulator.emu

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.DocumentsContract
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Txt
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Scanner
import uk.jj.oneemulator.library.SevenZ
import uk.jj.oneemulator.library.Smb
import uk.jj.oneemulator.library.SmbNode
import uk.jj.oneemulator.library.Where
import uk.jj.oneemulator.library.ZipPick
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

/**
 * Turns where a game is into something an engine can open. A game in a picked folder is read right where it is, through
 * [Vfs], with every file it needs beside it. Zipped games are unpacked once, and network games copied once, into the
 * app's cache, where the last few played are kept.
 *
 * Nothing half-copied is ever used: a file is written under a temporary name, checked, then put in place, and a game's
 * cached copy only counts once all of it arrived.
 */
class Content(private val c: Context) {
    private val cache = File(c.cacheDir, "run").apply { mkdirs() }

    /** Progress for slow copies: how far (0 to 1) and the file being worked on. */
    var progress: ((Float, String) -> Unit)? = null

    /** Something the player can be told, in their language. */
    class Problem(message: String) : Exception(message)
    private fun stop(id: Int, vararg a: Any): Nothing = throw Problem(Txt.s(id, *a))

    /** The disc being got ready (1, 2...) for games on more than one; 0 for the rest. */
    private var disc = 0
    private var folders = 0

    fun path(g: Game): String {
        val top = File(cache, g.id); disc = 0
        val path = if (g.discs.size > 1) {
            val lines = g.discs.map { loc -> disc++; one(loc, g) }
            val list = File(top.apply { mkdirs() }, "${g.title.replace(Regex("[^A-Za-z0-9 ]"), "").trim().ifEmpty { "game" }}.m3u")
            list.writeText(lines.joinToString("\n") + "\n"); list.absolutePath
        } else one(g.location, g)
        // The copies played longest ago are cleared first when room is needed, so playing one counts as using it.
        if (top.isDirectory) top.setLastModified(System.currentTimeMillis())
        return path
    }

    /** Reads a little of the game itself (its header), whatever it's behind. */
    fun peek(path: String, at: Long, n: Int): ByteArray? = runCatching {
        val p = if (path.startsWith("/one/")) ParcelFileDescriptor.adoptFd(Vfs.open(path).also { if (it < 0) return null }) else ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
        p.use { java.io.FileInputStream(it.fileDescriptor).channel.let { ch -> val b = java.nio.ByteBuffer.allocate(n); ch.position(at); while (b.hasRemaining() && ch.read(b) > 0) { }; b.array().copyOf(b.position()) } }
    }.getOrNull()

    private fun one(location: String, g: Game): String {
        // "folder/game.zip#game.sfc": only when the part before '#' really is an archive (a '#' can be in a plain name).
        Scanner.archiveEnd(location)?.let { hash ->
            val archive = location.substring(0, hash); val entry = location.substring(hash + 1)
            return if (archive.endsWith(".7z", true)) un7z(archive, entry, g) else unzip(archive, entry, g)
        }
        // Arcade sets are played zipped, as they are. Any other bare .7z has its game taken out.
        if (location.endsWith(".7z", true) && g.system != "arcade") return un7z(location, null, g)
        if (location.startsWith("smb://")) return network(location, g)
        if (location.startsWith("content://")) return picked(location, g)
        if (!File(location).isFile) stop(R.string.err_gone)
        return location
    }

    /**
     * A game in a folder the player picked: read in place. Where files only stream (some cloud drives) it's copied first,
     * with every file a disc needs.
     */
    private fun picked(location: String, g: Game): String {
        val name = Where.name(location); val folder = DocFolder(c, location)
        folder.open(name)?.let { it.close(); return Vfs.add("f${folders++}", folder) + "/" + name }
        fun stream(rel: String) = folder.find(rel)?.let { runCatching { c.contentResolver.openInputStream(it) }.getOrNull() }
        val dir = stage(g); val files = companions(name) { rel -> runCatching { stream(rel)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() }
        val infos = files.associateWith { f -> folder.find(f)?.let(::documentInfo) }.filter { (rel, i) -> i != null || !optional(rel) }
        val want = infos.entries.joinToString("\n") { (rel, i) -> "$rel|${i?.first}|${i?.second}" }; val note = File(dir, ".source"); val out = File(dir, safeRel(name))
        if (complete(dir) && out.isFile && note.isFile && note.readText() == want) return out.path
        startOver(dir); ensureRoom(infos.values.sumOf { it?.first?.coerceAtLeast(0) ?: 0 }.coerceAtLeast(size(g)), g)
        try { for ((rel, i) in infos) write(stream(rel) ?: stop(R.string.err_gone), File(dir, safeRel(rel)), i?.first ?: -1, rel.substringAfterLast('/')) } catch (e: Exception) { startOver(dir); throw e }
        note.writeText(want); markComplete(dir)
        return out.path
    }

    /** A document's size and last-changed time (-1 where they aren't known). */
    private fun documentInfo(u: Uri): Pair<Long, Long> = runCatching {
        c.contentResolver.query(u, arrayOf(DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use {
            if (it.moveToFirst()) (if (it.isNull(0)) -1L else it.getLong(0)) to (if (it.isNull(1)) -1L else it.getLong(1)) else null
        }
    }.getOrNull() ?: (-1L to -1L)

    private fun stream(location: String): InputStream = when {
        location.startsWith("smb://") -> Smb.stream(Smb.parse(location) ?: stop(R.string.err_gone))
        location.startsWith("content://") -> runCatching { c.contentResolver.openInputStream(Where.uri(location)) }.getOrNull() ?: stop(R.string.err_gone)
        else -> File(location).takeIf { it.isFile }?.inputStream() ?: stop(R.string.err_gone)
    }

    // ------------------------------------------------------------------ the cache
    private fun stage(g: Game) = File(cache, if (disc > 0) "${g.id}/disc$disc" else g.id).apply { mkdirs() }
    private fun size(g: Game) = if (disc > 0) g.size / g.discs.size else g.size
    private fun complete(dir: File) = File(dir, ".complete").exists()
    private fun markComplete(dir: File) { runCatching { File(dir, ".complete").createNewFile() }; progress?.invoke(1f, "") }
    private fun startOver(dir: File) { dir.deleteRecursively(); dir.mkdirs() }
    private fun unpacked(dir: File, entry: String) = dir.takeIf { complete(it) }?.walkTopDown()?.firstOrNull { it.isFile && it.name == entry }?.absolutePath

    private fun unzip(zip: String, entry: String, g: Game): String {
        val dir = stage(g); unpacked(dir, entry)?.let { return it }
        // A zipped disc (cue sheet plus tracks) is unpacked whole, keeping the zip's folders, so the engine finds the tracks.
        val all = ZipPick.needsAll(entry)
        startOver(dir); ensureRoom(size(g), g)
        var main: File? = null; var done = 0L
        try {
            ZipInputStream(stream(zip).buffered(1 shl 16)).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break; val short = e.name.substringAfterLast('/')
                    if (e.isDirectory || !(all || short == entry)) continue
                    val out = File(dir, if (all) safeRel(e.name) else entry)
                    write(z, out, e.size.takeIf { it > 0 } ?: -1, short, close = false) { n -> done += n; if (g.size > 0) progress?.invoke((done.toFloat() / g.size).coerceIn(0f, 1f), short) }
                    if (short == entry) { main = out; if (!all) break }
                }
            }
        } catch (e: Exception) { startOver(dir); throw e }
        val m = main ?: run { startOver(dir); stop(R.string.err_zip) }
        markComplete(dir)
        return m.absolutePath
    }

    /** A 7z is read at any point, not from start to end, so one that isn't a plain file is copied first. */
    private fun un7z(archive: String, entry: String?, g: Game): String {
        val dir = stage(g); if (entry != null) unpacked(dir, entry)?.let { return it }
        startOver(dir)
        val local = File(archive).takeIf { !archive.contains("://") && it.isFile }
        ensureRoom(size(g) * (if (local == null) 2 else 1), g)
        val src = local ?: File(dir, "game.7z.part")
        try {
            if (local == null) stream(archive).use { i -> src.outputStream().use { i.copyTo(it, 1 shl 20) } }
            val out = SevenZ.extract(src, entry, dir) { p, n -> progress?.invoke(p, n) }
            if (local == null) src.delete()
            markComplete(dir)
            return out.absolutePath
        } catch (e: Exception) { startOver(dir); throw e }
    }

    /**
     * Network games are copied to the phone once, with every file a disc needs, and used again as long as the file on
     * the network hasn't changed. Anything else the engine asks for beside it (an arcade set's parent) is fetched when asked.
     */
    private fun network(location: String, g: Game): String {
        val a = Smb.parse(location) ?: stop(R.string.err_gone); val dir = stage(g)
        val name = a.path.substringAfterLast('/'); val folder = a.copy(path = a.path.substringBeforeLast('/', ""))
        fun addr(rel: String) = a.copy(path = normalise(if (folder.path.isEmpty()) rel else "${folder.path}/$rel"))
        val files = companions(name) { rel -> runCatching { Smb.stream(addr(rel)).use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() }
        val infos = files.associateWith { Smb.info(addr(it)) }.filter { (rel, i) -> i != null || !optional(rel) }
        val note = File(dir, ".source"); val want = infos.entries.joinToString("\n") { (rel, i) -> "$rel|${i?.first}|${i?.second}" }
        val good = complete(dir) && note.isFile && note.readText() == want && infos.values.all { it != null } && infos.all { (rel, i) -> File(dir, safeRel(rel)).let { it.isFile && it.length() == i!!.first } }
        if (!good) {
            startOver(dir); ensureRoom(infos.values.sumOf { it?.first?.coerceAtLeast(0) ?: 0 }, g)
            for ((rel, i) in infos) try { Smb.stream(addr(rel)).use { s -> write(s, File(dir, safeRel(rel)), i?.first ?: -1, rel.substringAfterLast('/'), close = false) } }
                catch (e: Problem) { startOver(dir); throw e } catch (e: Exception) { startOver(dir); throw Problem(Smb.explain(e)) }
            note.writeText(want); markComplete(dir)
        }
        val beside = ConcurrentHashMap<String, String>(); var listed = false
        val lock = Any()
        return Vfs.add("f${folders++}") { rel ->
            val f = File(dir, safeRel(rel))
            if (!f.isFile) synchronized(lock) {
                if (!listed) { listed = true; runCatching { SmbNode(folder, "", 0, true).children().filter { !it.isDir }.forEach { beside[it.name.lowercase()] = it.name } } }
                val real = beside[rel.lowercase()]
                if (real != null && !f.isFile) runCatching { Smb.stream(addr(real)).use { write(it, f, -1, real, close = false) } }
            }
            if (f.isFile) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) else null
        } + "/" + safeRel(name)
    }

    /** Writes one file under a temporary name, checks it's all there ([expected] bytes, when known), then puts it in place. */
    private fun write(input: InputStream, out: File, expected: Long, name: String, close: Boolean = true, onBytes: ((Long) -> Unit)? = null) {
        out.parentFile?.mkdirs(); val tmp = File(out.path + ".part"); var done = 0L; var last = 0L
        try {
            tmp.outputStream().use { o ->
                val buf = ByteArray(1 shl 18)
                while (true) {
                    val r = input.read(buf); if (r < 0) break
                    o.write(buf, 0, r); done += r
                    if (done - last > (1 shl 20)) { if (onBytes != null) onBytes(done - last) else if (expected > 0) progress?.invoke((done.toFloat() / expected).coerceIn(0f, 1f), name); last = done }
                }
            }
        } catch (e: java.io.IOException) { tmp.delete(); throw Problem(Txt.s(R.string.err_copy, name)) } finally { if (close) runCatching { input.close() } }
        if (expected >= 0 && done != expected || !tmp.renameTo(out.apply { delete() })) { tmp.delete(); stop(R.string.err_copy, name) }
    }

    /**
     * Unpacked and copied games are kept for the last few played, within 3 GB and always leaving room for saves. Room is
     * made before copying, longest unplayed first; the game being started is never removed. For a game on several discs,
     * room is made for the whole set before the first is copied.
     */
    private fun ensureRoom(bytes: Long, g: Game) {
        val spare = reserve(g.system); val limit = 3L shl 30
        val dirs = cache.listFiles()?.filter { it.isDirectory && it.name != g.id }?.sortedBy { it.lastModified() }?.toMutableList() ?: return
        fun size(d: File) = d.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val incoming = if (disc > 0) maxOf(bytes, g.size - size(File(cache, g.id))) else bytes
        var total = dirs.sumOf(::size); fun free() = runCatching { StatFs(cache.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        while (dirs.isNotEmpty() && (total + incoming > limit || free() < incoming + spare)) { val d = dirs.removeAt(0); total -= size(d); d.deleteRecursively() }
        if (free() < incoming + spare) stop(R.string.err_room)
    }

    companion object {
        /** Room always left on the phone for a system's saves: a PSP's or Dreamcast's moments are large, a cartridge's tiny. */
        fun reserve(system: String): Long = (when (system) { "psp", "n64", "dc", "nds" -> 200L; "ps1", "amiga" -> 60L; else -> 20L }) shl 20

        private val cueFile = Regex("FILE\\s+\"?([^\"\\n]+?)\"?\\s+\\w+\\s*$", RegexOption.MULTILINE)
        fun cueFiles(text: String): List<String> = cueFile.findAll(text).map { it.groupValues[1].trim() }.toList()
        fun m3uFiles(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        /** The tracks a Dreamcast .gdi lists. */
        fun gdiFiles(text: String): List<String> = text.lines().drop(1).mapNotNull { l ->
            Regex("^\\s*\\d+\\s+\\d+\\s+\\d+\\s+\\d+\\s+(?:\"([^\"]+)\"|(\\S+))").find(l)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } } }
        /** The files a cue sheet, playlist or .gdi needs, or none for anything else. */
        fun parts(ext: String, text: String): List<String> = when (ext) { "cue" -> cueFiles(text); "m3u" -> m3uFiles(text); "gdi" -> gdiFiles(text); else -> emptyList() }
        /** Files a disc can do without (a CloneCD image's subchannel data). */
        fun optional(rel: String) = rel.endsWith(".sub", true)
        /** Sheet types that need other files with them. */
        fun isSheet(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("cue", "m3u", "ccd", "gdi")

        /** "a/b/../c" becomes "a/c", and backslashes become slashes. */
        fun normalise(p: String): String {
            val out = ArrayList<String>()
            for (part in p.replace('\\', '/').split('/')) when (part) { "", "." -> {}; ".." -> if (out.isNotEmpty()) out.removeAt(out.lastIndex); else -> out += part }
            return (if (p.startsWith("/")) "/" else "") + out.joinToString("/")
        }
        /** A relative path that can't leave the folder it's put in. */
        fun safeRel(p: String): String = normalise(p).trimStart('/').split('/').filter { it != ".." && it.isNotBlank() }.joinToString("/").ifBlank { "file" }

        /**
         * Every file a game needs, relative to the first one: the file itself, a sheet's tracks, a playlist's discs (and
         * their tracks), a CloneCD image's .img and .sub. [read] gives a sheet's text.
         */
        fun companions(first: String, read: (String) -> String?): List<String> {
            val out = LinkedHashSet<String>()
            fun add(rel: String, depth: Int) {
                val r = normalise(rel); if (!out.add(r) || depth > 3) return
                val base = r.substringBeforeLast('/', ""); val ext = r.substringAfterLast('.', "").lowercase()
                if (ext == "ccd") { val stem = r.substringBeforeLast('.'); out += "$stem.img"; out += "$stem.sub" }
                else if (isSheet(r)) read(r)?.let { parts(ext, it).forEach { t -> add((if (base.isEmpty()) "" else "$base/") + t.replace('\\', '/'), depth + 1) } }
            }
            add(first, 0)
            return out.toList()
        }
    }
}
