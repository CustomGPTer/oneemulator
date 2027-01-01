package uk.jj.oneemulator.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.json.JSONObject
import uk.jj.oneemulator.BuildConfig
import uk.jj.oneemulator.core.JsonStore
import uk.jj.oneemulator.core.PlayPrefs
import uk.jj.oneemulator.core.Player
import uk.jj.oneemulator.core.Settings
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.emu.Saves
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The folder saves are copied to by themselves, and how each game's copy stands. */
@Serializable
data class Copies(val folder: String = "", val label: String = "", /** By game folder ("snes/abc"): when its newest save was made, at the last copy. */ val done: Map<String, Long> = emptyMap(), val last: Long = 0, val failed: Boolean = false)

/**
 * Keeping saves safe outside the app: one file with everything in it, made when asked for, and a folder of the player's
 * choosing that gets a copy of each game's saves after it's been played. Both are plain zip files.
 *
 * Passwords, the PIN and the achievements sign-in are never in them, and neither are games.
 */
object Backup {
    private const val MARK = "one-emulator.json"; private const val FORMAT = 1
    lateinit var copies: JsonStore<Copies>; private set
    fun init(c: Context) { copies = JsonStore(File(c.filesDir, "copies.json"), Copies.serializer()) { Copies() } }

    /** What's worth keeping: not half-written files, not the copy before the last one, not the moment kept in case. */
    internal fun wanted(name: String) = !name.endsWith(".tmp") && !name.endsWith(".prev") && !name.startsWith("recover.") && ".unreadable-" !in name && !name.endsWith(".moving") && !name.endsWith(".bak")

    private fun ZipOutputStream.put(name: String, b: ByteArray, at: Long = System.currentTimeMillis()) { putNextEntry(ZipEntry(name).apply { time = at }); write(b); closeEntry() }
    private fun ZipOutputStream.put(name: String, f: File) { putNextEntry(ZipEntry(name).apply { time = f.lastModified() }); f.inputStream().use { it.copyTo(this) }; closeEntry() }
    private fun mark(kind: String, games: Map<String, String>) = JSONObject().put("format", FORMAT).put("app", BuildConfig.VERSION_NAME).put("kind", kind).put("made", System.currentTimeMillis()).put("games", JSONObject(games)).toString(1).toByteArray()
    private fun names(dirs: List<String>): Map<String, String> { val g = Library.data.value.games.associateBy { "${it.system}/${it.id}" }; return dirs.mapNotNull { d -> g[d]?.let { d to it.fullName } }.toMap() }

    /** Everything, in one file. How many games' saves are in it. */
    fun write(to: OutputStream): Int {
        val dirs = Saves.dirs()
        ZipOutputStream(BufferedOutputStream(to, 1 shl 16)).use { z ->
            z.setLevel(3); z.put(MARK, mark("all", names(dirs.map { it.first })))
            z.put("settings.json", JsonStore.json.encodeToString(Settings.serializer(), Store.settings.value).toByteArray())
            z.put("play.json", JsonStore.json.encodeToString(PlayPrefs.serializer(), Store.play.value).toByteArray())
            z.put("player.json", JsonStore.json.encodeToString(Player.serializer(), Store.player.value).toByteArray())
            // Which folder had which identity, so adding the same folders on a new phone finds these saves again. (Never the sign-ins.)
            z.put("folders.json", JsonStore.json.encodeToString(MapSerializer(String.serializer(), String.serializer()), Library.data.value.sourceIds).toByteArray())
            for ((name, d) in dirs) d.walkTopDown().filter { it.isFile && wanted(it.name) }.forEach { z.put("saves/$name/${it.relativeTo(d).invariantSeparatorsPath}", it) }
        }
        return dirs.size
    }

    class NotOurs : Exception()
    /** What a restore did: how many games' saves went back, and whether settings came with them. */
    class Restored(val games: Int, val settings: Boolean)

    /**
     * Puts a backup back: either kind. A game in it goes back to how it was then (what was there before is kept beside each
     * file for one more step back); other games aren't touched. The file is read right through before anything's changed.
     */
    fun restore(c: Context, from: InputStream): Restored {
        val tmp = File(c.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var ours = false; var total = 0L
            ZipInputStream(BufferedInputStream(from, 1 shl 16)).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break; if (e.isDirectory) continue
                    val n = e.name; val f = File(tmp, n); if (!f.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) throw NotOurs()
                    if (n != MARK && n !in setOf("settings.json", "play.json", "player.json", "folders.json") && !Regex("saves/[a-z0-9]+/[A-Za-z0-9_-]+/.+").matches(n)) continue
                    f.parentFile?.mkdirs(); f.outputStream().use { o -> val b = ByteArray(1 shl 16); while (true) { val r = z.read(b); if (r < 0) break; total += r; if (total > 8L shl 30) throw NotOurs(); o.write(b, 0, r) } }
                    if (e.time > 0) f.setLastModified(e.time)
                    if (n == MARK) ours = runCatching { JSONObject(f.readText()).getInt("format") in 1..FORMAT }.getOrDefault(false)
                }
            }
            if (!ours) throw NotOurs()
            fun <T> read(n: String, f: (String) -> T): T? = File(tmp, n).takeIf { it.exists() }?.let { runCatching { f(it.readText()) }.getOrNull() }
            var n = 0
            File(tmp, "saves").listFiles()?.filter { it.isDirectory }?.forEach { sys -> sys.listFiles()?.filter { it.isDirectory }?.forEach { g -> Saves.put("${sys.name}/${g.name}", g); n++ } }
            val set = read("settings.json") { JsonStore.json.decodeFromString(Settings.serializer(), it) }
            // Anything tied to this phone stays as it is.
            set?.let { x -> Store.settings.update { x.copy(welcomed = it.welcomed || x.welcomed) } }
            read("play.json") { JsonStore.json.decodeFromString(PlayPrefs.serializer(), it) }?.let { x -> Store.play.update { x.copy(learned = it.learned) } }
            read("player.json") { JsonStore.json.decodeFromString(Player.serializer(), it) }?.let { x -> Store.player.update { join(it, x) } }
            read("folders.json") { JsonStore.json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), it) }?.let { x -> Library.store.update { d -> d.copy(sourceIds = x + d.sourceIds) } }
            Store.flushAll(); Library.store.flush(); return Restored(n, set != null)
        } finally { tmp.deleteRecursively() }
    }
    /** Two histories as one: every favourite, the longer playing time, the later last time. */
    internal fun join(a: Player, b: Player): Player {
        val last = (a.lastPlayed.keys + b.lastPlayed.keys).associateWith { maxOf(a.lastPlayed[it] ?: 0, b.lastPlayed[it] ?: 0) }
        return Player((a.favourites + b.favourites).distinct(), (a.recent + b.recent).distinct().sortedByDescending { last[it] ?: 0 }.take(60), (a.playSeconds.keys + b.playSeconds.keys).associateWith { maxOf(a.playSeconds[it] ?: 0, b.playSeconds[it] ?: 0) }, last)
    }

    // ------------------------------------------------------------------ copies made by themselves
    val busy = MutableStateFlow(false)

    /** The folder the player picked. False if Android wouldn't let the app keep it. */
    fun choose(c: Context, u: Uri): Boolean {
        val rw = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (runCatching { c.contentResolver.takePersistableUriPermission(u, rw) }.isFailure) return false
        val old = copies.value.folder; val id = runCatching { DocumentsContract.getTreeDocumentId(u) }.getOrDefault("")
        // The folder's own name, as the phone shows it.
        val name = runCatching { c.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(u, id), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        copies.set(Copies(u.toString(), name?.takeIf { it.isNotBlank() } ?: id.substringAfter(':').trimEnd('/').substringAfterLast('/').ifEmpty { id.substringBefore(':') }))
        if (old.isNotEmpty() && old != u.toString()) let(c, old)
        run(c); return true
    }
    fun stop(c: Context) { val old = copies.value.folder; copies.set(Copies()); if (old.isNotEmpty()) let(c, old) }
    /** Gives a folder back, unless games come from it too. */
    private fun let(c: Context, folder: String) {
        val w = android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION; val r = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        val shared = Library.data.value.sources.any { it.location == folder }; runCatching { c.contentResolver.releasePersistableUriPermission(Uri.parse(folder), if (shared) w else w or r) }
    }

    /** Copies every game whose saves have changed since its last copy. Quick when there's nothing to do, and never while a game's on. */
    fun run(c: Context) {
        val app = c.applicationContext; if (copies.value.folder.isEmpty() || Sources.playing.value) return
        synchronized(this) { if (busy.value) return; busy.value = true }
        JsonStore.scope.launch(Dispatchers.IO) {
            try {
                val s = copies.value; val dir = DocumentFile.fromTreeUri(app, Uri.parse(s.folder))
                if (dir == null || !dir.canWrite()) { copies.update { it.copy(failed = true) }; return@launch }
                val there = dir.listFiles().associateBy { it.name ?: "" }; val names = names(Saves.dirs().map { it.first }); var bad = false; var any = false
                for ((game, d) in Saves.dirs()) {
                    if (Sources.playing.value || copies.value.folder != s.folder) return@launch
                    val files = d.walkTopDown().filter { it.isFile && wanted(it.name) }.toList(); val at = files.maxOfOrNull { it.lastModified() } ?: continue
                    val file = fileName(game, names[game]); if (copies.value.done[game] == at && file in there) continue
                    val ok = runCatching {
                        val part = "$file.part"; there[part]?.delete()
                        val doc = dir.createFile("application/octet-stream", part) ?: error("can't write")
                        try {
                            ZipOutputStream(BufferedOutputStream(app.contentResolver.openOutputStream(doc.uri, "wt")!!, 1 shl 16)).use { z -> z.setLevel(3); z.put(MARK, mark("game", names.filterKeys { it == game })); files.forEach { z.put("saves/$game/${it.relativeTo(d).invariantSeparatorsPath}", it) } }
                            // The new copy is complete before the old one goes.
                            there[file]?.delete(); if (!doc.renameTo(file)) error("can't rename")
                        } catch (e: Exception) { runCatching { doc.delete() }; throw e }
                    }.onFailure { android.util.Log.w("Backup", "$file: ${it.message}") }.isSuccess
                    if (ok) { any = true; copies.update { it.copy(done = it.done + (game to at)) } } else bad = true
                }
                copies.update { it.copy(failed = bad, last = if (any || it.last == 0L && !bad) System.currentTimeMillis() else it.last) }
            } finally { busy.value = false; copies.flush() }
        }
    }
    /** "Sonic the Hedgehog (Europe) [md 1a2b3c4d].zip": told apart by its number, so two versions never share a file. */
    internal fun fileName(game: String, name: String?): String {
        val (sys, id) = game.split('/', limit = 2); val n = (name ?: "").replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "").trim().trim('.').take(80)
        return listOf(n, "[$sys ${id.take(8)}]").filter { it.isNotEmpty() }.joinToString(" ") + ".zip"
    }
}
