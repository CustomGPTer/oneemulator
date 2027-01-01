package uk.jj.oneemulator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Sound
import uk.jj.oneemulator.ui.theme.LocalSkin
import uk.jj.oneemulator.ui.theme.Outfit

/** How long the opening lasts before it opens out into the app, in seconds. */
private const val LENGTH = 3.75f

private fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun out(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

/** The opening screen. A tap or Back skips to the app. With [calm], only the finished 1 is shown, briefly. */
@Composable
fun Opening(calm: Boolean, onLeaving: () -> Unit, onDone: () -> Unit) {
    val skin = LocalSkin.current
    val c = LocalContext.current
    val from = if (calm) 2.9f else 0f
    var time by remember { mutableFloatStateOf(from) }
    var leaving by remember { mutableStateOf(false) }
    var gone by remember { mutableFloatStateOf(0f) }
    var view by remember { mutableStateOf<OpeningView?>(null) }
    fun leave() { if (!leaving) { leaving = true; onLeaving() } }
    BackHandler(!leaving) { leave() }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(shown) { if (shown && !calm && !leaving) Sound.chime(c) }
    LaunchedEffect(leaving) {
        if (!leaving) return@LaunchedEffect
        animate(0f, 1f, animationSpec = tween(if (calm) 260 else 620, easing = FastOutSlowInEasing)) { v, _ -> gone = v; view?.exit = v }
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF05060D)).pointerInput(Unit) { detectTapGestures { Sound.hush(); leave() } }) {
        AndroidView(factory = { ctx ->
            OpeningView(ctx, floatArrayOf(skin.bg.red, skin.bg.green, skin.bg.blue), from, onTime = { t -> time = t; shown = true; if (t >= LENGTH) leave() }, onFail = { leave() }).also { view = it }
        }, modifier = Modifier.fillMaxSize(), onRelease = { it.onPause() })
        OpeningWords(time, gone)
    }
}

/** The name under the 1. Kept apart from the drawing so it's real, sharp text. */
@Composable
fun OpeningWords(t: Float, gone: Float) {
    val name = stringResource(R.string.app_name).uppercase()
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = name }) {
        val wide = maxWidth > maxHeight
        val size = (minOf(maxWidth.value * 0.098f, maxHeight.value * 0.072f)).coerceIn(22f, 64f)
        Column(Modifier.align(Alignment.TopCenter).offset(y = maxHeight * (if (wide) 0.79f else 0.745f)).graphicsLayer { alpha = 1f - part(gone, 0f, 0.5f); translationY = -40f * gone; scaleX = 1f + gone * 0.25f; scaleY = scaleX },
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row {
                name.forEachIndexed { i, ch ->
                    val k = out(part(t, 2.42f + i * 0.035f, 2.95f + i * 0.035f))
                    if (ch == ' ') Spacer(Modifier.width((size * 0.32f).dp))
                    else Text(ch.toString(), style = TextStyle(brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFC3CBEE))), fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = size.sp / LocalContext.current.resources.configuration.fontScale),
                        modifier = Modifier.graphicsLayer { alpha = k; translationY = (1f - k) * 26.dp.toPx(); scaleX = 1.25f - 0.25f * k; scaleY = scaleX })
                    Spacer(Modifier.width((size * 0.055f).dp))
                }
            }
            Spacer(Modifier.height((size * 0.36f).dp))
            val k = out(part(t, 3.0f, 3.5f))
            Text(stringResource(R.string.opening_by), color = Color(0xFF9DA8D8), fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 2.4.sp, textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { alpha = k; translationY = (1f - k) * 10.dp.toPx() })
        }
    }
}
