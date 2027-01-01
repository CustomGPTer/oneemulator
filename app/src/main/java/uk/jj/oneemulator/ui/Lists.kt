package uk.jj.oneemulator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import uk.jj.oneemulator.R
import uk.jj.oneemulator.TorusLinks
import uk.jj.oneemulator.core.SortBy
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.library.BiosFiles
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.library.Title
import uk.jj.oneemulator.ui.theme.LocalSkin

@Composable private fun foot() = LocalFoot.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp
@Composable private fun columns(): Int { val s by Store.settings.flow.collectAsState(); val w = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp; return if (w < 600) s.columns else (w - 84) / (if (s.columns == 2) 190 else if (s.columns == 3) 142 else 110) }

fun sortTitles(list: List<Title>, by: SortBy): List<Title> {
    val p = Store.player.value
    return when (by) {
        SortBy.NAME -> list.sortedBy { sortKey(it.main.title) }
        SortBy.RECENT -> list.sortedByDescending { t -> t.versions.maxOf { p.lastPlayed[it.id] ?: 0 } }
        SortBy.ADDED -> list.sortedByDescending { it.main.added }
        SortBy.YEAR -> list.sortedWith(compareBy({ it.main.year.toIntOrNull() ?: 9999 }, { sortKey(it.main.title) }))
        SortBy.PLAYED -> list.sortedByDescending { t -> t.versions.sumOf { p.playSeconds[it.id] ?: 0 } }
    }
}
/** "The Legend of..." is found under L. */
fun sortKey(t: String): String = t.lowercase().removePrefix("the ").removePrefix("a ").removePrefix("an ").trimStart()

private val sortNames = mapOf(SortBy.NAME to R.string.sort_name, SortBy.RECENT to R.string.sort_recent, SortBy.ADDED to R.string.sort_added, SortBy.YEAR to R.string.sort_year, SortBy.PLAYED to R.string.sort_played)

@Composable
fun SortSheet(onClose: () -> Unit) {
    val s = LocalSkin.current; val set by Store.settings.flow.collectAsState()
    Sheet(onClose) { hide ->
        Text(text(R.string.sort_by), Modifier.padding(start = 24.dp, bottom = 8.dp), color = s.text, style = MaterialTheme.typography.headlineSmall)
        SortBy.entries.forEach { b -> SheetRow(if (set.sort == b) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.Sort, text(sortNames.getValue(b)), tint = if (set.sort == b) s.a1 else null) { Store.settings.update { it.copy(sort = b) }; hide {} } }
        Text(text(R.string.cover_size), Modifier.padding(start = 24.dp, top = 14.dp, bottom = 10.dp), color = s.muted, style = MaterialTheme.typography.titleSmall)
        Row(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(10.dp)) { listOf(2 to R.string.size_large, 3 to R.string.size_medium, 4 to R.string.size_small).forEach { (n, l) -> Chip(text(l), set.columns == n) { Store.settings.update { it.copy(columns = n) } } } }
        Spacer(Modifier.height(10.dp))
    }
}

/** Every game, with filters. */
@Composable
fun GamesTab() {
    val s = LocalSkin.current
    val titles = rememberTitles(); val set by Store.settings.flow.collectAsState(); val p by Store.player.flow.collectAsState()
    var filter by rememberSaveable { mutableStateOf("") }
    var sorting by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Game?>(null) }
    val present = remember(titles) { titles.groupingBy { it.main.system }.eachCount() }
    val shown = remember(titles, filter, set.sort, p) { sortTitles(titles.filter { t -> when (filter) { "" -> true; "*" -> t.versions.any { it.id in p.favourites }; else -> t.main.system == filter } }, set.sort) }
    val grid = rememberLazyGridState()
    LaunchedEffect(filter, set.sort) { grid.scrollToItem(0) }
    Box(Modifier.fillMaxSize()) {
        Glow(Systems.of(filter)?.c1 ?: s.a1, strength = 0.55f)
        LazyVerticalGrid(GridCells.Fixed(columns().coerceAtLeast(2)), Modifier.fillMaxSize(), grid, PaddingValues(start = 20.dp, end = 20.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp, bottom = foot()),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "top") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(text(R.string.tab_games), Modifier.semantics { heading() }, color = s.text, style = MaterialTheme.typography.displaySmall)
                            Text(pluralStringResource(R.plurals.games, shown.size, shown.size), color = s.muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        RoundButton(Icons.Rounded.Search, text(R.string.search), size = 44.dp) { Nav.open(Page.Search) }
                        Spacer(Modifier.width(8.dp))
                        RoundButton(Icons.AutoMirrored.Rounded.Sort, text(R.string.sort_by), size = 44.dp) { sorting = true }
                    }
                    LazyRow(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Chip(text(R.string.filter_all), filter == "") { filter = "" } }
                        if (p.favourites.isNotEmpty()) item { Chip(text(R.string.row_favourites), filter == "*", dot = Color(0xFFFF5F9E)) { filter = "*" } }
                        items(Systems.all.filter { present[it.id] != null }) { y -> Chip(y.name, filter == y.id, dot = y.c1) { filter = y.id } }
                        if (present["unsorted"] != null) item { Chip(text(R.string.unsorted), filter == "unsorted", dot = s.warn) { filter = "unsorted" } }
                    }
                }
            }
            if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Nothing(text(R.string.no_games_here)) }
            if (filter == "unsorted") item(span = { GridItemSpan(maxLineSpan) }) { Text(text(R.string.unsorted_help), color = s.muted, style = MaterialTheme.typography.bodyMedium) }
            items(shown, key = { it.id }) { t -> GameTile(t.main, "games", Modifier.animateItem(), small = columns() >= 4 && !LocalWide.current, showSystem = filter == "" || filter == "*", onLong = { menu = it }) }
        }
        if (set.sort == SortBy.NAME && shown.size > 60) Letters(shown, grid, Modifier.align(Alignment.CenterEnd))
    }
    if (sorting) SortSheet { sorting = false }
    menu?.let { QuickMenu(it) { menu = null } }
}

/** The alphabet down the side: slide a thumb along it to jump. */
@Composable
private fun Letters(shown: List<Title>, grid: LazyGridState, modifier: Modifier) {
    val s = LocalSkin.current; val v = LocalView.current; val scope = rememberCoroutineScope()
    val first = remember(shown) { LinkedHashMap<Char, Int>().apply { shown.forEachIndexed { i, t -> val c = sortKey(t.main.title).firstOrNull()?.uppercaseChar() ?: '#'; putIfAbsent(if (c.isLetter()) c else '#', i) } } }
    val keys = first.keys.toList()
    var at by remember { mutableIntStateOf(-1) }
    fun jump(y: Float, h: Int) { val i = (y / h * keys.size).toInt().coerceIn(0, keys.lastIndex); if (i != at) { at = i; Feel.tap(v); scope.launch { grid.scrollToItem(first.getValue(keys[i]) + 1) } } }
    Box(modifier) {
        if (at >= 0) Box(Modifier.align(Alignment.CenterStart).offset(x = (-76).dp).size(64.dp).clip(RoundedCornerShape(20.dp)).background(s.accent), Alignment.Center) { Text(keys[at].toString(), color = s.onAccent, style = MaterialTheme.typography.displaySmall) }
        Column(Modifier.width(26.dp).padding(vertical = 8.dp).clearAndSetSemantics {}.pointerInput(keys) { detectVerticalDragGestures(onDragStart = { jump(it.y, size.height) }, onDragEnd = { at = -1 }, onDragCancel = { at = -1 }) { ch, _ -> ch.consume(); jump(ch.position.y, size.height) } }
            .pointerInput(keys) { detectTapGestures(onPress = { jump(it.y, size.height); tryAwaitRelease(); at = -1 }) }, horizontalAlignment = Alignment.CenterHorizontally) {
            keys.forEachIndexed { i, c -> Text(c.toString(), Modifier.padding(vertical = 1.dp), color = if (i == at) s.a1 else s.faint, fontSize = 10.sp, lineHeight = 13.sp, style = MaterialTheme.typography.labelSmall, letterSpacing = 0.sp) }
        }
    }
}

@Composable
fun Nothing(line: String) {
    val s = LocalSkin.current
    Column(Modifier.fillMaxWidth().padding(vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Neon(uk.jj.oneemulator.library.Shape.POCKET, s.faint, Modifier.size(92.dp), line = 1.3.dp, glow = 0.3f)
        Text(line, Modifier.padding(top = 18.dp, start = 24.dp, end = 24.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

/** Every machine: those with games first, then the rest the app can play. */
@Composable
fun SystemsTab() {
    val s = LocalSkin.current
    val titles = rememberTitles()
    val count = remember(titles) { titles.groupingBy { it.main.system }.eachCount() }
    val mine = Systems.all.filter { count[it.id] != null }.sortedByDescending { count[it.id] }
    val rest = Systems.all.filter { count[it.id] == null }
    val w = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    LazyVerticalGrid(GridCells.Fixed(if (w < 600) 2 else (w - 84) / 220), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp, bottom = foot()),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 6.dp)) {
                Text(text(R.string.tab_systems), Modifier.semantics { heading() }, color = s.text, style = MaterialTheme.typography.displaySmall)
                Text(text(R.string.systems_sub), color = s.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(mine, key = { it.id }) { y -> SystemCard(y, count.getValue(y.id)) }
        if (rest.isNotEmpty()) {
            if (mine.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text(text(R.string.systems_more), Modifier.padding(top = 14.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall) }
            items(rest, key = { it.id }) { y -> SystemCard(y, 0) }
        }
    }
}

@Composable
private fun SystemCard(y: GameSystem, n: Int) {
    val shape = RoundedCornerShape(22.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(1.12f).press { Nav.open(Page.System(y.id)) }.clip(shape).background(y.c3).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f))), shape)) {
        SystemArt(y, Modifier.fillMaxSize(), t = 0.15f, strength = if (n > 0) 1.35f else 0.8f)
        Neon(y.shape, if (n > 0) y.c1.lift() else Color.White.copy(alpha = 0.6f), Modifier.align(Alignment.TopEnd).padding(10.dp).size(84.dp), line = 1.35.dp, glow = if (n > 0) 1f else 0.25f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(y.name, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (n > 0) pluralStringResource(R.plurals.games, n, n) else "${y.maker} · ${y.year}", color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}

/** A colour bright enough to read as light on a dark card. */
fun Color.lift(): Color { val b = bright(); return if (b > 0.55f) this else androidx.compose.ui.graphics.lerp(this, Color.White, (0.55f - b).coerceIn(0f, 0.5f)) }

/** One machine: its artwork, what it is, what it still needs, and its games. */
@Composable
fun SystemPage(id: String) {
    val y = Systems.of(id) ?: return
    val s = LocalSkin.current; val c = LocalContext.current
    val all = rememberTitles(); val set by Store.settings.flow.collectAsState(); val p by Store.player.flow.collectAsState()
    val games = remember(all, set.sort, p) { sortTitles(all.filter { it.main.system == id }, set.sort) }
    var sorting by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Game?>(null) }
    val grid = rememberLazyGridState()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val px = with(LocalDensity.current) { 150.dp.toPx() }
    ArtBehindClock { grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset < px }
    Box(Modifier.fillMaxSize().background(s.bg)) {
        LazyVerticalGrid(GridCells.Fixed(columns().coerceAtLeast(2)), Modifier.fillMaxSize(), grid, PaddingValues(start = 20.dp, end = 20.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
                Box(Modifier.bleed(20.dp).height(top + 320.dp)) {
                    SystemArt(y, Modifier.fillMaxSize().clipToBounds().fadeBottom(0.4f).graphicsLayer { if (grid.firstVisibleItemIndex == 0) translationY = grid.firstVisibleItemScrollOffset * 0.42f }, t = 0.15f, strength = 1.5f)
                    Neon(y.shape, y.c1.lift(), Modifier.align(Alignment.TopEnd).padding(top = top + 26.dp, end = 22.dp).size(172.dp).graphicsLayer { if (grid.firstVisibleItemIndex == 0) { translationY = grid.firstVisibleItemScrollOffset * 0.22f; rotationZ = grid.firstVisibleItemScrollOffset * 0.01f } }, line = 1.8.dp)
                    Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 6.dp)) {
                        Text("${y.maker} · ${y.year}", color = s.muted, style = MaterialTheme.typography.titleSmall)
                        Text(y.name, Modifier.semantics { heading() }, color = s.text, style = MaterialTheme.typography.displayMedium)
                        Text(text(y.blurb), Modifier.padding(top = 6.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            y.partner?.let { pt -> item(span = { GridItemSpan(maxLineSpan) }) {
                val have = remember { Play.installed(c, pt) }
                Card(pad = PaddingValues(18.dp)) {
                    Text(text(if (have) R.string.partner_ready else R.string.partner_title, pt.app), color = s.text, style = MaterialTheme.typography.titleMedium)
                    Text(text(R.string.partner_why, y.name, pt.app), Modifier.padding(top = 4.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
                    if (!have) { Spacer(Modifier.height(12.dp)); QuietButton(text(R.string.partner_get, pt.app), Icons.AutoMirrored.Rounded.OpenInNew) { Play.web(c, TorusLinks.app(pt.slug)) } }
                }
            } }
            if (y.bios.isNotEmpty() && y.partner == null) item(span = { GridItemSpan(maxLineSpan) }) { BiosCard(y) }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.games, games.size, games.size), Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.headlineSmall)
                    if (games.size > 1) RoundButton(Icons.AutoMirrored.Rounded.Sort, text(R.string.sort_by), size = 44.dp) { sorting = true }
                }
            }
            if (games.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Nothing(text(R.string.system_empty, y.extensions.take(6).joinToString(", ") { ".$it" }.ifEmpty { ".zip" })) }
            items(games, key = { it.id }) { t -> GameTile(t.main, "sys", Modifier.animateItem(), small = columns() >= 4 && !LocalWide.current, showSystem = false, onLong = { menu = it }) }
        }
        BackButton(Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp), over = true)
    }
    if (sorting) SortSheet { sorting = false }
    menu?.let { QuickMenu(it) { menu = null } }
}

/** Which of a system's own start-up files are in place. */
@Composable
fun BiosCard(y: GameSystem) {
    val s = LocalSkin.current; val v by BiosFiles.changed.collectAsState()
    val have = remember(v) { y.bios.filter { BiosFiles.present(it) } }
    Card(pad = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (have.isNotEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.Memory, null, Modifier.size(22.dp), tint = if (have.isNotEmpty()) s.ok else s.warn); Spacer(Modifier.width(12.dp))
            Text(text(if (have.isNotEmpty()) R.string.bios_ready else R.string.bios_none), color = s.text, style = MaterialTheme.typography.titleMedium)
        }
        Text(text(biosHelp(y)), Modifier.padding(top = 6.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
        y.bios.forEach { b ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (b in have) Icons.Rounded.Check else Icons.Rounded.Close, text(if (b in have) R.string.found else R.string.not_found), Modifier.size(17.dp), tint = if (b in have) s.ok else s.faint); Spacer(Modifier.width(10.dp))
                Text(b.file, Modifier.weight(1f), color = if (b in have) s.text else s.muted, style = MaterialTheme.typography.titleSmall); Text(b.label.replace("Europe", text(R.string.place_europe)).replace("North America", text(R.string.place_america)).replace("Japan", text(R.string.region_japan)), color = s.faint, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Whether a system plays without its start-up file, only plays better with it, or needs it. */
fun biosHelp(y: GameSystem): Int = when (y.id) { "amiga" -> R.string.bios_help_amiga; "mcd", "pce" -> R.string.bios_help_cd; "nes", "n64" -> R.string.bios_help_disk; "arcade" -> R.string.bios_help_neogeo; "lynx" -> R.string.bios_help_needed; else -> R.string.bios_help_better }

/** Finds games as you type. */
@Composable
fun SearchPage() {
    val s = LocalSkin.current
    val titles = rememberTitles()
    var q by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Game?>(null) }
    val focus = remember { FocusRequester() }; val keys = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (q.isEmpty()) runCatching { focus.requestFocus() } }
    val found = remember(titles, q) {
        val words = q.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) emptyList() else titles.filter { t -> val hay = "${t.main.title} ${t.main.gameSystem?.name} ${t.main.gameSystem?.short} ${t.main.year} ${t.main.publisher} ${t.main.genre}".lowercase(); words.all { it in hay } }
            .sortedBy { val n = it.main.title.lowercase(); if (n.startsWith(words[0])) 0 else if (n.contains(" " + words[0])) 1 else 2 }.take(120)
    }
    Box(Modifier.fillMaxSize().background(s.bg).imePadding()) {
        Glow(s.a1, strength = 0.5f)
        Column {
            Row(Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                BackButton()
                Row(Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(18.dp)).background(s.cardHi).border(1.dp, s.line, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = s.muted); Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text(text(R.string.search_hint), color = s.faint, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val label = text(R.string.search)
                        BasicTextField(q, { q = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label }, textStyle = MaterialTheme.typography.bodyLarge.copy(color = s.text), singleLine = true, cursorBrush = SolidColor(s.a1), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys?.hide() }))
                    }
                    if (q.isNotEmpty()) Icon(Icons.Rounded.Close, text(R.string.clear), Modifier.clip(CircleShape).press { q = "" }.padding(6.dp).size(20.dp), tint = s.muted)
                }
            }
            LazyVerticalGrid(GridCells.Fixed(columns().coerceAtLeast(2)), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (found.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Nothing(if (q.isBlank()) text(R.string.search_empty) else text(R.string.search_none, q.trim())) }
                items(found, key = { it.id }) { t -> GameTile(t.main, "search", Modifier.animateItem(), onLong = { menu = it }) }
            }
        }
    }
    menu?.let { QuickMenu(it) { menu = null } }
}
