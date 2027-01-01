package uk.jj.oneemulator.ui

import android.app.Activity
import android.provider.Settings.Global
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.ui.theme.LocalSkin
import uk.jj.oneemulator.ui.theme.OneTheme

/** True on tablets, unfolded phones and phones held sideways: the tabs move to the side and pages use two columns. */
val LocalWide = staticCompositionLocalOf { false }
/** Space the docked bar takes at the bottom, so lists can scroll clear of it. */
val LocalFoot = staticCompositionLocalOf<Dp> { 0.dp }

@Composable
fun OneRoot(opening: Boolean = false) {
    val set by Store.settings.flow.collectAsState()
    val c = LocalContext.current
    // "Remove animations" on the phone counts as asking for fewer here too.
    val calm = set.lightMotion || remember { runCatching { Global.getFloat(c.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
    OneTheme(set.theme, set.accent, calm) {
        val s = LocalSkin.current
        var intro by remember { mutableStateOf(opening) }
        var shown by remember { mutableStateOf(!opening) }
        val locked by uk.jj.oneemulator.core.Lock.locked.collectAsState()
        // A game asked for from the home screen waits for the lock.
        androidx.compose.runtime.LaunchedEffect(locked, Play.waiting) { if (!locked) Play.waiting?.let { id -> Play.waiting = null; Play.fromHome(c, id) } }
        val view = LocalView.current
        val art = Nav.overArt
        SideEffect {
            (view.context as? Activity)?.window?.let { w -> WindowCompat.getInsetsController(w, view).run { val dark = !s.light || (intro && !shown); isAppearanceLightStatusBars = !dark && !art; isAppearanceLightNavigationBars = !dark } }
        }
        Box(Modifier.fillMaxSize().background(s.bg)) {
            if (shown) {
                val k by animateFloatAsState(if (intro) 0f else 1f, tween(if (calm) 200 else 520, easing = FastOutSlowInEasing), label = "arrive")
                Box(Modifier.graphicsLayer { alpha = if (opening) k else 1f; val z = if (opening && !calm) 1.06f - 0.06f * k else 1f; scaleX = z; scaleY = z }) { if (locked) LockScreen() else Shell(calm) }
            }
            if (intro) Opening(calm, onLeaving = { shown = true }, onDone = { intro = false })
        }
    }
}

@Composable
private fun Shell(calm: Boolean) = BoxWithConstraints(Modifier.fillMaxSize().steered(Nav.top, Nav.tab)) {
    val wide = maxWidth >= 600.dp
    val foot = if (wide) 0.dp else 64.dp
    val keep = rememberSaveableStateHolder()
    BackHandler(Nav.stack.isNotEmpty() || Nav.tab != Tab.HOME) { if (!Nav.close()) Nav.go(Tab.HOME) }
    CompositionLocalProvider(LocalWide provides wide, LocalFoot provides foot) {
        SharedTransitionLayout {
            CompositionLocalProvider(LocalShared provides this) {
                AnimatedContent(Nav.top, Modifier.fillMaxSize(), transitionSpec = { move(calm, targetState is Page.Game || initialState is Page.Game) }, label = "page", contentKey = { it?.toString() ?: "tabs" }) { page ->
                    CompositionLocalProvider(LocalPageScope provides this) {
                        keep.SaveableStateProvider(page?.toString() ?: "tabs") {
                            when (page) {
                                null -> Tabs(wide, calm)
                                is Page.Game -> GamePage(page)
                                is Page.System -> SystemPage(page.id)
                                Page.Search -> SearchPage()
                                Page.Add -> AddPage()
                                Page.Licences -> LicencesPage()
                                Page.Controllers -> ControllersPage()
                                Page.Join -> JoinPage()
                                Page.Safety -> SafetyPage()
                                Page.Trophies -> AccountPage()
                            }
                        }
                    }
                }
            }
        }
        if (Nav.top != null) Veils()
        Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(bottom = foot + 14.dp)) { Overlays() }
    }
}

/** Soft edges on full pages, so words never run into the clock or into Android's three buttons. (A swipe bar is thin enough to leave alone.) */
@Composable
private fun Veils() {
    val s = LocalSkin.current; val bars = WindowInsets.systemBars.asPaddingValues()
    val top = bars.calculateTopPadding(); val bottom = bars.calculateBottomPadding()
    val k by animateFloatAsState(if (Nav.overArt) 0f else 1f, tween(200), label = "veil")
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(top + 10.dp).graphicsLayer { alpha = k }.background(Brush.verticalGradient(0.6f to s.bg.copy(alpha = 0.94f), 1f to s.bg.copy(alpha = 0f))))
        if (bottom > 30.dp) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom + 18.dp).background(Brush.verticalGradient(0f to s.bg.copy(alpha = 0f), 0.32f to s.bg.copy(alpha = 0.94f))))
    }
}

/** Pages slide in from the side; a game's page fades, because its cover flies there by itself. */
private fun move(calm: Boolean, fade: Boolean): ContentTransform = when {
    calm -> fadeIn(tween(160)) togetherWith fadeOut(tween(120))
    fade -> fadeIn(tween(340)) togetherWith fadeOut(tween(260))
    Nav.back -> (slideInHorizontally(tween(340)) { -it / 5 } + fadeIn(tween(300))) togetherWith (slideOutHorizontally(tween(340)) { it / 3 } + fadeOut(tween(220)))
    else -> (slideInHorizontally(tween(340)) { it / 3 } + fadeIn(tween(300))) togetherWith (slideOutHorizontally(tween(340)) { -it / 5 } + fadeOut(tween(220)))
}

@Composable
private fun Tabs(wide: Boolean, calm: Boolean) {
    val keep = rememberSaveableStateHolder()
    val body: @Composable (Modifier) -> Unit = { m ->
        AnimatedContent(Nav.tab, m, transitionSpec = { if (calm) fadeIn(tween(140)) togetherWith fadeOut(tween(100)) else (fadeIn(tween(260)) + scaleIn(tween(300), 0.975f)) togetherWith (fadeOut(tween(140)) + scaleOut(tween(200), 1.015f)) }, label = "tab") { t ->
            keep.SaveableStateProvider(t.name) { when (t) { Tab.HOME -> HomeTab(); Tab.GAMES -> GamesTab(); Tab.SYSTEMS -> SystemsTab(); Tab.SETTINGS -> SettingsTab() } }
        }
    }
    if (wide) Row(Modifier.fillMaxSize()) { SideBar(); body(Modifier.weight(1f).fillMaxHeight()) }
    else Box(Modifier.fillMaxSize()) { body(Modifier.fillMaxSize()); DockedBar(Modifier.align(Alignment.BottomCenter)) }
}

private data class TabLook(val tab: Tab, val name: Int, val on: ImageVector, val off: ImageVector)
private val looks = listOf(
    TabLook(Tab.HOME, R.string.tab_home, Icons.Rounded.Home, Icons.Outlined.Home),
    TabLook(Tab.GAMES, R.string.tab_games, Icons.Rounded.GridView, Icons.Outlined.GridView),
    TabLook(Tab.SYSTEMS, R.string.tab_systems, Icons.Rounded.SportsEsports, Icons.Outlined.SportsEsports),
    TabLook(Tab.SETTINGS, R.string.tab_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
)

/** The bar along the bottom: full width, solid, and always against the bottom edge. */
@Composable
private fun DockedBar(modifier: Modifier) {
    val s = LocalSkin.current
    Column(modifier.fillMaxWidth().background(s.bar).drawBehind { drawLine(s.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
        Row(Modifier.fillMaxWidth().height(64.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) { looks.forEach { TabButton(it, Modifier.weight(1f)) } }
    }
}

@Composable
private fun SideBar() {
    val s = LocalSkin.current
    Column(Modifier.fillMaxHeight().background(s.bar).drawBehind { drawLine(s.line, Offset(size.width, 0f), Offset(size.width, size.height), 1.dp.toPx()) }
        .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).width(84.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        looks.forEach { TabButton(it, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun TabButton(l: TabLook, modifier: Modifier) {
    val s = LocalSkin.current
    val on = Nav.tab == l.tab
    val w by animateDpAsState(if (on) 60.dp else 36.dp, spring(dampingRatio = 0.68f, stiffness = 420f), label = "pill")
    val a by animateFloatAsState(if (on) 1f else 0f, label = "pillFade")
    val col by animateColorAsState(if (on) s.text else s.faint, label = "tab")
    Column(modifier.height(62.dp).semantics { selected = on }.press(role = Role.Tab, scale = 0.94f) { Nav.go(l.tab) }, Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(w, 32.dp).clip(CircleShape).drawBehind { drawRect(s.accent, alpha = a * (if (s.light) 0.18f else 0.30f)) }, Alignment.Center) { Icon(if (on) l.on else l.off, null, Modifier.size(24.dp), tint = if (on) (if (s.light) s.a1 else s.text) else s.faint) }
        Spacer(Modifier.height(3.dp))
        FitText(stringResource(l.name), col, MaterialTheme.typography.labelMedium, Modifier.padding(horizontal = 3.dp))
    }
}
