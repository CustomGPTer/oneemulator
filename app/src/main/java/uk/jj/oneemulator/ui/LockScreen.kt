package uk.jj.oneemulator.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Lock
import uk.jj.oneemulator.ui.theme.LocalSkin
import uk.jj.oneemulator.ui.theme.Outfit

private fun activity(c: Context): Activity? { var x = c; while (x is ContextWrapper && x !is Activity) x = x.baseContext; return x as? Activity }

/** The app's own lock, over everything else. */
@Composable
fun LockScreen() {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var wrong by remember { mutableIntStateOf(0) }; var wait by remember { mutableIntStateOf(Lock.wait()) }; var busy by remember { mutableStateOf(false) }
    val finger = remember { Lock.store.value.finger && Lock.canFinger(c) }; val title = text(R.string.lock_open); val other = text(R.string.lock_use_pin)
    val ask = { activity(c)?.let { Lock.finger(it, title, other) { ok -> if (ok) Lock.open() } }; Unit }
    LaunchedEffect(wrong) { while (true) { wait = Lock.wait(); if (wait == 0) break; delay(500) } }
    LaunchedEffect(Unit) { if (finger) { delay(250); ask() } }
    Pin(text(R.string.lock_title), if (wait > 0) text(R.string.lock_wait, wait) else if (wrong > 0) text(R.string.lock_wrong) else null, wrong, enabled = wait == 0 && !busy, finger = if (finger) ask else null, note = text(R.string.lock_forgot)) { pin, clear ->
        busy = true; scope.launch { val ok = withContext(Dispatchers.Default) { Lock.check(pin) }; busy = false; if (ok) { Lock.stopFinger(); Lock.open() } else { wrong++; clear() } }
    }
}

/**
 * Ten keys and a row of dots. The OK key ends the PIN, so its length is never given away. [bad] goes up when it was wrong,
 * which shakes the dots.
 */
@Composable
fun Pin(title: String, message: String?, bad: Int, hint: String? = null, enabled: Boolean = true, finger: (() -> Unit)? = null, note: String? = null, done: (String, () -> Unit) -> Unit) {
    val s = LocalSkin.current; var pin by remember { mutableStateOf("") }; val shake = remember { Animatable(0f) }; val focus = remember { FocusRequester() }
    LaunchedEffect(bad) { if (bad > 0) shake.animateTo(0f, keyframes { durationMillis = 380; -16f at 50; 14f at 120; -10f at 190; 7f at 260; -3f at 320 }) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun add(d: Char) { if (enabled && pin.length < 8) pin += d }
    fun ok() { if (enabled && pin.length >= 4) done(pin) { pin = "" } }
    BoxWithConstraints(Modifier.fillMaxSize().background(s.bg).focusRequester(focus).focusable().onPreviewKeyEvent { e ->
        // A keyboard's own numbers.
        val k = e.key.nativeKeyCode; val d = when (k) { in 7..16 -> '0' + (k - 7); in 144..153 -> '0' + (k - 144); else -> null }
        if (e.type != KeyEventType.KeyDown) d != null else if (d != null) { add(d); true } else if (k == 67) { pin = pin.dropLast(1); true } else if ((k == 66 || k == 160) && pin.length >= 4) { ok(); true } else false
    }, Alignment.Center) {
        Glow(s.a1, strength = 0.8f); val flat = maxWidth > maxHeight; val key = if (flat) minOf(66.dp, (maxHeight - 60.dp) / 4.7f) else minOf(78.dp, maxOf(54.dp, (maxHeight - 250.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale) / 5f))
        val head: @Composable () -> Unit = {
            Column(Modifier.width(280.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                OneMark(Modifier.size(54.dp)); Text(title, Modifier.padding(top = 14.dp), color = s.text, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                val said = text(R.string.lock_typed, pin.length)
                Row(Modifier.padding(top = 18.dp).height(18.dp).offset(x = shake.value.dp).semantics { contentDescription = said }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { repeat(maxOf(4, pin.length)) { i -> Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < pin.length) s.a1 else Color.Transparent).border(2.dp, if (i < pin.length) s.a1 else s.faint, CircleShape)) } }
                Text(message ?: hint ?: "", Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = if (message != null) s.warn else s.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
        val keys: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(key * 0.16f), horizontalAlignment = Alignment.CenterHorizontally) {
                for (r in listOf("123", "456", "789")) Row(horizontalArrangement = Arrangement.spacedBy(key * 0.26f)) { r.forEach { d -> Key(key, d.toString()) { add(d) } } }
                Row(horizontalArrangement = Arrangement.spacedBy(key * 0.26f)) {
                    val rub = text(R.string.lock_rub)
                    if (pin.isEmpty() && finger != null) Key(key, null, Icons.Rounded.Fingerprint, text(R.string.lock_finger), quiet = true) { finger() } else Key(key, null, Icons.AutoMirrored.Rounded.Backspace, rub, quiet = true) { pin = pin.dropLast(1) }
                    Key(key, "0") { add('0') }
                    val on = pin.length >= 4 && enabled
                    Box(Modifier.size(key).press(role = androidx.compose.ui.semantics.Role.Button) { ok() }.clip(CircleShape).background(if (on) s.accent else androidx.compose.ui.graphics.SolidColor(s.cardHi)), Alignment.Center) { FitText(text(R.string.ok), if (on) s.onAccent else s.faint, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)) }
                }
            }
        }
        if (flat) Row(Modifier.systemBarsPadding(), Arrangement.spacedBy(40.dp), Alignment.CenterVertically) { Column(horizontalAlignment = Alignment.CenterHorizontally) { head(); if (note != null) Text(note, Modifier.padding(top = 14.dp).width(280.dp), color = s.faint, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }; keys() }
        else Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { head(); Spacer(Modifier.height(18.dp)); keys(); if (note != null) Text(note, Modifier.padding(top = 20.dp).width(300.dp), color = s.faint, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun Key(size: androidx.compose.ui.unit.Dp, digit: String?, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, name: String? = null, quiet: Boolean = false, onClick: () -> Unit) {
    val s = LocalSkin.current
    Box(Modifier.size(size).semantics { if (name != null) contentDescription = name }.press(onClick = onClick).clip(CircleShape).background(if (quiet) Color.Transparent else s.cardHi).border(1.dp, if (quiet) Color.Transparent else s.line, CircleShape), Alignment.Center) {
        if (digit != null) Text(digit, color = s.text, fontSize = 27.sp, fontWeight = FontWeight.SemiBold, fontFamily = Outfit) else if (icon != null) Icon(icon, null, Modifier.size(size * 0.38f).clearAndSetSemantics {}, tint = s.muted)
    }
}
