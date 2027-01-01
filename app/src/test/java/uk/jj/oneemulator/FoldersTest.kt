package uk.jj.oneemulator

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import uk.jj.oneemulator.emu.Content
import uk.jj.oneemulator.emu.DocFolder
import uk.jj.oneemulator.emu.Vfs
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.LibraryData
import uk.jj.oneemulator.library.Scanner
import uk.jj.oneemulator.library.Source
import uk.jj.oneemulator.library.SourceKind
import uk.jj.oneemulator.library.Where
import uk.jj.oneemulator.ui.Nav
import uk.jj.oneemulator.ui.Page
import uk.jj.oneemulator.ui.Tab
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A stand-in for the two kinds of place a folder can be picked from: one that names its files by path, and one that only numbers them. */
class Shelf : ContentProvider() {
    companion object { lateinit var top: File; val order = ArrayList<File>() }
    private val numbered get() = authority in setOf("numbered", "streamed")
    private var authority = ""
    override fun attachInfo(c: Context?, i: ProviderInfo?) { authority = i!!.authority; super.attachInfo(c, i) }
    private fun id(f: File) = if (numbered) { if (f !in order) order += f; (if (f.isDirectory) "msd:" else "msf:") + (100 + order.indexOf(f)) } else "primary:" + f.relativeTo(top.parentFile!!).path
    private fun file(id: String) = if (numbered) order[id.substringAfter(':').toInt() - 100] else File(top.parentFile!!, id.substringAfter(':'))
    fun tree(): Uri = DocumentsContract.buildTreeDocumentUri(authority, id(top))
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val kids = u.lastPathSegment == "children"; val f = file(DocumentsContract.getDocumentId(u)); val cols = p!!
        return MatrixCursor(cols).apply { for (x in if (kids) f.listFiles()!!.sortedBy { it.name } else listOf(f)) addRow(cols.map { k -> when (k) {
            Document.COLUMN_DOCUMENT_ID -> id(x); Document.COLUMN_DISPLAY_NAME -> x.name; Document.COLUMN_SIZE -> x.length(); Document.COLUMN_LAST_MODIFIED -> x.lastModified()
            Document.COLUMN_MIME_TYPE -> if (x.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream"; else -> null } }) }
    }
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(DocumentsContract.getDocumentId(u)), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun onCreate() = true
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

/** Games in picked folders can be found, told apart and started wherever the folder is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
class FoldersTest {
    private val c get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var dir: File
    private fun rom(seed: Int, n: Int = 4096) = ByteArray(n) { ((it * 31 + seed) % 251).toByte() }

    @Before fun fill() {
        dir = File(System.getProperty("java.io.tmpdir"), "one-shelf-${System.nanoTime()}/Roms").apply { mkdirs() }; Shelf.top = dir; Shelf.order.clear()
        File(dir, "Plain & Simple #1.nes").writeBytes(rom(1))
        ZipOutputStream(File(dir, "Zipped.zip").outputStream()).use { z -> z.putNextEntry(ZipEntry("Zipped.nes")); z.write(rom(2)); z.closeEntry() }
        File(dir, "Disc/Tracks").mkdirs(); for (n in listOf("Night Castle Raw.bin", "Night Castle Raw.cue")) javaClass.classLoader!!.getResourceAsStream("discs/$n")!!.use { i -> File(dir, "Disc/$n").outputStream().use { i.copyTo(it) } }
        File(dir, "Disc/Tracks/Two.bin").writeBytes(rom(3)); File(c.cacheDir, "scan").deleteRecursively(); File(c.cacheDir, "run").deleteRecursively(); Vfs.clear()
    }
    private fun shelf(a: String) = Robolectric.buildContentProvider(Shelf::class.java).create(a).get()
    private fun scan(at: Uri, chosen: Map<String, String> = emptyMap()): List<Game> = runBlocking { Scanner.scan(c, Source("s", SourceKind.FOLDER, at.toString(), "Roms"), chosen) {} }!!.games

    private fun reads(g: Game, name: String) = DocFolder(c, g.location).open(name)?.use { true } ?: false

    private fun startsFrom(authority: String) {
        val games = scan(shelf(authority).tree()); assertEquals(4, games.size); val run = Content(c)
        // An engine goes by the end of the name, whatever Android calls the file.
        val plain = run.path(games.first { it.fileName.startsWith("Plain") }); assertTrue(plain, plain.endsWith("/Plain & Simple #1.nes"))
        if (plain.startsWith("/one/")) assertTrue(reads(games.first { it.fileName.startsWith("Plain") }, "Plain & Simple #1.nes")) else assertEquals(rom(1).toList(), File(plain).readBytes().toList())
        val zipped = run.path(games.first { it.fileName.startsWith("Zipped") }); assertTrue(zipped, zipped.endsWith("/Zipped.nes")); assertEquals(rom(2).toList(), File(zipped).readBytes().toList())
        // A disc's tracks are found beside it, whatever their capitals, and in folders of their own.
        val disc = games.first { it.fileName.endsWith(".cue") }; val cue = run.path(disc); assertEquals(authority != "streamed", cue.startsWith("/one/")); assertTrue(cue, cue.endsWith("/Night Castle Raw.cue"))
        if (cue.startsWith("/one/")) for (t in listOf("Night Castle Raw.bin", "night castle raw.BIN", "Tracks/Two.bin")) assertTrue(t, reads(disc, t))
        else assertTrue(File(File(cue).parentFile, "Night Castle Raw.bin").length() > 1000)
        val f = DocFolder(c, disc.location); assertNotNull(f.find("Night Castle Raw.bin")); assertNotNull(f.find("Tracks/Two.bin")); assertNull(f.find("Tracks/Three.bin")); assertNull(f.find("Nowhere/Two.bin"))
    }
    @Test fun gamesStartFromFoldersNamedByPath() = startsFrom("com.android.externalstorage.documents")
    @Test fun gamesStartFromFoldersThatOnlyHaveNumbers() = startsFrom("numbered")
    /** As some cloud drives are: a file can only be sent from start to end, so it's copied first, tracks and all. */
    @Test fun gamesStartFromFoldersThatOnlyStream() { val was = DocFolder.seeks; DocFolder.seeks = { false }; try { startsFrom("streamed") } finally { DocFolder.seeks = was } }

    @Test fun theNumbersStayTheGamesIdentity() {
        val s = shelf("numbered"); val games = scan(s.tree()); val disc = games.first { it.system == "ps1" }
        // What 1.0.0 stored for the same files, so nobody loses a save to the longer address.
        val old = DocumentsContract.buildDocumentUriUsingTree(s.tree(), DocumentsContract.getDocumentId(Where.uri(disc.location))).toString()
        assertEquals(old, Where.plain(disc.location)); assertEquals(Scanner.idFor("s", "ps1", "", old), disc.id)
        val zipped = games.first { it.fileName.startsWith("Zipped") }; assertTrue(Where.plain(zipped.location), Regex("content://numbered/tree/msd%3A\\d+/document/msf%3A\\d+#Zipped.nes").matches(Where.plain(zipped.location)))
        assertEquals("Zipped.zip", Where.name(Scanner.fileOf(zipped.location)))
        // A choice made there is still remembered, and the library sees the same file, not a second one.
        val plain = games.first { it.fileName.startsWith("Plain") }
        assertEquals("gb", scan(s.tree(), mapOf(Where.plain(plain.location) to "gb")).first { it.fileName.startsWith("Plain") }.system)
        Library.store.set(LibraryData(listOf(Source("s", SourceKind.FOLDER, s.tree().toString(), "Roms")), games = games.map { it.copy(location = Where.plain(it.location), added = 7) }))
        Library.replaceGames("s", games, 9, complete = false)
        assertEquals(4, Library.data.value.games.size); assertTrue(Library.data.value.games.all { it.added == 7L }); assertTrue(Library.data.value.games.any { "&n=" in it.location })
    }

    @Test fun ordinaryAddressesAreLeftAlone() {
        for (g in scan(shelf("com.android.externalstorage.documents").tree())) { assertTrue(g.location, "?" !in g.location); assertEquals(g.location, Where.plain(g.location)) }
        assertEquals("/a/b?in=x&n=y.nes", Where.plain("/a/b?in=x&n=y.nes"))
    }

    @Test fun theOpenPageComesBack() {
        Nav.reset(); Nav.go(Tab.SYSTEMS); Nav.open(Page.System("nes")); Nav.open(Page.Game("ab12", "sys")); Nav.open(Page.Add)
        val kept = Nav.keep(); Nav.reset(); Nav.restore(kept)
        assertEquals(Tab.SYSTEMS, Nav.tab); assertEquals(listOf(Page.System("nes"), Page.Game("ab12"), Page.Add), Nav.stack.toList())
        // Not over the top of something already open, and nothing odd does harm.
        Nav.restore(listOf("HOME")); assertEquals(3, Nav.stack.size); Nav.reset(); Nav.restore(listOf("NOWHERE", "Nothing")); assertEquals(Tab.HOME, Nav.tab); assertTrue(Nav.stack.isEmpty())
    }
}
