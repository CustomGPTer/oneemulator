package uk.jj.oneemulator.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Sound
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.ui.theme.LocalCalm
import uk.jj.oneemulator.ui.theme.LocalSkin
import uk.jj.oneemulator.ui.theme.Outfit
import java.io.File

/** Lets a game's cover fly between a tile and its page. */
val LocalShared = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalPageScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** A light tap under the finger (Settings > Vibration). */
object Feel {
    fun tap(v: View) { if (Store.settings.value.haptics) v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun firm(v: View) { if (Store.settings.value.haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
}

/** Presses gently inwards when touched, with a tap you can feel. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.press(label: String? = null, role: Role = Role.Button, onLong: (() -> Unit)? = null, sound: Sound.Fx = Sound.Fx.TAP, scale: Float = 0.965f, onClick: () -> Unit): Modifier {
    val v = LocalView.current
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val k by animateFloatAsState(if (down) scale else 1f, spring(dampingRatio = 0.62f, stiffness = if (down) 1400f else 420f), label = "press")
    val here by src.collectIsFocusedAsState()
    return this.graphicsLayer { scaleX = k; scaleY = k }.focusRing(here).combinedClickable(src, null, onClickLabel = label, role = role,
        onLongClick = onLong?.let { { Feel.firm(v); it() } }) { Feel.tap(v); Sound.play(sound); onClick() }
}

/** Shows where a controller or keyboard is: a bright line round whatever would be pressed. */
@Composable
fun Modifier.focusRing(on: Boolean, corner: Dp = 16.dp): Modifier {
    val s = LocalSkin.current
    return if (!on) this else drawWithContent { drawContent(); val w = 2.5.dp.toPx(); val o = 2.dp.toPx(); val r = androidx.compose.ui.geometry.CornerRadius(minOf(corner.toPx(), size.minDimension / 2 + o))
        drawRoundRect(if (s.light) Color.White else Color.Black, Offset(-o, -o), androidx.compose.ui.geometry.Size(size.width + o * 2, size.height + o * 2), r, androidx.compose.ui.graphics.drawscope.Stroke(w * 2.2f), alpha = 0.6f)
        drawRoundRect(s.a2, Offset(-o, -o), androidx.compose.ui.geometry.Size(size.width + o * 2, size.height + o * 2), r, androidx.compose.ui.graphics.drawscope.Stroke(w)) }
}

/** The screen's own colour of light, falling from the top. It takes the colour of whatever game is in front. */
@Composable
fun Glow(color: Color, modifier: Modifier = Modifier, strength: Float = 1f) {
    val s = LocalSkin.current
    val c by animateColorAsState(color, tween(700), label = "glow")
    val a = (if (s.light) 0.20f else 0.42f) * strength
    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.radialGradient(listOf(c.copy(alpha = a), c.copy(alpha = a * 0.35f), Color.Transparent), Offset(size.width * 0.5f, -size.height * 0.05f), maxOf(size.width, size.height) * 0.78f))
        drawRect(Brush.radialGradient(listOf(lerp(c, s.a2, 0.5f).copy(alpha = a * 0.30f), Color.Transparent), Offset(size.width * 1.05f, size.height * 0.35f), size.width * 0.9f))
    }
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val s = LocalSkin.current
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action != null) Text(action, Modifier.clip(CircleShape).press(onClick = onAction).padding(horizontal = 10.dp, vertical = 10.dp), color = s.a1, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, on: Boolean = false, over: Boolean = false, tint: Color? = null, onClick: () -> Unit) {
    val s = LocalSkin.current
    Box(modifier.size(size).semantics { contentDescription = label }.press(onClick = onClick).clip(CircleShape)
        .background(if (over) Color.Black.copy(alpha = 0.38f) else s.cardHi.copy(alpha = if (s.light) 1f else 0.85f))
        .border(1.dp, if (over) Color.White.copy(alpha = 0.16f) else s.line.copy(alpha = 0.7f), CircleShape), Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.46f), tint = tint ?: if (on) s.a2 else if (over) Color.White else s.text)
    }
}

/** The main button of a page: filled with the accent, lit from within. */
@Composable
fun BigButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, colours: List<Color>? = null, onClick: () -> Unit) {
    val s = LocalSkin.current
    val cs = colours ?: listOf(s.a1, s.a2)
    val on = if (colours == null) s.onAccent else if (cs.first().bright() > 0.62f) Color(0xFF0A0C14) else Color.White
    Row(modifier.heightIn(min = 54.dp).press(scale = 0.97f, onClick = onClick)
        .drawBehind { // light spilling from under it, squashed flat so it fades out on every side
            val r = size.width * 0.56f; val at = Offset(size.width / 2, size.height * 0.72f)
            scale(1f, (size.height * 1.05f) / r, at) { drawCircle(Brush.radialGradient(0f to cs.last().copy(alpha = if (s.light) 0.34f else 0.5f), 0.6f to cs.first().copy(alpha = if (s.light) 0.16f else 0.24f), 1f to Color.Transparent, center = at, radius = r), r, at) }
        }
        .clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(cs))
        .border(BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.04f)))), RoundedCornerShape(18.dp)).padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(24.dp), tint = on); Spacer(Modifier.width(8.dp)) }
        FitText(text, on, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
    }
}

/** One line that gets a little smaller rather than being cut short: for long words in other languages and very large text. */
@Composable
fun FitText(text: String, colour: Color, style: TextStyle, modifier: Modifier = Modifier) =
    Text(text, modifier, color = colour, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.55f, maxFontSize = style.fontSize, stepSize = 0.5.sp))

@Composable
fun QuietButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, colour: Color? = null, onClick: () -> Unit) {
    val s = LocalSkin.current
    Row(modifier.heightIn(min = 48.dp).press(onClick = onClick).clip(RoundedCornerShape(16.dp)).background(s.cardHi).border(1.dp, s.line, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = colour ?: s.text); Spacer(Modifier.width(8.dp)) }
        FitText(text, colour ?: s.text, MaterialTheme.typography.labelLarge)
    }
}

/** A small filled button, for finishing something. */
@Composable
fun SmallButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val s = LocalSkin.current
    Box(modifier.heightIn(min = 44.dp).press(onClick = onClick).clip(RoundedCornerShape(15.dp)).background(s.accent).padding(horizontal = 18.dp), Alignment.Center) { FitText(text, s.onAccent, MaterialTheme.typography.labelLarge) }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, dot: Color? = null, onClick: () -> Unit) {
    val s = LocalSkin.current
    val bg by animateColorAsState(if (on) s.text else s.cardHi, label = "chip")
    val fg by animateColorAsState(if (on) s.bg else s.text, label = "chipText")
    Row(modifier.heightIn(min = 40.dp).press(role = Role.Tab, onClick = onClick).clip(CircleShape).background(bg).border(1.dp, if (on) Color.Transparent else s.line, CircleShape).padding(horizontal = 15.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (dot != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(8.dp)) }
        FitText(text, fg, MaterialTheme.typography.labelLarge)
    }
}

/** A small fact about a game: its year, its kind. */
@Composable
fun Tag(text: String, over: Boolean = false) {
    val s = LocalSkin.current
    Text(text, Modifier.clip(RoundedCornerShape(8.dp)).background(if (over) Color.White.copy(alpha = 0.13f) else s.cardHi).padding(horizontal = 9.dp, vertical = 4.dp),
        color = if (over) Color.White.copy(alpha = 0.92f) else s.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun BackButton(modifier: Modifier = Modifier, over: Boolean = false) = RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), modifier, over = over) { Nav.close() }

fun Color.bright(): Float = 0.299f * red + 0.587f * green + 0.114f * blue

/** Fades the bottom of a picture away to nothing, so whatever is behind it carries on without a line. */
fun Modifier.fadeBottom(from: Float = 0.45f): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(from to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }

/** Lets one row of a padded list reach both edges of the screen. */
fun Modifier.bleed(side: Dp): Modifier = layout { m, c -> val x = side.roundToPx(); val p = m.measure(c.copy(minWidth = c.maxWidth + x * 2, maxWidth = c.maxWidth + x * 2)); layout(c.maxWidth, p.height) { p.place(-x, 0) } }

/** The colour a game lights its page with: from its cover when known, else its system's. */
fun gameColour(g: Game?): Color {
    val sys = g?.gameSystem?.c1 ?: Color(0xFF5468FF)
    if (g == null || !Store.settings.value.coverTint) return sys
    val t = Covers.tint(g) ?: return sys
    // The cover's strongest colour that looks good as light: greys say nothing, and yellows turn muddy when they're dim.
    return listOf(t.vivid, t.main, t.dark).map { Color(it) }.firstOrNull { c ->
        val hsv = FloatArray(3); android.graphics.Color.colorToHSV(android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
        hsv[1] > 0.32f && hsv[2] > 0.22f && hsv[0] !in 38f..78f
    }?.let { c -> val hi = maxOf(c.red, c.green, c.blue); if (hi < 0.75f) Color(c.red / hi * 0.75f, c.green / hi * 0.75f, c.blue / hi * 0.75f) else c } ?: sys
}

/** A picture file filling its space. [soft] loads it tiny and stretches it, which gives a smooth blur on every version of Android. */
@Composable
fun Pic(f: File, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, soft: Boolean = false, pixels: Boolean = false, alpha: Float = 1f) {
    val c = LocalContext.current
    // A game's picture keeps its name when it changes (each time it's left), so it's the file's time that says it's a new one.
    val v by Covers.version.collectAsState(); val at = remember(f, v) { f.lastModified() }
    val m = remember(f, soft, at) { ImageRequest.Builder(c).data(f).memoryCacheKey("${f.path}:$at:$soft").apply { if (soft) size(Size(18, 18)) else if (pixels) size(Size.ORIGINAL) }.build() }
    AsyncImage(m, null, modifier, contentScale = scale, alpha = alpha, filterQuality = if (pixels) FilterQuality.None else FilterQuality.High)
}

/**
 * A game's cover in a tidy upright frame, whatever shape its real box was: the box is shown whole, with a soft copy of
 * itself filling the rest. Without a picture, the app draws its own: the system's artwork, its machine and the name.
 */
@Composable
fun Cover(g: Game, modifier: Modifier = Modifier, corner: Dp = 14.dp, small: Boolean = false, words: Boolean = true) {
    val v by Covers.version.collectAsState()
    val box = remember(g.id, v) { Covers.local(g, Covers.Kind.BOX) }
    val sys = g.gameSystem
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(sys?.c3 ?: LocalSkin.current.card)) {
        if (box != null) {
            Pic(box, Modifier.fillMaxSize(), soft = true)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
            Pic(box, Modifier.fillMaxSize(), ContentScale.Fit)
        } else DrawnCover(g, small, words)
        Box(Modifier.fillMaxSize().border(BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.03f)))), shape))
    }
}

@Composable
private fun BoxScope.DrawnCover(g: Game, small: Boolean, words: Boolean) {
    val sys = g.gameSystem
    if (sys != null) {
        SystemArt(sys, Modifier.fillMaxSize(), t = (g.id.hashCode() and 0xFF) / 255f, strength = 1.25f)
        Neon(sys.shape, Color.White.copy(alpha = 0.55f), if (words) Modifier.align(Alignment.TopCenter).fillMaxWidth(0.62f).aspectRatio(1f).padding(top = if (small) 12.dp else 22.dp) else Modifier.align(Alignment.Center).fillMaxWidth(0.76f).aspectRatio(1f), line = 1.dp, glow = 0.5f)
    } else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A4060), Color(0xFF171A29)))))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
    if (words) Text(g.title, Modifier.align(Alignment.BottomStart).padding(if (small) 8.dp else 11.dp), color = Color.White, fontFamily = Outfit, fontWeight = FontWeight.ExtraBold,
        fontSize = if (small) 12.sp else 15.sp, lineHeight = if (small) 14.sp else 17.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
}

/** A game in a row or grid. Holding it opens its quick menu. */
@Composable
fun GameTile(g: Game, from: String, modifier: Modifier = Modifier, small: Boolean = false, showSystem: Boolean = true, onLong: ((Game) -> Unit)? = null) {
    val s = LocalSkin.current
    val off by Library.offline.collectAsState()
    val p by Store.player.flow.collectAsState()
    val away = g.source in off
    val shared = LocalShared.current; val page = LocalPageScope.current
    Column(modifier.press(label = stringResource(R.string.open), onLong = onLong?.let { { it(g) } }) { Nav.open(Page.Game(g.id, from)) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.74f)) {
            val m = Modifier.fillMaxSize().graphicsLayer { alpha = if (away) 0.45f else 1f }
            Cover(g, if (shared != null && page != null) with(shared) { m.sharedElement(rememberSharedContentState("cover/${g.id}/$from"), page) } else m, small = small)
            if (g.id in p.favourites) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), Alignment.Center) {
                Icon(Icons.Rounded.Favorite, stringResource(R.string.favourite), Modifier.size(14.dp), tint = Color(0xFFFF5F9E))
            }
        }
        Text(g.title, Modifier.padding(top = 7.dp, start = 2.dp, end = 2.dp), color = if (away) s.faint else s.text, style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Which system it's for is said under the cover, never over it: covers have their own titles.
        val sub = if (away) stringResource(R.string.away) else listOf(if (showSystem) g.gameSystem?.short ?: "" else "", g.year).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { if (showSystem) "" else g.region }
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showSystem && !away) g.gameSystem?.let { Box(Modifier.padding(end = 5.dp).size(6.dp).clip(CircleShape).background(it.c1)) }
            Text(sub, color = s.faint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A card that holds settings or facts. */
@Composable
fun Card(modifier: Modifier = Modifier, pad: PaddingValues = PaddingValues(0.dp), content: @Composable () -> Unit) {
    val s = LocalSkin.current
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(s.card).border(1.dp, s.line.copy(alpha = if (s.light) 1f else 0.6f), RoundedCornerShape(22.dp)).padding(pad)) { content() }
}

/** "2 hr 15 min", "8 min", or null for less than a minute. */
@Composable
fun playedFor(seconds: Long): String? = when {
    seconds < 60 -> null
    seconds < 3600 -> stringResource(R.string.time_min, (seconds / 60).toInt())
    else -> stringResource(R.string.time_hr_min, (seconds / 3600).toInt(), (seconds % 3600 / 60).toInt())
}

/** "Just now", "2 hours ago", "Yesterday", in the phone's own words. */
@Composable
fun ago(at: Long): String {
    val now = System.currentTimeMillis()
    return if (now - at < 60_000) stringResource(R.string.just_now) else android.text.format.DateUtils.getRelativeTimeSpanString(at, now, android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
}

@Composable
fun text(@StringRes id: Int, vararg a: Any) = if (a.isEmpty()) stringResource(id) else stringResource(id, *a)
