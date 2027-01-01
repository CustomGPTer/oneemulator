package uk.jj.oneemulator.emu

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.InputDevice
import kotlin.math.abs
import kotlin.math.max

/** Games that shake: felt in the controller that's steering, or in the phone when it's the touch pad. */
class Shake(c: Context, private val input: Input) {
    @Suppress("DEPRECATION") private val phone = (c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).takeIf { it.hasVibrator() }
    private val levels = phone?.hasAmplitudeControl() == true
    @Suppress("DEPRECATION") private val game = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build()
    /** 0 to 1. */
    var strength = 0.8f; set(v) { field = v; if (v <= 0f) stop() }
    private val now = IntArray(4); private val at = LongArray(4)

    /** Called every frame while a game is being played. */
    fun beat(time: Long) { for (p in 0..3) feel(p, if (strength > 0) Native.rumble(p) else 0, time) }

    private fun feel(p: Int, v: Int, time: Long) {
        val strong = ((v shr 8 and 255) * strength).toInt(); val weak = ((v and 255) * strength).toInt(); val key = strong shl 8 or weak; val was = now[p]
        if (key == 0) { if (was != 0) { now[p] = 0; off(p) }; return }
        // A steady shake is left alone; it's only set going again when it changes, or before it would run out.
        if (was != 0 && abs((was shr 8) - strong) < 24 && abs((was and 255) - weak) < 24 && time - at[p] < 900) return
        now[p] = key; at[p] = time
        val dev = input.deviceFor(p); if (dev != null) pad(dev, strong, weak) else if (p == 0) body(strong, weak)
    }

    private fun body(strong: Int, weak: Int) {
        val v = phone ?: return; val a = max(strong, weak * 3 / 5).coerceIn(1, 255)
        // Without levels, a weaker shake is made of short pulses.
        val e = if (levels) VibrationEffect.createOneShot(1000, a) else if (a > 150) VibrationEffect.createOneShot(1000, VibrationEffect.DEFAULT_AMPLITUDE) else { val on = (4 + a / 8).toLong(); VibrationEffect.createWaveform(LongArray(72) { if (it == 0) 0L else if (it % 2 == 0) 26 - on else on }, -1) }
        @Suppress("DEPRECATION") runCatching { v.vibrate(e, game) }
    }

    private fun pad(d: InputDevice, strong: Int, weak: Int) = runCatching {
        if (Build.VERSION.SDK_INT >= 31) {
            val m = d.vibratorManager; val ids = m.vibratorIds; if (ids.isEmpty()) return@runCatching
            val c = CombinedVibration.startParallel(); var any = false
            // Two motors: the heavy one first, as every controller has them.
            ids.forEachIndexed { i, id -> val a = (if (ids.size == 1) max(strong, weak) else if (i == 0) strong else weak).coerceIn(0, 255); if (a > 0) { c.addVibrator(id, VibrationEffect.createOneShot(1000, a)); any = true } }
            if (any) m.vibrate(c.combine()) else m.cancel()
        } else @Suppress("DEPRECATION") d.vibrator.takeIf { it.hasVibrator() }?.vibrate(VibrationEffect.createOneShot(1000, max(strong, weak).coerceIn(1, 255)))
    }

    private fun off(p: Int) { runCatching {
        val d = input.deviceFor(p)
        if (d != null) { if (Build.VERSION.SDK_INT >= 31) d.vibratorManager.cancel() else @Suppress("DEPRECATION") d.vibrator.cancel() } else if (p == 0) phone?.cancel()
    } }
    /** A light double tap from the phone, for something won. */
    fun nudge() { runCatching { phone?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 30, 70, 45), -1)) } }
    fun stop() { for (p in 0..3) if (now[p] != 0) { now[p] = 0; off(p) } }
}
