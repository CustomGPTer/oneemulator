package uk.jj.oneemulator

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import uk.jj.oneemulator.core.Lang
import uk.jj.oneemulator.core.Txt
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.ui.Play
import java.io.File
import java.util.Locale

/** The languages, and handing a PlayStation 2, Wii or 3DS game to the app that plays it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = TestApp::class)
class LangTest {
    private val app: Context get() = ApplicationProvider.getApplicationContext()
    private val before = Locale.getDefault()
    @Before fun start() { app.getSharedPreferences("language", 0).edit().clear().commit() }
    @After fun end() { Locale.setDefault(before) }

    private fun phone(q: String) { RuntimeEnvironment.setQualifiers("+$q"); Locale.setDefault(app.resources.configuration.locales[0]) }
    private fun word(c: Context) = Lang.wrap(c).getString(R.string.tab_games)

    @Test @Config(sdk = [29, 35]) fun phoneLanguage() {
        for ((q, w) in listOf("en-rGB" to "Games", "de" to "Spiele", "fr-rCA" to "Jeux", "es-rMX" to "Juegos", "it" to "Giochi", "pt-rPT" to "Jogos", "pt-rBR" to "Jogos", "ru" to "Игры", "tr" to "Oyunlar", "in" to "Game", "hi" to "गेम", "zh-rCN" to "游戏", "zh-rSG" to "游戏")) {
            phone(q); assertEquals(q, w, word(app)); assertNull(q, Lang.chosen(app))
        }
    }

    /** Arabic, Japanese and the like: English all through, its figures and dates too, running from the left. */
    @Test @Config(sdk = [29, 35]) fun otherPhones() {
        for (q in listOf("ar", "ja-rJP", "zh-rTW", "fa", "ko")) {
            phone(q); val c = Lang.wrap(app)
            assertEquals(q, "Games", c.getString(R.string.tab_games)); assertEquals(q, "3 games", c.resources.getQuantityString(R.plurals.games, 3, 3))
            assertEquals(q, android.view.View.LAYOUT_DIRECTION_LTR, c.resources.configuration.layoutDirection)
            val now = System.currentTimeMillis(); assertTrue(q, DateUtils.getRelativeTimeSpanString(now - 7_200_000, now, DateUtils.MINUTE_IN_MILLIS).toString().contains("2 hours ago", true))
        }
    }

    @Test fun choosing() {
        phone("en-rGB")
        val a = Robolectric.buildActivity(MainActivity::class.java).create().get()
        Lang.choose(a, "ru"); assertEquals("ru", Lang.chosen(app)); assertEquals("Игры", word(app)); assertEquals("ru", Locale.getDefault().language)
        val b = Robolectric.buildActivity(MainActivity::class.java).create().get(); assertEquals("Игры", b.getString(R.string.tab_games)); assertEquals("Игры", Txt.s(R.string.tab_games))
        assertEquals("21 игра", b.resources.getQuantityString(R.plurals.games, 21, 21)); assertEquals("3 игры", b.resources.getQuantityString(R.plurals.games, 3, 3)); assertEquals("5 игр", b.resources.getQuantityString(R.plurals.games, 5, 5))
        Lang.choose(b, null); assertNull(Lang.chosen(app)); assertEquals("Games", word(app)); assertEquals("en", Locale.getDefault().language)
    }

    /** The phone's own text size and shape still reach a screen that's in a chosen language. */
    @Test fun onlyTheLanguage() {
        phone("en-rGB"); app.getSharedPreferences("language", 0).edit().putString("tag", "de").commit()
        RuntimeEnvironment.setFontScale(1.3f)
        val a = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertEquals("Spiele", a.getString(R.string.tab_games)); assertEquals(1.3f, a.resources.configuration.fontScale, 0.001f)
        assertEquals(app.resources.configuration.orientation, a.resources.configuration.orientation)
        RuntimeEnvironment.setFontScale(1f)
    }

    /** Every language has every word, with the same things filled in. */
    @Test fun everyWord() {
        val res = File("src/main/res"); fun read(d: String) = File(res, "$d/strings.xml").readText()
        val one = Regex("<string name=\"(\\w+)\"(?! translatable=\"false\")[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL); val holes = Regex("%\\d\\\$[sd]")
        fun map(s: String) = one.findAll(s).associate { it.groupValues[1] to it.groupValues[2] }
        val en = map(read("values")); val dirs = res.list()!!.filter { it.startsWith("values-") && File(res, "$it/strings.xml").exists() }
        assertEquals(10, dirs.size); assertTrue(en.size > 600)
        for (d in dirs) { val t = map(read(d)); assertEquals(d, en.keys, t.keys)
            for ((k, v) in en) assertEquals("$d $k", holes.findAll(v).map { it.value }.sorted().toList(), holes.findAll(t[k]!!).map { it.value }.sorted().toList()) }
    }

    // ------------------------------------------------------------------ handing a game over
    private val PS2 = Systems.of("ps2")!!
    private fun game(at: String) = Game(id = "g", system = "ps2", title = "Long Summer Road", fullName = "Long Summer Road", location = at, source = "s", fileName = "x.iso")
    private fun partner(): String {
        val p = PS2.partner!!.pkg
        for (i in listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(p), Intent(Play.PLAY_THERE).setPackage(p).setDataAndType(Uri.parse("content://x/y"), "application/octet-stream")))
            @Suppress("DEPRECATION") shadowOf(app.packageManager).addResolveInfoForIntent(i, ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = p; name = "$p.Main"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = p } } })
        shadowOf(app.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = p; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = p } }); return p
    }

    @Test fun handsOver() {
        phone("en-rGB"); val p = partner(); val a = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
        Play.partner(a, PS2, game("content://docs/tree/a/document/b"))
        val i = shadowOf(a).nextStartedActivity; assertNotNull(i); assertEquals(Play.PLAY_THERE, i.action); assertEquals(p, i.`package`); assertEquals("content://docs/tree/a/document/b", i.dataString)
        assertEquals("Long Summer Road", i.getStringExtra(Intent.EXTRA_TITLE)); assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        // A game on two discs takes both; one that has to be installed there first is only named.
        Play.partner(a, PS2, game("content://docs/tree/a/document/b").copy(discs = listOf("content://docs/tree/a/document/b", "content://docs/tree/a/document/c")))
        shadowOf(a).nextStartedActivity.clipData!!.let { assertEquals(2, it.itemCount); assertEquals("content://docs/tree/a/document/c", it.getItemAt(1).uri.toString()) }
        Play.partner(a, PS2, game("content://docs/tree/a/document/b").copy(fileName = "long.cia")); assertEquals(Intent.ACTION_MAIN, shadowOf(a).nextStartedActivity.action)
        Play.partner(a, PS2, game("content://docs/tree/a/document/b.zip#long.iso")); assertEquals(Intent.ACTION_MAIN, shadowOf(a).nextStartedActivity.action)
        // One copied into the app is lent through the app's own door.
        val f = File(app.filesDir, "games/long.iso").apply { parentFile!!.mkdirs(); writeText("x") }
        Play.partner(a, PS2, game(f.path))
        assertEquals("content://uk.jj.oneemulator.games/games/long.iso", shadowOf(a).nextStartedActivity.dataString)
    }

    @Test fun networkGamesSaySo() {
        phone("en-rGB"); partner(); val a = Robolectric.buildActivity(ComponentActivity::class.java).create().get(); Play.note = null
        Play.partner(a, PS2, game("smb://nas/games/long.iso"))
        assertNull(shadowOf(a).nextStartedActivity); assertTrue(Play.note!!.contains("is on your network"))
    }
}
