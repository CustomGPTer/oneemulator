package uk.jj.oneemulator.emu

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.PadStyle
import uk.jj.oneemulator.core.Spot
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The app's own buttons beside the pad. */
enum class Quick { MENU, REWIND, FAST, SWAP }

/**
 * The touch pad drawn over the game: clear glass that lights up under the thumb, or solid buttons on the body of a handheld. Fingers can slide from one button to the
 * next, rest between two to press both, and roll round the cross. Touches that land on the picture itself go to the game
 * (a DS's lower screen, a computer's on-screen keys).
 */
@SuppressLint("ViewConstructor")
class PadView(c: Context, private val plan: PadPlan, quick: List<Quick>, private val shell: Shell = Shell(0xFF23262F.toInt(), 0xFF14161C.toInt())) : View(c) {
    interface Ear {
        fun buttons(mask: Int)
        fun stick(which: Int, x: Int, y: Int)
        /** The finger on the picture, in pixels of this view, or up. */
        fun picture(x: Float, y: Float, down: Boolean)
        fun quick(q: Quick, down: Boolean, held: Long)
        fun touched()
    }
    var ear: Ear? = null
    /** A small picture of the pad, drawn to fit rather than to a thumb's size. */
    var sample = false; set(v) { field = v; place(); invalidate() }
    /** Whether a place belongs to the picture (and so to the game). */
    var onPicture: (Float, Float) -> Boolean = { _, _ -> false }
    var haptics = true
    /** How solid the glass is, 0.15 to 1. */
    var strength = 0.7f; set(v) { val n = v.coerceIn(0.1f, 1f); if (n != field) { field = n; still = null; invalidate() } }
    var style = PadStyle.GLASS; set(v) { if (field != v) { field = v; still = null; invalidate() } }
    /** Buttons moved from where they were made, for the way the phone is held now. */
    var spots: Map<String, Spot> = emptyMap(); set(v) { if (field != v) { field = v; place(); invalidate() } }
    /** The game is on a television, so the body fills the whole phone. */
    var whole = false; set(v) { if (field != v) { field = v; still = null; bare = null; invalidate() } }
    /** Where the picture is, so the realistic body can close round it when the phone is sideways. */
    var picture: RectF? = null; set(v) { if (field != v) { field = v; if (style == PadStyle.REAL && !upright) { still = null; invalidate() } } }
    /** The pad's size, 0.7 to 1.3. */
    var size = 1f; set(v) { val n = v.coerceIn(0.6f, 1.4f); if (n != field) { field = n; place(); invalidate() } }
    /** Lit quick buttons (fast-forward left on, rewinding). */
    var lit: Set<Quick> = emptySet(); set(v) { if (field != v) { field = v; invalidate() } }
    /** Hidden while a controller is in use; a touch brings it back. */
    var hidden = false; set(v) { if (field == v) return; field = v; if (v) letGo(); fade(if (v) 0f else 1f) }
    private var shown = 1f
    private var fader: ValueAnimator? = null
    private fun fade(to: Float) { fader?.cancel(); fader = ValueAnimator.ofFloat(shown, to).apply { duration = 220; addUpdateListener { shown = it.animatedValue as Float; invalidate() }; start() } }

    private val quicks = quick
    /** Read each time: the phone's display size can be changed while a game is open. */
    private val d get() = if (sample) (width / 360f).coerceAtLeast(0.2f) else resources.displayMetrics.density
    private var safe = RectF()
    private val upright get() = sample || height >= width

    private class Placed(val key: Key, val r: RectF, val spot: Spot) { val cx get() = r.centerX(); val cy get() = r.centerY(); val rad get() = r.width() / 2; var glow = 0f; var on = false; var dx = 0f; var dy = 0f; var way = 0 }
    private class PlacedQuick(val q: Quick, val r: RectF, val spot: Spot) { var on = false; var since = 0L }
    private var keys: List<Placed> = emptyList()
    private var tools: List<PlacedQuick> = emptyList()

    /** The size the pad is drawn at, in pixels per step of its plan. */
    private fun unit() = if (sample) width / 360f else d * size * (if (upright) (width / d / 360f).coerceIn(0.8f, 1.2f) else (height / d / 366f).coerceIn(0.8f, 1.14f))
    /** Everything the pad and its row of quick buttons take up at the foot of an upright screen. */
    fun footprint(): Float = if (sample) height.toFloat() else if (upright) plan.height * unit() + 58 * d + safe.bottom else 0f

    /** Where everything is, by name (for the pad editor and the checks). */
    fun places(): List<Pair<String, RectF>> = keys.map { it.key.id to RectF(it.r) } + tools.map { it.q.name to RectF(it.r) }

    fun setSafe(l: Float, t: Float, r: Float, b: Float) { val n = RectF(l, t, r, b); if (n != safe || placedAt != d) { safe = n; place(); invalidate() } }
    private var placedAt = 0f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { letGo(); place() }

    private fun place() {
        still = null; placedAt = d
        if (width == 0 || height == 0) return
        val u = unit(); val w = width.toFloat(); val foot = height - safe.bottom - (if (upright) 0f else 4 * d)
        val old = keys.associateBy { it.key.id }
        /** Where something goes once its owner's changes are in, never past the edge of the screen. */
        fun put(cx: Float, cy: Float, ww: Float, hh: Float, s: Spot, step: Float): RectF {
            val pw = ww * s.size; val ph = hh * s.size; val x = (cx + s.x * step).coerceIn(min(pw / 2, w / 2), max(w - pw / 2, w / 2)); val y = (cy + s.y * step).coerceIn(ph / 2, max(height - ph / 2, ph / 2))
            return RectF(x - pw / 2, y - ph / 2, x + pw / 2, y + ph / 2)
        }
        keys = (if (upright) plan.upright else plan.sideways).map { k ->
            val cx = when (k.side) { Side.LEFT -> safe.left + k.x * u; Side.RIGHT -> w - safe.right - k.x * u; Side.MIDDLE -> (safe.left + w - safe.right) / 2 + k.x * u }
            val s = spots[k.id] ?: Spot()
            Placed(k, put(cx, foot - k.y * u, k.w * u, k.h * u, s, u), s).also { n -> old[k.id]?.let { n.glow = it.glow } }
        }
        val s = 40 * d
        fun q(k: Quick, cx: Float, cy: Float) = (spots[k.name] ?: Spot()).let { PlacedQuick(k, put(cx, cy, s, s, it, d), it) }
        tools = if (upright) {
            val y = foot - plan.height * u - 27 * d; val step = 62 * d; val mid = (safe.left + w - safe.right) / 2
            quicks.mapIndexed { i, k -> q(k, mid + (i - (quicks.size - 1) / 2f) * step, y) }
        } else {
            // In the top corners: the menu on the left, speed on the right.
            val y = maxOf(safe.top, 6 * d) + s / 2 + 2 * d; val out = ArrayList<PlacedQuick>(); var r = w - safe.right - 14 * d - s / 2; var l = safe.left + 14 * d + s / 2
            for (k in quicks.reversed()) if (k == Quick.MENU || k == Quick.SWAP) { out += q(k, l, y); l += s + 12 * d } else { out += q(k, r, y); r -= s + 12 * d }
            out.sortedBy { it.r.left }
        }
    }
    /** What can be pressed: everything that isn't hidden. */
    private val pressable get() = keys.filter { !it.spot.off }

    // ------------------------------------------------------------------ moving the buttons about
    /** What the pad editor hears: something was picked, or moved or resized (and [done], when the finger is lifted). */
    interface Mover { fun picked(id: String?); fun moved(id: String, s: Spot, done: Boolean) }
    var mover: Mover? = null; set(v) { field = v; letGo(); chosen = null; invalidate() }
    private val editing get() = mover != null
    var chosen: String? = null; set(v) { field = v; invalidate() }
    private var grabX = 0f; private var grabY = 0f; private var from = Spot(); private var spread = 0f; private var lines: List<Float> = emptyList(); private var rows: List<Float> = emptyList()
    private fun box(id: String?): RectF? = keys.firstOrNull { it.key.id == id }?.r ?: tools.firstOrNull { it.q.name == id }?.r
    private fun stepOf(id: String) = if (tools.any { it.q.name == id }) d else unit()

    private fun edit(e: MotionEvent) {
        val m = mover ?: return
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = e.x; val y = e.y
                val hit = (keys.map { it.key.id to it.r } + tools.map { it.q.name to it.r }).filter { (_, r) -> RectF(r).apply { inset(-8 * d, -8 * d) }.contains(x, y) }.minByOrNull { (_, r) -> hypot(x - r.centerX(), y - r.centerY()) / max(r.width(), 1f) }?.first
                chosen = hit; m.picked(hit); if (hit != null) { from = spots[hit] ?: Spot(); grabX = x; grabY = y; tick(true) }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2 && chosen != null) { from = spots[chosen!!] ?: Spot(); spread = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)) }
            MotionEvent.ACTION_MOVE -> chosen?.let { id ->
                if (e.pointerCount >= 2 && spread > 0) { val now = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); m.moved(id, from.copy(size = ((from.size * now / spread) * 20).roundToInt().div(20f).coerceIn(0.5f, 2f)), false) }
                else if (spread == 0f) {
                    val u = stepOf(id); val r = box(id) ?: return@let; val now = spots[id] ?: Spot()
                    // Where it would be with nothing in the way, then drawn to a line with its neighbours, or the middle, when it's close.
                    var cx = r.centerX() + (from.x + (e.x - grabX) / u - now.x) * u; var cy = r.centerY() + (from.y + (e.y - grabY) / u - now.y) * u
                    val others = (keys.map { it.key.id to it.r } + tools.map { it.q.name to it.r }).filter { it.first != id }.map { it.second }; val near = 5 * d
                    val sx = (others.map { it.centerX() } + others.map { width - it.centerX() } + width / 2f).minByOrNull { abs(it - cx) }!!; val sy = others.map { it.centerY() }.minByOrNull { abs(it - cy) }!!
                    lines = if (abs(sx - cx) < near) listOf(sx).also { cx = sx } else emptyList(); rows = if (abs(sy - cy) < near) listOf(sy).also { cy = sy } else emptyList()
                    cx = cx.coerceIn(r.width() / 2, max(width - r.width() / 2, r.width() / 2)); cy = cy.coerceIn(r.height() / 2, max(height - r.height() / 2, r.height() / 2))
                    m.moved(id, now.copy(x = now.x + (cx - r.centerX()) / u, y = now.y + (cy - r.centerY()) / u), false)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { spread = 0f; lines = emptyList(); rows = emptyList(); chosen?.let { id -> m.moved(id, spots[id] ?: Spot(), true) }; invalidate() }
        }
    }

    // ------------------------------------------------------------------ fingers
    private class Finger(val what: Any?) { var on: Set<Placed> = emptySet() }
    private val fingers = HashMap<Int, Finger>()
    private var mask = 0
    private object Picture

    private fun reach(p: Placed, x: Float, y: Float, more: Float): Boolean = when (p.key.kind) {
        Kind.PILL, Kind.SHOULDER -> x > p.r.left - more && x < p.r.right + more && y > p.r.top - more && y < p.r.bottom + more
        else -> hypot(x - p.cx, y - p.cy) < p.rad + more
    }

    /** What a finger landing here takes hold of: the cross and sticks keep it, buttons let it slide on. */
    private fun grab(x: Float, y: Float): Any? {
        tools.firstOrNull { !it.spot.off && hypot(x - it.r.centerX(), y - it.r.centerY()) < it.r.width() * 0.68f }?.let { return it }
        pressable.filter { it.key.kind == Kind.STICK || it.key.kind == Kind.DPAD }.filter { reach(it, x, y, 10 * d) }.minByOrNull { hypot(x - it.cx, y - it.cy) / it.rad }?.let { near ->
            if (buttonsAt(x, y).none { reach(it, x, y, 0f) }) return near }
        if (buttonsAt(x, y).isNotEmpty()) return null
        if (onPicture(x, y)) return Picture
        return null
    }

    /** The buttons under a finger: the one it's on, and a neighbour when it's between two. */
    private fun buttonsAt(x: Float, y: Float): Set<Placed> {
        val near = pressable.filter { it.key.kind != Kind.DPAD && it.key.kind != Kind.STICK && reach(it, x, y, 11 * d) }
        if (near.size < 2) return near.toSet()
        val by = near.sortedBy { hypot(x - it.cx, y - it.cy) - it.rad }
        val first = hypot(x - by[0].cx, y - by[0].cy) - by[0].rad; val next = hypot(x - by[1].cx, y - by[1].cy) - by[1].rad
        // Well inside one button counts as that one alone.
        return if (first < -by[0].rad * 0.45f || next - first > 9 * d) setOf(by[0]) else setOf(by[0], by[1])
    }

    private fun tick(strong: Boolean) { if (haptics) performHapticFeedback(if (strong) HapticFeedbackConstants.KEYBOARD_TAP else HapticFeedbackConstants.CLOCK_TICK) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (sample) return false
        if (editing) { edit(e); return true }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                ear?.touched()
                if (hidden) return true
                val i = e.actionIndex; val x = e.getX(i); val y = e.getY(i); val id = e.getPointerId(i)
                val f = Finger(grab(x, y)); fingers[id] = f
                val t = f.what
                if (t is PlacedQuick) { t.on = true; t.since = e.eventTime; tick(true); ear?.quick(t.q, true, 0); invalidate() }
                follow(f, x, y, true)
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) fingers[e.getPointerId(i)]?.let { follow(it, e.getX(i), e.getY(i), false) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> { val i = e.actionIndex; lift(fingers.remove(e.getPointerId(i)), e.getX(i), e.getY(i), e.eventTime) }
            MotionEvent.ACTION_CANCEL -> letGo()
        }
        send()
        return true
    }

    private fun follow(f: Finger, x: Float, y: Float, first: Boolean) {
        val t = f.what
        when {
            t is PlacedQuick -> {}
            t === Picture -> ear?.picture(x, y, true)
            t is Placed && t.key.kind == Kind.STICK -> {
                var dx = (x - t.cx) / (t.rad * 0.82f); var dy = (y - t.cy) / (t.rad * 0.82f); val m = hypot(dx, dy); if (m > 1f) { dx /= m; dy /= m }
                // A little stillness in the middle, then all the way out.
                val k = if (m < 0.08f) 0f else 1f
                if (first) tick(false)
                t.dx = dx * k; t.dy = dy * k; t.on = true
                ear?.stick(t.key.stick, (t.dx * 32767).roundToInt(), (t.dy * 32767).roundToInt()); invalidate()
            }
            t is Placed -> { // the cross: eight ways, a dead spot in the middle
                val dx = x - t.cx; val dy = y - t.cy; val m = hypot(dx, dy)
                val way = if (m < t.rad * 0.17f) 0 else {
                    val a = Math.toDegrees(atan2(dy, dx).toDouble()); val s = (((a + 360 + 22.5) % 360) / 45).toInt()
                    // Straight ways are a little wider than corners, so running along a line doesn't slip into a crouch.
                    val off = abs(((a + 360) % 90) - 45); val corner = off < 19
                    when { !corner -> intArrayOf(R0, D0, L0, U0)[(((a + 360 + 45) % 360) / 90).toInt()]; else -> intArrayOf(R0, R0 or D0, D0, D0 or L0, L0, L0 or U0, U0, U0 or R0)[s] }
                }
                if (way != t.way) { t.way = way; if (way != 0) tick(first); invalidate() }
            }
            else -> { val now = buttonsAt(x, y); if (now != f.on) { if ((now - f.on).isNotEmpty()) tick(true); f.on = now; invalidate() } }
        }
    }

    private fun lift(f: Finger?, x: Float, y: Float, at: Long) {
        val t = f?.what ?: run { invalidate(); return }
        when {
            t is PlacedQuick -> { t.on = false; ear?.quick(t.q, false, at - t.since) }
            t === Picture -> if (fingers.values.none { it.what === Picture }) ear?.picture(x, y, false)
            t is Placed && t.key.kind == Kind.STICK -> { t.on = false; t.dx = 0f; t.dy = 0f; ear?.stick(t.key.stick, 0, 0) }
            t is Placed -> t.way = 0
        }
        invalidate()
    }

    /** Lets go of everything (the menu opened, the phone turned). */
    fun letGo() {
        val now = android.os.SystemClock.uptimeMillis()
        for (id in fingers.keys.toList()) lift(fingers.remove(id), 0f, 0f, now)
        send(); invalidate()
    }

    /** Buttons set to fire by themselves go on and off about twelve times a second while they're held. */
    private var beat = false; private var beating = false
    private val drum = object : Runnable { override fun run() { if (keys.none { it.on && it.spot.rapid }) { beating = false; beat = false; return }; beat = !beat; send(); postDelayed(this, 42) } }

    private var pushX = 0; private var pushY = 0
    private fun send() {
        val held = fingers.values.flatMapTo(HashSet()) { it.on }
        for (p in keys) if (p.key.kind != Kind.STICK && p.key.kind != Kind.DPAD) p.on = p in held
        var m = 0; var sx = 0; var sy = 0; var pushes = false
        for (p in keys) when (p.key.kind) {
            Kind.DPAD -> { p.on = p.way != 0; if (p.key.button == 1) { // the WonderSwan's second cross is four buttons of its own
                if (p.way and U0 != 0) m = m or Pad.bit(Pad.R2); if (p.way and D0 != 0) m = m or Pad.bit(Pad.L2); if (p.way and L0 != 0) m = m or Pad.bit(Pad.L); if (p.way and R0 != 0) m = m or Pad.bit(Pad.R)
            } else m = m or p.way }
            Kind.STICK -> {}
            else -> if (p.key.stick >= 0) { pushes = true; if (p.on) { sx += p.key.pushX; sy += p.key.pushY } } else if (p.on && p.key.button >= 0 && !(p.spot.rapid && beat)) m = m or Pad.bit(p.key.button)
        }
        if (!beating && keys.any { it.on && it.spot.rapid }) { beating = true; beat = false; postDelayed(drum, 42) }
        if (pushes && (sx != pushX || sy != pushY)) { pushX = sx; pushY = sy; ear?.stick(1, sx.coerceIn(-1, 1) * 32767, sy.coerceIn(-1, 1) * 32767) }
        if (m != mask) { mask = m; ear?.buttons(m) }
    }

    // ------------------------------------------------------------------ drawing
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = runCatching { ResourcesCompat.getFont(c, R.font.outfit) }.getOrNull() ?: Typeface.DEFAULT_BOLD; fontVariationSettings = "'wght' 700" }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path()
    private fun Int.a(k: Float) = Color.argb((Color.alpha(this) * k * (if (quietShown >= 0) quiet * quietShown else strength * shown)).roundToInt().coerceIn(0, 255), Color.red(this), Color.green(this), Color.blue(this))

    /** The realistic pad with nothing pressed, body and all: drawn once, and then only what moves is drawn over it. */
    private var still: Bitmap? = null
    /** The body alone, kept while buttons are being moved about on it. */
    private var bare: Bitmap? = null; private var bareFor = ""
    private var made: Plastic? = null; private var madeAt = 0f
    private val plastic: Plastic get() = made?.takeIf { madeAt == d } ?: Plastic(d, shell, ink).also { made = it; madeAt = d }

    override fun onDraw(c: Canvas) {
        if (shown <= 0.01f) return
        var moving = false
        for (p in keys) { val to = if (p.on) 1f else 0f; if (p.glow != to) { p.glow = if (to > p.glow) 1f else (p.glow - 0.14f).coerceAtLeast(0f); if (p.glow != to) moving = true } }
        if (style == PadStyle.REAL) real(c) else {
            for (p in keys) { if (p.spot.off && !editing) continue; if (p.spot.off) c.saveLayerAlpha(p.r, 70); when (p.key.kind) { Kind.DPAD -> cross(c, p); Kind.STICK -> stick(c, p); Kind.BUTTON -> round(c, p); else -> bar(c, p) }; if (p.spot.off) c.restore() }
            for (t in tools) if (!t.spot.off || editing) tool(c, t)
        }
        if (editing) outlines(c)
        if (moving) postInvalidateOnAnimation()
    }

    // The realistic pad.
    private fun real(c: Canvas) {
        val fading = shown < 0.99f; if (fading) c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (shown * 255).toInt())
        val b = if (editing) body() else still ?: rest().also { still = it }
        c.drawBitmap(b, 0f, 0f, null)
        for (p in keys) if ((!p.spot.off || editing) && (editing || p.glow > 0f || p.key.kind == Kind.STICK || p.way != 0)) solid(c, p)
        if (editing) { for (t in tools) realTool(c, t); if (fading) c.restore(); return }
        for (t in tools) if ((!t.spot.off || editing) && (t.on || t.q in lit)) realTool(c, t)
        if (fading) c.restore()
    }

    private fun body(): Bitmap {
        val key = "$width $height ${footprint()} $picture $whole"
        bare?.takeIf { bareFor == key }?.let { return it }
        return plastic.body(width, height, if (upright && !whole) (height - footprint()).coerceAtLeast(0f) else -30 * d, if (upright || whole) null else picture ?: RectF(0f, 0f, width.toFloat(), height.toFloat())).also { bare = it; bareFor = key }
    }
    private fun rest(): Bitmap {
        val all = body().copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(all); for (p in keys) if (!p.spot.off && p.key.kind != Kind.STICK) solid(c, p, 0f); for (t in tools) if (!t.spot.off) realTool(c, t, false)
        bare = null
        return all
    }

    /** One solid button. Over the picture it's as see-through as the player has asked; on the body it's always solid. */
    private fun solid(c: Canvas, p: Placed, g: Float = p.glow) {
        val pic = picture; val over = if (whole) false else if (upright) p.cy < height - footprint() else pic != null && RectF.intersects(pic, p.r) && min(p.r.right, pic.right) - max(p.r.left, pic.left) > p.r.width() * 0.3f
        val a = if (p.spot.off) 0.28f else if (over) 0.35f + 0.65f * strength else 1f
        if (a < 0.99f) c.saveLayerAlpha(p.r.left - 14 * d, p.r.top - 14 * d, p.r.right + 14 * d, p.r.bottom + 14 * d, (a * 255).toInt())
        when (p.key.kind) {
            Kind.DPAD -> plastic.cross(c, p.r, false, p.way) { cc, x, y, q, col -> path.rewind(); path.moveTo(x, y - q * 0.72f); path.lineTo(x + q * 0.86f, y + q * 0.52f); path.lineTo(x - q * 0.86f, y + q * 0.52f); path.close(); fill.shader = null; fill.color = col; cc.drawPath(path, fill) }
            Kind.STICK -> plastic.stick(c, p.r, p.dx, p.dy, g)
            Kind.BUTTON -> plastic.button(c, p.r, p.key, g) { cc, r, col -> if (p.key.label in SIGNS) { signPlain(cc, p.key.label, r, col); true } else false }
            else -> plastic.bar(c, p.r, p.key, g)
        }
        if (a < 0.99f) c.restore()
    }
    private fun signPlain(c: Canvas, s: String, r: RectF, colour: Int) { strengthQuiet(1f, 1f); sign(c, s, r, colour); strengthQuiet(1f, -1f) }
    private var quiet = 1f; private var quietShown = -1f
    private fun strengthQuiet(a: Float, b: Float) { quiet = a; quietShown = b }
    private fun realTool(c: Canvas, t: PlacedQuick, on: Boolean = t.on || t.q in lit) { plastic.tool(c, t.r, on); strengthQuiet(1f, 1f); icon(c, t.q, t.r, if (on) Color.WHITE else plastic.icon); strengthQuiet(1f, -1f) }

    /** While the buttons are being moved: an outline round each, the picked one lit, and lines where it's level with another. */
    private fun outlines(c: Canvas) {
        rim.shader = null; rim.strokeWidth = 1.6f * d
        for ((id, r) in keys.map { it.key.id to it.r } + tools.map { it.q.name to it.r }) {
            val on = id == chosen; val o = RectF(r).apply { inset(-5 * d, -5 * d) }; rim.color = if (on) PINK else 0x88FFFFFF.toInt(); rim.strokeWidth = (if (on) 2.6f else 1.2f) * d
            rim.pathEffect = if (on) null else android.graphics.DashPathEffect(floatArrayOf(5 * d, 4 * d), 0f); c.drawRoundRect(o, 12 * d, 12 * d, rim)
        }
        rim.pathEffect = null; rim.strokeWidth = 1 * d; rim.color = PINK; for (x in lines) c.drawLine(x, 0f, x, height.toFloat(), rim); for (y in rows) c.drawLine(0f, y, width.toFloat(), y, rim)
    }

    /** A pane of glass: a soft body, a bright upper edge, and its own colour rising through it when pressed. */
    private fun glass(c: Canvas, r: RectF, corner: Float, tint: Int, g: Float, base: Float = 1f) {
        if (g > 0f) { val rr = maxOf(r.width(), r.height()) * 0.9f; light.shader = RadialGradient(r.centerX(), r.centerY(), rr, intArrayOf(tint.a(0.55f * g), tint.a(0.14f * g), 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP); c.drawCircle(r.centerX(), r.centerY(), rr, light) }
        fill.alpha = 255; fill.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(DARK.a(0.42f * base), DARK.a(0.60f * base)), null, Shader.TileMode.CLAMP); c.drawRoundRect(r, corner, corner, fill)
        fill.alpha = 255; fill.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(Color.WHITE.a(0.26f * base), Color.WHITE.a(0.08f * base), tint.a(0.20f * base)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP); c.drawRoundRect(r, corner, corner, fill)
        if (g > 0f) { fill.shader = null; fill.color = tint.a(0.62f * g); c.drawRoundRect(r, corner, corner, fill) }
        rim.strokeWidth = 1.5f * d; rim.alpha = 255; rim.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(Color.WHITE.a(0.85f * base), Color.WHITE.a(0.28f * base)), null, Shader.TileMode.CLAMP)
        val i = rim.strokeWidth / 2; c.drawRoundRect(r.left + i, r.top + i, r.right - i, r.bottom - i, corner - i, corner - i, rim)
    }

    private fun word(c: Canvas, s: String, x: Float, y: Float, px: Float, colour: Int, k: Float, room: Float) {
        ink.textSize = px; ink.shader = null; val w = ink.measureText(s); if (w > room) ink.textSize = px * room / w
        // A shadow of its own keeps it readable over a white picture.
        ink.setShadowLayer(3 * d, 0f, 1 * d, Color.BLACK.a(0.7f)); ink.color = colour.a(k)
        c.drawText(s, x, y - (ink.ascent() + ink.descent()) / 2, ink); ink.clearShadowLayer()
    }

    private fun round(c: Canvas, p: Placed) {
        val r = RectF(p.r); val k = p.glow * p.r.width() * 0.035f; r.inset(k, k); val t = p.key.tint.toInt()
        glass(c, r, r.width() / 2, t, p.glow)
        if (p.key.label in SIGNS) sign(c, p.key.label, r, if (p.glow > 0.5f) Color.WHITE else t)
        else word(c, p.key.label, r.centerX(), r.centerY(), r.height() * (if (p.key.label.length > 2) 0.24f else 0.40f), if (p.glow > 0.5f) Color.WHITE else blend(t, Color.WHITE, 0.25f), 1f, r.width() * 0.8f)
    }

    /** The four PlayStation signs, drawn as lines so they're the same on every phone. */
    private fun sign(c: Canvas, s: String, r: RectF, colour: Int) {
        val q = r.width() * 0.185f; val x = r.centerX(); val y = r.centerY(); rim.shader = null; rim.color = colour.a(1f); rim.strokeWidth = r.width() * 0.052f; rim.strokeJoin = Paint.Join.ROUND; rim.strokeCap = Paint.Cap.ROUND; path.rewind()
        when (s) { "△" -> { path.moveTo(x, y - q * 1.12f); path.lineTo(x + q * 1.12f, y + q * 0.82f); path.lineTo(x - q * 1.12f, y + q * 0.82f); path.close() }
            "○" -> path.addCircle(x, y, q * 1.08f, Path.Direction.CW)
            "✕" -> { path.moveTo(x - q, y - q); path.lineTo(x + q, y + q); path.moveTo(x + q, y - q); path.lineTo(x - q, y + q) }
            "□" -> path.addRect(x - q, y - q, x + q, y + q, Path.Direction.CW)
            else -> { val a = when (s) { "▲" -> 0f; "▶" -> 90f; "▼" -> 180f; else -> 270f }; c.save(); c.rotate(a, x, y); arrow(c, x, y, q * 1.15f, colour, 1f); c.restore() } }
        c.drawPath(path, rim); rim.strokeCap = Paint.Cap.BUTT
    }

    private fun arrow(c: Canvas, x: Float, y: Float, q: Float, colour: Int, k: Float) {
        path.rewind(); path.moveTo(x, y - q * 0.72f); path.lineTo(x + q * 0.86f, y + q * 0.52f); path.lineTo(x - q * 0.86f, y + q * 0.52f); path.close()
        fill.shader = null; fill.color = colour.a(k); c.drawPath(path, fill); path.rewind()
    }

    private fun bar(c: Canvas, p: Placed) {
        val r = RectF(p.r); val k = p.glow * 1.5f * d; r.inset(k, k); val sh = p.key.kind == Kind.SHOULDER
        glass(c, r, if (sh) r.height() * 0.36f else r.height() / 2, BLUE, p.glow, if (sh) 1f else 0.9f)
        word(c, p.key.label, r.centerX(), r.centerY(), r.height() * (if (sh) 0.46f else 0.36f), Color.WHITE, 0.95f, r.width() * 0.82f)
    }

    private fun cross(c: Canvas, p: Placed) {
        val x = p.cx; val y = p.cy; val R = p.rad; val t = R * 0.33f; val q = R * 0.13f; val L = R * 0.94f
        // The plate it sits on.
        fill.alpha = 255; fill.shader = RadialGradient(x, y, R, intArrayOf(DARK.a(0.44f), DARK.a(0.34f), DARK.a(0.12f)), floatArrayOf(0f, 0.8f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, R, fill)
        rim.shader = null; rim.strokeWidth = 1.2f * d; rim.color = Color.WHITE.a(0.20f); c.drawCircle(x, y, R - d, rim)
        path.rewind(); path.addRoundRect(x - t, y - L, x + t, y + L, q, q, Path.Direction.CW); val h = Path().apply { addRoundRect(x - L, y - t, x + L, y + t, q, q, Path.Direction.CW) }; path.op(h, Path.Op.UNION); val shape = Path(path)
        fill.alpha = 255; fill.shader = LinearGradient(0f, y - L, 0f, y + L, intArrayOf(Color.WHITE.a(0.30f), Color.WHITE.a(0.10f)), null, Shader.TileMode.CLAMP); c.drawPath(shape, fill)
        if (p.way != 0) {
            c.save(); c.clipPath(shape); val lx = x + (if (p.way and R0 != 0) L * 0.7f else if (p.way and L0 != 0) -L * 0.7f else 0f); val ly = y + (if (p.way and D0 != 0) L * 0.7f else if (p.way and U0 != 0) -L * 0.7f else 0f)
            light.shader = RadialGradient(lx, ly, L * 0.95f, intArrayOf(BLUE.a(1f), BLUE.a(0.55f), 0), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP); c.drawCircle(lx, ly, L * 0.95f, light); c.restore()
        }
        rim.strokeWidth = 1.5f * d; rim.alpha = 255; rim.shader = LinearGradient(0f, y - L, 0f, y + L, intArrayOf(Color.WHITE.a(0.85f), Color.WHITE.a(0.30f)), null, Shader.TileMode.CLAMP); c.drawPath(shape, rim)
        for (i in 0..3) { c.save(); c.rotate(i * 90f, x, y); val on = p.way and intArrayOf(U0, R0, D0, L0)[i] != 0; arrow(c, x, y - L * 0.70f, R * 0.125f, Color.WHITE, if (on) 1f else 0.72f); c.restore() }
        fill.shader = null; fill.color = Color.WHITE.a(0.10f); c.drawCircle(x, y, t * 0.55f, fill)
    }

    private fun stick(c: Canvas, p: Placed) {
        val R = p.rad; fill.alpha = 255; fill.shader = RadialGradient(p.cx, p.cy, R, intArrayOf(DARK.a(0.60f), DARK.a(0.42f), DARK.a(0.16f)), floatArrayOf(0f, 0.82f, 1f), Shader.TileMode.CLAMP); c.drawCircle(p.cx, p.cy, R, fill)
        rim.strokeWidth = 1.5f * d; rim.alpha = 255; rim.shader = LinearGradient(0f, p.cy - R, 0f, p.cy + R, intArrayOf(Color.WHITE.a(0.30f), Color.WHITE.a(0.62f)), null, Shader.TileMode.CLAMP); c.drawCircle(p.cx, p.cy, R - d, rim)
        val k = R * 0.56f; val x = p.cx + p.dx * R * 0.46f; val y = p.cy + p.dy * R * 0.46f; val r = RectF(x - k, y - k, x + k, y + k)
        glass(c, r, k, BLUE, p.glow * 0.8f)
        rim.shader = null; rim.strokeWidth = 1.2f * d; rim.color = Color.WHITE.a(0.30f); c.drawCircle(x, y, k * 0.62f, rim)
    }

    private fun tool(c: Canvas, t: PlacedQuick) { val on = t.on || t.q in lit; glass(c, t.r, t.r.width() / 2, PINK, if (on) 1f else 0f, 0.85f); icon(c, t.q, t.r, Color.WHITE) }

    private fun icon(c: Canvas, k: Quick, r: RectF, w: Int) {
        val x = r.centerX(); val y = r.centerY(); val q = r.width() * 0.17f; fill.shader = null; fill.color = w.a(1f)
        when (k) {
            Quick.MENU -> { val h = q * 0.30f; for (i in -1..1) c.drawRoundRect(x - q * 1.1f, y + i * q * 0.85f - h / 2, x + q * 1.1f, y + i * q * 0.85f + h / 2, h, h, fill) }
            Quick.FAST -> { for (s in 0..1) { c.save(); c.rotate(90f, x, y); arrow(c, x, y - q * (1.05f * s - 0.5f), q * 0.95f, w, 1f); c.restore() } }
            Quick.REWIND -> { for (s in 0..1) { c.save(); c.rotate(270f, x, y); arrow(c, x, y - q * (1.05f * s - 0.5f), q * 0.95f, w, 1f); c.restore() } }
            Quick.SWAP -> { rim.shader = null; rim.color = w.a(1f); rim.strokeWidth = 1.7f * d; c.drawRoundRect(x - q * 0.95f, y - q * 1.15f, x + q * 0.95f, y - q * 0.12f, 2 * d, 2 * d, rim); c.drawRoundRect(x - q * 0.95f, y + q * 0.12f, x + q * 0.95f, y + q * 1.15f, 2 * d, 2 * d, fill) }
        }
    }

    private fun blend(a: Int, b: Int, k: Float) = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * k).roundToInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * k).roundToInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).roundToInt())

    companion object {
        private val U0 = Pad.bit(Pad.UP); private val D0 = Pad.bit(Pad.DOWN); private val L0 = Pad.bit(Pad.LEFT); private val R0 = Pad.bit(Pad.RIGHT)
        private const val DARK = 0xFF0A0D18.toInt(); private const val BLUE = 0xFF6E8BFF.toInt(); private const val PINK = 0xFFFF5FD2.toInt()
        private val SIGNS = setOf("△", "○", "✕", "□", "▲", "▶", "▼", "◀")
    }
}
