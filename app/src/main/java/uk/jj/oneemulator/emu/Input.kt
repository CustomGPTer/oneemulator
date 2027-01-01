package uk.jj.oneemulator.emu

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import uk.jj.oneemulator.core.Controller
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The touch pad, controllers and keyboards to players. The touch pad is always player 1. The first controller joins it as
 * player 1; the next ones take the free players in turn. Android's face buttons follow the Xbox layout (A bottom); the RetroPad follows the
 * Super NES layout (B bottom), so they're swapped here so the bottom button is always the bottom button.
 */
class Input(private val triggersFree: Boolean, private val computer: Boolean = false, private val setups: Map<String, Controller> = emptyMap(), private val hasStick: Boolean = true) {
    /** How many players the game takes (1 to 4). With one, every controller steers player 1. */
    @Volatile var limit = 4

    /** Where the buttons go: the game on this phone, or the phone the game is on. */
    interface Out { fun buttons(player: Int, mask: Int); fun axis(player: Int, axis: Int, value: Int) }
    var out: Out = object : Out { override fun buttons(player: Int, mask: Int) = Native.setButtons(player, mask); override fun axis(player: Int, axis: Int, value: Int) = Native.setAxis(player, axis, value) }

    enum class Action { MENU, REWIND_ON, REWIND_OFF, FF_ON, FF_OFF, FF_TOGGLE }

    /** A real controller was used, so the touch pad can get out of the way. */
    var onController: (() -> Unit)? = null

    private val ports = LinkedHashMap<Int, Int>()
    /** Each controller's own buttons, combined per player only when sent, so one can't cancel another's. */
    private val devMasks = HashMap<Int, Int>()
    private val devHats = HashMap<Int, Int>()
    private val devTrig = HashMap<Int, Int>()
    private val trigHeld = HashMap<Int, Int>()
    /** Which controllers are holding fast-forward (1) or rewind (2), so letting go or unplugging always ends it. */
    private val speedHeld = HashMap<Int, Int>()
    var onAction: ((Action) -> Unit)? = null
    /** A controller took a player: the player number it steers (1 to 4). */
    var onPlayers: ((Int) -> Unit)? = null
    /** A controller arrived when every player was already taken (told once per controller). */
    var onFull: (() -> Unit)? = null
    private val refused = HashSet<Int>()
    /** While the pause menu is up nothing reaches the game. */
    @Volatile var suspended = false

    private val padCache = HashMap<Int, Boolean>()

    /** Controllers get players; keyboards and the touch pad always steer player 1 without taking a place. */
    private fun isPad(deviceId: Int): Boolean = deviceId != TOUCH && deviceId != LEAN && padCache.getOrPut(deviceId) {
        val src = InputDevice.getDevice(deviceId)?.sources ?: 0
        src and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD || src and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
    }

    /** The player a controller steers, or -1 when every player is taken (its input is then ignored, never given to player 1). */
    @Synchronized fun portFor(deviceId: Int): Int {
        ports[deviceId]?.let { return it }
        if (!isPad(deviceId)) return 0
        if (limit == 1) { val first = ports.isEmpty(); ports[deviceId] = 0; if (first) onPlayers?.invoke(1); return 0 }
        val p = (0 until limit).firstOrNull { it !in ports.values }
        if (p == null) { if (refused.add(deviceId)) onFull?.invoke(); return -1 }
        refused.remove(deviceId)
        ports[deviceId] = p; onPlayers?.invoke(p + 1)
        return p
    }

    /** The players that controllers have here (the touch pad's player 1 isn't counted). */
    @Synchronized fun taken(): Set<Int> = ports.values.toSet()
    /** Another phone's buttons and sticks, steering a player of its own. Null when that phone has gone. */
    @Synchronized fun remote(player: Int, mask: Int?, axes: IntArray) {
        val id = REMOTE + player
        if (mask == null) { devMasks.remove(id); ports.remove(id); push(player); for (a in 0..3) out.axis(player, a, 0); return }
        ports[id] = player; if (suspended) return
        devMasks[id] = mask; push(player); for (a in 0..3) out.axis(player, a, axes[a])
    }

    /** The player a controller already steers, without giving it one (-1 if none yet). */
    @Synchronized private fun existingPort(deviceId: Int): Int = ports[deviceId] ?: if (!isPad(deviceId)) 0 else -1

    /** The touch pad's buttons, and its sticks (0 left, 1 right). */
    @Synchronized fun touch(mask: Int) { if (suspended) return; lastUsed[0] = TOUCH; devMasks[TOUCH] = mask; push(0) }
    /** The cross as the phone's lean presses it. */
    @Synchronized fun lean(mask: Int) { if (suspended) return; devMasks[LEAN] = mask; push(0) }
    @Synchronized fun touchStick(which: Int, x: Int, y: Int) { if (suspended) return; out.axis(0, which * 2, x.coerceIn(-32767, 32767)); out.axis(0, which * 2 + 1, y.coerceIn(-32767, 32767)) }

    /** A controller went away: let go of its buttons and anything it held (rewind, fast-forward) and free its player. */
    @Synchronized fun forget(deviceId: Int) {
        refused.remove(deviceId); padCache.remove(deviceId)
        releaseSpeed(deviceId)
        devMasks.remove(deviceId); devHats.remove(deviceId); devTrig.remove(deviceId); trigHeld.remove(deviceId)
        val p = ports.remove(deviceId) ?: return
        push(p); for (a in 0..3) out.axis(p, a, 0)
    }

    /** Fast-forward or rewind from one controller: on when it presses, off when it lets go (or disappears). */
    private fun speed(deviceId: Int, bit: Int, down: Boolean) {
        val held = speedHeld[deviceId] ?: 0
        if (down && held and bit == 0) { speedHeld[deviceId] = held or bit; onAction?.invoke(if (bit == 1) Action.FF_ON else Action.REWIND_ON) }
        if (!down && held and bit != 0) { speedHeld[deviceId] = held and bit.inv(); onAction?.invoke(if (bit == 1) Action.FF_OFF else Action.REWIND_OFF) }
    }
    private fun releaseSpeed(deviceId: Int) { speed(deviceId, 1, false); speed(deviceId, 2, false); speedHeld.remove(deviceId) }

    /** What one of a controller's buttons does: the player's own choice for that controller, else the usual. */
    private fun job(d: InputDevice?, code: Int): Int? {
        val s = d?.let { setups[it.descriptor] } ?: return usual(code)
        s.map[code]?.let { return it.takeIf { j -> j >= 0 } }
        return usual(if (s.swapped) swap(code) else code)
    }

    /** Typing keyboards go to the Spectrum, Amiga and Commodore 64 as keyboards. */
    private fun keyboard(e: KeyEvent): Boolean {
        if (!computer) return false
        val d = e.device ?: return false
        if (d.keyboardType != InputDevice.KEYBOARD_TYPE_ALPHABETIC || d.isVirtual) return false
        val code = e.keyCode
        val rk = when (code) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 97 + (code - KeyEvent.KEYCODE_A)
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> 48 + (code - KeyEvent.KEYCODE_0)
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F10 -> 282 + (code - KeyEvent.KEYCODE_F1)
            KeyEvent.KEYCODE_SPACE -> 32; KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 13; KeyEvent.KEYCODE_DEL -> 8; KeyEvent.KEYCODE_TAB -> 9
            KeyEvent.KEYCODE_SHIFT_LEFT -> 304; KeyEvent.KEYCODE_SHIFT_RIGHT -> 303; KeyEvent.KEYCODE_CTRL_LEFT -> 306; KeyEvent.KEYCODE_CTRL_RIGHT -> 305
            KeyEvent.KEYCODE_ALT_LEFT -> 308; KeyEvent.KEYCODE_ALT_RIGHT -> 307
            KeyEvent.KEYCODE_DPAD_UP -> 273; KeyEvent.KEYCODE_DPAD_DOWN -> 274; KeyEvent.KEYCODE_DPAD_RIGHT -> 275; KeyEvent.KEYCODE_DPAD_LEFT -> 276
            KeyEvent.KEYCODE_COMMA -> 44; KeyEvent.KEYCODE_PERIOD -> 46; KeyEvent.KEYCODE_MINUS -> 45; KeyEvent.KEYCODE_EQUALS -> 61; KeyEvent.KEYCODE_SLASH -> 47
            KeyEvent.KEYCODE_SEMICOLON -> 59; KeyEvent.KEYCODE_APOSTROPHE -> 39; KeyEvent.KEYCODE_LEFT_BRACKET -> 91; KeyEvent.KEYCODE_RIGHT_BRACKET -> 93
            KeyEvent.KEYCODE_BACKSLASH -> 92; KeyEvent.KEYCODE_GRAVE -> 96
            else -> return false
        }
        val ch = e.unicodeChar.takeIf { it > 0 } ?: 0
        var mods = 0
        if (e.isShiftPressed) mods = mods or 1; if (e.isCtrlPressed) mods = mods or 2; if (e.isAltPressed) mods = mods or 4
        Native.key(e.action == KeyEvent.ACTION_DOWN, rk, ch, mods)
        return true
    }

    /** Returns true when the key was used. */
    @Synchronized fun key(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        if (e.keyCode != KeyEvent.KEYCODE_ESCAPE && keyboard(e)) return true
        val id = e.deviceId
        // A button with no job is still a controller's button: left to Android it would turn into Back.
        val job = job(e.device, e.keyCode) ?: return isPad(id) && KeyEvent.isGamepadButton(e.keyCode)
        when (job) {
            MENU -> { if (!down && !e.isCanceled) onAction?.invoke(Action.MENU); return true }
            FAST -> { if (e.repeatCount == 0) speed(id, 1, down); return true }
            REWIND -> { if (e.repeatCount == 0) speed(id, 2, down); return true }
        }
        if (e.repeatCount > 0) return true
        val p = portFor(id); if (p < 0) return true
        used(id, p, down)
        // Where a game has no use for the triggers they rewind and fast-forward, and in games that do, pressing the right stick does.
        val own = e.device?.let { setups[it.descriptor]?.map?.containsKey(e.keyCode) } == true
        if (triggersFree && !own && (job == Pad.L2 || job == Pad.R2)) { speed(id, if (job == Pad.L2) 2 else 1, down); return true }
        if (!triggersFree && !own && job == Pad.R3) { if (down) onAction?.invoke(Action.FF_TOGGLE); return true }
        var m = devMasks[id] ?: 0
        m = if (down) m or (1 shl job) else m and (1 shl job).inv()
        // Select and Start together open the menu, for controllers without a button for it.
        val both = (1 shl Pad.SELECT) or (1 shl Pad.START)
        if (down && m and both == both) { devMasks[id] = m and both.inv(); push(p); onAction?.invoke(Action.MENU); return true }
        devMasks[id] = m
        push(p)
        return true
    }

    /** Which controller each player used last, so a shake is felt in the right hands. */
    private val lastUsed = IntArray(4) { TOUCH }
    private fun used(id: Int, p: Int, down: Boolean) { if (p in 0..3) lastUsed[p] = id; if (down && isPad(id)) onController?.invoke() }
    @Synchronized fun deviceFor(p: Int): InputDevice? = lastUsed[p].takeIf { it != TOUCH && isPad(it) }?.let { InputDevice.getDevice(it) }
    /** Whether a controller is being used by a player. */
    @Synchronized fun plays(id: Int) = id in ports

    @Synchronized fun motion(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK || e.action != MotionEvent.ACTION_MOVE) return false
        fun axis(a: Int): Float { val v = e.getAxisValue(a); return if (abs(v) < 0.12f) 0f else v }
        val id = e.deviceId
        // A pad resting or drifting doesn't take a player: only a deliberate push past the dead zone does.
        var p = existingPort(id)
        if (p < 0) {
            val deliberate = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ).any { abs(axis(it)) > 0.5f } ||
                abs(e.getAxisValue(MotionEvent.AXIS_HAT_X)) > 0.5f || abs(e.getAxisValue(MotionEvent.AXIS_HAT_Y)) > 0.5f ||
                maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_RTRIGGER)) > 0.5f
            if (!deliberate) return true
            p = portFor(id)
            if (p >= 0) used(id, p, true)
        }
        if (p < 0) return true
        if (p in 0..3 && lastUsed[p] != id && maxOf(abs(axis(MotionEvent.AXIS_X)), abs(axis(MotionEvent.AXIS_Y)), abs(e.getAxisValue(MotionEvent.AXIS_HAT_X)), abs(e.getAxisValue(MotionEvent.AXIS_HAT_Y))) > 0.5f) used(id, p, true)
        fun s(v: Float) = (v * 32767f).roundToInt().coerceIn(-32768, 32767)
        out.axis(p, 0, s(axis(MotionEvent.AXIS_X))); out.axis(p, 1, s(axis(MotionEvent.AXIS_Y)))
        out.axis(p, 2, s(axis(MotionEvent.AXIS_Z))); out.axis(p, 3, s(axis(MotionEvent.AXIS_RZ)))
        // Hat switch = d-pad on many pads.
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        var h = 0
        if (hx < -0.5f) h = h or (1 shl Pad.LEFT); if (hx > 0.5f) h = h or (1 shl Pad.RIGHT)
        if (hy < -0.5f) h = h or (1 shl Pad.UP); if (hy > 0.5f) h = h or (1 shl Pad.DOWN)
        // On a machine without a stick, the controller's own works as the cross.
        if (!hasStick) { val x = e.getAxisValue(MotionEvent.AXIS_X); val y = e.getAxisValue(MotionEvent.AXIS_Y); if (x < -0.45f) h = h or (1 shl Pad.LEFT); if (x > 0.45f) h = h or (1 shl Pad.RIGHT); if (y < -0.45f) h = h or (1 shl Pad.UP); if (y > 0.45f) h = h or (1 shl Pad.DOWN) }
        devHats[id] = h
        // Analogue triggers.
        val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        var t = 0
        if (lt > 0.5f) t = t or (1 shl Pad.L2); if (rt > 0.5f) t = t or (1 shl Pad.R2)
        // Edges are found against the triggers' real state, so letting go always ends whatever they do.
        val was = trigHeld[id] ?: 0; trigHeld[id] = t; var held = 0
        for ((bit, code) in listOf(Pad.L2 to KeyEvent.KEYCODE_BUTTON_L2, Pad.R2 to KeyEvent.KEYCODE_BUTTON_R2)) {
            val on = t and (1 shl bit) != 0; val before = was and (1 shl bit) != 0; val own = setups[e.device?.descriptor]?.map?.containsKey(code) == true; val job = job(e.device, code) ?: continue
            when {
                job == FAST || triggersFree && !own && job == Pad.R2 -> if (on != before) speed(id, 1, on)
                job == REWIND || triggersFree && !own && job == Pad.L2 -> if (on != before) speed(id, 2, on)
                job == MENU -> if (before && !on) onAction?.invoke(Action.MENU)
                on -> held = held or (1 shl job)
            }
        }
        devTrig[id] = held
        push(p)
        return true
    }

    /** A player's buttons: every controller steering that player, combined. */
    private fun push(p: Int) {
        var m = 0
        for (id in (devMasks.keys + devHats.keys + devTrig.keys)) if (existingPortNoClaim(id) == p) m = m or (devMasks[id] ?: 0) or (devHats[id] ?: 0) or (devTrig[id] ?: 0)
        out.buttons(p, m)
    }
    private fun existingPortNoClaim(id: Int): Int = ports[id] ?: if (!isPad(id)) 0 else -1

    /**
     * Lets go of everything on every player: buttons, sticks, typing keys, and any rewind or fast-forward still held
     * (pause menu, Home, screen off), so nothing is still held or turning when the game carries on.
     */
    @Synchronized fun releaseAll() {
        for (id in speedHeld.keys.toList()) releaseSpeed(id)
        devMasks.clear(); devHats.clear(); devTrig.clear(); trigHeld.clear()
        for (p in 0..3) { out.buttons(p, 0); for (a in 0..3) out.axis(p, a, 0) }
        runCatching { Native.releaseKeys() }
    }

    companion object {
        private const val TOUCH = Int.MIN_VALUE
        private const val LEAN = Int.MIN_VALUE + 1
        private const val REMOTE = Int.MIN_VALUE + 10
        /** Jobs of the app's own that a controller's button can have, besides the machine's buttons (0 to 15). */
        const val MENU = 100; const val REWIND = 101; const val FAST = 102

        /** What each button does unless the player says otherwise: by its place, so the lowest of the four is always the lowest. */
        fun usual(code: Int): Int? = when (code) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Pad.B
            KeyEvent.KEYCODE_BUTTON_B -> Pad.A; KeyEvent.KEYCODE_BUTTON_X -> Pad.Y; KeyEvent.KEYCODE_BUTTON_Y -> Pad.X
            KeyEvent.KEYCODE_BUTTON_L1 -> Pad.L; KeyEvent.KEYCODE_BUTTON_R1 -> Pad.R; KeyEvent.KEYCODE_BUTTON_L2 -> Pad.L2; KeyEvent.KEYCODE_BUTTON_R2 -> Pad.R2
            KeyEvent.KEYCODE_BUTTON_THUMBL -> Pad.L3; KeyEvent.KEYCODE_BUTTON_THUMBR -> Pad.R3
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> Pad.START; KeyEvent.KEYCODE_BUTTON_SELECT -> Pad.SELECT
            KeyEvent.KEYCODE_DPAD_UP -> Pad.UP; KeyEvent.KEYCODE_DPAD_DOWN -> Pad.DOWN; KeyEvent.KEYCODE_DPAD_LEFT -> Pad.LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> Pad.RIGHT
            KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_ESCAPE -> MENU
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> FAST; KeyEvent.KEYCODE_MEDIA_REWIND -> REWIND
            else -> null
        }
        /** For controllers whose letters are the other way round (A on the right). */
        private fun swap(code: Int): Int = when (code) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B; KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y; KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
            else -> code
        }

        /** The controllers connected now: real ones, not the pretend ones some phones make for their own buttons. */
        fun controllers(): List<InputDevice> = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.filter { d -> !d.isVirtual && d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD && d.hasKeys(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B).all { it } }
    }
}
