package uk.jj.oneemulator

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import uk.jj.oneemulator.core.RegionPref
import uk.jj.oneemulator.library.BiosFiles
import uk.jj.oneemulator.library.GameDb
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Scanner
import uk.jj.oneemulator.library.Source
import uk.jj.oneemulator.library.SourceKind
import uk.jj.oneemulator.library.Titles
import java.io.File

/** The scanner against small original files: system detection, disc serials, zips, playlists, multi-disc and firmware. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
class ScannerTest {
    private lateinit var dir: File

    @Before fun copy() {
        dir = File(System.getProperty("java.io.tmpdir"), "one-scan-${System.nanoTime()}").apply { mkdirs() }
        val names = listOf("Long Story (Europe) (Disc 1).iso", "Long Story (Europe) (Disc 2).iso", "Night Castle Raw.bin", "Night Castle Raw.cue",
            "Night Castle.iso", "Pocket City.cso", "Pocket City.iso", "Sonic The Hedgehog 2 (World).bin", "mystery.iso", "smb3.zip", "scph5501.bin")
        val sub = File(dir, "Games/Mixed").apply { mkdirs() }
        for (n in names) javaClass.classLoader!!.getResourceAsStream("discs/$n")!!.use { i -> File(sub, n).outputStream().use { i.copyTo(it) } }
        // Firmware is only accepted at its real size (512 KB for PlayStation); a cut-off copy is set aside.
        java.io.RandomAccessFile(File(sub, "scph5501.bin"), "rw").use { it.setLength(524288) }
        File(sub, "scph1001.bin").writeBytes(ByteArray(1000))
    }

    private fun scan() = runBlocking {
        Scanner.scan(ApplicationProvider.getApplicationContext(), Source("t", SourceKind.FOLDER, dir.absolutePath, "Test"), emptyMap()) {}!!.games
    }

    @Test fun findsEverySystemAndNamesGames() {
        val games = scan()
        val by = games.groupBy { it.system }
        // PlayStation: plain ISO and the cue sheet (its .bin is not a game of its own) both read the serial SLUS-00067.
        val ps1 = by["ps1"]!!
        assertEquals(2 + 1, ps1.size) // Night Castle x2, Long Story (merged)
        assertTrue(ps1.count { it.serial == "SLUS-00067" } == 2)
        assertTrue(ps1.all { it.serial != "SLUS-00067" || it.title.startsWith("Castlevania") })
        assertFalse(games.any { it.fileName == "Night Castle Raw.bin" })
        // Multi-disc games become one entry, discs in order.
        val story = ps1.first { it.title.startsWith("Long Story") }
        assertEquals(2, story.discs.size)
        assertTrue(story.discs[0].contains("Disc 1") && story.discs[1].contains("Disc 2"))
        // PSP: ISO and compressed CSO both read the disc ID.
        val psp = by["psp"]!!
        assertEquals(2, psp.size)
        assertTrue(psp.all { it.serial == "ULES-00151" && it.title.startsWith("Grand Theft Auto") })
        // A .bin with the Sega header is a Mega Drive game, named from the catalogue by its file name.
        val md = by["md"]!!.single()
        assertEquals("Sonic The Hedgehog 2", md.title)
        assertEquals("1992", md.year)
        // Zipped NES game found inside the zip.
        val nes = by["nes"]!!.single()
        assertTrue(nes.location.endsWith("#Super Mario Bros. 3 (USA).nes"))
        assertEquals("Super Mario Bros. 3", nes.title)
        // A readable disc that isn't for any machine here (a film, a Windows disc) isn't listed at all.
        assertFalse(games.any { it.fileName == "mystery.iso" })
        // Firmware is collected, not listed.
        assertFalse(games.any { it.fileName.startsWith("scph") })
        assertTrue(File(BiosFiles.systemDir(), "scph5501.bin").exists())
        assertFalse(File(BiosFiles.systemDir(), "scph1001.bin").exists())
    }

    @Test fun versionsGroupByRegionPreference() {
        val a = scan().first { it.system == "md" }
        val eu = a.copy(id = "eu", fullName = "Sonic The Hedgehog 2 (Europe)", region = "Europe")
        val us = a.copy(id = "us", fullName = "Sonic The Hedgehog 2 (USA)", region = "USA")
        val t = Library.titles(listOf(us, eu, a), RegionPref.EUROPE).single()
        assertEquals("eu", t.main.id)
        assertEquals(3, t.versions.size)
        assertEquals("us", Library.titles(listOf(us, eu), RegionPref.USA).single().main.id)
    }

    // --- small made-up discs and files for the other systems
    private fun put(path: String, b: ByteArray) = File(dir, path).apply { parentFile!!.mkdirs(); writeBytes(b) }
    private fun put(path: String, t: String) = put(path, t.toByteArray(Charsets.ISO_8859_1))
    private fun zip(path: String, vararg names: String) = File(dir, path).apply { parentFile!!.mkdirs(); java.util.zip.ZipOutputStream(outputStream()).use { z -> names.forEach { z.putNextEntry(java.util.zip.ZipEntry(it)); z.write(ByteArray(64) { i -> i.toByte() }); z.closeEntry() } } }
    /** 2048-byte sectors as a raw CD image: sync, header, data, then room for the error codes. */
    private fun raw(sectors: List<ByteArray>): ByteArray { val o = java.io.ByteArrayOutputStream(); for (s in sectors) { o.write(0); repeat(10) { o.write(0xFF) }; o.write(0); o.write(byteArrayOf(0, 2, 0, 1)); o.write(s.copyOf(2048)); o.write(ByteArray(288)) }; return o.toByteArray() }
    private fun text(t: String, at: Int = 0) = ByteArray(2048).also { t.toByteArray(Charsets.ISO_8859_1).copyInto(it, at) }
    /** The least an ISO can be: a volume descriptor, a root folder and one file in it. */
    private fun iso(system: String, name: String, body: String): ByteArray {
        val s = Array(20) { ByteArray(2048) }
        fun le(b: ByteArray, at: Int, v: Int) { for (i in 0..3) b[at + i] = (v shr (8 * i)).toByte() }
        s[16][0] = 1; "CD001".toByteArray().copyInto(s[16], 1); system.padEnd(32).toByteArray().copyInto(s[16], 8); le(s[16], 158, 18); le(s[16], 166, 2048)
        val n = "$name;1".toByteArray(); s[18][0] = (33 + n.size + (n.size + 1) % 2).toByte(); le(s[18], 2, 19); le(s[18], 10, body.length); s[18][32] = n.size.toByte(); n.copyInto(s[18], 33)
        body.toByteArray().copyInto(s[19])
        return s.fold(ByteArray(0)) { a, b -> a + b }
    }

    @Test fun discsSayWhichMachineTheyreFor() {
        put("Discs/Star Road.gdi", "3\n1 0 4 2352 track01.bin 0\n2 600 0 2352 track02.raw 0\n3 45000 4 2352 \"track 03.bin\" 0\n")
        for (n in listOf("track01.bin", "track02.raw", "track 03.bin")) put("Discs/$n", ByteArray(64))
        put("Discs/Silver Coast.bin", raw(listOf(text("SEGADISCSYSTEM  SEGA_CD"), text(""))))
        put("Discs/Silver Coast.cue", "FILE \"Silver Coast.bin\" BINARY\n  TRACK 01 MODE1/2352\n    INDEX 01 00:00:00\n")
        // PC Engine discs start with a spoken warning, so the data is on the second track.
        put("Discs/Ruby Gate.bin", raw(List(150) { ByteArray(0) } + listOf(text(""), text("PC Engine CD-ROM SYSTEM", 32))))
        put("Discs/Ruby Gate.cue", "FILE \"Ruby Gate.bin\" BINARY\n  TRACK 01 AUDIO\n    INDEX 01 00:00:00\n  TRACK 02 MODE1/2352\n    INDEX 00 00:01:00\n    INDEX 01 00:02:00\n")
        put("Discs/Long Summer Road.iso", iso("PLAYSTATION", "SYSTEM.CNF", "BOOT2 = cdrom0:\\SLES_501.23;1\r\nVER = 1.00\r\n"))
        put("Discs/Old Harbour.iso", iso("PLAYSTATION", "SYSTEM.CNF", "BOOT = cdrom:\\SLES_000.99;1\r\n"))
        put("Discs/Paper Boats.iso", ByteArray(4096).also { byteArrayOf(0x5D, 0x1C, 0x9E.toByte(), 0xA3.toByte()).copyInto(it, 0x18) })
        put("Discs/Office 2003.iso", iso("WIN32", "SETUP.EXE", "x"))
        put("Discs/Best Of.cue", "FILE \"best.flac\" WAVE\n  TRACK 01 AUDIO\n    INDEX 01 00:00:00\n  TRACK 02 AUDIO\n    INDEX 01 04:00:00\n")
        val by = scan().filter { "/Discs/" in it.location }.associate { it.fileName to it.system }
        assertEquals(mapOf("Star Road.gdi" to "dc", "Silver Coast.cue" to "mcd", "Ruby Gate.cue" to "pce", "Long Summer Road.iso" to "ps2", "Old Harbour.iso" to "ps1", "Paper Boats.iso" to "wii"), by)
    }

    @Test fun aGameOnTwoDiscsIsOneEntryOrSaysWhichDisc() {
        put("PS2/Far Shore (Europe) (Disc 1).iso", iso("PLAYSTATION", "SYSTEM.CNF", "BOOT2 = cdrom0:\\SLES_999.01;1\r\n"))
        put("PS2/Far Shore (Europe) (Disc 2).iso", iso("PLAYSTATION", "SYSTEM.CNF", "BOOT2 = cdrom0:\\SLES_999.02;1\r\n"))
        // Wii discs are handed over one at a time, so each keeps its own entry and its name says which it is.
        for (n in 1..2) put("Wii/Two Towns (Disc $n).iso", ByteArray(4096) { n.toByte() }.also { byteArrayOf(0x5D, 0x1C, 0x9E.toByte(), 0xA3.toByte()).copyInto(it, 0x18) })
        val games = scan().filter { "/PS2/" in it.location || "/Wii/" in it.location }
        val shore = games.single { it.system == "ps2" }
        assertEquals("Far Shore", shore.title); assertEquals(listOf(1, 2), shore.discs.map { d -> d.substringAfter("(Disc ").take(1).toInt() })
        assertEquals(listOf("Two Towns (Disc 1)", "Two Towns (Disc 2)"), games.filter { it.system == "wii" }.map { it.title }.sorted())
    }

    @Test fun arcadeSetsAreKnownByName() {
        zip("Loose/sf2.zip", "sf2e_30g.11e", "sf2e_37g.11f")          // known by its name wherever it is
        zip("Arcade/homemade.zip", "prog.bin")                          // not in the catalogue, but in an arcade folder
        zip("Arcade/neogeo.zip", "sp-s2.sp1")                           // a board's own parts, not a game
        zip("Loose/holiday photos.zip", "beach.jpg")
        zip("SNES/1942.zip", "Other Game (USA).sfc")                    // named like an arcade set, but plainly something else
        val games = scan().associateBy { it.location.substringAfterLast('/') }
        assertEquals("arcade", games["sf2.zip"]!!.system)
        assertTrue(games["sf2.zip"]!!.title.startsWith("Street Fighter II"))
        assertEquals("1991", games["sf2.zip"]!!.year)
        assertEquals("arcade", games["homemade.zip"]!!.system)
        assertEquals("snes", games["1942.zip#Other Game (USA).sfc"]!!.system)
        assertFalse(games.keys.any { it.startsWith("neogeo") || it.startsWith("holiday") })
        assertTrue(File(BiosFiles.systemDir(), "fbneo/neogeo.zip").exists())
    }

    @Test fun sharedFileTypesAreToldApart() {
        put("Tapes/one.tap", "C64-TAPE-RAW\u0001more"); put("Tapes/two.tap", "\u0013\u0000\u0000\u0000Manic")
        put("Atari 2600/Moon Patrol.bin", ByteArray(4096) { 7 }); put("Things/data.bin", ByteArray(4096) { 7 })
        put("Things/doom.wad", "IWAD0000"); put("Things/channel.wad", byteArrayOf(0, 0, 0, 0x20, 'I'.code.toByte(), 's'.code.toByte(), 0, 0))
        put("Things/README.md", "# Notes\nHello\n")
        for ((n, id) in listOf("a.sms" to "sms", "b.gg" to "gg", "c.32x" to "s32x", "d.nds" to "nds", "e.wsc" to "ws", "f.ngc" to "ngp", "g.a78" to "a78", "h.lnx" to "lynx", "i.d64" to "c64", "j.3ds" to "n3ds", "k.sgx" to "pce", "l.cdi" to "dc", "m.sg" to "sg")) put("Each/$id-$n", ByteArray(300) { it.toByte() } + id.toByteArray())
        val by = scan().associate { it.fileName to it.system }
        assertEquals("c64", by["one.tap"]); assertEquals("zx", by["two.tap"])
        assertEquals("a26", by["Moon Patrol.bin"]); assertEquals(Scanner.UNSORTED, by["data.bin"])
        assertEquals("wii", by["channel.wad"]); assertFalse("doom.wad" in by); assertFalse("README.md" in by)
        by.filterKeys { Regex("^\\w+-\\w\\.\\w+$").matches(it) }.also { assertEquals(13, it.size) }.forEach { (n, sys) -> assertEquals(n, n.substringBefore('-'), sys) }
    }

    @Test fun everySystemHasACatalogueAndNoTwoClash() {
        for (y in uk.jj.oneemulator.library.Systems.all) {
            assertNotNull(y.id, ApplicationProvider.getApplicationContext<android.app.Application>().assets.open("gamedb/${y.id}.db").use { it.read() })
            assertTrue(y.id, y.catalogues.isNotEmpty())
        }
        assertEquals(uk.jj.oneemulator.library.Systems.all.size, uk.jj.oneemulator.library.Systems.all.map { it.id }.toSet().size)
        assertEquals("Harry", Titles.clean("Harry"))
    }

    @Test fun titleClean() {
        assertEquals("The Legend of Zelda", Titles.clean("Legend of Zelda, The (Europe) (Rev 1)"))
        assertEquals("Super Mario World", Titles.clean("Super Mario World (USA).sfc"))
        assertEquals("Europe", Titles.region("Mega Man 2 (Europe)"))
        assertEquals("SLUS-00594", GameDb.normSerial("SLUS_005.94"))
        assertNotNull(GameDb.bySerial("ps1", "SLUS-00067"))
    }
}
