package uk.jj.oneemulator.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Shape
import uk.jj.oneemulator.R
import kotlinx.serialization.json.Json
import android.content.Context
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import uk.jj.oneemulator.ui.theme.Outfit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Original artwork for each system, drawn in code (no logos or hardware pictures): the system's
 * colours plus a pattern that suggests its era — a perspective floor for the Super NES, speed
 * lines for the Mega Drive, an LCD grid for the Game Boy, and so on.
 */
@Composable
fun SystemArt(sys: GameSystem, modifier: Modifier = Modifier, t: Float = 0f, strength: Float = 1f) {
    Canvas(modifier.clipToBounds()) { drawSystemArt(sys, t, strength) }
}

fun DrawScope.drawSystemArt(sys: GameSystem, t: Float, strength: Float = 1f) {
    val w = size.width; val h = size.height
    drawRect(Brush.linearGradient(listOf(sys.c3, Color.Black.copy(alpha = 0.92f).compositeOn(sys.c3)), Offset(0f, 0f), Offset(w, h)))
    drawCircle(Brush.radialGradient(listOf(sys.c1.copy(alpha = 0.55f * strength), Color.Transparent), Offset(w * 0.82f, h * 0.18f), maxOf(w, h) * 0.75f),
        maxOf(w, h) * 0.75f, Offset(w * 0.82f, h * 0.18f))
    drawCircle(Brush.radialGradient(listOf(sys.c2.copy(alpha = 0.28f * strength), Color.Transparent), Offset(w * 0.1f, h * 0.95f), maxOf(w, h) * 0.6f),
        maxOf(w, h) * 0.6f, Offset(w * 0.1f, h * 0.95f))
    val a = 0.22f * strength
    when (sys.id) {
        "nes" -> { // pinstripes, like a grey box's grille
            var y = h * 0.55f; var i = 0
            while (y < h) { drawRect(sys.c1.copy(alpha = if (i % 4 == 0) a * 1.6f else a * 0.5f), Offset(0f, y), Size(w, h * 0.012f)); y += h * 0.045f; i++ }
        }
        "snes" -> { // Mode-7 style perspective floor
            val horizon = h * 0.52f
            for (i in 0..16) {
                val k = i / 16f
                val y = horizon + (h - horizon) * (k * k)
                drawLine(sys.c2.copy(alpha = a * (0.3f + k)), Offset(0f, y), Offset(w, y), 1.2f + k * 2f)
            }
            for (i in -12..12) {
                val x0 = w / 2 + i * w * 0.02f + t * 30f % (w * 0.02f)
                drawLine(sys.c1.copy(alpha = a * 0.9f), Offset(x0, horizon), Offset(w / 2 + i * w * 0.16f, h), 1.4f)
            }
        }
        "md" -> { // speed lines
            for (i in 0 until 14) {
                val y = h * (0.1f + i * 0.065f)
                val len = w * (0.3f + (i * 37 % 10) / 20f)
                val x = ((i * 191 % 100) / 100f * w + t * w * 0.4f) % (w * 1.3f) - w * 0.3f
                drawLine(Brush.horizontalGradient(listOf(Color.Transparent, (if (i % 3 == 0) sys.c2 else sys.c1).copy(alpha = a * 2f)), x, x + len),
                    Offset(x, y), Offset(x + len, y), h * 0.012f, cap = StrokeCap.Round)
            }
        }
        "gb", "gbc" -> { // an LCD's dot matrix
            val step = minOf(w, h) / 22f
            var y = step / 2; var r = 0
            while (y < h) {
                var x = step / 2; var c = 0
                while (x < w) {
                    val wave = (sin((x / w * 6 + y / h * 3 + t * 2) * PI.toFloat()) + 1f) / 2f
                    val col = if (sys.id == "gb") sys.c1 else listOf(sys.c1, sys.c2, Color(0xFFFFD23F))[(r + c) % 3]
                    drawRect(col.copy(alpha = a * (0.25f + wave * 0.9f)), Offset(x - step * 0.38f, y - step * 0.38f), Size(step * 0.76f, step * 0.76f))
                    x += step; c++
                }
                y += step; r++
            }
        }
        "gba" -> { // wide bands of light
            rotate(-24f) {
                for (i in 0 until 6) drawRect(sys.c2.copy(alpha = a * (0.25f + (i % 2) * 0.4f)), Offset(-w * 0.5f + i * w * 0.32f, -h), Size(w * 0.12f, h * 3f))
            }
        }
        "n64" -> { // low-poly facets in four colours
            val cols = listOf(sys.c1, sys.c2, sys.c3, Color(0xFFE11D48))
            val n = 7
            for (i in 0 until n) for (j in 0 until 4) {
                val x = w * (i / (n - 1f)); val y = h * (0.35f + j * 0.22f)
                val p = Path().apply { moveTo(x, y); lineTo(x + w / n, y + h * 0.11f); lineTo(x, y + h * 0.22f); close() }
                drawPath(p, cols[(i + j) % 4].copy(alpha = a * (0.6f + ((i * 7 + j * 3) % 5) / 8f)))
            }
        }
        "ps1" -> { // disc rings
            val c = Offset(w * 0.78f, h * 0.62f)
            for (i in 1..9) drawCircle(sys.c2.copy(alpha = a * (1.2f - i / 9f)), minOf(w, h) * 0.07f * i, c, style = Stroke(1.6f))
            drawCircle(Brush.sweepGradient(listOf(sys.c1.copy(alpha = 0f), sys.c2.copy(alpha = a * 1.4f), sys.c1.copy(alpha = 0f)), c), minOf(w, h) * 0.6f, c, style = Stroke(minOf(w, h) * 0.08f))
        }
        "psp" -> waves(sys, a, t)
        "zx" -> { // four bright stripes across a corner
            val cols = listOf(Color(0xFFFF3B30), Color(0xFFFFCC00), Color(0xFF34C759), Color(0xFF00A3FF))
            val s = minOf(w, h) * 0.075f
            clipRect {
                for ((i, c) in cols.withIndex()) {
                    val off = w * 0.62f + i * s * 1.05f
                    val p = Path().apply { moveTo(off, h); lineTo(off + s, h); lineTo(off + s + h * 0.9f, 0f); lineTo(off + h * 0.9f, 0f); close() }
                    drawPath(p, c.copy(alpha = minOf(1f, a * 3.2f)))
                }
            }
        }
        "amiga" -> { // a checked floor running to the horizon
            val horizon = h * 0.55f
            for (row in 0 until 8) for (col in -8..8) {
                if ((row + col) % 2 != 0) continue
                val k0 = row / 8f; val k1 = (row + 1) / 8f
                val y0 = horizon + (h - horizon) * k0 * k0; val y1 = horizon + (h - horizon) * k1 * k1
                val p = Path().apply {
                    moveTo(w / 2 + col * w * 0.02f * (1 + k0 * 9), y0); lineTo(w / 2 + (col + 1) * w * 0.02f * (1 + k0 * 9), y0)
                    lineTo(w / 2 + (col + 1) * w * 0.02f * (1 + k1 * 9), y1); lineTo(w / 2 + col * w * 0.02f * (1 + k1 * 9), y1); close()
                }
                drawPath(p, sys.c1.copy(alpha = a * 1.5f))
            }
        }
        "sms", "sg" -> { // squared paper
            val step = minOf(w, h) / 9f
            var x = (t * step) % step
            while (x < w) { drawLine(sys.c2.copy(alpha = a * 0.9f), Offset(x, 0f), Offset(x, h), 1.2f); x += step }
            var y = 0f
            while (y < h) { drawLine(sys.c2.copy(alpha = a * 0.9f), Offset(0f, y), Offset(w, y), 1.2f); y += step }
            for (i in 0 until 7) drawRect(sys.c1.copy(alpha = a * (0.6f + i % 3 * 0.5f)), Offset(((i * 5 + 2) % 13) * step + (t * step) % step, ((i * 7 + 3) % 9) * step), Size(step, step))
        }
        "gg", "lynx" -> { // chevrons
            for (i in -2 until 12) {
                val x = i * w * 0.13f + (t * w * 0.13f) % (w * 0.13f)
                val p = Path().apply { moveTo(x, 0f); lineTo(x + h * 0.4f, h * 0.5f); lineTo(x, h) }
                drawPath(p, (if (i % 3 == 0) sys.c2 else sys.c1).copy(alpha = a * (0.5f + (i + 2) % 4 * 0.35f)), style = Stroke(h * 0.022f))
            }
        }
        "mcd", "ps2" -> rings(sys, a, Offset(w * 0.8f, h * 0.55f), t)
        "wii" -> { // soft bubbles
            for (i in 0 until 11) {
                val r = minOf(w, h) * (0.06f + (i * 13 % 7) / 28f)
                val c = Offset(w * ((i * 37 % 100) / 100f), h * (1.1f - ((i * 53 % 100) / 100f + t * 0.35f) % 1.2f))
                drawCircle(sys.c1.copy(alpha = a * 0.6f), r, c); drawCircle(sys.c2.copy(alpha = a), r, c, style = Stroke(1.5f))
            }
        }
        "dc" -> { // a spiral
            val c = Offset(w * 0.78f, h * 0.55f); val p = Path(); val r = minOf(w, h) * 0.62f
            for (i in 0..160) { val k = i / 160f; val an = k * 5.2f * PI.toFloat() + t * PI.toFloat() * 2; val q = orbit(c, r * k, an); if (i == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) }
            drawPath(p, sys.c1.copy(alpha = a * 2.4f), style = Stroke(minOf(w, h) * 0.045f, cap = StrokeCap.Round))
        }
        "s32x" -> { // squares inside squares
            for (i in 0 until 9) {
                val k = ((i + t) / 9f); val sz = maxOf(w, h) * 1.2f * k * k
                rotate(45f * k, Offset(w * 0.72f, h * 0.5f)) { drawRect((if (i % 2 == 0) sys.c1 else sys.c2).copy(alpha = a * (1.5f - k)), Offset(w * 0.72f - sz / 2, h * 0.5f - sz / 2), Size(sz, sz), style = Stroke(2.4f)) }
            }
        }
        "nds", "n3ds" -> { // the same picture twice, slightly apart
            for ((k, col) in listOf(0f to sys.c1, 1f to sys.c2)) for (i in 0 until 5) {
                val off = k * w * (0.018f + 0.012f * sin(t * 2 * PI.toFloat()))
                drawRoundRect(col.copy(alpha = a * (1.1f - i * 0.16f)), Offset(w * (0.38f + i * 0.09f) + off, h * (0.12f + i * 0.1f)), Size(w * 0.42f, h * 0.3f), CornerRadius(h * 0.05f), style = Stroke(2f))
            }
        }
        "pce", "a78" -> { // arcs of colour
            val c = Offset(w * 0.92f, h * 1.05f); val cols = listOf(sys.c1, sys.c2, Color(0xFFFFD23F), sys.c1, sys.c2)
            for ((i, col) in cols.withIndex()) drawCircle(col.copy(alpha = a * (1.7f - i * 0.22f)), minOf(w, h) * (0.42f + i * 0.13f + 0.01f * sin(t * 6.28f + i)), c, style = Stroke(minOf(w, h) * 0.055f))
        }
        "ngp" -> { // triangles
            val n = 9
            for (i in 0 until n) for (j in 0 until 5) {
                val x = w * i / n; val y = h * j / 5f; val k = (sin((i * 1.7f + j * 2.3f + t * 6.28f)) + 1f) / 2f
                val p = Path().apply { if ((i + j) % 2 == 0) { moveTo(x, y); lineTo(x + w / n, y); lineTo(x, y + h / 5f) } else { moveTo(x + w / n, y); lineTo(x + w / n, y + h / 5f); lineTo(x, y + h / 5f) }; close() }
                drawPath(p, (if ((i * j) % 3 == 0) sys.c2 else sys.c1).copy(alpha = a * (0.15f + k * 0.9f)))
            }
        }
        "ws" -> waves(sys, a, t)
        "arcade" -> { // stars over a glowing floor
            for (i in 0 until 60) drawCircle((if (i % 5 == 0) sys.c2 else Color.White).copy(alpha = a * (0.6f + (i % 4) * 0.5f)), 1f + i % 3, Offset(w * ((i * 7919 % 997) / 997f), h * 0.62f * (((i * 104729 % 991) / 991f + t * 0.5f) % 1f)))
            val hz = h * 0.6f
            for (i in 0..9) { val k = (i + t) / 10f; val y = hz + (h - hz) * k * k; drawLine(sys.c1.copy(alpha = a * (0.6f + 2f * k)), Offset(0f, y), Offset(w, y), 1.2f + k * 2f) }
            for (i in -10..10) drawLine(sys.c1.copy(alpha = a * 1.3f), Offset(w / 2 + i * w * 0.03f, hz), Offset(w / 2 + i * w * 0.2f, h), 1.4f)
        }
        "a26" -> { // stripes of a cartridge label
            val cols = listOf(Color(0xFFE4572E), Color(0xFFF3A712), Color(0xFFA8C686), Color(0xFF669BBC), Color(0xFF8E6BBF))
            for ((i, col) in cols.withIndex()) drawRect(col.copy(alpha = minOf(1f, a * 2.2f)), Offset(0f, h * (0.6f + i * 0.06f)), Size(w * (0.62f + 0.07f * i + 0.02f * sin(t * 6.28f + i)), h * 0.038f))
        }
        "c64" -> { // the coloured bars of a loading screen
            val cols = listOf(Color(0xFF7C70DA), Color(0xFFB8C76F), Color(0xFF70A4B2), Color(0xFF9A6759), Color(0xFF588D43), Color(0xFF6F4F25))
            var y = -h * 0.1f + (t * h * 0.2f) % (h * 0.1f); var i = 0
            while (y < h) { drawRect(cols[(i * 5 + i / 3) % cols.size].copy(alpha = a * (0.7f + i % 3 * 0.4f)), Offset(0f, y), Size(w, h * 0.03f)); y += h * 0.05f; i++ }
        }
    }
    // soft vignette so text on top always reads
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))))
}

private fun Color.compositeOn(under: Color): Color {
    val a = alpha
    return Color(red * a + under.red * (1 - a), green * a + under.green * (1 - a), blue * a + under.blue * (1 - a), 1f)
}

private fun DrawScope.rings(sys: GameSystem, a: Float, c: Offset, t: Float) {
    val m = minOf(size.width, size.height)
    for (i in 1..9) drawCircle(sys.c2.copy(alpha = a * (1.2f - i / 9f)), m * 0.075f * i, c, style = Stroke(1.6f))
    rotate(t * 360f, c) { drawCircle(Brush.sweepGradient(listOf(sys.c1.copy(alpha = 0f), sys.c1.copy(alpha = a * 1.8f), sys.c1.copy(alpha = 0f)), c), m * 0.6f, c, style = Stroke(m * 0.08f)) }
}

/** Flowing ribbons of light. */
private fun DrawScope.waves(sys: GameSystem, a: Float, t: Float) {
    val w = size.width; val h = size.height
    for (k in 0 until 4) {
        val p = Path()
        for (i in 0..40) {
            val x = w * i / 40f
            val y = h * (0.6f + 0.12f * sin((i / 40f * 2.2f + k * 0.35f + t * 2) * PI.toFloat()) + k * 0.03f)
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, sys.c2.copy(alpha = a * (1.3f - k * 0.25f)), style = Stroke(2f + k))
    }
}

/** The app's own line drawings of games machines, from res/raw/shapes.json (made by tools/make_shapes.py). */
object Shapes {
    private var all: Map<String, List<List<Float>>>? = null
    private val paths = HashMap<String, Path>()
    private fun load(c: Context): Map<String, List<List<Float>>> = all ?: runCatching {
        c.resources.openRawResource(R.raw.shapes).bufferedReader().use { Json.decodeFromString<Map<String, List<List<Float>>>>(it.readText()) }
    }.getOrDefault(emptyMap()).also { all = it }
    /** A drawing as one path in a box from -1 to 1, y down. */
    fun path(c: Context, name: String): Path = paths.getOrPut(name) {
        Path().apply { load(c)[name]?.forEach { l -> for (i in 0 until l.size / 2) if (i == 0) moveTo(l[0], -l[1]) else lineTo(l[i * 2], -l[i * 2 + 1]) } }
    }
}

/** Draws a machine as lit glass tube: a wide soft glow, then the bright line. [r] is half its size in pixels. */
fun DrawScope.drawNeon(p: Path, c: Color, center: Offset, r: Float, line: Float, glow: Float = 1f) {
    withTransform({ translate(center.x, center.y); scale(r, r, Offset.Zero) }) {
        if (glow > 0f) {
            drawPath(p, c.copy(alpha = 0.10f * glow), style = Stroke(line * 9f / r, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p, c.copy(alpha = 0.20f * glow), style = Stroke(line * 4.2f / r, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawPath(p, c, style = Stroke(line / r, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (glow > 0f) drawPath(p, Color.White.copy(alpha = 0.45f * glow * c.alpha), style = Stroke(line * 0.4f / r, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** A machine's drawing on its own. */
@Composable
fun Neon(shape: Shape, color: Color, modifier: Modifier = Modifier, line: Dp = 1.4.dp, glow: Float = 1f) {
    val c = LocalContext.current
    val p = remember(shape) { Shapes.path(c, shape.name.lowercase()) }
    Canvas(modifier) { drawNeon(p, color, Offset(size.width / 2, size.height / 2), minOf(size.width, size.height) / 2 * 0.92f, line.toPx(), glow) }
}

/** The system's short name on a coloured chip, e.g. on tiles and the game page. */
@Composable
fun SystemChip(sys: GameSystem, modifier: Modifier = Modifier, big: Boolean = false) {
    Box(modifier.clip(RoundedCornerShape(if (big) 9.dp else 6.dp))
        .background(Brush.linearGradient(listOf(sys.c1, sys.c1.copy(alpha = 0.75f))))
        .padding(horizontal = if (big) 10.dp else 6.dp, vertical = if (big) 3.dp else 1.5.dp)) {
        Text(sys.short, color = if (sys.c1.luminanceApprox() > 0.6f) Color(0xFF0A0A0A) else Color.White,
            fontFamily = Outfit, fontWeight = FontWeight.Black, fontSize = if (big) 13.sp else 9.5.sp, letterSpacing = 0.8.sp)
    }
}

fun Color.luminanceApprox(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** A point on a circle (used by the opening's orbit). */
fun orbit(c: Offset, r: Float, angle: Float) = Offset(c.x + cos(angle) * r, c.y + sin(angle) * r)
