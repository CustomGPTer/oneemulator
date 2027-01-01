package uk.jj.oneemulator

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uk.jj.oneemulator.core.Player
import uk.jj.oneemulator.core.Settings
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.ThemeMode
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.LibraryData
import uk.jj.oneemulator.library.Source
import uk.jj.oneemulator.library.SourceKind
import uk.jj.oneemulator.ui.Nav
import uk.jj.oneemulator.ui.OneRoot
import uk.jj.oneemulator.ui.Page
import uk.jj.oneemulator.ui.Tab
import java.io.File

/** Renders the main screens at phone size (written to build/shots), with a library of made-up games, so the look can be checked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class, qualifiers = "w411dp-h891dp-port-notnight-xhdpi")
class ShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File("build/shots" + (System.getenv("ONE_LANG")?.takeIf { it.isNotBlank() }?.let { "-$it" } ?: "")).apply { mkdirs() }

    private val demo = listOf(
        Triple("neon-drift", "snes", "Neon Drift|1993|Racing|2"), Triple("thunder-ridge", "md", "Thunder Ridge|1992|Action|2"),
        Triple("castle-of-echoes", "nes", "Castle of Echoes|1988|Platform|1"), Triple("star-courier", "gba", "Star Courier|2003|Shooter|1"),
        Triple("midnight-circuit", "ps1", "Midnight Circuit|1998|Racing|2"), Triple("sky-lancer", "n64", "Sky Lancer|1999|Flight|4"),
        Triple("gem-cavern", "psp", "Gem Cavern|2007|Puzzle|1"), Triple("pocket-golem", "gb", "Pocket Golem|1994|Adventure|1"),
        Triple("turbo-tide", "amiga", "Turbo Tide|1991|Sport|2"), Triple("jet-pack-pete", "zx", "Jet Pack Pete|1985|Platform|1"),
        Triple("lantern-fox", "gbc", "Lantern Fox|2000|Platform|1"), Triple("pixel-knights", "snes", "Pixel Knights|1995|Role-playing|1"),
        Triple("coral-blaster", "md", "Coral Blaster|1993|Shooter|2"), Triple("rocket-mole", "nes", "Rocket Mole|1990|Puzzle|2"),
        // No pictures for these: the app draws its own covers.
        Triple("x1", "dc", "Harbour Rush|2000|Racing|4"), Triple("x2", "nds", "Paper Lanterns|2008|Puzzle|1"), Triple("x3", "arcade", "Comet Alley|1984|Shooter|2"), Triple("x4", "c64", "Moss Garden|1986|Platform|1"),
        Triple("x5", "pce", "Violet Wing|1991|Shooter|1"), Triple("x6", "ps2", "Long Summer Road|2004|Racing|2"), Triple("x7", "snes", "Clockwork Orchard|1994|Platform|1"),
    )
    private val publishers = listOf("Torus Arcade", "Lumen Soft", "Pixelwave", "Arcadia Works")

    @Before fun reset() { Nav.reset(); Library.offline.value = emptySet() }

    private fun seed(theme: ThemeMode = ThemeMode.DARK) {
        Store.settings.set(Settings(intro = false, theme = theme))
        val games = demo.mapIndexed { i, (id, sys, rest) ->
            val (title, year, genre, players) = rest.split('|')
            Game(id = id, system = sys, title = title, fullName = "$title (Europe)", region = "Europe", year = year, publisher = publishers[i % 4], developer = publishers[(i + 1) % 4],
                genre = genre, players = players.toInt(), location = "/g/$title.zip", source = "s1", fileName = "$title (Europe).zip", known = true, size = 1_048_576L * (i + 1), added = System.currentTimeMillis() - i * 5_400_000L)
        } + Game(id = "neon-drift-us", system = "snes", title = "Neon Drift", fullName = "Neon Drift (USA)", region = "USA", location = "/g/ndu.zip", source = "s1", fileName = "Neon Drift (USA).zip")
        Library.store.set(LibraryData(listOf(Source("s1", SourceKind.FOLDER, "/g", "ROMs", games = games.size), Source("s2", SourceKind.NETWORK, "smb://192.168.1.20/Games", "Games on 192.168.1.20", games = 212)), games))
        for (g in games) for ((k, f) in listOf(Covers.Kind.BOX to "box", Covers.Kind.SNAP to "snap")) {
            val pic = javaClass.getResourceAsStream("/demo/${f}_${g.id}.png") ?: continue
            val file = Covers.file(g, k)!!; file.parentFile?.mkdirs()
            pic.use { i -> file.outputStream().use { i.copyTo(it) } }
            if (k == Covers.Kind.BOX) Covers.tintFrom(g, file)
        }
        val now = System.currentTimeMillis()
        Saves.resume(games[0]).apply { parentFile!!.mkdirs(); writeText("x") }
        Store.player.set(Player(favourites = listOf("castle-of-echoes", "sky-lancer", "x1", "gem-cavern"), recent = listOf("neon-drift", "star-courier", "midnight-circuit", "x3"),
            lastPlayed = mapOf("neon-drift" to now - 7_200_000, "star-courier" to now - 90_000_000, "midnight-circuit" to now - 260_000_000, "x3" to now - 460_000_000), playSeconds = mapOf("neon-drift" to 15_300L, "star-courier" to 2_400L)))
        Covers.version.value++
    }

    private fun settle(ms: Long = 1600) { repeat(4) { rule.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; rule.mainClock.advanceTimeBy(ms / 4); Thread.sleep(150) } }
    private fun snap(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cut(name)
    }
    /** Writes down every piece of text that doesn't fit where it is. */
    private fun cut(name: String) {
        val found = StringBuilder()
        fun look(n: androidx.compose.ui.semantics.SemanticsNode) {
            val r = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(r)
            r.firstOrNull()?.let { t -> val lines = t.lineCount; val dots = (0 until lines).any { t.isLineEllipsized(it) }
                val words = t.layoutInput.text.text
                val split = (0 until lines - 1).any { l -> val e = t.getLineEnd(l); e in 1 until words.length && words[e - 1].isLetter() && words[e].isLetter() && words[e].code < 0x2E80 }
                found.append("${if (dots) "CUT" else if (t.didOverflowHeight) "TALL" else if (split) "SPLIT" else "ok"}\t$lines\t${"%.1f".format(t.layoutInput.style.fontSize.value)}\t${words.replace('\n', ' ')}\n") }
            n.children.forEach(::look)
        }
        runCatching { rule.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).fetchSemanticsNodes(false).forEach(::look) }.onFailure { found.append("could not look: $it\n") }
        File(out, "$name.txt").writeText(found.toString())
    }
    private fun shot(name: String) { rule.mainClock.autoAdvance = false; rule.setContent { OneRoot() }; settle(2400); snap(name) }

    @Test fun welcome() { Store.settings.set(Settings(intro = false, theme = ThemeMode.DARK)); Library.store.set(LibraryData()); Store.player.set(Player()); shot("01_welcome") }
    @Test fun home() { seed(); shot("02_home") }
    @Test fun homeLight() { seed(ThemeMode.LIGHT); shot("03_home_light") }
    @Test fun games() { seed(); Nav.go(Tab.GAMES); shot("04_games") }
    @Test fun systems() { seed(); Nav.go(Tab.SYSTEMS); shot("05_systems") }
    @Test fun system() { seed(ThemeMode.BLACK); Nav.open(Page.System("snes")); shot("06_system") }
    @Test fun game() { seed(); Nav.open(Page.Game("neon-drift")); shot("07_game") }
    @Test fun gameLight() { seed(ThemeMode.LIGHT); Nav.open(Page.Game("x1")); shot("08_game_drawn") }
    @Test fun add() { seed(); Nav.open(Page.Add); shot("09_add") }
    @Test fun settings() { seed(); Nav.go(Tab.SETTINGS); shot("10_settings") }
    @Test fun search() { seed(); Nav.open(Page.Search); shot("11_search") }

    @Test @Config(qualifiers = "w960dp-h600dp-land-notnight-xhdpi") fun tablet() { seed(); shot("12_tablet") }

    // Small phones, phones on their side, and the largest text size.
    private fun empty(theme: ThemeMode) { Store.settings.set(Settings(intro = false, theme = theme)); Library.store.set(LibraryData()); Store.player.set(Player()) }
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi") fun smallWelcome() { empty(ThemeMode.LIGHT); shot("13_small_welcome") }
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi") fun smallHome() { seed(); shot("14_small_home") }
    @Test @Config(qualifiers = "w800dp-h360dp-land-notnight-xhdpi") fun sideWelcome() { empty(ThemeMode.DARK); shot("15_side_welcome") }
    @Test @Config(qualifiers = "w800dp-h360dp-land-notnight-xhdpi") fun sideHome() { seed(); shot("16_side_home") }
    @Test @Config(qualifiers = "w800dp-h360dp-land-notnight-xhdpi") fun sideGame() { seed(); Nav.open(Page.Game("neon-drift")); shot("17_side_game") }
    @Test @Config(qualifiers = "w800dp-h360dp-land-notnight-xhdpi") fun sideSettings() { seed(); Nav.go(Tab.SETTINGS); shot("18_side_settings") }
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi", fontScale = 1.6f) fun bigTextWelcome() { empty(ThemeMode.DARK); shot("19_bigtext_welcome") }
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi", fontScale = 1.6f) fun bigTextGame() { seed(); Nav.open(Page.Game("neon-drift")); shot("20_bigtext_game") }
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi", fontScale = 1.6f) fun bigTextHome() { seed(); shot("21_bigtext_home") }

    // The screens over a game.
    private fun play(id: String, name: String, tab: Int = 0, theme: ThemeMode = ThemeMode.DARK, prefs: uk.jj.oneemulator.core.PlayPrefs = uk.jj.oneemulator.core.PlayPrefs(), touch: Boolean = false, set: (uk.jj.oneemulator.emu.GameActivity) -> Unit) {
        seed(theme); Store.play.set(prefs)
        val a = org.robolectric.Robolectric.buildActivity(uk.jj.oneemulator.emu.GameActivity::class.java).get(); a.game = Library.data.value.games.first { it.id == id }; a.sys = a.game.gameSystem!!
        val m = rule.activity.resources.displayMetrics; a.upright = m.heightPixels > m.widthPixels
        val pic = javaClass.getResourceAsStream("/demo/snap_neon-drift.png")!!.use { android.graphics.BitmapFactory.decodeStream(it) }; a.menuShot = pic
        val now = System.currentTimeMillis()
        listOf(1 to "neon-drift", 2 to "thunder-ridge", 3 to "castle-of-echoes").forEach { (n, g) -> Saves.slot(a.game, n).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(now - n * 1_900_000L) }; javaClass.getResourceAsStream("/demo/snap_$g.png")!!.use { i -> Saves.slotShot(a.game, n).outputStream().use { i.copyTo(it) } } }
        set(a); rule.mainClock.autoAdvance = false
        rule.setContent { androidx.compose.foundation.layout.Box { androidx.compose.foundation.Image(pic.asImageBitmap(), null, androidx.compose.ui.Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
            if (touch) androidx.compose.ui.viewinterop.AndroidView({ c -> uk.jj.oneemulator.emu.PadView(c, uk.jj.oneemulator.emu.Pads.of(a.sys), listOf(uk.jj.oneemulator.emu.Quick.REWIND, uk.jj.oneemulator.emu.Quick.MENU, uk.jj.oneemulator.emu.Quick.FAST), uk.jj.oneemulator.emu.Pads.shell(a.sys.id)).apply { style = prefs.padStyle; if (a.editing) { spots = mapOf("b0" to uk.jj.oneemulator.core.Spot(x = -20f, y = -30f, size = 1.3f), "b1" to uk.jj.oneemulator.core.Spot(off = true)); mover = object : uk.jj.oneemulator.emu.PadView.Mover { override fun picked(id: String?) {}; override fun moved(id: String, s: uk.jj.oneemulator.core.Spot, done: Boolean) {} }; chosen = "b0" } } }, androidx.compose.ui.Modifier.fillMaxSize())
            uk.jj.oneemulator.ui.GameLayer(a) } }
        settle(2400)
        if (tab > 0) { rule.onNodeWithText(rule.activity.getString(listOf(0, R.string.menu_picture, R.string.menu_controls)[tab])).performClick(); settle(1200) }
        snap(name)
    }
    private fun paused(a: uk.jj.oneemulator.emu.GameActivity) { a.phase = uk.jj.oneemulator.emu.GameActivity.Phase.PLAYING; a.menuOpen = true }
    @Test fun gameLoading() = play("neon-drift", "30_loading") {}
    @Test fun gameLoadingDrawn() = play("x1", "31_loading_copy") { it.loadingProgress = 0.62f; it.loadingText = "Copying Harbour Rush (Europe).zip" }
    @Test fun menuGame() = play("neon-drift", "32_menu", set = ::paused)
    @Test fun menuPicture() = play("neon-drift", "33_menu_picture", 1, set = ::paused)
    @Test fun menuControls() = play("x4", "34_menu_controls", 2, ThemeMode.LIGHT, set = ::paused)
    @Test fun menuTwin() = play("x2", "35_menu_ds", 1, ThemeMode.BLACK, set = ::paused)
    @Test fun menuQuality() = play("sky-lancer", "36_menu_n64", 1, set = ::paused)
    @Test fun gameFailed() = play("x3", "37_failed") { it.phase = uk.jj.oneemulator.emu.GameActivity.Phase.FAILED; it.error = rule.activity.getString(R.string.err_parts, "comet.zip") }
    @Test fun gameMessage() = play("neon-drift", "38_message") { it.phase = uk.jj.oneemulator.emu.GameActivity.Phase.PLAYING; it.toast = rule.activity.getString(R.string.moment_loaded); it.toastUndo = true }
    private fun editing(a: uk.jj.oneemulator.emu.GameActivity) { a.phase = uk.jj.oneemulator.emu.GameActivity.Phase.PLAYING; a.editing = true; a.editPick = "b0"; a.editSpot = uk.jj.oneemulator.core.Spot(size = 1.3f) }
    private fun onTv(a: uk.jj.oneemulator.emu.GameActivity) { a.phase = uk.jj.oneemulator.emu.GameActivity.Phase.PLAYING; a.onTv = "Living room TV" }
    @Test fun editor() = play("neon-drift", "50_editor", touch = true, set = ::editing)
    @Test fun editorReal() = play("neon-drift", "51_editor_real", theme = ThemeMode.LIGHT, prefs = uk.jj.oneemulator.core.PlayPrefs(padStyle = uk.jj.oneemulator.core.PadStyle.REAL), touch = true, set = ::editing)
    @Test fun editorStart() = play("neon-drift", "52_editor_start", touch = true) { editing(it); it.editPick = null }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xhdpi") fun sideEditor() = play("neon-drift", "53_side_editor", touch = true, set = ::editing)
    @Test fun television() = play("neon-drift", "54_on_tv", prefs = uk.jj.oneemulator.core.PlayPrefs(padStyle = uk.jj.oneemulator.core.PadStyle.REAL), touch = true, set = ::onTv)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xhdpi") fun sideTelevision() = play("neon-drift", "55_side_on_tv", prefs = uk.jj.oneemulator.core.PlayPrefs(padStyle = uk.jj.oneemulator.core.PadStyle.REAL), touch = true, set = ::onTv)
    @Test fun menuReal() = play("neon-drift", "56_menu_controls_real", 2, prefs = uk.jj.oneemulator.core.PlayPrefs(padStyle = uk.jj.oneemulator.core.PadStyle.REAL), set = ::paused)
    // Stage 4: cheats, two phones, achievements, backups, the lock and the widget.
    private fun cheat(n: String, c: String, mine: Boolean = false) = uk.jj.oneemulator.library.Cheat(n, c, mine)
    private fun trophies(a: uk.jj.oneemulator.emu.GameActivity) { a.trophies = uk.jj.oneemulator.emu.Trophies(rule.activity) {}; a.trophyState = "ready"; a.trophyList = listOf(
        uk.jj.oneemulator.emu.Trophy(1, "First light", "Finish the first circuit", 5, "", true), uk.jj.oneemulator.emu.Trophy(2, "Clean driver", "Finish a race without touching a barrier", 10, "", true), uk.jj.oneemulator.emu.Trophy(3, "Night shift", "Win every race after dark", 25, "", progress = "3/8"),
        uk.jj.oneemulator.emu.Trophy(4, "Photo finish", "Win by less than a tenth of a second", 10, ""), uk.jj.oneemulator.emu.Trophy(5, "Season ticket", "Win all sixteen circuits", 50, "", progress = "9/16")) }
    @Test fun menuExtras() = play("neon-drift", "60_menu_extras") { paused(it); it.clipOn = true; trophies(it); it.cheats.set(uk.jj.oneemulator.library.CheatSheet(listOf(cheat("Endless boost", "7E0DBE63")))) }
    @Test fun cheats() = play("neon-drift", "61_cheats") { paused(it); it.extra = uk.jj.oneemulator.ui.Extra.CHEATS; val m = listOf(cheat("Endless boost", "7E0DBE63", true), cheat("Start on the last circuit", "7E1F2A0F", true)); it.cheats.set(uk.jj.oneemulator.library.CheatSheet(m.take(1), m)) }
    @Test fun cheatsReal() = play("neon-drift", "62_cheats_real", theme = ThemeMode.LIGHT) { paused(it); it.game = it.game.copy(system = "md", fullName = "Sonic The Hedgehog (USA, Europe)"); it.sys = it.game.gameSystem!!; it.extra = uk.jj.oneemulator.ui.Extra.CHEATS }
    private fun party(a: uk.jj.oneemulator.emu.GameActivity) { android.provider.Settings.Global.putString(rule.activity.contentResolver, "device_name", "Alex’s phone"); paused(a); a.extra = uk.jj.oneemulator.ui.Extra.PARTY; a.party = uk.jj.oneemulator.emu.PartyHost(rule.activity, a.game, 60f, { 2 }, { emptySet() }, { _, _, _ -> }, { _, _ -> }); a.partyCode = "4827"; a.partyAddress = "192.168.1.24"; a.partyPeople = listOf(2 to "Sam’s phone") }
    @Test fun partyPage() = play("neon-drift", "63_party", set = ::party)
    @Test fun trophyPage() = play("neon-drift", "64_trophies") { paused(it); trophies(it); it.extra = uk.jj.oneemulator.ui.Extra.TROPHIES }
    @Test fun trophyWon() = play("neon-drift", "65_won", touch = true) { it.phase = uk.jj.oneemulator.emu.GameActivity.Phase.PLAYING; trophies(it); it.trophyNow = it.trophyList[1] }
    @Test fun joinPage() { seed(); Nav.open(Page.Join); shot("66_join") }
    @Test fun safetyPage() { seed(); uk.jj.oneemulator.library.Backup.copies.set(uk.jj.oneemulator.library.Copies("content://x", "One Emulator", last = System.currentTimeMillis() - 7_200_000)); Nav.open(Page.Safety); shot("67_safety"); uk.jj.oneemulator.library.Backup.copies.set(uk.jj.oneemulator.library.Copies()) }
    @Test fun accountPage() { seed(); Nav.open(Page.Trophies); shot("68_account") }
    private fun lock(name: String, theme: ThemeMode = ThemeMode.DARK) { seed(theme); uk.jj.oneemulator.core.Lock.set("4821"); uk.jj.oneemulator.core.Lock.locked.value = true; try { shot(name) } finally { uk.jj.oneemulator.core.Lock.clear() } }
    @Test fun lockPage() = lock("69_lock")
    @Test @Config(qualifiers = "w800dp-h360dp-land-notnight-xhdpi") fun lockSide() = lock("70_lock_side", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi", fontScale = 1.6f) fun lockBig() = lock("71_lock_big")
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xhdpi") fun partySide() = play("neon-drift", "72_party_side", set = ::party)
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi", fontScale = 1.6f) fun extrasBig() = play("neon-drift", "73_extras_big") { paused(it); it.clipOn = true; trophies(it) }
    @Test fun joinedMenu() = play("neon-drift", "74_joined") { paused(it); it.hostName = "Sam’s phone"; it.clipOn = true; it::class.java.getDeclaredField("joined").apply { isAccessible = true }.setBoolean(it, true) }
    @Test fun widgets() {
        seed(); val c = rule.activity; val d = c.resources.displayMetrics.density; val b = Bitmap.createBitmap((380 * d).toInt(), (560 * d).toInt(), Bitmap.Config.ARGB_8888); val cv = Canvas(b); cv.drawColor(0xFF24415E.toInt()); var y = 14f
        for ((w, h) in listOf(350 to 150, 350 to 90, 170 to 150, 120 to 100)) { val v = uk.jj.oneemulator.widget.ContinueWidget.views(c, w, h, d).apply(c, android.widget.FrameLayout(c)); val pw = (w * d).toInt(); val ph = (h * d).toInt()
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(pw, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(ph, android.view.View.MeasureSpec.EXACTLY)); v.layout(0, 0, pw, ph); cv.save(); cv.translate(14 * d, y * d); v.draw(cv); cv.restore(); y += h + 12 }
        // The picture in the phone's list of widgets (res/drawable-nodpi/widget_preview.webp).
        Bitmap.createBitmap(700, 300, Bitmap.Config.ARGB_8888).let { p -> val v = uk.jj.oneemulator.widget.ContinueWidget.views(c, 350, 150, 2f).apply(c, android.widget.FrameLayout(c)); fun x(n: Int) = android.view.View.MeasureSpec.makeMeasureSpec(n, android.view.View.MeasureSpec.EXACTLY)
            v.measure(x(700), x(300)); v.layout(0, 0, 700, 300); v.draw(Canvas(p)); File(out, "widget_preview.png").outputStream().use { p.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        File(out, "75_widgets.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun pads(name: String, theme: ThemeMode, vararg f: uk.jj.oneemulator.ui.Found) {
        seed(theme); Store.play.set(uk.jj.oneemulator.core.PlayPrefs(controllers = mapOf("p1" to uk.jj.oneemulator.core.Controller("Pro pad", map = mapOf(android.view.KeyEvent.KEYCODE_BUTTON_THUMBL to uk.jj.oneemulator.emu.Input.REWIND))))); rule.mainClock.autoAdvance = false
        rule.setContent { uk.jj.oneemulator.ui.theme.OneTheme(theme, uk.jj.oneemulator.core.Settings().accent, true) { uk.jj.oneemulator.ui.ControllersPage { f.toList() } } }; settle(1200)
        if (f.isNotEmpty()) { rule.onNodeWithText(rule.activity.getString(R.string.job_top)).performClick(); settle(800) }
        snap(name)
    }
    @Test fun controllersNone() = pads("57_controllers_none", ThemeMode.DARK)
    @Test fun controllersTwo() = pads("58_controllers", ThemeMode.DARK, uk.jj.oneemulator.ui.Found(1, "Pro pad", "p1"), uk.jj.oneemulator.ui.Found(2, "Clip-on pad", "p2"))
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi", fontScale = 1.6f) fun bigTextEditor() = play("neon-drift", "59_bigtext_editor", touch = true, set = ::editing)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xhdpi") fun sideMenu() = play("neon-drift", "40_side_menu", set = ::paused)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xhdpi") fun sideTwin() = play("x2", "41_side_ds", 1, set = ::paused)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xhdpi") fun sideLoading() = play("neon-drift", "42_side_loading") {}
    @Test @Config(qualifiers = "w360dp-h680dp-port-notnight-xhdpi", fontScale = 1.6f) fun bigTextMenu() = play("neon-drift", "43_bigtext_menu", set = ::paused)

    /** In the light theme the clock is dark on plain pages, white over a game's artwork, and dark again once that's scrolled away. */
    @Test fun clockColour() {
        seed(ThemeMode.LIGHT); rule.mainClock.autoAdvance = false; rule.setContent { OneRoot() }; settle()
        fun dark() = androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).isAppearanceLightStatusBars
        org.junit.Assert.assertTrue(dark())
        rule.runOnUiThread { Nav.open(Page.Game("neon-drift")) }; settle(); org.junit.Assert.assertFalse("clock", dark())
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performTouchInput { swipeUp(durationMillis = 200) }; settle(2400); snap("22_game_scrolled"); org.junit.Assert.assertTrue(dark())
        rule.runOnUiThread { Nav.close() }; settle(); org.junit.Assert.assertTrue(dark())
    }
}
