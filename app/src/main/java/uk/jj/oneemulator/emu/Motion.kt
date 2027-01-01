package uk.jj.oneemulator.emu

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import uk.jj.oneemulator.core.Tilt
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2

/**
 * Leaning the phone. For most games it turns into the stick or the cross; for the few whose cartridges had a sensor of
 * their own (tilting, twisting or sunlight), the phone's real readings go straight to the game.
 */
class Motion(c: Context, private val hasStick: Boolean, private val turned: () -> Int) : SensorEventListener {
    private val sm = c.getSystemService(SensorManager::class.java)
    private val gravity = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE); private val light = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
    val canTilt get() = gravity != null
    val hasLight get() = light != null

    var tilt = Tilt.OFF; set(v) { if (field != v) { field = v; level = null; if (v == Tilt.OFF) still() ; if (on) start() } }
    /** How far to lean for full lock, in degrees. */
    var reach = 30f
    /** What the game itself asked for: 1 leaning, 2 turning, 4 light. */
    private var asked = 0; private var on = false; private var listening = 0

    /** Where it goes: a stick, -1 to 1 each way, or the cross. */
    var stick: ((Float, Float) -> Unit)? = null
    var cross: ((Int) -> Unit)? = null

    fun resume() { on = true; level = null; start() }
    fun pause() { on = false; sm?.unregisterListener(this); listening = 0; still() }
    /** Looks at what the game wants now and then: some only ask once they've started. */
    fun check() { val a = Native.sensors(); if (a != asked) { asked = a; if (on) start() } }

    private fun start() {
        val want = (if (tilt != Tilt.OFF || asked and 1 != 0) 1 else 0) or (asked and 6); if (want == listening) return
        sm?.unregisterListener(this); listening = want
        if (want and 1 != 0) gravity?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        if (want and 2 != 0) gyro?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        if (want and 4 != 0) light?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    private fun still() { stick?.invoke(0f, 0f); if (ways != 0) { ways = 0; cross?.invoke(0) }; dutyX = 0f; dutyY = 0f }

    /** How the phone was held when play began: leaning forwards and back is measured from there. */
    private var level: Float? = null
    private var dutyX = 0f; private var dutyY = 0f; private var ways = 0

    override fun onSensorChanged(e: SensorEvent) {
        // The sensors' sides are the phone's; the game's are the screen's, whichever way round that is now.
        var x = e.values[0]; var y = e.values.getOrElse(1) { 0f }; val z = e.values.getOrElse(2) { 0f }
        when (turned()) { Surface.ROTATION_90 -> { val t = x; x = -y; y = t }; Surface.ROTATION_180 -> { x = -x; y = -y }; Surface.ROTATION_270 -> { val t = x; x = y; y = -t } }
        when (e.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> { Native.sense(3, x); Native.sense(4, y); Native.sense(5, z) }
            Sensor.TYPE_LIGHT -> Native.sense(6, e.values[0])
            else -> {
                val g = SensorManager.GRAVITY_EARTH; if (asked and 1 != 0) { Native.sense(0, x / g); Native.sense(1, y / g); Native.sense(2, z / g) }
                if (tilt != Tilt.OFF) { val (a, b) = lean(x / g, y / g, z / g, reach, tilt, level ?: pitch(y, z).also { level = it }); if (hasStick) stick?.invoke(a, b) else steer(a, b) }
            }
        }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    /**
     * A cross is only on or off, so a gentle lean taps it and a full one holds it: a car in a game made for a cross can
     * then be steered as gently as with a wheel.
     */
    private fun steer(x: Float, y: Float) {
        fun tap(v: Float, d: Float): Pair<Boolean, Float> { val k = abs(v); if (k < 0.16f) return false to 0f; if (k > 0.82f) return true to 0f; val n = d + 0.25f + 0.6f * k; return if (n >= 1f) true to n - 1f else false to n }
        val (px, dx) = tap(x, dutyX); val (py, dy) = tap(y, dutyY); dutyX = dx; dutyY = dy
        val w = (if (px) Pad.bit(if (x < 0) Pad.LEFT else Pad.RIGHT) else 0) or (if (py) Pad.bit(if (y < 0) Pad.UP else Pad.DOWN) else 0)
        if (w != ways) { ways = w; cross?.invoke(w) }
    }

    companion object {
        /** How far back the phone is leaning, in degrees: 0 flat on a table, 90 upright. */
        fun pitch(y: Float, z: Float) = Math.toDegrees(atan2(y, z).toDouble()).toFloat()

        /** The lean as a stick: right and down are positive. [level] is how it was held to begin with. */
        fun lean(x: Float, y: Float, z: Float, reach: Float, how: Tilt, level: Float): Pair<Float, Float> {
            fun out(deg: Float): Float { val k = (abs(deg) - 2f).coerceAtLeast(0f) / (reach - 2f).coerceAtLeast(1f); return if (deg < 0) -k.coerceAtMost(1f) else k.coerceAtMost(1f) }
            val side = out(-Math.toDegrees(asin(x.coerceIn(-1f, 1f)).toDouble()).toFloat())
            if (how != Tilt.LEAN) return side to 0f
            var d = pitch(y, z) - level; if (d > 180) d -= 360; if (d < -180) d += 360
            return side to out(d)
        }
    }
}
