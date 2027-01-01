package uk.jj.oneemulator.emu

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Colours lighter, darker and mixed. */
internal object Tone {
    fun mix(a: Int, b: Int, k: Float): Int { val q = k.coerceIn(0f, 1f); return Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * q).roundToInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * q).roundToInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * q).roundToInt()) }
    fun up(c: Int, k: Float) = mix(c, Color.WHITE, k)
    fun down(c: Int, k: Float) = mix(c, Color.BLACK, k)
    fun bright(c: Int) = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
    fun a(c: Int, k: Float) = Color.argb((k * 255).roundToInt().coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
}

/**
 * The realistic pad: moulded plastic lit from above, set into the body of a handheld in the machine's own colours. All of
 * it is drawn here from nothing, and the body is a design of the app's own rather than a copy of any real one.
 */
internal class Plastic(private val d: Float, private val shell: Shell, private val ink: Paint) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val soft = HashMap<Int, BlurMaskFilter>()
    private fun fill(s: Shader?, c: Int = Color.BLACK) { p.maskFilter = null; p.color = c; p.shader = s; if (s != null) p.alpha = 255 }
    private fun shade(c: Canvas, c1: Int, blur: Float, draw: (Paint) -> Unit) { p.shader = null; p.color = c1; p.maskFilter = soft.getOrPut(max(1, blur.roundToInt())) { BlurMaskFilter(max(1f, blur), BlurMaskFilter.Blur.NORMAL) }; draw(p); p.maskFilter = null }
    private fun down(t: Float, b: Float, vararg c: Int) = LinearGradient(0f, t, 0f, b, c, null, Shader.TileMode.CLAMP)

    // ------------------------------------------------------------------ the body
    /** The body of the handheld as one picture, clear where the screen is. [hole] is the screen, or none for the lower half of an upright phone. */
    fun body(w: Int, h: Int, top: Float, picture: RectF?): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        if (picture == null) half(c, w.toFloat(), h.toFloat(), top) else grips(c, w.toFloat(), h.toFloat(), picture)
        return b
    }

    private fun skin(c: Canvas, shape: Path, r: RectF, side: Boolean) {
        val base = shell.body; val light = Tone.bright(base) > 0.5f
        fill(if (side) LinearGradient(r.left, 0f, r.right, 0f, intArrayOf(Tone.up(base, 0.05f), base, Tone.down(base, 0.10f)), null, Shader.TileMode.CLAMP) else down(r.top, r.bottom, Tone.up(base, if (light) 0.16f else 0.10f), base, Tone.down(base, 0.16f))); c.drawPath(shape, p)
        // The finest speckle, so it looks moulded rather than painted.
        c.save(); c.clipPath(shape); fill(BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)); p.alpha = if (light) 26 else 34; c.drawRect(r, p); p.alpha = 255
        fill(RadialGradient(r.centerX(), r.top - r.height() * 0.1f, max(r.width(), r.height()) * 0.8f, intArrayOf(Tone.a(Color.WHITE, if (light) 0.22f else 0.10f), 0), null, Shader.TileMode.CLAMP)); c.drawRect(r, p); c.restore()
    }

    private fun half(c: Canvas, w: Float, h: Float, top: Float) {
        val dip = 9 * d; val e = 26 * d
        val shape = Path().apply { moveTo(0f, top + dip); quadTo(0f, top, e, top); lineTo(w - e, top); quadTo(w, top, w, top + dip); lineTo(w, h); lineTo(0f, h); close() }
        shade(c, Tone.a(Color.BLACK, 0.75f), 9 * d) { c.drawRect(0f, top - 1 * d, w, top + 20 * d, it) }
        skin(c, shape, RectF(0f, top, w, h), false)
        // The moulded lip the light catches, then a line of the machine's trim.
        c.save(); c.clipPath(shape); line.shader = null; line.strokeWidth = 3 * d; line.color = Tone.a(Color.WHITE, if (Tone.bright(shell.body) > 0.5f) 0.75f else 0.26f); val lip = Path().apply { moveTo(0f, top + dip); quadTo(0f, top, e, top); lineTo(w - e, top); quadTo(w, top, w, top + dip) }; c.drawPath(lip, line); c.restore()
        if (shell.trim != 0) { line.strokeWidth = 2 * d; line.color = Tone.a(shell.trim, 0.9f); val y = top + 50 * d; c.drawLine(18 * d, y, w * 0.26f, y, line); c.drawLine(w * 0.74f, y, w - 18 * d, y, line); line.color = Tone.a(Color.BLACK, 0.22f); line.strokeWidth = d * 0.8f; c.drawLine(18 * d, y + 1.6f * d, w * 0.26f, y + 1.6f * d, line); c.drawLine(w * 0.74f, y + 1.6f * d, w - 18 * d, y + 1.6f * d, line) }
        speaker(c, w - 62 * d, h - 40 * d)
    }

    private fun speaker(c: Canvas, x: Float, y: Float) { for (i in 0..4) { val a = x + i * 8 * d; c.save(); c.rotate(-24f, a, y); val r = RectF(a - 1.7f * d, y - 12 * d, a + 1.7f * d, y + 12 * d); fill(null, Tone.down(shell.body, 0.55f)); c.drawRoundRect(r, 2 * d, 2 * d, p); line.shader = null; line.strokeWidth = 0.8f * d; line.color = Tone.a(Color.WHITE, 0.22f); c.drawLine(r.right + 0.4f * d, r.top + 2 * d, r.right + 0.4f * d, r.bottom - 1 * d, line); c.restore() } }

    /** Sideways: a grip each side of the picture, as wide as there's room for. */
    private fun grips(c: Canvas, w: Float, h: Float, pic: RectF) {
        for (left in listOf(true, false)) {
            val edge = if (left) pic.left - 3 * d else pic.right + 3 * d; val room = if (left) edge else w - edge; if (room < 46 * d) continue
            val r = if (left) RectF(0f, 0f, edge, h) else RectF(edge, 0f, w, h); val q = 16 * d
            val shape = Path().apply { addRoundRect(r, if (left) floatArrayOf(0f, 0f, q, q, q, q, 0f, 0f) else floatArrayOf(q, q, 0f, 0f, 0f, 0f, q, q), Path.Direction.CW) }
            shade(c, Tone.a(Color.BLACK, 0.8f), 7 * d) { c.drawRoundRect(RectF(r).apply { inset(-1 * d, 0f) }, q, q, it) }
            skin(c, shape, r, true)
            line.shader = null; line.strokeWidth = 1.6f * d; line.color = Tone.a(Color.WHITE, if (Tone.bright(shell.body) > 0.5f) 0.6f else 0.2f); c.save(); c.clipPath(shape); c.drawPath(shape, line); c.restore()
        }
    }

    // ------------------------------------------------------------------ the buttons
    /** The hollow a button sits in. */
    private fun well(c: Canvas, r: RectF, q: Float) {
        val o = RectF(r).apply { inset(-3.4f * d, -3.4f * d) }; fill(down(o.top, o.bottom, Tone.down(shell.body, 0.62f), Tone.down(shell.body, 0.30f))); c.drawRoundRect(o, q + 3.4f * d, q + 3.4f * d, p)
        line.strokeWidth = 1.1f * d; line.shader = down(o.top, o.bottom, Tone.a(Color.BLACK, 0.35f), Tone.a(Color.WHITE, if (Tone.bright(shell.body) > 0.5f) 0.85f else 0.24f)); c.drawRoundRect(o, q + 3.4f * d, q + 3.4f * d, line); line.shader = null
    }

    /** A moulded cap: domed, glossy, and sinking when it's pressed. Returns where its face is now. */
    private fun cap(c: Canvas, r: RectF, q: Float, colour: Int, g: Float, gloss: Float = 1f): RectF {
        val sink = 2.2f * d * g; val f = RectF(r).apply { offset(0f, sink - 1.2f * d); inset(0.6f * d * g, 0.6f * d * g) }
        shade(c, Tone.a(Color.BLACK, 0.55f - 0.25f * g), (3.2f - 1.8f * g) * d) { c.drawRoundRect(RectF(f).apply { offset(0f, (3.4f - 2.2f * g) * d) }, q, q, it) }
        val k = Tone.down(colour, 0.12f * g)
        fill(null, Tone.down(k, 0.45f)); c.drawRoundRect(RectF(f).apply { offset(0f, 1.6f * d * (1 - g)) }, q, q, p) // the cap's side
        fill(down(f.top, f.bottom, Tone.up(k, 0.26f), k, Tone.down(k, 0.24f))); c.drawRoundRect(f, q, q, p)
        val inner = RectF(f).apply { inset(f.height() * 0.07f, f.height() * 0.07f) }; val iq = max(1f, q - f.height() * 0.07f)
        fill(RadialGradient(inner.centerX(), inner.top + inner.height() * 0.28f, max(inner.width(), inner.height()) * 0.8f, intArrayOf(Tone.up(k, 0.20f), k, Tone.down(k, 0.18f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)); c.drawRoundRect(inner, iq, iq, p)
        val shine = RectF(inner.left + inner.width() * 0.14f, inner.top + inner.height() * 0.05f, inner.right - inner.width() * 0.14f, inner.top + inner.height() * 0.46f)
        fill(down(shine.top, shine.bottom, Tone.a(Color.WHITE, (0.46f - 0.22f * g) * gloss), Tone.a(Color.WHITE, 0f))); c.drawRoundRect(shine, shine.height() / 2, shine.height() / 2, p)
        return f
    }

    private fun print(c: Canvas, s: String, x: Float, y: Float, px: Float, on: Int, room: Float) {
        ink.shader = null; ink.textSize = px; val w = ink.measureText(s); if (w > room) ink.textSize = px * room / w; val b = y - (ink.ascent() + ink.descent()) / 2; val dark = Tone.bright(on) > 0.55f
        ink.color = Tone.a(if (dark) Color.WHITE else Color.BLACK, if (dark) 0.5f else 0.55f); c.drawText(s, x, b + 0.9f * d, ink)
        ink.color = if (dark) Tone.down(on, 0.78f) else Tone.up(on, 0.90f); c.drawText(s, x, b, ink)
    }

    private fun colour(k: Key) = if (shell.caps != 0 && k.tint != 0L && k.stick < 0) shell.caps else Tone.mix(k.tint.toInt(), 0xFF8A8D96.toInt(), 0.14f).let { Tone.down(it, 0.10f) }

    fun button(c: Canvas, r: RectF, k: Key, g: Float, sign: (Canvas, RectF, Int) -> Boolean) {
        val q = r.width() / 2; well(c, r, q); val col = colour(k); val f = cap(c, r, q, col, g)
        // Signs keep their own colours on dark caps, as they do on the real thing.
        if (!sign(c, f, if (Tone.bright(col) > 0.55f) Tone.down(col, 0.7f) else Tone.up(k.tint.toInt(), 0.12f))) print(c, k.label, f.centerX(), f.centerY(), f.height() * (if (k.label.length > 2) 0.24f else 0.40f), col, f.width() * 0.76f)
    }

    fun bar(c: Canvas, r: RectF, k: Key, g: Float) {
        val sh = k.kind == Kind.SHOULDER; val q = if (sh) r.height() * 0.34f else r.height() / 2; well(c, r, q)
        val col = if (sh) Tone.mix(shell.dark, shell.body, 0.12f) else shell.dark; val f = cap(c, r, q, col, g, if (sh) 0.8f else 0.45f); print(c, k.label, f.centerX(), f.centerY(), f.height() * (if (sh) 0.44f else 0.36f), col, f.width() * 0.8f)
    }

    fun cross(c: Canvas, r: RectF, x0: Boolean, way: Int, arrow: (Canvas, Float, Float, Float, Int) -> Unit) {
        val R = r.width() / 2; val cx = r.centerX(); val cy = r.centerY(); val t = R * 0.315f; val L = R * 0.90f; val q = R * 0.10f; val col = shell.dark
        fun has(b: Int) = way and Pad.bit(b) != 0
        // A shallow dish round it.
        fill(RadialGradient(cx, cy - R * 0.2f, R * 1.1f, intArrayOf(Tone.down(shell.body, 0.34f), Tone.down(shell.body, 0.16f), Tone.down(shell.body, 0.05f)), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)); c.drawCircle(cx, cy, R, p)
        line.strokeWidth = 1.2f * d; line.shader = down(cy - R, cy + R, Tone.a(Color.BLACK, 0.4f), Tone.a(Color.WHITE, if (Tone.bright(shell.body) > 0.5f) 0.8f else 0.2f)); c.drawCircle(cx, cy, R, line); line.shader = null
        val on = way != 0; val sx = (if (has(Pad.RIGHT)) 1.2f else if (has(Pad.LEFT)) -1.2f else 0f) * d; val sy = (if (has(Pad.DOWN)) 1.2f else if (has(Pad.UP)) -1.2f else 0f) * d
        fun plus(dx: Float, dy: Float, grow: Float = 0f) = Path().apply { addRoundRect(cx - t - grow + dx, cy - L - grow + dy, cx + t + grow + dx, cy + L + grow + dy, q, q, Path.Direction.CW); op(Path().apply { addRoundRect(cx - L - grow + dx, cy - t - grow + dy, cx + L + grow + dx, cy + t + grow + dy, q, q, Path.Direction.CW) }, Path.Op.UNION) }
        shade(c, Tone.a(Color.BLACK, 0.6f), 3.4f * d) { c.drawPath(plus(0f, 3.4f * d), it) }
        fill(null, Tone.down(col, 0.5f)); c.drawPath(plus(sx, sy + 1.6f * d), p)
        val top = plus(sx, sy); fill(LinearGradient(cx - L, cy - L, cx + L, cy + L, intArrayOf(Tone.up(col, 0.22f), col, Tone.down(col, 0.22f)), null, Shader.TileMode.CLAMP)); c.drawPath(top, p)
        c.save(); c.clipPath(top)
        // The pushed side falls into shade.
        if (on) { val lx = cx + (if (has(Pad.RIGHT)) L else if (has(Pad.LEFT)) -L else 0f); val ly = cy + (if (has(Pad.DOWN)) L else if (has(Pad.UP)) -L else 0f); fill(RadialGradient(lx, ly, L * 1.1f, intArrayOf(Tone.a(Color.BLACK, 0.5f), 0), null, Shader.TileMode.CLAMP)); c.drawCircle(lx, ly, L * 1.1f, p) }
        line.strokeWidth = 2 * d; line.shader = down(cy - L, cy + L, Tone.a(Color.WHITE, 0.42f), Tone.a(Color.WHITE, 0.05f)); c.drawPath(top, line); line.shader = null; c.restore()
        fill(RadialGradient(cx + sx, cy + sy, t * 0.9f, intArrayOf(Tone.down(col, 0.30f), Tone.down(col, 0.05f)), null, Shader.TileMode.CLAMP)); c.drawCircle(cx + sx, cy + sy, t * 0.68f, p)
        for (i in 0..3) { c.save(); c.rotate(i * 90f, cx + sx, cy + sy); arrow(c, cx + sx, cy + sy - L * 0.70f, R * 0.115f, if (Tone.bright(col) > 0.5f) Tone.down(col, 0.5f) else Tone.up(col, 0.42f)); c.restore() }
    }

    fun stick(c: Canvas, r: RectF, dx: Float, dy: Float, g: Float) {
        val R = r.width() / 2; val cx = r.centerX(); val cy = r.centerY(); val col = shell.dark
        fill(RadialGradient(cx, cy, R, intArrayOf(Tone.down(col, 0.75f), Tone.down(col, 0.62f), Tone.down(shell.body, 0.40f)), floatArrayOf(0f, 0.80f, 1f), Shader.TileMode.CLAMP)); c.drawCircle(cx, cy, R, p)
        line.strokeWidth = 2 * d; line.shader = down(cy - R, cy + R, Tone.a(Color.BLACK, 0.5f), Tone.a(Color.WHITE, if (Tone.bright(shell.body) > 0.5f) 0.9f else 0.28f)); c.drawCircle(cx, cy, R - d, line); line.shader = null
        val k = R * 0.60f; val x = cx + dx * R * 0.38f; val y = cy + dy * R * 0.38f - 1.5f * d
        shade(c, Tone.a(Color.BLACK, 0.6f), 5 * d) { c.drawCircle(x + dx * 3 * d, y + 5 * d, k, it) }
        fill(null, Tone.down(col, 0.55f)); c.drawCircle(x, y + 2 * d, k, p)
        fill(down(y - k, y + k, Tone.up(col, 0.24f), col, Tone.down(col, 0.25f))); c.drawCircle(x, y, k, p)
        // A dished top with a ring to grip.
        fill(down(y - k, y + k, Tone.down(col, 0.30f), Tone.up(col, 0.10f))); c.drawCircle(x, y, k * 0.74f, p)
        line.strokeWidth = 1.2f * d; line.color = Tone.a(Color.WHITE, 0.14f + 0.2f * g); c.drawCircle(x, y, k * 0.86f, line); line.color = Tone.a(Color.BLACK, 0.3f); c.drawCircle(x, y, k * 0.52f, line)
    }

    fun tool(c: Canvas, r: RectF, on: Boolean) { val q = r.width() / 2; val s = RectF(r).apply { inset(3 * d, 3 * d) }; well(c, s, q); cap(c, s, q, if (on) 0xFFE0409F.toInt() else shell.dark, if (on) 1f else 0f, 0.5f) }
    val icon: Int get() = if (Tone.bright(shell.dark) > 0.5f) Tone.down(shell.dark, 0.7f) else Color.WHITE

    private companion object {
        val grain: Bitmap by lazy { val n = 96; val r = java.util.Random(7); Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).apply { for (y in 0 until n) for (x in 0 until n) { val v = r.nextInt(256); setPixel(x, y, Color.argb(255, v, v, v)) } } }
    }
}
