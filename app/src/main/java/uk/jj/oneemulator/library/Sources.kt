package uk.jj.oneemulator.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Secret
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.Txt
import java.io.File
import java.util.UUID

/**
 * Where games come from: folders picked on the phone or its card, network folders, and single files opened with the app
 * (kept in the app's own storage). Folders are only ever read; nothing in them is changed.
 */
object Sources {
    const val FILES = "files"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** True while a game is on screen: scans wait, so the phone's whole attention goes to the game. */
    val playing = MutableStateFlow(false)

    const val FREE = "free"
    /** The free games that come with the app, each with its authors' leave to be passed on (free-games/README.md says whose they are). */
    fun freeHere() = Library.data.value.sources.any { it.id == FREE }
    /** Puts them in the library, with a picture of each. [done] is told when they're there. */
    fun addFree(c: Context, done: () -> Unit = {}) {
        val app = c.applicationContext
        scope.launch {
            val dir = File(app.filesDir, "free").apply { mkdirs() }
            for (n in app.assets.list("free").orEmpty()) if (!n.endsWith(".png")) runCatching { val f = File(dir, n); if (f.length() == 0L) { val t = File(dir, ".$n.part"); app.assets.open("free/$n").use { i -> t.outputStream().use { i.copyTo(it) } }; t.renameTo(f) } }
            Library.addSource(Source(FREE, SourceKind.INCLUDED, dir.absolutePath, Txt.s(R.string.free_games)))
            scanAll(app, only = FREE); delay(50); while (busy()) delay(80)
            for (g in Library.data.value.games.filter { it.source == FREE }) runCatching {
                val to = Covers.file(g, Covers.Kind.SNAP) ?: return@runCatching
                if (!to.exists()) { to.parentFile?.mkdirs(); app.assets.open("free/${g.fileName.substringBeforeLast('.')}.png").use { i -> to.outputStream().use { i.copyTo(it) } } }
            }
            Covers.version.value++; withContext(Dispatchers.Main) { done() }
        }
    }

    fun filesDir(c: Context): File = File(c.filesDir, "games").apply { mkdirs() }

    /** Called with the folder the player picked. Returns false if Android wouldn't let the app keep it. */
    fun onPicked(c: Context, uri: Uri): Boolean {
        val kept = runCatching { c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        if (!kept) return false
        add(c, SourceKind.FOLDER, uri.toString(), label(c, uri) ?: Txt.s(R.string.src_phone_storage))
        return true
    }

    /** "ROMs", or "ROMs on the memory card" when it isn't the phone's own storage. */
    private fun label(c: Context, uri: Uri): String? {
        // Only the phone's own storage names its folders by their path. Anything else is asked what it calls this one.
        if (uri.authority != "com.android.externalstorage.documents") return folderName(c, uri)
        val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrDefault("")
        val volume = id.substringBefore(':'); val folder = id.substringAfter(':', "").trimEnd('/').substringAfterLast('/')
        val phone = volume.equals("primary", true) || !id.contains(':')
        return when {
            folder.isBlank() && phone -> Txt.s(R.string.src_phone_storage)
            folder.isBlank() -> Txt.s(R.string.src_card)
            phone -> folder
            else -> Txt.s(R.string.src_on_card, folder)
        }
    }

    /** What a picked folder is called where it comes from. */
    fun folderName(c: Context, tree: Uri): String? = runCatching {
        c.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    fun add(c: Context, kind: SourceKind, location: String, label: String) {
        val existing = Library.data.value.sources.firstOrNull { it.location == location }
        // A folder added before keeps the identity it had, so its games link back to their saves, favourites and history.
        val s = existing ?: Source(Library.knownSourceId(location) ?: UUID.randomUUID().toString().take(8), kind, location, label)
        Library.addSource(s)
        scanAll(c, only = s.id)
    }

    fun remove(c: Context, s: Source) {
        Library.removeSource(s.id)
        // The folder may be where copies of saves go too: then it's kept.
        if (s.location.startsWith("content://") && Backup.copies.value.folder != s.location) runCatching { c.contentResolver.releasePersistableUriPermission(Uri.parse(s.location), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        if (s.kind == SourceKind.FILES) scope.launch { filesDir(c).deleteRecursively() }
        if (s.kind == SourceKind.INCLUDED) scope.launch { File(c.filesDir, "free").deleteRecursively() }
    }

    /**
     * Single files opened with the app or picked one by one: copied in, then read like any folder. [done] is given the
     * first game found in them (null if none of them was one).
     */
    fun importFiles(c: Context, uris: List<Uri>, done: (Game?) -> Unit = {}) {
        val app = c.applicationContext
        scope.launch {
            val dir = filesDir(app); val names = ArrayList<String>()
            for ((i, u) in uris.withIndex()) runCatching {
                val name = displayName(app, u).replace(Regex("[/\\\\\\x00]"), "_").ifBlank { "game" }
                Library.scan.value = ScanState(true, Txt.s(R.string.src_files), name, 0, i)
                val tmp = File(dir, ".$name.part")
                try { app.contentResolver.openInputStream(u)?.use { i2 -> tmp.outputStream().use { i2.copyTo(it, 1 shl 20) } } ?: error("can't open") } catch (e: Exception) { tmp.delete(); throw e }
                val out = File(dir, name); out.delete()
                if (tmp.renameTo(out)) names += name else tmp.delete()
            }
            val path = dir.absolutePath
            if (Library.data.value.sources.none { it.location == path }) Library.addSource(Source(FILES, SourceKind.FILES, path, Txt.s(R.string.src_files)))
            scanAll(app, only = FILES)
            while (busy()) delay(80)
            val g = Library.data.value.games.firstOrNull { it.source == FILES && it.location.substringAfterLast('/').substringBefore('#') in names }
            withContext(Dispatchers.Main) { done(g) }
        }
    }

    private fun displayName(c: Context, u: Uri): String = runCatching {
        c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: "game"

    /** Old readable passwords are sealed with the key store when it works again. */
    fun sealOldPasswords() {
        if (Library.data.value.sources.none { Secret.needsResealing(it.secret) }) return
        Library.store.update { d -> d.copy(sources = d.sources.map { s -> if (!Secret.needsResealing(s.secret)) s else s.copy(secret = Secret.reseal(s.secret) ?: "") }) }
        Library.store.flush()
    }

    private suspend fun hold() { while (playing.value) delay(1000) }

    private val queued = LinkedHashSet<String>()
    private var everything = false
    private var scanning = false
    fun busy(): Boolean = synchronized(this) { scanning }

    /**
     * Re-reads sources (all, or one) and refreshes which are reachable. Scans run one at a time: asking again while one
     * runs queues the source, so a late result can never replace a newer one or bring back a source that was removed.
     */
    fun scanAll(c: Context, only: String? = null) {
        val app = c.applicationContext
        synchronized(this) {
            if (only == null) everything = true else queued += only
            if (scanning) return
            scanning = true
        }
        scope.launch {
            try {
                while (true) {
                    val ids = synchronized(this@Sources) {
                        if (!everything && queued.isEmpty()) { scanning = false; return@launch }
                        val list = if (everything) Library.data.value.sources.map { it.id } else queued.toList()
                        everything = false; queued.clear(); list
                    }
                    refreshOnline(app, wait = true)
                    var skipped = 0; var partial = false
                    for (id in ids) {
                        hold()
                        val s = Library.data.value.sources.firstOrNull { it.id == id } ?: continue
                        if (s.id in Library.offline.value) { skipped++; continue }
                        if (s.kind == SourceKind.FOLDER) label(app, Uri.parse(s.location))?.takeIf { it != s.label }?.let { n -> Library.store.update { d -> d.copy(sources = d.sources.map { if (it.id == s.id) it.copy(label = n) else it }) } }
                        val r = Scanner.scan(app, s, Library.data.value.systemOverrides, ::hold) { Library.scan.value = it }
                        if (r == null) { skipped++; continue }
                        if (!r.complete) partial = true
                        hold()
                        Library.replaceGames(s.id, r.games, System.currentTimeMillis(), complete = r.complete)
                        Covers.fetch(Library.titles(r.games, Store.settings.value.region).map { it.main })
                    }
                    Library.scan.value = ScanState(false, message = when {
                        partial -> Txt.s(R.string.scan_partial)
                        skipped > 0 -> Txt.n(R.plurals.scan_skipped, skipped, skipped)
                        else -> Txt.s(R.string.scan_done)
                    })
                }
            } finally {
                synchronized(this@Sources) { scanning = false }
                if (Library.scan.value.running) Library.scan.value = ScanState(false)
            }
        }
    }

    fun reachable(c: Context, location: String): Boolean = when {
        location.startsWith("smb://") -> Smb.reachable(location)
        location.startsWith("content://") -> runCatching { androidx.documentfile.provider.DocumentFile.fromTreeUri(c, Uri.parse(location))?.let { it.exists() && it.canRead() } == true }.getOrDefault(false)
        else -> File(location).let { it.isDirectory && it.canRead() }
    }

    /** Which sources can be reached now, always off the screen's thread. With [wait], returns once every one has been checked. */
    fun refreshOnline(c: Context, wait: Boolean = false) {
        val app = c.applicationContext
        if (wait) check(app) else scope.launch { check(app) }
    }

    private fun check(c: Context) {
        val (net, local) = Library.data.value.sources.partition { it.kind == SourceKind.NETWORK }
        for (part in listOf(local, net)) {
            if (part.isEmpty()) continue
            val down = part.filter { !reachable(c, it.location) }.map { it.id }.toSet()
            val here = Library.data.value.sources.map { it.id }.toSet()
            Library.offline.update { now -> (now.filter { id -> part.none { it.id == id } } + down).filter { it in here }.toSet() }
        }
    }

    /**
     * Adds a network folder after checking it opens, or with [change] gives one that's already here a new address (its
     * games and saves stay with it). Returns null on success or what went wrong.
     */
    suspend fun addNetwork(c: Context, input: String, user: String, pass: String, change: String? = null): String? = withContext(Dispatchers.IO) {
        val loc = Smb.normalise(input) ?: return@withContext Txt.s(R.string.net_type_like)
        val sources = Library.data.value.sources
        val existing = sources.firstOrNull { it.location.equals(loc, true) }
        if (change != null && existing != null && existing.id != change) return@withContext Txt.s(R.string.net_already, existing.label)
        Smb.check(loc, user, pass)?.let { return@withContext it }
        val a = Smb.parse(loc)!!
        val label = Txt.s(R.string.src_on_host, a.path.substringAfterLast('/').ifEmpty { a.share }, a.host)
        val secret = Secret.seal(pass)
        val id = change?.takeIf { x -> sources.any { it.id == x } } ?: existing?.id
        if (change != null && id == change) Library.moveSource(id, loc, label, user, secret)
        else {
            val s = existing ?: Source(Library.knownSourceId(loc) ?: UUID.randomUUID().toString().take(8), SourceKind.NETWORK, loc, label)
            Library.addSource(s.copy(user = user, secret = secret))
        }
        val s = Library.data.value.sources.firstOrNull { it.location == loc || it.id == id } ?: return@withContext null
        Library.offline.update { it - s.id }
        scanAll(c, only = s.id)
        null
    }
}
