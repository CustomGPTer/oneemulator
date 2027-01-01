package uk.jj.oneemulator.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Shape
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.library.Title
import uk.jj.oneemulator.ui.theme.LocalCalm
import uk.jj.oneemulator.ui.theme.LocalSkin
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.min
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.absoluteValue
import kotlin.math.sin

/** Everything the player can see now, one entry per title, worked out once and shared by the tabs. */
@Composable
fun rememberTitles(): List<Title> {
    val d by Library.data.collectAsState(); val s by Store.settings.flow.collectAsState()
    return remember(d.games, s.region, s.partners) { Library.titles(d.games.filter { g -> s.partners || g.gameSystem?.partner == null }, s.region) }
}

@Composable
fun HomeTab() {
    val titles = rememberTitles()
    val d by Library.data.collectAsState()
    if (titles.isEmpty()) { Welcome(d.sources.isNotEmpty()); return }
    val p by Store.player.flow.collectAsState()
    val byId = remember(d.games) { d.games.associateBy { it.id } }
    val recent = remember(p.recent, byId) { p.recent.mapNotNull(byId::get) }
    val fav = remember(p.favourites, byId) { p.favourites.mapNotNull(byId::get) }
    val added = remember(titles) { titles.map { it.main }.filter { it.system != "unsorted" }.sortedByDescending { it.added }.take(18) }
    val hero = remember(recent, fav, added) { (recent.take(4) + fav.take(3) + added.take(5)).distinctBy { it.id }.take(6) }
    val groups = remember(titles) { titles.groupBy { it.main.system } }
    val pager = rememberPagerState { hero.size }
    var menu by remember { mutableStateOf<Game?>(null) }
    val list = rememberLazyListState()
    val wide = LocalWide.current
    val now = hero.getOrNull(pager.currentPage)
    val v by Covers.version.collectAsState()
    Box(Modifier.fillMaxSize()) {
        Glow(remember(now?.id, v) { gameColour(now) })
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = LocalFoot.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp)) {
            item(key = "hero") { Hero(hero, pager, wide) { menu = it } }
            if (recent.size > 1) item(key = "continue") {
                Column(Modifier.padding(top = 26.dp)) {
                    Heading(text(R.string.row_continue)); Spacer(Modifier.height(10.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(recent.take(14), key = { it.id }) { g -> MomentTile(g) { menu = g } } }
                }
            }
            if (fav.isNotEmpty()) item(key = "fav") { TileRow(text(R.string.row_favourites), fav, "fav") { menu = it } }
            item(key = "added") { TileRow(text(R.string.row_added), added, "added") { menu = it } }
            item(key = "dice") { Dice(titles) }
            Systems.all.filter { groups[it.id] != null }.forEach { sys ->
                item(key = "sys-${sys.id}") {
                    val all = groups.getValue(sys.id)
                    TileRow(sys.name, all.take(16).map { it.main }, sys.id, showSystem = false, action = if (all.size > 3) text(R.string.see_all, all.size) else null, onAction = { Nav.open(Page.System(sys.id)) }) { menu = it }
                }
            }
        }
        HomeBar(remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 160 } }.value)
    }
    menu?.let { QuickMenu(it) { menu = null } }
}

@Composable
private fun HomeBar(scrolled: Boolean) {
    val s = LocalSkin.current
    val a by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, tween(220), label = "bar")
    Row(Modifier.fillMaxWidth().drawBehind { drawRect(Brush.verticalGradient(listOf(s.bg.copy(alpha = 0.97f * a), s.bg.copy(alpha = 0.90f * a), Color.Transparent), endY = size.height)) }
        .statusBarsPadding().padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        OneMark(Modifier.size(26.dp))
        Spacer(Modifier.width(9.dp))
        Text(text(R.string.app_name), Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        RoundButton(Icons.Rounded.Search, text(R.string.search), size = 44.dp) { Nav.open(Page.Search) }
        Spacer(Modifier.width(8.dp))
        RoundButton(Icons.Rounded.Add, text(R.string.add_games), size = 44.dp) { Nav.open(Page.Add) }
    }
}

/** The app's 1, small. */
@Composable
fun OneMark(modifier: Modifier = Modifier) = Canvas(modifier) {
    val u = size.height / 2.7f; val cx = size.width / 2 + 0.1f * u; val cy = size.height / 2
    val p = androidx.compose.ui.graphics.Path().apply { listOf(.44f to 1.3f, .44f to -1.3f, .03f to -1.3f, -.64f to -.84f, -.64f to -.33f, -.10f to -.67f, -.10f to 1.3f).forEachIndexed { i, (x, y) -> if (i == 0) moveTo(cx + x * u, cy + y * u) else lineTo(cx + x * u, cy + y * u) }; close() }
    drawPath(p, Brush.verticalGradient(listOf(Color(0xFF39D8FF), Color(0xFF6E7BFF), Color(0xFFFF4FC4))))
}

@Composable
private fun Hero(games: List<Game>, pager: PagerState, wide: Boolean, onMenu: (Game) -> Unit) {
    val calm = LocalCalm.current
    Column {
        HorizontalPager(pager, beyondViewportPageCount = 1, key = { games.getOrNull(it)?.id ?: it }) { i ->
            val g = games[i]
            val off = (pager.currentPage - i) + pager.currentPageOffsetFraction
            HeroCard(g, wide, if (calm) 0f else off, onMenu)
        }
        if (games.size > 1) Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            games.indices.forEach { i ->
                val on = pager.currentPage == i
                val w by animateDpAsState(if (on) 22.dp else 7.dp, label = "dot")
                val s = LocalSkin.current
                Box(Modifier.size(w, 7.dp).clip(CircleShape).drawBehind { if (on) drawRect(s.accent) else drawRect(s.faint.copy(alpha = 0.45f)) })
            }
        }
    }
}

/** The big banner: the last moment of the game on a tilted screen, its cover standing in front, and the way back in. */
@Composable
private fun HeroCard(g: Game, wide: Boolean, off: Float, onMenu: (Game) -> Unit) {
    val s = LocalSkin.current
    val sys = g.gameSystem
    val v by Covers.version.collectAsState()
    val p by Store.player.flow.collectAsState()
    val shot = remember(g.id, v) { Saves.resumeShot(g) ?: Covers.local(g, Covers.Kind.SNAP) ?: Covers.local(g, Covers.Kind.TITLE) }
    val going = remember(g.id, p) { Saves.hasResume(g) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 66.dp
    val art: @Composable (Modifier) -> Unit = { m ->
        val colour = gameColour(g)
        Box(m.graphicsLayer { rotationY = off * -26f; translationX = off * size.width * 0.10f; cameraDistance = 14f * density; val k = 1f - 0.08f * off.absoluteValue.coerceAtMost(1f); scaleX = k; scaleY = k }) {
            Box(Modifier.fillMaxSize().drawBehind {
                val glow = colour.copy(alpha = if (s.light) 0.30f else 0.5f)
                if (wide) {
                    // On a wide screen the glow follows the card and ends just past it, or it would stop in a straight line.
                    val far = size.height / 2 + 34.dp.toPx()
                    scale(size.width / size.height * 1.02f, 1f) { drawCircle(Brush.radialGradient(0.55f to glow, 1f to Color.Transparent, center = center, radius = far), far, center) }
                } else {
                    val mid = Offset(size.width / 2, size.height * 0.62f); val far = size.width * 0.72f
                    drawCircle(Brush.radialGradient(listOf(glow, Color.Transparent), mid, far), far, mid)
                }
            })
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(sys?.c3 ?: s.card).border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(26.dp)).press(scale = 0.985f, onLong = { onMenu(g) }) { Nav.open(Page.Game(g.id, "hero")) }) {
                if (shot != null) Pic(shot, Modifier.fillMaxSize(), pixels = sys?.look != uk.jj.oneemulator.library.Look.SMOOTH)
                else if (sys != null) { SystemArt(sys, Modifier.fillMaxSize(), strength = 1.5f); Neon(sys.shape, Color.White.copy(alpha = 0.8f), Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.78f).aspectRatio(1f).padding(end = 18.dp), line = 1.6.dp) }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
            }
            val shared = LocalShared.current; val page = LocalPageScope.current
            val cm = Modifier.align(Alignment.BottomStart).offset(x = 18.dp, y = 30.dp).width(if (wide) 118.dp else 104.dp).aspectRatio(0.74f).graphicsLayer { translationX = off * -46f; shadowElevation = 22f; shape = RoundedCornerShape(14.dp); clip = false }
            Cover(g, if (shared != null && page != null) with(shared) { cm.sharedElement(rememberSharedContentState("cover/${g.id}/hero"), page) } else cm, small = true)
        }
    }
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m.graphicsLayer { alpha = 1f - off.absoluteValue.coerceIn(0f, 1f) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sys != null) SystemChip(sys, big = true)
                p.lastPlayed[g.id]?.let { Text(ago(it), color = s.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1) } ?: listOf(g.year, g.genre).filter { it.isNotBlank() }.joinToString(" · ").let { if (it.isNotEmpty()) Text(it, color = s.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Text(g.title, Modifier.padding(top = 8.dp).semantics { heading() }, color = s.text, style = if (wide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                val c = LocalContext.current
                BigButton(text(if (going) R.string.resume else R.string.play), Icons.Rounded.PlayArrow, Modifier.weight(1f, fill = !wide).widthIn(min = 170.dp)) { Play.start(c, g) }
                val fav = g.id in p.favourites
                RoundButton(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, text(if (fav) R.string.unfavourite else R.string.favourite_add), size = 54.dp, on = fav) { Store.toggleFavourite(g.id) }
            }
        }
    }
    if (wide) Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = top), Arrangement.spacedBy(30.dp), Alignment.CenterVertically) {
        words(Modifier.weight(1f)); art(Modifier.weight(1f).widthIn(max = 460.dp).aspectRatio(1.42f).padding(bottom = 30.dp))
    } else Column(Modifier.fillMaxWidth().padding(top = top)) {
        art(Modifier.padding(horizontal = 20.dp).fillMaxWidth().aspectRatio(1.28f)); words(Modifier.padding(start = 20.dp, end = 20.dp, top = 44.dp))
    }
}

/** A game left half way: a wide picture of the moment, and one tap back into it. */
@Composable
private fun MomentTile(g: Game, onLong: () -> Unit) {
    val s = LocalSkin.current; val sys = g.gameSystem
    val v by Covers.version.collectAsState()
    val p by Store.player.flow.collectAsState()
    val shot = remember(g.id, v, p) { Saves.resumeShot(g) ?: Covers.local(g, Covers.Kind.SNAP) }
    val c = LocalContext.current
    Column(Modifier.width(214.dp).press(label = text(R.string.play), onLong = onLong) { Play.start(c, g) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.52f).clip(RoundedCornerShape(18.dp)).background(sys?.c3 ?: s.card).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))) {
            if (shot != null) Pic(shot, Modifier.fillMaxSize(), pixels = true) else if (sys != null) { SystemArt(sys, Modifier.fillMaxSize(), strength = 1.4f); Neon(sys.shape, Color.White.copy(alpha = 0.6f), Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.8f).aspectRatio(1f).padding(end = 10.dp), line = 1.1.dp, glow = 0.7f) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
            if (sys != null) SystemChip(sys, Modifier.align(Alignment.TopStart).padding(9.dp))
            Box(Modifier.align(Alignment.BottomStart).padding(9.dp).size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.94f)), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp), tint = Color(0xFF0A0C14)) }
            playedFor(p.playSeconds[g.id] ?: 0)?.let { Text(it, Modifier.align(Alignment.BottomEnd).padding(11.dp), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium) }
        }
        Text(g.title, Modifier.padding(top = 8.dp, start = 2.dp), color = s.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        p.lastPlayed[g.id]?.let { Text(ago(it), Modifier.padding(start = 2.dp), color = s.faint, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
    }
}

@Composable
fun TileRow(title: String, games: List<Game>, from: String, showSystem: Boolean = true, action: String? = null, onAction: () -> Unit = {}, onLong: (Game) -> Unit) {
    if (games.isEmpty()) return
    val w = if (LocalWide.current) 136.dp else 118.dp
    Column(Modifier.padding(top = 26.dp)) {
        Heading(title, action = action, onAction = onAction); Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(games, key = { it.id }) { g -> GameTile(g, from, Modifier.width(w), showSystem = showSystem, onLong = onLong) } }
    }
}

/** Can't decide? Opens any game. */
@Composable
private fun Dice(titles: List<Title>) {
    val s = LocalSkin.current
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp).fillMaxWidth().press { titles.filter { it.main.system != "unsorted" }.randomOrNull()?.let { Nav.open(Page.Game(it.main.id)) } }
        .clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(s.a1.copy(alpha = if (s.light) 0.16f else 0.26f), s.a2.copy(alpha = if (s.light) 0.12f else 0.18f)))).border(1.dp, s.line, RoundedCornerShape(22.dp)).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Casino, null, Modifier.size(34.dp), tint = s.a1); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(text(R.string.dice_title), color = s.text, style = MaterialTheme.typography.titleMedium)
            Text(text(R.string.dice_sub), color = s.muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The first thing a new owner sees: machines drifting in the light, and one clear thing to do. */
@Composable
private fun Welcome(hasFolders: Boolean) {
    val s = LocalSkin.current; val calm = LocalCalm.current
    val scan by Library.scan.collectAsState()
    val drift = if (calm) null else rememberInfiniteTransition(label = "drift").animateFloat(0f, 1f, infiniteRepeatable(tween(26_000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    val pick = rememberFolderPicker()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(); val foot = LocalFoot.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Short and wide (a phone on its side): the machines go beside the words, not above them.
        val side = maxWidth > maxHeight && maxHeight < 560.dp
        var words by remember { mutableIntStateOf(0) }
        Glow(s.a1, strength = 1.1f)
        val c = LocalContext.current
        Canvas(Modifier.fillMaxSize()) {
            val shapes = Shape.entries; val cols = listOf(Color(0xFF39D8FF), Color(0xFF8B6BFF), Color(0xFFFF7A45), Color(0xFF3FE08A), Color(0xFFFF5FD2), Color(0xFFFFC23D))
            val places = listOf(.18f to .22f, .50f to .15f, .82f to .24f, .31f to .51f, .70f to .52f, .17f to .80f, .49f to .84f, .83f to .80f)
            val t = drift?.value ?: 0.3f
            val y0 = top.toPx(); val room = Size(if (side) size.width * 0.46f else size.width, (if (side) size.height - foot.toPx() else size.height - words) - y0)
            if (words == 0 || room.height < 90.dp.toPx()) return@Canvas
            val r = min(room.width, room.height * 1.15f) * 0.098f
            places.forEachIndexed { i, (x, y) ->
                val a = (t + i * 0.13f) * 6.2832f
                drawNeon(Shapes.path(c, shapes[i % shapes.size].name.lowercase()), cols[i % 6].copy(alpha = if (s.light) 0.85f else 0.72f),
                    Offset(room.width * x + sin(a) * 4.dp.toPx(), y0 + room.height * y + sin(a * 2 + i) * 5.dp.toPx()), r * (0.88f + (i % 3) * 0.14f), 1.5.dp.toPx(), if (s.light) 0.5f else 1f)
            }
        }
        Column(Modifier.align(if (side) Alignment.CenterEnd else Alignment.BottomCenter).then(if (side) Modifier.fillMaxWidth(0.54f) else Modifier.widthIn(max = 520.dp).fillMaxWidth())
            .onSizeChanged { words = it.height }.verticalScroll(rememberScrollState())
            .padding(start = 26.dp, end = 26.dp, top = 14.dp, bottom = LocalFoot.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + (if (side) 14 else 28).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text(if (scan.running) R.string.scanning_title else if (hasFolders) R.string.empty_title else R.string.welcome_title), Modifier.semantics { heading() }, color = s.text, style = MaterialTheme.typography.displayMedium, textAlign = TextAlign.Center)
            Text(if (scan.running) text(R.string.scanning_count, scan.found) else text(if (hasFolders) R.string.empty_body else R.string.welcome_body), Modifier.padding(top = 12.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            BigButton(text(R.string.pick_folder), Icons.Rounded.FolderOpen, Modifier.fillMaxWidth()) { pick() }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                QuietButton(text(R.string.free_games_try), modifier = Modifier.weight(1f)) { uk.jj.oneemulator.library.Sources.addFree(c) }
                QuietButton(text(R.string.other_ways_short), modifier = Modifier.weight(1f)) { Nav.open(Page.Add) }
            }
            Text(pluralStringResource(R.plurals.systems_ready, Systems.builtIn.size, Systems.builtIn.size), Modifier.padding(top = 18.dp), color = s.faint, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}
