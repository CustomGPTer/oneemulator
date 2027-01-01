package uk.jj.oneemulator.emu

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.Os
import android.system.OsConstants
import uk.jj.oneemulator.library.Where
import java.util.concurrent.ConcurrentHashMap

/**
 * Lets engines read a game where it is. Android gives an app a folder as documents, not paths, so each folder a game
 * needs is given a name here, and "/one/<folder>/<file>" is what the engine is told. Every engine carries a small shim
 * that brings such paths back to [open]; the game host calls it from whatever thread the engine is on.
 */
object Vfs {
    /** A folder engines may read from. [open] returns a fresh descriptor each time, or null when there's no such file. */
    fun interface Folder { fun open(rel: String): ParcelFileDescriptor? }

    private val folders = ConcurrentHashMap<String, Folder>()

    fun add(key: String, f: Folder): String { folders[key] = f; return "/one/$key" }
    fun clear() = folders.clear()

    /** Called by the game host. */
    @JvmStatic fun open(path: String): Int {
        val rest = path.removePrefix("/one/"); val cut = rest.indexOf('/')
        if (cut <= 0) return -1
        val rel = Content.normalise(rest.substring(cut + 1))
        if (rel.isEmpty() || rel.startsWith("..")) return -1
        return try { folders[rest.substring(0, cut)]?.open(rel)?.detachFd() ?: -1 } catch (_: Exception) { -1 }
    }
}

/**
 * The folder a game's document is in, reached through the folder the player picked. Files are found by name, by looking
 * through the folder once.
 */
class DocFolder(private val c: Context, location: String) : Vfs.Folder {
    private val self = Where.uri(location)
    private val id = DocumentsContract.getDocumentId(self)
    private val tree: Uri? = runCatching { DocumentsContract.buildTreeDocumentUri(self.authority!!, DocumentsContract.getTreeDocumentId(self)) }.getOrNull()
    private val own = Where.name(location)
    /** The folder's number, where the documents here aren't named by their path. */
    private val number = Where.folder(location)
    private val parent = id.substringBeforeLast('/', id.substringBefore(':') + ":").let { if (it.endsWith(":")) it else "$it/" }
    private val known = ConcurrentHashMap<String, Uri>()
    private val absent = ConcurrentHashMap.newKeySet<String>()
    /** Everything in one folder, by its name in lower case: sheets made on Windows don't always match a file's capitals. */
    private val lists = ConcurrentHashMap<String, Map<String, Uri>>()

    private fun list(dirId: String): Map<String, Uri> = lists.getOrPut(dirId) {
        val t = tree ?: return@getOrPut emptyMap()
        runCatching {
            c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(t, dirId.removeSuffix("/")), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { q ->
                buildMap { while (q.moveToNext()) put((q.getString(1) ?: "").lowercase(), DocumentsContract.buildDocumentUriUsingTree(t, q.getString(0))) }
            }
        }.getOrNull() ?: emptyMap()
    }

    /** What's in the folder [dir], counted from the game's own. Numbered folders are gone into one at a time. */
    private fun inside(dir: String): Map<String, Uri> {
        var at = number ?: return list(parent + if (dir.isEmpty()) "" else "$dir/")
        for (d in dir.split('/')) if (d.isNotEmpty()) at = list(at)[d.lowercase()]?.let(DocumentsContract::getDocumentId) ?: return emptyMap()
        return list(at)
    }

    fun find(rel: String): Uri? {
        if (rel == own) return self
        known[rel]?.let { return it }
        if (rel in absent) return null
        val u = inside(rel.substringBeforeLast('/', ""))[rel.substringAfterLast('/').lowercase()]
        if (u == null) absent += rel else known[rel] = u
        return u
    }

    override fun open(rel: String): ParcelFileDescriptor? = find(rel)?.let { openSeekable(c, it) }

    companion object {
        /** Whether a descriptor can be read in any order. (Only the tests change this.) */
        internal var seeks: (ParcelFileDescriptor) -> Boolean = { p -> runCatching { Os.lseek(p.fileDescriptor, 0, OsConstants.SEEK_CUR); true }.getOrDefault(false) }
        /** A descriptor that can be read in any order, or null: a file that only streams (some cloud drives) has to be copied first. */
        fun openSeekable(c: Context, u: Uri): ParcelFileDescriptor? {
            val p = runCatching { c.contentResolver.openFileDescriptor(u, "r") }.getOrNull() ?: return null
            if (seeks(p)) return p
            p.close(); return null
        }
    }
}
