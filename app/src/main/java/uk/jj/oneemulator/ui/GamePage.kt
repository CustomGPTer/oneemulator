package uk.jj.oneemulator.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.ui.theme.LocalCalm
import uk.jj.oneemulator.ui.theme.LocalSkin

/** A game's own page: its picture, its cover to turn in the hand, the way in, and everything known about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GamePage(page: Page.Game) {
    val s = LocalSkin.current; val c = LocalContext.current
    val d by Library.data.collectAsState(); val p by Store.player.flow.collectAsState(); val off by Library.offline.collectAsState(); val v by Covers.version.collectAsState()
    var id by remember(page.id) { mutableStateOf(page.id) }
    val g = remember(d.games, id) { d.games.firstOrNull { it.id == id } }
    if (g == null) { LaunchedEffect(Unit) { Nav.close() }; return }
    LaunchedEffect(g.id) { Covers.fetch(listOf(g), listOf(Covers.Kind.BOX, Covers.Kind.SNAP, Covers.Kind.TITLE)) }
    val sys = g.gameSystem
    val colour = remember(g.id, v) { gameColour(g) }
    val versions = remember(d.games, g.id) { d.games.filter { it.group == g.group } }
    var wipe by remember { mutableStateOf(false) }; var saved by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val wide = LocalWide.current
    val shot = remember(g.id, v, saved) { Saves.resumeShot(g) ?: Covers.local(g, Covers.Kind.SNAP) ?: Covers.local(g, Covers.Kind.TITLE) }
    val going = remember(g.id, saved, p) { Saves.hasResume(g) }

    // The way in. On a wide screen it sits beside the cover, so it's there without scrolling even with the phone on its side.
    val way: @Composable () -> Unit = {
        if (sys != null) {
            val pt = sys.partner; val fav = g.id in p.favourites
            val play: @Composable (Modifier) -> Unit = { m -> BigButton(if (pt != null) text(R.string.open_in, pt.app) else text(if (going) R.string.resume else R.string.play), if (pt != null) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.PlayArrow, m) { Play.start(c, g, if (going) true else null) } }
            val heart: @Composable () -> Unit = { RoundButton(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, text(if (fav) R.string.unfavourite else R.string.favourite_add), size = 54.dp, on = fav) { Store.toggleFavourite(g.id) } }
            if (wide) FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                play(Modifier.widthIn(min = 180.dp)); heart()
                if (going) QuietButton(text(R.string.from_start), Icons.Rounded.Replay, Modifier.heightIn(min = 54.dp)) { Play.start(c, g, resume = false) }
            } else {
                Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { play(Modifier.weight(1f)); heart() }
                if (going) QuietButton(text(R.string.from_start), Icons.Rounded.Replay, Modifier.padding(top = 10.dp).fillMaxWidth()) { Play.start(c, g, resume = false) }
            }
        }
    }
    val tall = if (wide) (LocalConfiguration.current.screenHeightDp * 0.84f).dp.coerceIn(260.dp, 360.dp) else 350.dp

    val px = with(LocalDensity.current) { (tall * 0.5f).toPx() }
    ArtBehindClock { scroll.value < px }
    Box(Modifier.fillMaxSize().background(s.bg)) {
        Glow(colour, strength = 0.9f)
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(top + tall)) {
                Box(Modifier.fillMaxSize().clipToBounds().fadeBottom(0.34f).graphicsLayer { translationY = scroll.value * 0.45f; alpha = 1f - (scroll.value / 900f).coerceIn(0f, 0.7f) }) {
                    if (shot != null) Pic(shot, Modifier.fillMaxSize(), pixels = sys?.look != uk.jj.oneemulator.library.Look.SMOOTH)
                    else if (sys != null) { SystemArt(sys, Modifier.fillMaxSize(), t = 0.15f, strength = 1.5f); Neon(sys.shape, Color.White.copy(alpha = 0.55f), Modifier.align(Alignment.TopEnd).padding(top = top + 30.dp, end = 20.dp).size(180.dp), line = 1.6.dp) }
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.3f to Color.Transparent)))
                if (wide) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 0.62f to s.bg.copy(alpha = 0.72f), 1f to s.bg)))
                Row(Modifier.align(Alignment.BottomStart).padding(horizontal = if (wide) 28.dp else 20.dp), Arrangement.spacedBy(18.dp), Alignment.Bottom) {
                    TiltCover(g, page.from, Modifier.width(if (wide) 168.dp else 138.dp).aspectRatio(0.74f))
                    Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                        if (sys != null) SystemChip(sys, big = true)
                        Text(g.title, Modifier.padding(top = 8.dp).semantics { heading() }, color = s.text, style = if (g.title.length > 24) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall, maxLines = if (wide) 2 else 4, overflow = TextOverflow.Ellipsis)
                        if (wide) way()
                    }
                }
            }
            Column(Modifier.padding(horizontal = if (wide) 28.dp else 20.dp).widthIn(max = 820.dp)) {
                val tags = listOf(g.year, genre(g.genre), if (g.players > 1) text(R.string.players_to, g.players) else "", place(g.region)).filter { it.isNotBlank() }
                if (tags.isNotEmpty()) FlowRow(Modifier.padding(top = 16.dp), Arrangement.spacedBy(7.dp), Arrangement.spacedBy(7.dp)) { tags.forEach { Tag(it) } }
                if (g.source in off) Text(text(R.string.away_long), Modifier.padding(top = 14.dp), color = s.warn, style = MaterialTheme.typography.bodyMedium)

                if (sys == null) Unsorted(g) { id = it } else if (!wide) way()

                val moments = remember(g.id, saved, p, v) { Saves.slots(g) }
                if (moments.isNotEmpty() && sys?.partner == null) {
                    Text(text(R.string.moments), Modifier.padding(top = 28.dp, bottom = 10.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall)
                    Row(Modifier.bleed(if (wide) 28.dp else 20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = if (wide) 28.dp else 20.dp), Arrangement.spacedBy(12.dp)) {
                        for ((n, at) in moments) Column(Modifier.width(148.dp).press(label = text(R.string.moment_load)) { Play.start(c, g, slot = n) }) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1.33f).clip(RoundedCornerShape(16.dp)).background(s.cardHi).border(1.dp, s.line, RoundedCornerShape(16.dp))) { val f = Saves.slotShot(g, n); if (f.exists()) Pic(f, Modifier.fillMaxSize(), pixels = sys != null && sys.id !in uk.jj.oneemulator.emu.Engines.threeD) }
                            Text(ago(at), Modifier.padding(top = 7.dp, start = 2.dp), color = s.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (versions.size > 1) {
                    Text(text(R.string.versions), Modifier.padding(top = 28.dp, bottom = 10.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall)
                    Card { versions.sortedBy { it.fullName }.forEachIndexed { i, x ->
                        if (i > 0) Line()
                        Row(Modifier.fillMaxWidth().press(scale = 0.99f) { id = x.id }.heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (x.id == g.id) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(22.dp), tint = if (x.id == g.id) s.a1 else s.faint); Spacer(Modifier.width(14.dp))
                            Text(x.fullName, Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } }
                }

                Text(text(R.string.about_game), Modifier.padding(top = 28.dp, bottom = 10.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall)
                val facts = listOfNotNull(
                    R.string.fact_system to (sys?.name ?: text(R.string.unsorted)),
                    (R.string.fact_released to g.year).takeIf { g.year.isNotBlank() },
                    (R.string.fact_publisher to g.publisher).takeIf { g.publisher.isNotBlank() },
                    (R.string.fact_developer to g.developer).takeIf { g.developer.isNotBlank() },
                    playedFor(p.playSeconds[g.id] ?: 0)?.let { R.string.fact_played to it },
                    p.lastPlayed[g.id]?.let { R.string.fact_last to ago(it) },
                    if (g.discs.size > 1) R.string.fact_discs to g.discs.size.toString() else null,
                    R.string.fact_size to android.text.format.Formatter.formatShortFileSize(c, g.size),
                    sys?.engineName?.let { R.string.fact_engine to it },
                    R.string.fact_file to g.fileName,
                    d.sources.firstOrNull { it.id == g.source }?.let { R.string.fact_folder to label(it) },
                )
                Card { facts.forEachIndexed { i, (k, x) ->
                    if (i > 0) Line()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp)) {
                        Text(text(k), Modifier.width(112.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.3f)), color = s.muted, style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.width(10.dp)); Text(x, Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.titleSmall)
                    }
                } }
                if (remember(g.id, saved) { Saves.any(g) }) QuietButton(text(R.string.delete_saves), Icons.Rounded.DeleteOutline, Modifier.padding(top = 16.dp).fillMaxWidth(), colour = s.danger) { wipe = true }
                Spacer(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp))
            }
        }
        BackButton(Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp), over = true)
    }
    if (wipe) Ask(text(R.string.delete_saves_title), text(R.string.delete_saves_body, g.title), text(R.string.delete), danger = true, onNo = { wipe = false }) { wipe = false; Saves.deleteGame(g); saved++ }
}

@Composable fun Line() { Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(LocalSkin.current.line.copy(alpha = 0.6f))) }

/** The app couldn't tell what this is for: the player says once, and it's remembered. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Unsorted(g: Game, moved: (String) -> Unit) {
    val s = LocalSkin.current
    Text(text(R.string.unsorted_ask), Modifier.padding(top = 18.dp, bottom = 12.dp), color = s.text, style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val ext = g.fileName.substringAfterLast('.', "").lowercase()
        Systems.all.sortedByDescending { ext in it.extensions }.forEach { y -> Chip(y.name, false, dot = y.c1) { Library.setSystem(g.id, y.id)?.let(moved) } }
    }
}

/** The cover as a thing in the hand: it leans with the phone, and turns when a finger pushes it. */
@Composable
private fun TiltCover(g: Game, from: String, modifier: Modifier) {
    val calm = LocalCalm.current; val v = LocalView.current; val c = LocalContext.current; val scope = rememberCoroutineScope()
    val rx = remember { Animatable(0f) }; val ry = remember { Animatable(0f) }
    var lean by remember { mutableStateOf(Offset.Zero) }
    if (!calm) DisposableEffect(Unit) {
        val sm = c.getSystemService(SensorManager::class.java); val sensor = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val m = FloatArray(9); val o = FloatArray(3); var base: FloatArray? = null
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(m, e.values); SensorManager.getOrientation(m, o)
                val b = base ?: o.clone().also { base = it }
                // The resting position follows slowly, so however the phone is held becomes level after a moment.
                b[1] += (o[1] - b[1]) * 0.02f; b[2] += (o[2] - b[2]) * 0.02f
                lean = Offset(((o[2] - b[2]) * 34f).coerceIn(-13f, 13f), ((o[1] - b[1]) * 34f).coerceIn(-13f, 13f))
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm?.unregisterListener(l) }
    }
    val shared = LocalShared.current; val scopeP = LocalPageScope.current
    val base = modifier.pointerInput(Unit) {
        detectDragGestures(onDragStart = { Feel.tap(v) }, onDragEnd = { scope.launch { rx.animateTo(0f, spring(0.38f, 170f)) }; scope.launch { ry.animateTo(0f, spring(0.38f, 170f)) } }) { ch, dd ->
            ch.consume(); scope.launch { ry.snapTo((ry.value + dd.x * 0.22f).coerceIn(-46f, 46f)) }; scope.launch { rx.snapTo((rx.value - dd.y * 0.22f).coerceIn(-38f, 38f)) }
        }
    }
    val m = if (shared != null && scopeP != null && from.isNotEmpty()) with(shared) { base.sharedElement(rememberSharedContentState("cover/${g.id}/$from"), scopeP) } else base
    Box(m.graphicsLayer { rotationY = ry.value + lean.x; rotationX = rx.value + lean.y; cameraDistance = 13f * density; shadowElevation = 34f; shape = RoundedCornerShape(16.dp); clip = false }) {
        Cover(g, Modifier.fillMaxSize(), corner = 16.dp)
        // Light sliding over the plastic as it turns.
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).graphicsLayer { translationX = size.width * ((ry.value + lean.x) / 30f); alpha = 0.55f }.background(Brush.linearGradient(0.34f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.30f), 0.66f to Color.Transparent)))
    }
}
