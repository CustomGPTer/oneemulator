package uk.jj.oneemulator

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uk.jj.oneemulator.core.Controller
import uk.jj.oneemulator.core.PadStyle
import uk.jj.oneemulator.core.PlayPrefs
import uk.jj.oneemulator.core.Spot
import uk.jj.oneemulator.core.Tilt
import uk.jj.oneemulator.core.Twin
import uk.jj.oneemulator.emu.Box4
import uk.jj.oneemulator.emu.Content
import uk.jj.oneemulator.emu.Engines
import uk.jj.oneemulator.emu.Kind
import uk.jj.oneemulator.emu.Pad
import uk.jj.oneemulator.emu.PadView
import uk.jj.oneemulator.emu.Pads
import uk.jj.oneemulator.emu.Quick
import uk.jj.oneemulator.emu.States
import uk.jj.oneemulator.emu.TwinLayout
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.ui.Jobs
import java.io.File
import java.util.Random

/** Playing: engine set-up against the engines' own option lists, saved moments, screens, and the touch pad. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class, qualifiers = "w411dp-h891dp-port-notnight-xhdpi")
class PlayTest {
    private val built = Systems.all.filter { it.partner == null }

    private fun known(engine: String): Map<String, Set<String>> = javaClass.getResourceAsStream("/engines/$engine.txt")!!.bufferedReader().readLines().filter { " = " in it }
        .associate { l -> l.substringBefore(" = ").trim() to l.substringAfter(" = ").split('|').map { it.trim() }.toSet() }

    /** A name an engine doesn't know, or a value it doesn't have, would be quietly ignored: every one is checked. */
    @Test fun everyOptionIsReal() {
        val wrong = ArrayList<String>()
        for (sys in built) { val k = known(sys.engine)
            fun check(o: Map<String, String>) { for ((n, v) in o) if (n !in k) wrong += "${sys.id}: no option $n" else if (v !in k.getValue(n)) wrong += "${sys.id}: $n can't be '$v', only ${k.getValue(n).take(12)}" }
            for (step in 1..4) for (tap in listOf(false, true)) check(Engines.options(sys, step, tap, PlayPrefs(), light = tap))
            for (c in Engines.choices(sys)) if (c.option != Engines.ZX_STICK && c.option != Engines.PS_PAD) for ((v, _) in c.values) check(mapOf(c.option to v))
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** Writes each system's options for the engine checks (tools/harness), so those run with exactly what the app sets. */
    @Test fun optionsForTheEngineChecks() {
        val out = File("build/options").apply { mkdirs() }
        for (sys in built) for (step in 1..4) File(out, "${sys.id}-$step.txt").writeText(Engines.options(sys, step, false, PlayPrefs()).entries.joinToString("\n") { "opt:${it.key}=${it.value}" } +
            Engines.devices(sys, uk.jj.oneemulator.library.Game(id = "x", system = sys.id, title = "x", fullName = "x", location = "x", source = "x", fileName = "x"), false) { _, _ -> null }.mapIndexed { i, d -> if (d.isEmpty()) "" else "\ndev$i=$d" }.joinToString("") + "\n")
    }

    /** Everything the app calls in the native library is there: a missing one closes the game the moment it's called. */
    @Test fun nativeCallsAreAllThere() {
        for ((kt, jni, prefix) in listOf(Triple("emu/Native.kt", "FN\\([^,]+, (\\w+)\\)", ""), Triple("library/Disc.kt", "Java_uk_jj_oneemulator_library_Chd_(\\w+)", ""))) {
            val asked = Regex("external fun (\\w+)").findAll(File("src/main/java/uk/jj/oneemulator/$kt").readText()).map { it.groupValues[1] }.toSortedSet()
            val there = Regex(jni).findAll(File("src/main/cpp/jni.cpp").readText()).map { prefix + it.groupValues[1] }.toSet()
            assertTrue(asked.isNotEmpty()); assertEquals(kt, emptySet<String>(), asked - there)
        }
    }

    @Test fun momentsPackAndUnpack() {
        val raw = ByteArray(3_000_000).also { Random(4).nextBytes(it); java.util.Arrays.fill(it, 200_000, 2_900_000, 0) }
        val p = States.pack(raw); assertTrue(p.size < raw.size / 5); assertArrayEquals(raw, States.unpack(p))
        assertNull(States.unpack(p.copyOf(p.size / 2))); assertNull(States.unpack(ByteArray(40))); assertNull(States.unpack(raw))
    }

    @Test fun twoScreensFitAndTouch() {
        for (a in listOf(Box4(0f, 48f, 1080f, 1300f), Box4(60f, 0f, 2280f, 1080f), Box4(0f, 0f, 1800f, 1700f))) for (t in Twin.entries) {
            val p = TwinLayout.panes(t, a, 20f)
            for (x in p) { assertTrue("$t $a", x.at.l >= a.l - 1 && x.at.t >= a.t - 1 && x.at.r <= a.r + 1 && x.at.b <= a.b + 1); assertEquals(4f / 3, x.at.w / x.at.h, 0.01f) }
            if (p.size == 2) { val (q, r) = p.map { it.at }; assertTrue("apart", q.r <= r.l + 1 || q.b <= r.t + 1) }
            val low = p.firstOrNull { !it.top }?.at
            if (low == null) assertNull(TwinLayout.touch(p, 100f, 100f, false)) else {
                val (x, y) = TwinLayout.touch(p, low.l + low.w / 2, low.t + low.h / 4, false)!!; assertEquals(0.5f, x, 0.01f); assertEquals(0.625f, y, 0.01f)
                assertNull(TwinLayout.touch(p, low.l - 9, low.t + 5, false)); assertEquals(0f, TwinLayout.touch(p, low.l - 9, low.t + 5, true)!!.first, 0.001f)
            }
        }
    }

    @Test fun filesAGameNeeds() {
        val sheets = mapOf("d/Game.m3u" to "A.cue\nsub/B.cue\n", "d/A.cue" to "FILE \"A 1.bin\" BINARY\n  TRACK 01\nFILE \"A 2.bin\" BINARY\n", "d/sub/B.cue" to "FILE B.bin BINARY\n")
        assertEquals(listOf("d/Game.m3u", "d/A.cue", "d/A 1.bin", "d/A 2.bin", "d/sub/B.cue", "d/sub/B.bin"), Content.companions("d/Game.m3u") { sheets[it] })
        assertEquals(listOf("x.ccd", "x.img", "x.sub"), Content.companions("x.ccd") { null }); assertEquals("a/c", Content.safeRel("../a/./b/../c"))
        assertEquals(listOf("t1.bin", "t 2.raw"), Content.gdiFiles("2\n1 0 4 2352 t1.bin 0\n2 600 0 2352 \"t 2.raw\" 0\n"))
    }

    // ------------------------------------------------------------------ the pad
    private fun pad(id: String, w: Int, h: Int, safe: RectF, quick: List<Quick> = listOf(Quick.REWIND, Quick.MENU, Quick.FAST)): PadView {
        val v = PadView(ApplicationProvider.getApplicationContext(), Pads.of(Systems.all.first { it.id == id }), quick, Pads.shell(id))
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h); v.setSafe(safe.left, safe.top, safe.right, safe.bottom)
        return v
    }

    /** Nothing on any pad is off the screen, and no two things a thumb presses are on top of each other. */
    @Test fun padsFit() {
        val wrong = ArrayList<String>(); val d = ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density
        for (sys in built) for ((w, h) in listOf(360 to 640, 411 to 891, 800 to 360, 891 to 411, 673 to 841, 1280 to 800)) {
            val v = pad(sys.id, (w * d).toInt(), (h * d).toInt(), RectF(0f, 0f, 0f, 0f))
            val r = v.places()
            for ((n, b) in r) if (b.left < -1 || b.top < -1 || b.right > w * d + 1 || b.bottom > h * d + 1) wrong += "${sys.id} ${w}x$h: $n is off the screen $b"
            for (i in r.indices) for (j in i + 1 until r.size) { val (n, a) = r[i]; val (m, b) = r[j]
                val touch = if (kotlin.math.abs(a.width() - a.height()) < 1 && kotlin.math.abs(b.width() - b.height()) < 1) kotlin.math.hypot(a.centerX() - b.centerX(), a.centerY() - b.centerY()) < (a.width() + b.width()) / 2 - 7 * d else RectF(a).apply { inset(4 * d, 4 * d) }.intersect(RectF(b).apply { inset(4 * d, 4 * d) })
                if (touch) wrong += "${sys.id} ${w}x$h: $n touches $m" }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** Fingers land, slide on, roll round the cross and let go. */
    @Test fun padsPress() {
        val v = pad("snes", 822, 1782, RectF()); var mask = 0; val quick = ArrayList<String>()
        v.ear = object : PadView.Ear {
            override fun buttons(m: Int) { mask = m }
            override fun stick(which: Int, x: Int, y: Int) {}
            override fun picture(x: Float, y: Float, down: Boolean) {}
            override fun quick(q: Quick, down: Boolean, held: Long) { quick += "$q $down" }
            override fun touched() {}
        }
        val at = v.places().toMap(); val t = SystemClock.uptimeMillis()
        fun ev(a: Int, vararg p: Pair<Float, Float>) = MotionEvent.obtain(t, t + 10, a, p.size, Array(p.size) { i -> MotionEvent.PointerProperties().apply { id = i } }, Array(p.size) { i -> MotionEvent.PointerCoords().apply { x = p[i].first; y = p[i].second } }, 0, 0, 1f, 1f, 0, 0, 0, 0).let { v.dispatchTouchEvent(it) }
        fun mid(n: String) = at.getValue(n).let { it.centerX() to it.centerY() }
        val dp = at.getValue("dpad"); val right = dp.right - 20 to dp.centerY(); val downRight = dp.centerX() + dp.width() * 0.3f to dp.centerY() + dp.width() * 0.3f
        ev(MotionEvent.ACTION_DOWN, right); assertEquals(Pad.bit(Pad.RIGHT), mask)
        ev(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), right, mid("b2")); assertEquals(Pad.bit(Pad.RIGHT) or Pad.bit(Pad.B), mask)
        ev(MotionEvent.ACTION_MOVE, downRight, mid("b1")); assertEquals(Pad.bit(Pad.RIGHT) or Pad.bit(Pad.DOWN) or Pad.bit(Pad.A), mask)
        val (a, b) = mid("b1") to mid("b2"); ev(MotionEvent.ACTION_MOVE, downRight, (a.first + b.first) / 2 to (a.second + b.second) / 2); assertEquals(Pad.bit(Pad.RIGHT) or Pad.bit(Pad.DOWN) or Pad.bit(Pad.A) or Pad.bit(Pad.B), mask)
        ev(MotionEvent.ACTION_POINTER_UP or (0 shl 8), downRight, mid("b1")); ev(MotionEvent.ACTION_CANCEL, mid("b1")); assertEquals(0, mask)
        val menu = v.places().toMap().getValue("MENU"); ev(MotionEvent.ACTION_DOWN, menu.centerX() to menu.centerY()); ev(MotionEvent.ACTION_UP, menu.centerX() to menu.centerY()); assertEquals(listOf("MENU true", "MENU false"), quick)
    }

    /** Buttons moved, hidden, resized and set to fire by themselves, and the editor's own dragging and pinching. */
    @Test fun padsCanBeRearranged() {
        val v = pad("snes", 822, 1782, RectF()); val was = v.places().toMap(); var mask = 0
        v.spots = mapOf("b0" to Spot(x = -30f, y = 12f, size = 1.5f), "b1" to Spot(off = true)); val now = v.places().toMap()
        assertEquals(1.5f, now.getValue("b0").width() / was.getValue("b0").width(), 0.01f); assertTrue(now.getValue("b0").centerX() < was.getValue("b0").centerX() - 50); assertEquals(was.getValue("b2"), now.getValue("b2"))
        // Nothing can be pushed off the edge, however far it's moved.
        v.spots = mapOf("b0" to Spot(x = 9000f, y = -9000f)); v.places().toMap().getValue("b0").let { assertTrue(it.right <= 823 && it.top >= -1) }
        v.ear = object : PadView.Ear { override fun buttons(m: Int) { mask = m }; override fun stick(which: Int, x: Int, y: Int) {}; override fun picture(x: Float, y: Float, down: Boolean) {}; override fun quick(q: Quick, down: Boolean, held: Long) {}; override fun touched() {} }
        fun ev(a: Int, x: Float, y: Float) = MotionEvent.obtain(1, 2, a, x, y, 0).let { v.dispatchTouchEvent(it) }
        v.spots = mapOf("b1" to Spot(off = true)); val gone = was.getValue("b1"); ev(MotionEvent.ACTION_DOWN, gone.centerX(), gone.centerY()); assertEquals("a hidden button can't be pressed", 0, mask); ev(MotionEvent.ACTION_UP, gone.centerX(), gone.centerY())
        // Rapid fire goes on and off while it's held.
        val shown = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get(); shown.setContentView(android.widget.FrameLayout(shown).also { it.addView(v, android.widget.FrameLayout.LayoutParams(v.width, v.height)) }); org.robolectric.shadows.ShadowLooper.idleMainLooper()
        v.spots = mapOf("b2" to Spot(rapid = true)); val b = was.getValue("b2"); ev(MotionEvent.ACTION_DOWN, b.centerX(), b.centerY()); val seen = ArrayList<Int>(); repeat(8) { seen += mask; org.robolectric.shadows.ShadowLooper.idleMainLooper(43, java.util.concurrent.TimeUnit.MILLISECONDS) }
        assertTrue("$seen", Pad.bit(Pad.B) in seen && 0 in seen); ev(MotionEvent.ACTION_UP, b.centerX(), b.centerY()); assertEquals(0, mask)
        // Dragging in the editor moves a button and tells its owner.
        v.spots = emptyMap(); val told = HashMap<String, Spot>(); v.mover = object : PadView.Mover { override fun picked(id: String?) {}; override fun moved(id: String, s: Spot, done: Boolean) { told[id] = s; v.spots = v.spots + (id to s) } }
        ev(MotionEvent.ACTION_DOWN, b.centerX(), b.centerY()); ev(MotionEvent.ACTION_MOVE, b.centerX() - 80, b.centerY() - 171); ev(MotionEvent.ACTION_UP, b.centerX() - 80, b.centerY() - 171)
        assertEquals(b.centerX() - 80, v.places().toMap().getValue("b2").centerX(), 12f); assertEquals(b.centerY() - 171, v.places().toMap().getValue("b2").centerY(), 12f); assertEquals(0, mask); assertEquals(setOf("b2"), told.keys)
    }

    /** Being told the same things again costs nothing: the realistic pad's picture is only made anew when something's different. */
    @Test fun padPictureIsKept() {
        val v = pad("snes", 822, 1782, RectF()); v.style = PadStyle.REAL; val f = PadView::class.java.getDeclaredField("still").apply { isAccessible = true }
        fun drawn(): Any? { v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(822, 1782, android.graphics.Bitmap.Config.ARGB_8888))); return f.get(v) }
        fun tell(strength: Float = 0.8f, size: Float = 1f, spots: Map<String, Spot> = emptyMap()) { v.style = PadStyle.REAL; v.strength = strength; v.size = size; v.spots = spots; v.whole = false; v.lit = emptySet(); v.setSafe(0f, 0f, 0f, 0f) }
        tell(); val first = drawn(); assertTrue(first != null); repeat(3) { tell(); org.junit.Assert.assertSame(first, drawn()) }
        tell(strength = 0.5f); val second = drawn(); org.junit.Assert.assertNotSame(first, second); tell(strength = 0.5f, size = 1.2f); org.junit.Assert.assertNotSame(second, drawn())
        // A new display size on the phone still moves everything, though nothing else has changed.
        tell(); val was = v.places().toMap().getValue("b0").width(); val m = v.resources.displayMetrics; val d = m.density; try { m.density = d * 1.5f; tell(); assertTrue("${v.places().toMap().getValue("b0").width()} $was", v.places().toMap().getValue("b0").width() > was + 3) } finally { m.density = d }
    }

    @Test fun leaning() {
        fun at(side: Double, back: Double) = Triple(-kotlin.math.sin(Math.toRadians(side)).toFloat(), (kotlin.math.cos(Math.toRadians(side)) * kotlin.math.sin(Math.toRadians(back))).toFloat(), (kotlin.math.cos(Math.toRadians(side)) * kotlin.math.cos(Math.toRadians(back))).toFloat())
        fun lean(side: Double, back: Double, how: Tilt = Tilt.LEAN) = at(side, back).let { (x, y, z) -> uk.jj.oneemulator.emu.Motion.lean(x, y, z, 30f, how, 45f) }
        assertEquals(0f to 0f, lean(0.0, 45.0)); assertEquals(0f to 0f, lean(1.5, 46.0)); assertEquals(1f, lean(40.0, 45.0).first, 0.001f); assertEquals(-1f, lean(-40.0, 45.0).first, 0.001f)
        assertEquals(0.5f, lean(16.0, 45.0).first, 0.02f); assertTrue(lean(0.0, 70.0).second > 0.7f); assertTrue(lean(0.0, 20.0).second < -0.7f); assertEquals(0f, lean(10.0, 80.0, Tilt.STEER).second)
    }

    @Test fun controllerButtonsCanBeChanged() {
        val a = android.view.KeyEvent.KEYCODE_BUTTON_A; val b = android.view.KeyEvent.KEYCODE_BUTTON_B; val r1 = android.view.KeyEvent.KEYCODE_BUTTON_R1; var c = Controller("Test")
        assertEquals(a, Jobs.codeFor(c, Pad.B)); c = Jobs.give(c, Pad.B, r1); assertEquals(r1, Jobs.codeFor(c, Pad.B)); assertEquals(Pad.B, Jobs.jobOf(c, r1)); assertNull("A gave it up", Jobs.jobOf(c, a)); assertNull("R1 did something else", Jobs.codeFor(c, Pad.R))
        c = Jobs.give(c, uk.jj.oneemulator.emu.Input.FAST, b); assertEquals(b, Jobs.codeFor(c, uk.jj.oneemulator.emu.Input.FAST)); assertNull(Jobs.codeFor(c, Pad.A)); c = Jobs.give(c, Pad.B, a); assertEquals(a, Jobs.codeFor(c, Pad.B)); assertNull(Jobs.jobOf(c, r1)); assertTrue(a !in c.map)
    }

    /** Pictures of every pad, both ways round (build/pads), to look at. */
    @Test fun padPictures() {
        val out = File("build/pads").apply { mkdirs() }; val pics = listOf("snap_neon-drift", "snap_thunder-ridge", "snap_castle-of-echoes", "snap_star-courier").map { BitmapFactory.decodeStream(javaClass.getResourceAsStream("/demo/$it.png")) }
        built.forEachIndexed { n, sys -> for ((w, h) in listOf(822 to 1782, 1782 to 822)) {
            val q = if (sys.id == "nds") listOf(Quick.REWIND, Quick.SWAP, Quick.MENU, Quick.FAST) else if (sys.rewind) listOf(Quick.REWIND, Quick.MENU, Quick.FAST) else listOf(Quick.MENU, Quick.FAST)
            val v = pad(sys.id, w, h, if (h > w) RectF(0f, 64f, 0f, 48f) else RectF(64f, 0f, 0f, 0f), q); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF07080E.toInt())
            val room = if (h > w) RectF(0f, 64f, w.toFloat(), h - v.footprint()) else RectF(0f, 0f, w.toFloat(), h.toFloat()); val pw = minOf(room.width(), room.height() * sys.aspect); val ph = pw / sys.aspect
            c.drawBitmap(pics[n % 4], null, RectF(room.centerX() - pw / 2, room.centerY() - ph / 2, room.centerX() + pw / 2, room.centerY() + ph / 2), Paint().apply { isFilterBitmap = false })
            if (h < w) v.picture = RectF(room.centerX() - pw / 2, room.centerY() - ph / 2, room.centerX() + pw / 2, room.centerY() + ph / 2)
            val plain = b.copy(Bitmap.Config.ARGB_8888, true); v.style = uk.jj.oneemulator.core.PadStyle.REAL; v.strength = 0.8f; v.draw(Canvas(plain)); File(out, "real_${sys.id}_${if (h > w) "up" else "side"}.png").outputStream().use { plain.compress(Bitmap.CompressFormat.PNG, 100, it) }; v.style = uk.jj.oneemulator.core.PadStyle.GLASS
            v.draw(c); File(out, "${sys.id}_${if (h > w) "up" else "side"}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } }
    }
}
