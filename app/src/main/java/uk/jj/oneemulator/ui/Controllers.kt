package uk.jj.oneemulator.ui

import android.content.Intent
import android.hardware.input.InputManager
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Controller
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.emu.Input
import uk.jj.oneemulator.emu.Pad
import uk.jj.oneemulator.ui.theme.LocalSkin

/** Lets one page listen to controllers' buttons before anything else does. */
object Keys {
    var key: ((KeyEvent) -> Boolean)? = null
    var motion: ((MotionEvent) -> Boolean)? = null
}

/** Keeps something highlighted for a controller's cross: when what was highlighted has gone, the next press lights up the first thing on the page. */
object Steer {
    private val pages = ArrayList<() -> Boolean>()
    fun add(f: () -> Boolean) { pages += f }
    fun remove(f: () -> Boolean) { pages -= f }
    /** Called for every arrow press before anything else. True when it was used up lighting the first thing. */
    fun press(e: KeyEvent): Boolean = e.action == KeyEvent.ACTION_DOWN && e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER && pages.lastOrNull()?.invoke() == true
}

@Composable
fun Modifier.steered(vararg keys: Any?): Modifier {
    val first = remember { FocusRequester() }; val has = remember { booleanArrayOf(false) }; val mode = LocalInputModeManager.current
    DisposableEffect(Unit) { val f = { !has[0] && runCatching { first.requestFocus() }.isSuccess && has[0] }; Steer.add(f); onDispose { Steer.remove(f) } }
    // A new page: straight to its first thing, once it's arrived, if a controller is being used.
    LaunchedEffect(*keys) { delay(380); if (!has[0] && mode.inputMode == InputMode.Keyboard) runCatching { first.requestFocus() } }
    return focusRequester(first).onFocusChanged { has[0] = it.hasFocus }.focusGroup()
}

/** Which button does which job: worked out from a controller's own set-up and the usual ones. */
object Jobs {
    val all = listOf(Pad.B to R.string.job_bottom, Pad.A to R.string.job_right, Pad.Y to R.string.job_left, Pad.X to R.string.job_top, Pad.L to R.string.job_l, Pad.R to R.string.job_r, Pad.L2 to R.string.job_l2, Pad.R2 to R.string.job_r2,
        Pad.SELECT to R.string.job_select, Pad.START to R.string.job_start, Pad.L3 to R.string.job_l3, Pad.R3 to R.string.job_r3, Input.MENU to R.string.job_menu, Input.REWIND to R.string.job_rewind, Input.FAST to R.string.job_fast)
    private val usualCodes = (KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_MODE).toList()
    fun jobOf(c: Controller, code: Int): Int? = c.map[code]?.takeIf { it >= 0 } ?: if (code in c.map) null else Input.usual(code)
    /** The button that does [job], by its key number, or null when none does. */
    fun codeFor(c: Controller, job: Int): Int? = c.map.entries.firstOrNull { it.value == job }?.key ?: usualCodes.firstOrNull { it !in c.map && Input.usual(it) == job }
    /** Gives [job] to a button, and takes it from whichever had it. */
    fun give(c: Controller, job: Int, code: Int): Controller {
        val m = c.map.toMutableMap(); m.entries.filter { it.value == job }.forEach { m[it.key] = -1 }
        for (u in usualCodes) if (u !in m && Input.usual(u) == job) m[u] = -1
        m[code] = job
        // One that's back to its usual job needs no note of its own.
        return c.copy(map = m.filterNot { (k, v) -> Input.usual(k) == v })
    }
    private val names = mapOf(KeyEvent.KEYCODE_BUTTON_A to "A", KeyEvent.KEYCODE_BUTTON_B to "B", KeyEvent.KEYCODE_BUTTON_C to "C", KeyEvent.KEYCODE_BUTTON_X to "X", KeyEvent.KEYCODE_BUTTON_Y to "Y", KeyEvent.KEYCODE_BUTTON_Z to "Z", KeyEvent.KEYCODE_BUTTON_L1 to "L1", KeyEvent.KEYCODE_BUTTON_R1 to "R1", KeyEvent.KEYCODE_BUTTON_L2 to "L2", KeyEvent.KEYCODE_BUTTON_R2 to "R2",
        KeyEvent.KEYCODE_BUTTON_THUMBL to "L3", KeyEvent.KEYCODE_BUTTON_THUMBR to "R3", KeyEvent.KEYCODE_BUTTON_START to "Start", KeyEvent.KEYCODE_BUTTON_SELECT to "Select", KeyEvent.KEYCODE_BUTTON_MODE to "Home")
    /** What's printed on the button, as near as Android can say. */
    fun name(code: Int): String = names[code] ?: KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("BUTTON_").replace('_', ' ')
}

/** A controller that's connected now. */
class Found(val id: Int, val name: String, val descriptor: String)
private fun connected() = Input.controllers().map { Found(it.id, it.name, it.descriptor) }

@Composable
fun ControllersPage(look: () -> List<Found> = ::connected) {
    val s = LocalSkin.current; val c = LocalContext.current; val p by Store.play.flow.collectAsState()
    var pads by remember { mutableStateOf(look()) }; var chosen by remember { mutableStateOf<String?>(null) }
    var down by remember { mutableStateOf(emptySet<Int>()) }; var asking by remember { mutableStateOf<Int?>(null) }
    val pad = pads.firstOrNull { it.descriptor == chosen } ?: pads.firstOrNull()
    fun change(d: Found, f: (Controller) -> Controller) = Store.play.update { it.copy(controllers = it.controllers + (d.descriptor to f(it.controllers[d.descriptor] ?: Controller(d.name)))) }

    DisposableEffect(Unit) {
        val im = c.getSystemService(InputManager::class.java)
        val l = object : InputManager.InputDeviceListener { override fun onInputDeviceAdded(id: Int) { pads = look() }; override fun onInputDeviceRemoved(id: Int) { pads = look(); down = emptySet() }; override fun onInputDeviceChanged(id: Int) { pads = look() } }
        im.registerInputDeviceListener(l, null)
        fun press(dev: InputDevice?, code: Int, on: Boolean) {
            val from = pads.firstOrNull { it.id == dev?.id }; if (from != null) chosen = from.descriptor
            val job = asking
            if (on && job != null && from != null) { change(from) { Jobs.give(it, job, code) }; asking = null } else down = if (on) down + code else down - code
        }
        Keys.key = { e -> if (KeyEvent.isGamepadButton(e.keyCode)) { if (e.repeatCount == 0) press(e.device, e.keyCode, e.action == KeyEvent.ACTION_DOWN); true } else false }
        // Triggers that only send how far they're pulled count as buttons once they're half way in.
        var pulled = 0
        Keys.motion = { e -> if (e.isFromSource(InputDevice.SOURCE_JOYSTICK)) { for ((bit, code, axes) in listOf(Triple(1, KeyEvent.KEYCODE_BUTTON_L2, listOf(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE)), Triple(2, KeyEvent.KEYCODE_BUTTON_R2, listOf(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS)))) { val on = axes.maxOf { e.getAxisValue(it) } > 0.5f; if (on != (pulled and bit != 0)) { pulled = pulled xor bit; press(e.device, code, on) } } }; false }
        onDispose { im.unregisterInputDeviceListener(l); Keys.key = null; Keys.motion = null }
    }

    Column(Modifier.fillMaxSize().background(s.bg).verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 720.dp)) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { BackButton(); Spacer(Modifier.width(14.dp)); Text(text(R.string.controllers), Modifier.semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineLarge) }
            if (pad == null) Card(Modifier.padding(top = 18.dp)) {
                Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.SportsEsports, null, Modifier.size(54.dp), tint = s.a1); Text(text(R.string.controllers_none), Modifier.padding(top = 12.dp), color = s.text, style = MaterialTheme.typography.headlineSmall)
                    Text(text(R.string.controllers_help), Modifier.padding(top = 8.dp, bottom = 18.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    QuietButton(text(R.string.controllers_open_bt), Icons.Rounded.Bluetooth) { runCatching { c.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
                }
            } else {
                val mine = p.controllers[pad.descriptor] ?: Controller(pad.name)
                Row(Modifier.padding(top = 18.dp, bottom = 12.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) { pads.forEach { d -> Chip(d.name, d.descriptor == pad.descriptor, dot = s.ok) { chosen = d.descriptor } } }
                Card { Toggle(text(R.string.controller_swap), text(R.string.controller_swap_sub), mine.swapped) { b -> change(pad) { it.copy(swapped = b) } } }
                Section(text(R.string.controller_jobs)); Text(text(R.string.controller_jobs_help), Modifier.padding(start = 4.dp, bottom = 12.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
                Card {
                    Jobs.all.forEachIndexed { i, (job, name) ->
                        if (i > 0) Line()
                        val code = Jobs.codeFor(mine, job); val lit = down.any { Jobs.jobOf(mine, it) == job }; val ask = asking == job
                        val bg by animateColorAsState(if (lit) s.a1.copy(alpha = 0.26f) else if (ask) s.a2.copy(alpha = 0.20f) else Color.Transparent, label = "lit")
                        Row(Modifier.fillMaxWidth().background(bg).press(scale = 0.99f) { asking = if (ask) null else job }.heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(text(name), Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.titleMedium)
                            Text(if (ask) text(R.string.controller_press) else code?.let(Jobs::name) ?: text(R.string.controller_none), Modifier.clip(if (ask) RoundedCornerShape(12.dp) else CircleShape).background(if (ask) Color.Transparent else s.cardHi).border(1.dp, if (ask) Color.Transparent else s.line, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp), color = if (ask) s.a2 else if (code == null) s.faint else s.text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Text(text(R.string.triggers_note), Modifier.padding(start = 4.dp, top = 12.dp), color = s.muted, style = MaterialTheme.typography.bodySmall)
                if (mine.map.isNotEmpty()) QuietButton(text(R.string.controller_reset), Icons.Rounded.Replay, Modifier.padding(top = 16.dp).fillMaxWidth()) { change(pad) { it.copy(map = emptyMap()) } }
            }
            Spacer(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp))
        }
    }
}
