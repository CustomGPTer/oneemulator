package uk.jj.oneemulator

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import uk.jj.oneemulator.core.Lock
import uk.jj.oneemulator.core.Player
import uk.jj.oneemulator.core.Settings
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.ThemeMode
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.emu.Trophies
import uk.jj.oneemulator.library.Backup
import uk.jj.oneemulator.library.Cheats
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.LibraryData
import uk.jj.oneemulator.library.Source
import uk.jj.oneemulator.library.SourceKind
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.widget.ContinueWidget
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Cheats, backups, the lock and achievements: everything round a game that isn't the game. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class)
class ExtrasTest {
    private val c get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun game(id: String, sys: String, name: String, file: String = "$name.zip") = Game(id = id, system = sys, title = name.substringBefore(" ("), fullName = name, location = "/g/$file", source = "s1", fileName = file, known = true)
    private val sonic = game("aaaaaaaaaaaaaaa1", "md", "Sonic The Hedgehog (USA, Europe)")
    private val mario = game("bbbbbbbbbbbbbbb2", "snes", "Super Mario World (USA)")

    @Before fun clean() { Lock.clear(); Saves.dirs().forEach { it.second.deleteRecursively() }; Store.settings.set(Settings()); Store.player.set(Player()); Library.store.set(LibraryData(listOf(Source("s1", SourceKind.NETWORK, "smb://pc/Games", "Games", user = "jon", secret = "k:SEALED")), listOf(sonic, mario), sourceIds = mapOf("smb://pc/Games" to "s1"))) }

    // ------------------------------------------------------------------ cheats
    /** Every list opens, for every machine that has them, and well-known games are found with cheats for their own version first. */
    @Test fun cheatListsOpen() {
        for (s in Systems.all) if (Cheats.offered(s.id)) runCatching { c.assets.open("cheats/${s.id}.idx").close() }.onSuccess {
            val first = java.util.zip.GZIPInputStream(c.assets.open("cheats/${s.id}.idx")).bufferedReader().useLines { l -> l.filterNot { it.startsWith("#") }.toList() }
            assertTrue(s.id, first.isNotEmpty())
            for (row in listOf(first.first(), first[first.size / 2], first.last())) { val f = row.split('\t'); assertEquals(row, 5, f.size)
                val g = if (s.id == "arcade") game("x", s.id, f[1], f[0] + ".zip") else game("x", s.id, f[1])
                val l = Cheats.find(c, g); assertTrue("${s.id} ${f[1]}", l.isNotEmpty() && l.all { it.cheats.isNotEmpty() }) }
        }
        for (g in listOf(sonic, mario, game("n", "nes", "Super Mario Bros. (World)"), game("p", "ps1", "Crash Bandicoot (USA)"), game("a", "gba", "Pokemon - Emerald Version (USA, Europe)"))) {
            val l = Cheats.find(c, g); assertTrue(g.fullName, l.isNotEmpty()); assertTrue(g.fullName, l.first().fits); assertTrue(l.first().cheats.all { it.name.isNotBlank() && it.code.isNotBlank() })
        }
        assertTrue(Cheats.find(c, game("z", "snes", "No Such Game Was Ever Made (Europe)")).isEmpty())
    }

    @Test fun typedCheats() {
        assertEquals("80012345+0063", Cheats.tidy("ps1", " 80012345 0063 ")); assertEquals("80012345+0063+80012347+0001", Cheats.tidy("ps1", "80012345 0063\n80012347 0001")); assertNull(Cheats.tidy("ps1", "80012345")); assertNull(Cheats.tidy("ps1", "hello there"))
        assertEquals("SXIOPO", Cheats.tidy("nes", "sxiopo")); assertEquals("8033B21E 0008", Cheats.tidy("n64", "8033b21e 0008"))
        assertEquals("_L 0x20012345 0x00000063", Cheats.tidy("psp", "0x20012345 0x00000063")); assertEquals("M 8 35899 0 0", Cheats.tidy("zx", "m 8 35899 0 0"))
        assertEquals("!1,3,0,18,99,1,0,0,0", Cheats.tidy("a26", "12:63")); assertNull(Cheats.tidy("a26", "12")); assertNull(Cheats.tidy("snes", "")); assertNull(Cheats.tidy("c64", "").let { it })
        // Every example shown to the player is one the app would take.
        for (s in Systems.all) if (Cheats.offered(s.id)) assertNotNull("${s.id}: ${Cheats.example(s.id)}", Cheats.tidy(s.id, Cheats.example(s.id)))
    }

    // ------------------------------------------------------------------ backups
    private fun put(g: Game, name: String, text: String) = Saves.dir(g).let { it.mkdirs(); java.io.File(it, name).writeText(text) }
    private fun entries(b: ByteArray) = ZipInputStream(ByteArrayInputStream(b)).use { z -> generateSequence { z.nextEntry }.associate { it.name to z.readBytes() } }

    @Test fun backupThereAndBack() {
        put(sonic, "game.srm", "sonic one"); put(sonic, "resume.state", "half way"); put(sonic, "resume.state.prev", "older"); put(sonic, "recover.state", "x"); put(mario, "slot3.state", "castle"); put(mario, "slot3.png", "pic")
        Store.settings.update { it.copy(theme = ThemeMode.BLACK) }; Store.player.set(Player(favourites = listOf(sonic.id), recent = listOf(mario.id), playSeconds = mapOf(sonic.id to 500), lastPlayed = mapOf(mario.id to 900)))
        val o = ByteArrayOutputStream(); assertEquals(2, Backup.write(o)); val b = o.toByteArray(); val e = entries(b)
        assertTrue(e.keys.toString(), "saves/md/${sonic.id}/game.srm" in e && "saves/snes/${mario.id}/slot3.png" in e); assertFalse(e.keys.any { "prev" in it || "recover" in it })
        // Nothing that signs in anywhere is ever in it.
        val all = e.values.joinToString("\n") { String(it) }; assertFalse(all.contains("SEALED")); assertFalse(all.contains("\"user\"")); assertFalse(e.keys.any { "lock" in it || "account" in it || "library" in it })

        put(sonic, "game.srm", "sonic changed"); Saves.dir(mario).deleteRecursively(); val other = game("cccccccccccccccc", "nes", "Other (USA)"); put(other, "game.srm", "mine")
        Store.settings.set(Settings()); Store.player.set(Player(favourites = listOf(mario.id), playSeconds = mapOf(sonic.id to 900)))
        val r = Backup.restore(c, ByteArrayInputStream(b)); assertEquals(2, r.games); assertTrue(r.settings)
        assertEquals("sonic one", java.io.File(Saves.dir(sonic), "game.srm").readText()); assertEquals("sonic changed", java.io.File(Saves.dir(sonic), "game.srm.prev").readText()); assertEquals("castle", Saves.slot(mario, 3).readText()); assertEquals("mine", Saves.sram(other).readText())
        assertEquals(ThemeMode.BLACK, Store.settings.value.theme); assertEquals(setOf(sonic.id, mario.id), Store.player.value.favourites.toSet()); assertEquals(900L, Store.player.value.playSeconds[sonic.id])
    }

    @Test fun badBackupsChangeNothing() {
        put(sonic, "game.srm", "safe")
        fun zip(vararg f: Pair<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> f.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }.toByteArray()
        fun fails(b: ByteArray) { assertTrue(runCatching { Backup.restore(c, ByteArrayInputStream(b)) }.isFailure); assertEquals("safe", Saves.sram(sonic).readText()); assertFalse(java.io.File(c.filesDir, "evil").exists()) }
        fails("not a zip at all".toByteArray()); fails(zip("saves/md/${sonic.id}/game.srm" to "no mark")); fails(zip("one-emulator.json" to "{\"format\":99}", "saves/md/${sonic.id}/game.srm" to "newer kind"))
        fails(zip("one-emulator.json" to "{\"format\":1}", "../../evil" to "x"))
        // Things that don't belong are left out; the rest goes in.
        assertEquals(0, Backup.restore(c, ByteArrayInputStream(zip("one-emulator.json" to "{\"format\":1}", "lock.json" to "{}", "saves/md/evil name/x" to "y"))).games); assertEquals("safe", Saves.sram(sonic).readText())
        val whole = ByteArrayOutputStream().also { Backup.write(it) }.toByteArray(); fails(whole.copyOf(whole.size / 3))
    }

    @Test fun copyNames() {
        assertEquals("Sonic The Hedgehog (USA, Europe) [md aaaaaaaa].zip", Backup.fileName("md/${sonic.id}", sonic.fullName)); assertEquals("What Now [nes 12345678].zip", Backup.fileName("nes/1234567890", "What: Now?")); assertEquals("[nes 12345678].zip", Backup.fileName("nes/1234567890", null))
    }

    // ------------------------------------------------------------------ the lock
    @Test fun lockOpensOnlyForThePin() {
        assertTrue(Lock.check("1111")); Lock.set("4821"); assertTrue(Lock.on); assertFalse(Lock.store.value.toString().contains("4821"))
        assertFalse(Lock.check("4822")); assertTrue(Lock.check("4821")); assertEquals(0, Lock.store.value.wrong)
        repeat(5) { assertFalse(Lock.check("0000")) }; assertTrue(Lock.wait() in 25..31); assertFalse("the right PIN has to wait too", Lock.check("4821"))
        Lock.store.update { it.copy(until = System.currentTimeMillis() - 1) }; assertFalse(Lock.check("0000")); assertTrue(Lock.wait() in 50..61); Lock.store.update { it.copy(until = 0) }; assertTrue(Lock.check("4821")); assertEquals(0, Lock.wait())
        val a = Lock.store.value.hash; Lock.set("4821"); assertNotEquals("a new salt every time", a, Lock.store.value.hash)
        Lock.clear(); assertFalse(Lock.on); assertFalse(Lock.locked.value)
    }
    @Test fun lockComesBackAfterAWhile() {
        Lock.set("4821"); Lock.store.update { it.copy(grace = 60) }; Lock.open(); Lock.left(); ShadowSystemClock.advanceBy(Duration.ofSeconds(50)); Lock.back(); assertFalse(Lock.locked.value)
        Lock.left(); ShadowSystemClock.advanceBy(Duration.ofSeconds(61)); Lock.back(); assertTrue(Lock.locked.value); Lock.open(); assertFalse(Lock.locked.value)
        // "No time" still lets one of the app's screens hand over to the other.
        Lock.store.update { it.copy(grace = 0) }; Lock.left(); ShadowSystemClock.advanceBy(Duration.ofSeconds(1)); Lock.back(); assertFalse(Lock.locked.value); Lock.left(); ShadowSystemClock.advanceBy(Duration.ofSeconds(4)); Lock.back(); assertTrue(Lock.locked.value)
        Lock.store.flush(); Lock.init(c, cold = true); assertTrue("locked from a fresh start", Lock.locked.value); Lock.init(c, cold = false); assertFalse(Lock.locked.value); Lock.clear()
    }

    // ------------------------------------------------------------------ another phone's buttons
    @Test fun otherPhonesSteerTheirOwnPlayer() {
        val now = HashMap<Int, Int>(); val sticks = HashMap<Pair<Int, Int>, Int>()
        val i = uk.jj.oneemulator.emu.Input(triggersFree = true).apply { out = object : uk.jj.oneemulator.emu.Input.Out { override fun buttons(player: Int, mask: Int) { now[player] = mask }; override fun axis(player: Int, axis: Int, value: Int) { sticks[player to axis] = value } } }
        i.touch(1); i.remote(1, 0x89, intArrayOf(100, -200, 0, 0)); assertEquals(1, now[0]); assertEquals(0x89, now[1]); assertEquals(-200, sticks[1 to 1]); assertEquals(setOf(1), i.taken())
        i.touch(0); assertEquals("letting go here leaves the other phone alone", 0x89, now[1])
        i.releaseAll(); i.suspended = true; i.remote(1, 0x01, IntArray(4)); assertEquals("nothing reaches a paused game", 0, now[1]); i.suspended = false; i.remote(1, 0x01, IntArray(4)); assertEquals(1, now[1])
        i.remote(1, null, IntArray(4)); assertEquals(0, now[1]); assertTrue(i.taken().isEmpty())
    }

    // ------------------------------------------------------------------ achievements, the widget, free games
    @Test fun onlyTheirOwnSite() {
        for (u in listOf("https://retroachievements.org/dorequest.php", "https://media.retroachievements.org/Badge/1.png")) assertTrue(Trophies.ours(u))
        for (u in listOf("http://retroachievements.org/x", "https://retroachievements.org.evil.com/x", "https://evilretroachievements.org/", "https://evil.com/retroachievements.org", "file:///etc", "")) assertFalse(u, Trophies.ours(u))
        assertEquals(81, Trophies.console(game("x", "nes", "Zelda (Japan)", "Zelda.fds"))); assertEquals(76, Trophies.console(game("x", "pce", "Ys (USA)", "Ys.cue"))); assertEquals(8, Trophies.console(game("x", "pce", "Bonk (USA)", "Bonk.pce"))); assertNull(Trophies.console(game("x", "c64", "Moss (Europe)")))
    }
    @Test fun widgetDraws() {
        Store.player.set(Player(recent = listOf(sonic.id, mario.id)))
        for ((w, h) in listOf(110 to 80, 180 to 110, 330 to 140, 500 to 300)) { val v = ContinueWidget.views(c, w, h, 2.75f).apply(c, android.widget.FrameLayout(c)); assertEquals("Sonic The Hedgehog", v.findViewById<android.widget.TextView>(R.id.w_title).text) }
        Lock.set("4821"); assertEquals(c.getString(R.string.app_name), ContinueWidget.views(c, 330, 140, 2f).apply(c, android.widget.FrameLayout(c)).findViewById<android.widget.TextView>(R.id.w_title).text.toString()); Lock.clear()
    }
    @Test fun freeGamesAreFound() = kotlinx.coroutines.runBlocking {
        val dir = java.io.File(c.filesDir, "free").apply { mkdirs() }; val names = c.assets.list("free")!!.filter { !it.endsWith(".png") }; names.forEach { n -> c.assets.open("free/$n").use { i -> java.io.File(dir, n).outputStream().use { i.copyTo(it) } } }
        val r = uk.jj.oneemulator.library.Scanner.scan(c, Source("free", SourceKind.INCLUDED, dir.absolutePath, "Free"), emptyMap()) {}!!
        assertEquals(setOf("md" to "Miniplanets Remix", "gbc" to "Geometrix", "nes" to "Jet Paco"), r.games.map { it.system to it.title }.toSet())
        for (g in r.games) assertTrue(g.title, c.assets.open("free/${g.fileName.substringBeforeLast('.')}.png").use { it.readBytes().size } > 200)
    }
}
