package uk.jj.oneemulator.ui

import android.provider.Settings.Global
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhonelinkRing
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Fit
import uk.jj.oneemulator.core.PadStyle
import uk.jj.oneemulator.core.Tilt
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.Turn
import uk.jj.oneemulator.emu.Box4
import uk.jj.oneemulator.emu.Engines
import uk.jj.oneemulator.emu.GameActivity
import uk.jj.oneemulator.emu.GameActivity.Phase
import uk.jj.oneemulator.emu.Players
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.ui.theme.LocalCalm
import uk.jj.oneemulator.ui.theme.LocalSkin
import uk.jj.oneemulator.ui.theme.OneTheme
import kotlin.math.roundToInt

/** Everything drawn over a game: the way in, the pause menu, messages and problems. */
@Composable
fun GameLayer(a: GameActivity) {
    val set by Store.settings.flow.collectAsState(); val c = LocalContext.current
    val calm = set.lightMotion || remember { runCatching { Global.getFloat(c.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
    OneTheme(set.theme, set.accent, calm) {
        val locked by uk.jj.oneemulator.core.Lock.locked.collectAsState()
        if (locked) LockScreen() else Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(a.phase == Phase.LOADING, enter = fadeIn(tween(0)), exit = fadeOut(tween(420))) { Arriving(a) }
            if (a.phase == Phase.FAILED) Failed(a)
            if (a.phase == Phase.PLAYING && a.onTv != null && !a.split && !a.editing) OnTv(a)
            if (a.editing) PadEditor(a)
            if (a.phase == Phase.PLAYING && a.joined && a.hostPaused && !a.menuOpen) HostPaused(a)
            PauseMenu(a)
            WonBanner(a, Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout))
            a.leaveProblem?.let { LeaveProblem(a, it) }
            if (a.leaving) Leaving()
            Message(a)
        }
    }
}

/** What the phone shows while the game's on a television: just enough to say so. */
@Composable
private fun BoxScope.OnTv(a: GameActivity) {
    val real by Store.play.flow.collectAsState(); val colour = remember { gameColour(a.game) }; val shape = RoundedCornerShape(24.dp)
    val row = !a.upright
    Box(Modifier.align(if (row) Alignment.Center else Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(top = if (row) 0.dp else 54.dp).widthIn(max = if (row) 300.dp else 330.dp).clip(shape)
        .background(if (real.padStyle == PadStyle.REAL) Color(0xF0080A12) else Color.Transparent).background(Brush.radialGradient(listOf(colour.copy(alpha = 0.42f), Color.Transparent))).border(1.dp, Color.White.copy(alpha = 0.12f), shape).padding(22.dp), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Cover(a.game, Modifier.width(if (row) 84.dp else 124.dp).aspectRatio(0.74f), corner = 14.dp)
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Tv, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.8f)); Spacer(Modifier.width(8.dp)); Text(text(R.string.tv_on, a.onTv ?: ""), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** The pad editor's own panel: over the picture, clear of the buttons being moved. */
@Composable
private fun BoxScope.PadEditor(a: GameActivity) {
    val s = LocalSkin.current; val shape = RoundedCornerShape(24.dp); val row = !a.upright
    DisposableEffect(Unit) { onDispose { a.editorAt = null } }
    Column(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(top = if (row) 10.dp else 40.dp, start = 12.dp, end = 12.dp).widthIn(max = if (row) 390.dp else 440.dp)
        .onGloballyPositioned { val b = it.boundsInRoot(); a.editorAt = Box4(b.left, b.top, b.right, b.bottom) }.clip(shape).background(s.bg.copy(alpha = 0.97f)).border(1.dp, s.line, shape).padding(top = 12.dp, bottom = 10.dp)) {
        // With the phone's text made large, the heading gets a line of its own.
        val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
        if (large) Text(text(R.string.edit_title), Modifier.padding(start = 18.dp, end = 12.dp, bottom = 8.dp), color = s.text, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.padding(start = 18.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { if (!large) Text(text(R.string.edit_title), color = s.text, style = MaterialTheme.typography.titleMedium, maxLines = 2, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 16.sp, 0.5.sp)); if (a.editPick == null) Text(text(R.string.edit_help), color = s.muted, style = MaterialTheme.typography.bodySmall) }
            QuietButton(text(R.string.reset)) { a.resetSpots() }; Spacer(Modifier.width(8.dp)); SmallButton(text(R.string.done)) { a.stopEditing() }
        }
        Segments(listOf(false to a.sys.name, true to text(R.string.this_game)), a.editOwn, Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp)) { a.chooseEditOwn(it) }
        val id = a.editPick
        if (id == null) Slide(text(R.string.pad_strength), a.editFade, 20, 100, 10) { a.chooseEditFade(it) }
        else {
            val menu = id == "MENU"
            Slide(text(R.string.edit_size), (a.editSpot.size * 100).roundToInt(), 50, 200, 5, done = { a.changeSpot { it } }) { n -> a.changeSpot(false) { it.copy(size = n / 100f) } }
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 14.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                // Even thirds, or their own widths when the phone's text is large.
                val share = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f) Modifier else Modifier.weight(1f)
                if (!menu) Chip(text(R.string.edit_hide), a.editSpot.off, share) { a.changeSpot { it.copy(off = !it.off) } }
                if (id.startsWith("b") || id.startsWith("s")) Chip(text(R.string.edit_rapid), a.editSpot.rapid, share) { a.changeSpot { it.copy(rapid = !it.rapid) } }
                Chip(text(R.string.edit_back), false, share) { a.changeSpot { uk.jj.oneemulator.core.Spot() } }
            }
        }
    }
}

/** The game's cover coming forward in its own light while the machine starts. */
@Composable
private fun Arriving(a: GameActivity) {
    val s = LocalSkin.current; val calm = LocalCalm.current; val colour = remember { gameColour(a.game) }
    val go = rememberInfiniteTransition(label = "arrive"); val breathe by go.animateFloat(0f, 1f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val run by go.animateFloat(0f, 1f, infiniteRepeatable(tween(1250, easing = LinearEasing)), label = "run")
    var here by remember { mutableStateOf(false) }; androidx.compose.runtime.LaunchedEffect(Unit) { here = true }
    val k by animateFloatAsState(if (here) 1f else 0f, tween(if (calm) 0 else 620, easing = FastOutSlowInEasing), label = "in")
    Box(Modifier.fillMaxSize().background(Color(0xFF05060C)), Alignment.Center) {
        a.sys.let { SystemArt(it, Modifier.fillMaxSize().graphicsLayer { alpha = 0.34f * k }, t = 0.2f, strength = 1f) }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(colour.copy(alpha = 0.55f + 0.12f * breathe), colour.copy(alpha = 0.16f), Color.Transparent), center, size.maxDimension * 0.55f))
            drawRect(Brush.verticalGradient(0f to Color(0xB005060C), 0.35f to Color.Transparent, 0.65f to Color.Transparent, 1f to Color(0xE005060C)))
        }
        val art: @Composable (Modifier) -> Unit = { m -> Cover(a.game, m.graphicsLayer { val z = 0.86f + 0.14f * k; scaleX = z; scaleY = z; alpha = k; shadowElevation = 60f; shape = RoundedCornerShape(18.dp) }, corner = 18.dp) }
        val words: @Composable (Alignment.Horizontal) -> Unit = { side ->
            Column(Modifier.widthIn(max = 340.dp).graphicsLayer { alpha = k; translationY = (1 - k) * 40f }, horizontalAlignment = side) {
                SystemChip(a.sys, big = true)
                Text(a.game.title, Modifier.padding(top = 12.dp), color = Color.White, style = MaterialTheme.typography.headlineLarge, textAlign = if (side == Alignment.Start) TextAlign.Start else TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Canvas(Modifier.padding(top = 24.dp).width(210.dp).height(4.dp)) {
                    val r = CornerRadius(size.height / 2); drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = r); val p = a.loadingProgress
                    if (p >= 0) drawRoundRect(Brush.horizontalGradient(listOf(s.a1, s.a2)), size = Size(size.width * p.coerceIn(0.02f, 1f), size.height), cornerRadius = r)
                    else { val w = size.width * 0.34f; val x = (size.width + w) * run - w; val l = x.coerceAtLeast(0f); val e = (x + w).coerceAtMost(size.width); if (e > l) drawRoundRect(Brush.horizontalGradient(listOf(s.a1, s.a2)), Offset(l, 0f), Size(e - l, size.height), r) }
                }
                Text(a.loadingText, Modifier.padding(top = 12.dp).heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodyMedium, textAlign = if (side == Alignment.Start) TextAlign.Start else TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (a.upright) Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) { art(Modifier.width(196.dp).aspectRatio(0.74f)); Spacer(Modifier.height(30.dp)); words(Alignment.CenterHorizontally) }
        else Row(Modifier.padding(28.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) { art(Modifier.width(176.dp).aspectRatio(0.74f)); words(Alignment.Start) }
    }
}

@Composable
private fun Panel(icon: @Composable () -> Unit, title: String, body: String, buttons: @Composable () -> Unit) {
    val s = LocalSkin.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).pointerInput(Unit) { detectTapGestures {} }.steered(title).padding(24.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).clip(RoundedCornerShape(28.dp)).background(s.card).border(1.dp, s.line, RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            icon(); Text(title, Modifier.padding(top = 14.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(body, Modifier.padding(top = 10.dp, bottom = 22.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center); buttons()
        }
    }
}

@Composable
private fun Failed(a: GameActivity) {
    val s = LocalSkin.current
    Box(Modifier.fillMaxSize().background(Color(0xFF05060C))) { SystemArt(a.sys, Modifier.fillMaxSize().graphicsLayer { alpha = 0.3f }, t = 0.2f) }
    Panel({ Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(46.dp), tint = s.warn) }, if (a.joined) text(if (a.sessionSeconds > 0) R.string.join_ended else R.string.join_not) else text(R.string.failed_title, a.game.title), a.error ?: "") { BigButton(text(R.string.back_to_library), modifier = Modifier.fillMaxWidth()) { a.quit(force = true) } }
}

@Composable
private fun LeaveProblem(a: GameActivity, why: String) {
    val s = LocalSkin.current
    Panel({ Icon(Icons.Rounded.Save, null, Modifier.size(42.dp), tint = s.warn) }, text(R.string.leave_problem), why) {
        BigButton(text(R.string.try_again), modifier = Modifier.fillMaxWidth()) { a.quit() }
        QuietButton(text(R.string.back_to_game), modifier = Modifier.padding(top = 10.dp).fillMaxWidth()) { a.stayInGame() }
        QuietButton(text(R.string.leave_anyway), modifier = Modifier.padding(top = 10.dp).fillMaxWidth(), colour = s.danger) { a.quit(force = true) }
    }
}

@Composable
private fun Leaving() = Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), Alignment.Center) { Text(text(R.string.saving), color = Color.White, style = MaterialTheme.typography.titleLarge) }

/** A short message at the top, clear of the thumbs. */
@Composable
private fun BoxScope.Message(a: GameActivity) {
    val s = LocalSkin.current; val now = a.toast; var last by remember { mutableStateOf("") }; if (now != null) last = now
    AnimatedVisibility(now != null, Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(top = if (a.upright) 26.dp else 12.dp, start = 16.dp, end = 16.dp), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        DisposableEffect(Unit) { onDispose { a.toastAt = null } }
        Row(Modifier.widthIn(max = 460.dp).onGloballyPositioned { val b = it.boundsInRoot(); a.toastAt = Box4(b.left, b.top, b.right, b.bottom) }.clip(RoundedCornerShape(18.dp)).background(Color(0xF0141828)).border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp)).padding(start = 18.dp, end = if (a.toastUndo) 8.dp else 18.dp, top = if (a.toastUndo) 6.dp else 13.dp, bottom = if (a.toastUndo) 6.dp else 13.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            Text(last, Modifier.weight(1f, fill = false), color = Color.White, style = MaterialTheme.typography.titleSmall)
            if (a.toastUndo) Row(Modifier.padding(start = 12.dp).heightIn(min = 40.dp).press { a.undoLoad() }.clip(RoundedCornerShape(13.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.AutoMirrored.Rounded.Undo, null, Modifier.size(18.dp), tint = s.a2); Spacer(Modifier.width(6.dp)); Text(text(R.string.undo), color = Color.White, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

// ---------------------------------------------------------------------- the pause menu
@Composable
private fun PauseMenu(a: GameActivity) {
    val s = LocalSkin.current; val calm = LocalCalm.current; val up = a.upright
    var pull by remember(a.menuOpen) { mutableFloatStateOf(0f) }
    AnimatedVisibility(a.menuOpen, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        Box(Modifier.fillMaxSize().background(if (up) Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.12f), 0.4f to Color.Black.copy(alpha = 0.62f)) else Brush.horizontalGradient(0.2f to Color.Black.copy(alpha = 0.12f), 0.7f to Color.Black.copy(alpha = 0.7f))).focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, null, onClickLabel = text(R.string.carry_on)) { a.closeMenu() })
    }
    val t = if (calm) 0 else 300
    Box(Modifier.fillMaxSize(), if (up) Alignment.BottomCenter else Alignment.CenterEnd) {
        AnimatedVisibility(a.menuOpen, enter = (if (up) slideInVertically(tween(t, easing = FastOutSlowInEasing)) { it } else slideInHorizontally(tween(t, easing = FastOutSlowInEasing)) { it }) + fadeIn(tween(t)), exit = (if (up) slideOutVertically(tween(t * 2 / 3)) { it } else slideOutHorizontally(tween(t * 2 / 3)) { it }) + fadeOut(tween(t * 2 / 3))) {
            val shape = if (up) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
            Column((if (up) Modifier.fillMaxWidth().fillMaxHeight(0.74f) else Modifier.width(440.dp).fillMaxHeight()).graphicsLayer { translationY = pull }.clip(shape).background(s.bg).border(1.dp, s.line, shape).pointerInput(Unit) { detectTapGestures {} }
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End + WindowInsetsSides.Bottom))) {
                Column((if (up) Modifier.pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { if (pull > 130.dp.toPx()) a.closeMenu() else pull = 0f }, onDragCancel = { pull = 0f }) { ch, d -> ch.consume(); pull = (pull + d).coerceAtLeast(0f) } } else Modifier)) {
                    if (up) Box(Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally).size(42.dp, 5.dp).clip(CircleShape).background(s.line))
                    Header(a)
                }
                Body(a)
            }
        }
    }
}

@Composable
private fun Header(a: GameActivity) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(a.game, Modifier.width(44.dp).aspectRatio(0.74f), corner = 8.dp, small = true, words = false); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(a.game.title, Modifier.semantics { heading() }, color = s.text, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(a.sys.name, playedFor(a.sessionSeconds)?.let { text(R.string.this_time, it) }).joinToString(" · "), color = s.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RoundButton(Icons.Rounded.Close, text(R.string.carry_on), size = 44.dp) { a.closeMenu() }
    }
}

@Composable
private fun Body(a: GameActivity) {
    val tab = a.menuTab; val extra = a.extra
    DisposableEffect(tab, extra) { a.menuBack = if (extra != null) ({ a.extra = null; true }) else if (tab == 0) null else ({ a.menuTab = 0; true }); onDispose { a.menuBack = null } }
    if (extra != null) { val m = Modifier.fillMaxWidth().fillMaxHeight().steered(extra); when (extra) { Extra.CHEATS -> CheatsPage(a, m); Extra.PARTY -> PartyPage(a, m); Extra.TROPHIES -> TrophiesPage(a, m) }; return }
    Segments(listOf(0 to text(R.string.menu_game), 1 to text(R.string.menu_picture), 2 to text(R.string.menu_controls)), tab, Modifier.padding(horizontal = 18.dp)) { a.menuTab = it }
    val scroll = remember(tab) { androidx.compose.foundation.ScrollState(0) }
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).steered(tab).padding(top = 6.dp, bottom = 22.dp)) { when (tab) { 0 -> GameTabBody(a); 1 -> PictureBody(a); else -> ControlsBody(a) } }
}

@Composable private fun Title(t: String) = Text(t, Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp).semantics { heading() }, color = LocalSkin.current.text, style = MaterialTheme.typography.titleMedium)
@Composable private fun Note(t: String) = Text(t, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalSkin.current.muted, style = MaterialTheme.typography.bodySmall)

@Composable
private fun GameTabBody(a: GameActivity) {
    val s = LocalSkin.current; val p by Store.play.flow.collectAsState()
    val first = remember { FocusRequester() }; var more by remember { mutableIntStateOf(0) }; var again by remember { mutableStateOf(false) }
    val slots = remember(a.slotsVersion) { Saves.slots(a.game) }
    val free = remember(a.slotsVersion) { Saves.SLOTS.firstOrNull { n -> slots.none { it.first == n } } }
    var full by remember { mutableStateOf(false) }

    BigButton(text(R.string.carry_on), Icons.Rounded.PlayArrow, Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp).fillMaxWidth().focusRequester(first)) { a.closeMenu() }
    // Opened from a controller, the first thing is ready to press.
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    if (a.joined) {
        // The game is on the other phone: saving, speed and the rest are its business.
        Note(text(R.string.join_note, a.hostName)); ClipRow(a)
        QuietButton(text(R.string.leave), Icons.AutoMirrored.Rounded.ExitToApp, Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp).fillMaxWidth()) { a.quit() }
        return
    }

    Title(text(R.string.moments))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp)) {
        val tall = 92.dp; val shape = RoundedCornerShape(16.dp)
        Column(Modifier.width(tall * 1.33f).press { if (free != null) a.saveSlot(free) else full = true }) {
            Column(Modifier.fillMaxWidth().height(tall).clip(shape).background(Brush.linearGradient(listOf(s.a1.copy(alpha = 0.26f), s.a2.copy(alpha = 0.22f)))).border(1.5.dp, Brush.linearGradient(listOf(s.a1, s.a2)), shape), Arrangement.Center, Alignment.CenterHorizontally) { Icon(Icons.Rounded.AddAPhoto, null, Modifier.size(26.dp), tint = s.text) }
            FitText(text(R.string.save_now), s.text, MaterialTheme.typography.labelLarge, Modifier.padding(top = 7.dp).fillMaxWidth())
        }
        for ((n, at) in slots) Column(Modifier.width(tall * 1.33f).press(label = text(R.string.moment_load), onLong = { more = n }) { a.loadSlot(n) }) {
            Box(Modifier.fillMaxWidth().height(tall).clip(shape).background(s.cardHi).border(1.dp, s.line, shape)) {
                val f = Saves.slotShot(a.game, n); if (f.exists()) Pic(f, Modifier.fillMaxSize(), pixels = a.sys.id !in Engines.threeD)
                if (a.busySlot == n) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
                val name = text(R.string.moment_options)
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(34.dp).semantics { contentDescription = name }.press { more = n }.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) { Icon(Icons.Rounded.MoreVert, null, Modifier.size(18.dp), tint = Color.White) }
            }
            Text(ago(at), Modifier.padding(top = 7.dp).fillMaxWidth(), color = s.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
    if (a.canUndo) QuietButton(text(R.string.undo_load), Icons.AutoMirrored.Rounded.Undo, Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp).fillMaxWidth()) { a.undoLoad() }

    Title(text(R.string.speed))
    val now = if (a.fast) p.fast else if (a.slow) 0.5f else 1f
    Segments(listOf(0.5f to "½×", 1f to "1×", 2f to "2×", 3f to "3×", 5f to "5×"), now, Modifier.padding(horizontal = 18.dp)) { a.chooseSpeed(it) }

    ClipRow(a)
    if (a.cheatsOffered || a.partyOffered || a.trophiesOn) Card(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
        var line = false; val sheet by a.cheats.flow.collectAsState()
        if (a.cheatsOffered) { Opens(Icons.Rounded.AutoFixHigh, text(R.string.cheats), if (sheet.on.isEmpty()) text(R.string.cheats_sub) else androidx.compose.ui.res.pluralStringResource(R.plurals.cheats_on, sheet.on.size, sheet.on.size), on = sheet.on.isNotEmpty()) { a.extra = Extra.CHEATS }; line = true }
        if (a.partyOffered) { if (line) Line(); Opens(Icons.Rounded.PhonelinkRing, text(R.string.party), a.party?.let { text(R.string.party_open, a.partyCode) } ?: text(R.string.party_sub), on = a.party != null) { a.extra = Extra.PARTY }; line = true }
        if (a.trophiesOn) { if (line) Line(); Opens(Icons.Rounded.EmojiEvents, text(R.string.trophies), when (a.trophyState) { "ready" -> text(R.string.trophies_count, a.trophyList.count { it.won }, a.trophyList.size); "none" -> text(R.string.trophies_none_short); "wait" -> text(R.string.trophies_wait); else -> text(R.string.trophies_trouble) }) { a.extra = Extra.TROPHIES } }
    }

    if (a.discs > 1) { Title(text(R.string.disc)); Segments((0 until a.discs).map { it to (it + 1).toString() }, a.disc, Modifier.padding(horizontal = 18.dp)) { a.changeDisc(it) }; Note(text(R.string.disc_note)) }

    Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 24.dp), Arrangement.spacedBy(10.dp)) {
        QuietButton(text(R.string.start_over), Icons.Rounded.Replay, Modifier.weight(1f)) { again = true }
        QuietButton(text(R.string.leave), Icons.AutoMirrored.Rounded.ExitToApp, Modifier.weight(1f)) { a.quit() }
    }
    Note(text(a.leaveNote))

    if (more > 0) MomentSheet(a, more) { more = 0 }
    if (again) Ask(text(R.string.start_over_title), text(R.string.start_over_body), text(R.string.start_over), onNo = { again = false }) { again = false; a.restart() }
    if (full) { val old = slots.lastOrNull(); Ask(text(R.string.full_title), text(R.string.full_body, old?.let { ago(it.second) } ?: ""), text(R.string.replace), onNo = { full = false }) { full = false; if (old != null) a.saveSlot(old.first) } }
}

/** The phone the game's on has its menu up. */
@Composable
private fun HostPaused(a: GameActivity) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text(text(R.string.join_paused, a.hostName), Modifier.padding(24.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 20.dp, vertical = 14.dp), color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
}

/** Saves the last half minute, and shares it once it's saved. */
@Composable
private fun ClipRow(a: GameActivity) {
    if (!a.clipOn && (a.clipDropped || a.clipBroke)) Note(text(if (a.clipDropped) R.string.clip_dropped else R.string.clip_broke))
    if (!a.clipOn && a.clipSaved == null) return
    Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 24.dp), Arrangement.spacedBy(10.dp)) {
        if (a.clipOn) QuietButton(text(if (a.clipBusy) R.string.clip_saving else R.string.clip_save), Icons.Rounded.Movie, Modifier.weight(1f)) { a.saveClip() }
        if (a.clipSaved != null) QuietButton(text(R.string.clip_share), Icons.Rounded.Share, if (a.clipOn) Modifier else Modifier.weight(1f)) { shareClip(a) }
    }
}

@Composable
private fun MomentSheet(a: GameActivity, n: Int, close: () -> Unit) {
    val s = LocalSkin.current; val at = remember { Saves.slot(a.game, n).lastModified() }
    Sheet(close) { hide ->
        Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            val f = Saves.slotShot(a.game, n); if (f.exists()) Pic(f, Modifier.width(104.dp).aspectRatio(1.33f).clip(RoundedCornerShape(12.dp)), pixels = a.sys.id !in Engines.threeD)
            Text(ago(at), color = s.text, style = MaterialTheme.typography.titleLarge)
        }
        SheetRow(Icons.Rounded.PlayArrow, text(R.string.moment_load)) { hide { a.loadSlot(n) } }
        SheetRow(Icons.Rounded.Save, text(R.string.moment_replace), text(R.string.moment_replace_sub)) { hide { a.saveSlot(n) } }
        SheetRow(Icons.Rounded.DeleteOutline, text(R.string.delete), tint = s.danger) { hide { a.deleteSlot(n) } }
    }
}

@Composable
private fun PictureBody(a: GameActivity) {
    val p by Store.play.flow.collectAsState(); val sys = a.sys
    Title(text(R.string.pic_style)); Looks(a.menuShot, Engines.look(sys, a.game, p)) { a.chooseLook(it) }
    if (sys.id == "nds") { Title(text(R.string.pic_screens)); Twins(a.upright, if (a.upright) p.twinUpright else p.twinSideways) { a.twin = it }; Note(text(if (a.upright) R.string.pic_screens_note_up else R.string.pic_screens_note_side))
        if (a.onTv != null) Segments(listOf(false to text(R.string.tv_lower_phone), true to text(R.string.tv_lower_tv)), p.tvBoth, Modifier.padding(horizontal = 18.dp)) { a.chooseTvBoth(it) } }
    else { Title(text(R.string.pic_size)); Segments(Fit.entries.map { it to text(fitName(it)) }, Engines.fit(sys, a.game, p), Modifier.padding(horizontal = 18.dp)) { a.chooseFit(it) }
        Note(text(when (Engines.fit(sys, a.game, p)) { Fit.FIT -> R.string.fit_fit_note; Fit.WHOLE -> R.string.fit_whole_note; Fit.FILL -> R.string.fit_fill_note })) }
    Quality(sys.id, p.quality[sys.id] ?: 0, a.step) { a.chooseQuality(it) }
    Spacer(Modifier.height(14.dp))
    Card(Modifier.padding(horizontal = 18.dp)) {
        Toggle(text(R.string.pic_own), text(R.string.pic_own_sub), a.ownPicture(p)) { a.ownPicture(it) }
        Line(); Slide(text(R.string.pic_glow), p.glow, 0, 100, 10) { n -> a.keepAndArrange { it.copy(glow = n) } }
        Line(); Toggle(text(R.string.pic_corners), null, p.corners) { b -> a.keepAndArrange { it.copy(corners = b) } }
    }
}

/** How sharply a 3D system is drawn. Shows nothing for systems that have only their own dots. */
@Composable
fun Quality(sys: String, chosen: Int, step: Int, pick: (Int) -> Unit) {
    val names = when (sys) { "n64", "dc" -> listOf("480p", "720p", "960p", "1080p"); "psp" -> listOf("272p", "544p", "816p", "1088p"); "ps1" -> listOf("240p", "480p"); else -> return }
    Title(text(R.string.pic_quality))
    val items = listOf(0 to text(R.string.auto)) + names.mapIndexed { i, n -> (if (sys == "ps1") i * 2 + 1 else i + 1) to n }
    val on = if (sys == "ps1" && chosen > 0) (if (chosen > 2) 3 else 1) else chosen
    Segments(items, on, Modifier.padding(horizontal = 18.dp)) { pick(it) }
    val now = if (sys == "ps1") names[if (step > 2) 1 else 0] else names.getOrElse(step - 1) { names.last() }
    Note(if (chosen == 0) text(R.string.pic_quality_auto, now) else text(R.string.pic_quality_note))
}

@Composable
private fun ControlsBody(a: GameActivity) {
    val p by Store.play.flow.collectAsState(); val sys = a.sys; val c = LocalContext.current
    Title(text(R.string.pad)); PadStyles(sys, p.padStyle) { a.choosePadStyle(it) }
    Card(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
        Row(Modifier.fillMaxWidth().press(scale = 0.99f) { a.startEditing() }.heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(text(R.string.edit_open), color = LocalSkin.current.text, style = MaterialTheme.typography.titleMedium); Text(text(R.string.edit_open_sub), color = LocalSkin.current.muted, style = MaterialTheme.typography.bodyMedium) }; Icon(Icons.Rounded.OpenWith, null, Modifier.size(22.dp), tint = LocalSkin.current.a1) }
        Line(); Slide(text(R.string.pad_strength), Engines.fade(sys, a.game, p), 20, 100, 10) { a.chooseFade(it) }
        Line(); Slide(text(R.string.pad_size), p.padSize, 70, 130, 5) { n -> a.keepAndArrange { it.copy(padSize = n) } }
        Line(); Toggle(text(R.string.pad_feel), null, p.padHaptics) { b -> a.keepAndArrange { it.copy(padHaptics = b) } }
    }
    if (a.canTilt) {
        Title(text(R.string.tilt)); val t = Engines.tilt(a.game, p)
        Segments(listOf(Tilt.OFF to text(R.string.tilt_off), Tilt.STEER to text(R.string.tilt_steer), Tilt.LEAN to text(R.string.tilt_lean)), t, Modifier.padding(horizontal = 18.dp)) { a.chooseTilt(it) }
        Note(text(when (t) { Tilt.OFF -> R.string.tilt_off_note; Tilt.STEER -> R.string.tilt_steer_note; Tilt.LEAN -> R.string.tilt_lean_note }))
        if (t != Tilt.OFF) Card(Modifier.padding(horizontal = 18.dp)) { Slide(text(R.string.tilt_reach), p.tiltReach, 10, 60, 5, "°") { a.chooseReach(it) } }
    }
    Title(text(R.string.turn)); Segments(Turn.entries.map { it to text(turnName(it)) }, p.turn, Modifier.padding(horizontal = 18.dp)) { a.chooseTurn(it) }
    val own = if (a.joined) emptyList() else Engines.choices(sys)
    if (own.isNotEmpty() || !a.joined && Players.offered(a.game)) {
        Title(sys.name)
        for (ch in own) { Text(text(ch.name), Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp), color = LocalSkin.current.muted, style = MaterialTheme.typography.bodyMedium); Segments(ch.values.map { it.first to text(it.second) }, Engines.chosen(sys, ch, p), Modifier.padding(horizontal = 18.dp)) { a.choose(ch, it) }; if (ch.note != 0) Note(c.getString(ch.note)) else Spacer(Modifier.height(8.dp)) }
        if (Players.offered(a.game)) Card(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) { Toggle(text(R.string.multitap), text(R.string.multitap_sub), a.multitap) { a.chooseMultitap(it) } }
    }
    Title(text(R.string.playing))
    Card(Modifier.padding(horizontal = 18.dp)) {
        Slide(text(R.string.volume), p.volume, 0, 100, 10) { a.chooseVolume(it) }
        Line(); Slide(text(R.string.rumble), p.rumble, 0, 100, 20) { a.chooseRumble(it) }
        Line(); Toggle(text(R.string.tv_use), text(R.string.tv_use_sub), p.tv) { a.chooseTv(it) }
        Line(); Toggle(text(R.string.set_clips), text(R.string.set_clips_sub), p.clips) { a.chooseClips(it) }
        if (Engines.canQuick(sys) && !a.joined) { Line(); Toggle(text(R.string.quick_buttons), text(R.string.quick_buttons_sub), p.quick) { b -> a.keepAndTune { it.copy(quick = b) } } }
    }
}

fun turnName(t: Turn) = when (t) { Turn.AUTO -> R.string.turn_auto; Turn.UPRIGHT -> R.string.turn_upright; Turn.SIDEWAYS -> R.string.turn_sideways }
