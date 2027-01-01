package uk.jj.oneemulator.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import uk.jj.oneemulator.R
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.viewinterop.AndroidView
import android.view.View
import uk.jj.oneemulator.core.Fit
import uk.jj.oneemulator.core.PadStyle
import uk.jj.oneemulator.core.Twin
import uk.jj.oneemulator.emu.Box4
import uk.jj.oneemulator.emu.PadView
import uk.jj.oneemulator.emu.Pads
import uk.jj.oneemulator.emu.TwinLayout
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Look
import uk.jj.oneemulator.ui.theme.LocalSkin
import kotlin.math.roundToInt

/** A few choices side by side, one of them on. */
@Composable
fun <T> Segments(items: List<Pair<T, String>>, on: T?, modifier: Modifier = Modifier, pick: (T) -> Unit) {
    val s = LocalSkin.current
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(s.cardHi).padding(4.dp)) {
        items.forEach { (v, n) ->
            val sel = v == on; val bg by animateColorAsState(if (sel) s.text else Color.Transparent, label = "seg")
            Box(Modifier.weight(1f).heightIn(min = 44.dp).semantics { selected = sel }.press(role = Role.RadioButton) { pick(v) }.clip(RoundedCornerShape(13.dp)).background(bg).padding(horizontal = 4.dp), Alignment.Center) { FitText(n, if (sel) s.bg else s.muted, MaterialTheme.typography.labelLarge) }
        }
    }
}

/** A slider with its value beside its name. [set] is called as it moves, [done] when it's let go. */
@Composable
fun Slide(label: String, value: Int, from: Int, to: Int, step: Int = 5, unit: String = "%", modifier: Modifier = Modifier, done: () -> Unit = {}, set: (Int) -> Unit) {
    val s = LocalSkin.current; val v = LocalView.current
    val now by rememberUpdatedState(value); val put by rememberUpdatedState(set); val end by rememberUpdatedState(done)
    val k = ((value - from).toFloat() / (to - from)).coerceIn(0f, 1f); var here by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().onFocusChanged { here = it.isFocused }.onKeyEvent { e ->
        // Left and right on a controller or keyboard.
        val by = when (e.key) { Key.DirectionLeft -> -step; Key.DirectionRight -> step; else -> 0 }
        if (by == 0) false else { if (e.type == KeyEventType.KeyDown) put((now + by).coerceIn(from, to)) else end(); true }
    }.focusable().focusRing(here, 16.dp).padding(horizontal = 18.dp, vertical = 12.dp).semantics(mergeDescendants = true) {
        contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), from.toFloat()..to.toFloat(), (to - from) / step - 1); setProgress { x -> put(x.roundToInt().coerceIn(from, to)); end(); true }
    }) {
        Row { Text(label, Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.titleMedium); Text("$value$unit", color = s.muted, style = MaterialTheme.typography.labelLarge) }
        Canvas(Modifier.fillMaxWidth().height(40.dp).pointerInput(from, to, step) {
            fun at(x: Float) { val r = 12.dp.toPx(); val f = ((x - r) / (size.width - r * 2)).coerceIn(0f, 1f); val n = (from + ((to - from) * f / step).roundToInt() * step).coerceIn(from, to); if (n != now) { Feel.tap(v); put(n) } }
            awaitEachGesture { val d = awaitFirstDown(); d.consume(); at(d.position.x); horizontalDrag(d.id) { it.consume(); at(it.position.x) }; end() }
        }) {
            val r = 12.dp.toPx(); val y = size.height / 2; val x = r + (size.width - r * 2) * k; val h = 6.dp.toPx()
            drawRoundRect(s.cardHi, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2)); drawRoundRect(s.line, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawRoundRect(Brush.horizontalGradient(listOf(s.a1, s.a2)), Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2))
            drawCircle(s.a2.copy(alpha = 0.28f), r * 1.45f, Offset(x, y)); drawCircle(Color.White, r, Offset(x, y)); drawCircle(s.a1, r * 0.42f, Offset(x, y))
        }
    }
}

fun lookName(l: Look) = when (l) { Look.SHARP -> R.string.look_sharp; Look.SMOOTH -> R.string.look_smooth; Look.CRT -> R.string.look_tv; Look.LCD -> R.string.look_lcd; Look.ROUND -> R.string.look_round }
fun fitName(f: Fit) = when (f) { Fit.FIT -> R.string.fit_fit; Fit.WHOLE -> R.string.fit_whole; Fit.FILL -> R.string.fit_fill }
fun twinName(t: Twin) = when (t) { Twin.BOTH -> R.string.twin_both; Twin.BIG_TOP -> R.string.twin_big_top; Twin.BIG_BOTTOM -> R.string.twin_big_bottom; Twin.TOP -> R.string.twin_top; Twin.BOTTOM -> R.string.twin_bottom }

/** The picture styles, each shown on a close-up of the game itself. */
@Composable
fun Looks(shot: Bitmap?, on: Look, pick: (Look) -> Unit) {
    val s = LocalSkin.current; val crop = remember(shot) { shot?.let(::closeUp) ?: sample }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp)) {
        for (l in listOf(Look.SHARP, Look.SMOOTH, Look.CRT, Look.LCD, Look.ROUND)) {
            val sel = l == on
            Column(Modifier.width(92.dp).semantics { selected = sel }.press(role = Role.RadioButton) { pick(l) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.fillMaxWidth().height(69.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black).border(if (sel) 2.5.dp else 1.dp, if (sel) s.a1 else s.line, RoundedCornerShape(14.dp))) { closeUp(crop, l) }
                FitText(text(lookName(l)), if (sel) s.text else s.muted, MaterialTheme.typography.labelMedium, Modifier.padding(top = 7.dp))
            }
        }
    }
}

private const val CW = 24; private const val CH = 18
/** A close-up of a busy part of the picture: small enough to see each dot. */
private fun closeUp(b: Bitmap): Bitmap = runCatching {
    // 3D pictures have far finer dots than the old machines, so they're brought down first.
    val src = if (b.width > 400) Bitmap.createScaledBitmap(b, 320, 320 * b.height / b.width, true) else b
    if (src.width < CW || src.height < CH) return sample
    var best = 0 to 0; var most = -1
    for (gy in 1..6) for (gx in 1..8) {
        val x = (src.width - CW) * gx / 9; val y = (src.height - CH) * gy / 7; val seen = HashSet<Int>(); for (j in 0 until CH step 2) for (i in 0 until CW step 2) seen += src.getPixel(x + i, y + j)
        if (seen.size > most) { most = seen.size; best = x to y }
    }
    if (most < 3) sample else Bitmap.createBitmap(src, best.first, best.second, CW, CH)
}.getOrDefault(sample)

/** Stands in when there's no picture to look at closely: a little hill, a moon and a star. */
private val sample: Bitmap by lazy {
    val art = listOf("........................", "..w.............mmmm....", "...............mmmmmm...", ".......w......mmmnmmmm..", "..............mmmmmmnm..", "..............mmnmmmmm..", "....w..........mmmmmm...", "................mmmm....", "........................", ".........gg........w....", "........gGGg............", ".......gGGGGg.....gg....", "......gGGGGGGg...gGGg...", ".....gGGGGGGGGg.gGGGGg..", "....gGGGGGGGGGGgGGGGGGg.", "ddddGGGGGGGGGGGGGGGGGGGd", "dDdDdDdDdDdDdDdDdDdDdDdD", "DdDdDdDdDdDdDdDdDdDdDdDd")
    val c = mapOf('.' to 0xFF1B2A6B, 'w' to 0xFFFFFFFF, 'm' to 0xFFFFE08A, 'n' to 0xFFE8B84A, 'g' to 0xFF8CF07A, 'G' to 0xFF2FB457, 'd' to 0xFFB06A34, 'D' to 0xFF7A4420)
    Bitmap.createBitmap(CW, CH, Bitmap.Config.ARGB_8888).apply { art.forEachIndexed { y, r -> r.forEachIndexed { x, k -> setPixel(x, y, c.getValue(k).toInt()) } } }
}

private fun DrawScope.closeUp(b: Bitmap, l: Look) {
    val w = size.width / CW; val h = size.height / CH
    if (l == Look.SMOOTH || l == Look.CRT) drawImage(b.asImageBitmap(), IntOffset.Zero, IntSize(b.width, b.height), IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
    if (l == Look.CRT) for (y in 0 until CH) drawRect(Color.Black.copy(alpha = 0.55f), Offset(0f, y * h + h * 0.62f), Size(size.width, h * 0.38f))
    if (l == Look.SHARP || l == Look.LCD || l == Look.ROUND) for (y in 0 until CH) for (x in 0 until CW) {
        val c = Color(b.getPixel(x, y)); val o = Offset(x * w, y * h)
        when (l) {
            Look.LCD -> drawRect(c, o + Offset(w * 0.08f, h * 0.08f), Size(w * 0.84f, h * 0.84f))
            Look.ROUND -> { drawRect(c, o, Size(w + 0.6f, h + 0.6f)); val px = { i: Int, j: Int -> b.getPixel(i.coerceIn(0, CW - 1), j.coerceIn(0, CH - 1)) }
                val me = b.getPixel(x, y)
                // Corners that stick out between two like neighbours are cut across, which is what rounds the edges off.
                for ((i, j) in listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1)) { val n = px(x + i, y); if (n != me && n == px(x, y + j) && px(x - i, y) == me) {
                    val cx = if (i < 0) o.x else o.x + w; val cy = if (j < 0) o.y else o.y + h
                    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(cx, cy); lineTo(cx - i * w * 0.62f, cy); lineTo(cx, cy - j * h * 0.62f); close() }, Color(n)) } } }
            else -> drawRect(c, o, Size(w + 0.6f, h + 0.6f))
        }
    }
}

/** The ways a DS's two screens can be set out, drawn as they'll look with the phone held this way. */
@Composable
fun Twins(upright: Boolean, on: Twin, pick: (Twin) -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp)) {
        for (t in Twin.entries) {
            val sel = t == on
            Column(Modifier.width(if (upright) 72.dp else 98.dp).semantics { selected = sel }.press(role = Role.RadioButton) { pick(t) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.fillMaxWidth().height(if (upright) 88.dp else 58.dp).clip(RoundedCornerShape(12.dp)).background(s.bg).border(if (sel) 2.5.dp else 1.dp, if (sel) s.a1 else s.line, RoundedCornerShape(12.dp)).padding(7.dp)) {
                    for (p in TwinLayout.panes(t, Box4(0f, 0f, size.width, size.height), 3.dp.toPx())) drawRoundRect(if (p.top) s.a1 else s.a2, Offset(p.at.l, p.at.t), Size(p.at.w, p.at.h), CornerRadius(3.dp.toPx()), alpha = if (sel) 1f else 0.55f)
                }
                FitText(text(twinName(t)), if (sel) s.text else s.muted, MaterialTheme.typography.labelMedium, Modifier.padding(top = 7.dp))
            }
        }
    }
}


/** The two kinds of touch pad, each drawn as it'll look on this machine. */
@Composable
fun PadStyles(sys: GameSystem, on: PadStyle, pick: (PadStyle) -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), Arrangement.spacedBy(12.dp)) {
        for (x in PadStyle.entries) {
            val sel = x == on; val name = text(if (x == PadStyle.GLASS) R.string.pad_glass else R.string.pad_real)
            Column(Modifier.weight(1f).semantics { selected = sel; contentDescription = name }.press(role = Role.RadioButton) { pick(x) }, horizontalAlignment = Alignment.CenterHorizontally) {
                AndroidView({ c -> PadView(c, Pads.of(sys), emptyList(), Pads.shell(sys.id)).apply { style = x; strength = 0.9f; sample = true; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } },
                    Modifier.fillMaxWidth().aspectRatio(360f / (Pads.of(sys).height + 40f)).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Color(0xFF2B3566), Color(0xFF0D1022)))).border(if (sel) 2.5.dp else 1.dp, if (sel) s.a1 else s.line, RoundedCornerShape(18.dp)))
                FitText(name, if (sel) s.text else s.muted, MaterialTheme.typography.labelLarge, Modifier.padding(top = 8.dp))
            }
        }
    }
}
