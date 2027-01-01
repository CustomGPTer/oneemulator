package uk.jj.oneemulator.emu

import uk.jj.oneemulator.core.Twin
import kotlin.math.min

/** A box on the screen, in pixels. */
data class Box4(val l: Float, val t: Float, val r: Float, val b: Float) { val w get() = r - l; val h get() = b - t; fun has(x: Float, y: Float) = x >= l && x < r && y >= t && y < b }

/** Where a Nintendo DS's two screens go. The engine draws them as one picture, the top screen above the lower. */
object TwinLayout {
    class Pane(val top: Boolean, val at: Box4)
    private const val SHAPE = 256f / 192f

    fun panes(mode: Twin, a: Box4, gap: Float): List<Pane> {
        val wide = a.w > a.h
        fun fit(x: Box4): Box4 { val w = min(x.w, x.h * SHAPE); val h = w / SHAPE; val l = x.l + (x.w - w) / 2; val t = x.t + (x.h - h) / 2; return Box4(l, t, l + w, t + h) }
        if (mode == Twin.TOP || mode == Twin.BOTTOM) return listOf(Pane(mode == Twin.TOP, fit(a)))
        // The share of the length each takes: the same for both, or a big one and a small one.
        val small = 0.5f
        val (k1, k2) = when (mode) { Twin.BIG_TOP -> 1f to small; Twin.BIG_BOTTOM -> small to 1f; else -> 1f to 1f }
        return if (wide) {
            val h = min(a.h, (a.w - gap) / (SHAPE * (k1 + k2))); val w1 = h * k1 * SHAPE; val w2 = h * k2 * SHAPE; val x = a.l + (a.w - w1 - gap - w2) / 2; val y = a.t + (a.h - h) / 2
            // A small screen sits level with the top of the big one, clear of the buttons below it.
            listOf(Pane(true, Box4(x, y, x + w1, y + h * k1)), Pane(false, Box4(x + w1 + gap, y, x + w1 + gap + w2, y + h * k2)))
        } else {
            val w = min(a.w, (a.h - gap) * SHAPE / (k1 + k2)); val h1 = w * k1 / SHAPE; val h2 = w * k2 / SHAPE; val y = a.t + (a.h - h1 - gap - h2) / 2; val m = (a.l + a.r) / 2
            listOf(Pane(true, Box4(m - w * k1 / 2, y, m + w * k1 / 2, y + h1)), Pane(false, Box4(m - w * k2 / 2, y + h1 + gap, m + w * k2 / 2, y + h1 + gap + h2)))
        }
    }

    /** For [Native.area]: each piece of the picture (0 to 1) and where it goes. */
    fun numbers(p: List<Pane>): FloatArray = p.flatMap { listOf(0f, if (it.top) 0f else 0.5f, 1f, if (it.top) 0.5f else 1f, it.at.l, it.at.t, it.at.r, it.at.b) }.toFloatArray()

    /** A finger on the lower screen, as a place in the engine's whole picture; null when it's not on it. [hold] keeps a finger that has slid off its edge. */
    fun touch(p: List<Pane>, x: Float, y: Float, hold: Boolean): Pair<Float, Float>? {
        val low = p.firstOrNull { !it.top }?.at ?: return null
        if (!hold && !low.has(x, y)) return null
        return ((x - low.l) / low.w).coerceIn(0f, 0.9999f) to 0.5f + ((y - low.t) / low.h).coerceIn(0f, 0.9999f) / 2
    }

    /** What the swap button moves on to. */
    fun next(t: Twin): Twin = when (t) { Twin.BOTH -> Twin.BIG_TOP; Twin.BIG_TOP -> Twin.BIG_BOTTOM; Twin.BIG_BOTTOM -> Twin.BOTH; Twin.TOP -> Twin.BOTTOM; Twin.BOTTOM -> Twin.TOP }
}
