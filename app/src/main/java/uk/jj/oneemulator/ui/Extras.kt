package uk.jj.oneemulator.ui

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uk.jj.oneemulator.R
import uk.jj.oneemulator.emu.GameActivity
import uk.jj.oneemulator.emu.Trophy
import uk.jj.oneemulator.library.Cheat
import uk.jj.oneemulator.library.Cheats
import uk.jj.oneemulator.ui.theme.LocalCalm
import uk.jj.oneemulator.ui.theme.LocalSkin

/** The pages of the pause menu that open from its first tab. */
enum class Extra { CHEATS, PARTY, TROPHIES }

/** A row of the pause menu that opens a page of its own. */
@Composable
internal fun Opens(icon: ImageVector, title: String, sub: String?, on: Boolean = false, more: Boolean = true, onClick: () -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().press(scale = 0.99f, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = if (on) s.a2 else s.a1); Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { Text(title, color = s.text, style = MaterialTheme.typography.titleMedium); if (sub != null) Text(sub, color = if (on) s.a2 else s.muted, style = MaterialTheme.typography.bodyMedium) }
        if (more) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = s.faint)
    }
}

/** The top of such a page. */
@Composable
private fun Top(title: String, back: () -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, text(R.string.back), size = 44.dp, onClick = back); Spacer(Modifier.width(12.dp))
        Text(title, Modifier.semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall)
    }
}
@Composable internal fun Words(t: String, modifier: Modifier = Modifier) = Text(t, modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalSkin.current.muted, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Entry(v: String, on: (String) -> Unit, label: String, hint: String = "", modifier: Modifier = Modifier, secret: Boolean = false, lines: Int = 1, code: Boolean = false, digits: Boolean = false) {
    val s = LocalSkin.current
    OutlinedTextField(v, on, modifier.fillMaxWidth().padding(vertical = 5.dp), label = { Text(label) }, placeholder = { Text(hint, color = s.faint) }, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 6, shape = RoundedCornerShape(16.dp),
        textStyle = if (code) MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge, visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(capitalization = if (code) KeyboardCapitalization.Characters else KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = if (digits) KeyboardType.Number else if (secret) KeyboardType.Password else if (code) KeyboardType.Ascii else KeyboardType.Text),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = s.a1, unfocusedBorderColor = s.line, focusedLabelColor = s.a1, unfocusedLabelColor = s.muted, cursorColor = s.a1, focusedTextColor = s.text, unfocusedTextColor = s.text))
}

// ---------------------------------------------------------------------- cheats
@Composable
internal fun CheatsPage(a: GameActivity, modifier: Modifier) {
    val s = LocalSkin.current; val sheet by a.cheats.flow.collectAsState()
    var lists by remember { mutableStateOf<List<Cheats.Sheet>?>(null) }; var which by rememberSaveable { mutableIntStateOf(0) }; var find by rememberSaveable { mutableStateOf("") }; var type by remember { mutableStateOf(false) }; var drop by remember { mutableStateOf<Cheat?>(null) }
    LaunchedEffect(Unit) { lists = withContext(Dispatchers.IO) { runCatching { Cheats.find(a, a.game) }.getOrDefault(emptyList()) } }
    val found = lists; val list = found?.getOrNull(which)
    val on = remember(sheet) { sheet.on.map { it.key }.toSet() }
    val shown = remember(list, find) { list?.cheats?.filter { find.isBlank() || it.name.contains(find.trim(), true) } ?: emptyList() }
    Column(modifier) {
        Top(text(R.string.cheats)) { a.extra = null }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).imePadding(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 26.dp)) {
            item(key = "top") {
                Text(text(if (a.pokes) R.string.cheats_note_zx else if (a.trophiesOn) R.string.cheats_note_trophies else R.string.cheats_note), Modifier.padding(bottom = 12.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    QuietButton(text(R.string.cheat_type), Icons.Rounded.Add, Modifier.weight(1f)) { type = true }
                    if (sheet.on.isNotEmpty()) QuietButton(text(R.string.cheats_all_off), null, Modifier.weight(1f)) { a.cheatsOff() }
                }
            }
            if (sheet.mine.isNotEmpty()) {
                item(key = "mine") { Text(text(R.string.cheats_mine), Modifier.padding(top = 20.dp, bottom = 6.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.titleMedium) }
                items(sheet.mine, key = { "m" + it.key }) { c -> CheatRow(c.name, c.code.removePrefix("!").let { if (c.code.startsWith("!")) null else it }, c.key in on, { drop = c }) { a.setCheat(c, it) } }
            }
            item(key = "head") {
                Text(text(R.string.cheats_ready), Modifier.padding(top = 22.dp, bottom = 6.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.titleMedium)
                if (found != null && found.isEmpty()) Text(text(R.string.cheats_none), Modifier.padding(vertical = 6.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
                if (found != null && found.size > 1) Column(Modifier.padding(bottom = 10.dp)) {
                    Text(text(R.string.cheats_versions), Modifier.padding(bottom = 8.dp), color = s.muted, style = MaterialTheme.typography.bodySmall)
                    found.forEachIndexed { i, x -> Row(Modifier.fillMaxWidth().press(scale = 0.99f) { which = i }.heightIn(min = 44.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (i == which) s.a1 else s.faint, CircleShape).padding(5.dp).clip(CircleShape).background(if (i == which) s.a1 else Color.Transparent)); Spacer(Modifier.width(12.dp))
                        Text(x.name, Modifier.weight(1f), color = if (x.fits) s.text else s.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(x.cheats.size.toString(), color = s.faint, style = MaterialTheme.typography.labelMedium)
                    } }
                }
                if (list != null && !list.fits) Text(text(R.string.cheats_other, list.name), Modifier.padding(bottom = 8.dp), color = s.warn, style = MaterialTheme.typography.bodyMedium)
                if (list != null && list.cheats.size > 12) OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), placeholder = { Text(text(R.string.cheats_find), color = s.faint) }, leadingIcon = { Icon(Icons.Rounded.Search, null, tint = s.muted) }, singleLine = true, shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = s.a1, unfocusedBorderColor = s.line, cursorColor = s.a1, focusedTextColor = s.text, unfocusedTextColor = s.text))
                if (list != null && find.isNotBlank() && shown.isEmpty()) Text(text(R.string.search_none, find.trim()), color = s.muted, style = MaterialTheme.typography.bodyMedium)
            }
            itemsIndexed(shown, key = { i, c -> "l$which/$i" + c.key.hashCode() }) { _, c -> CheatRow(c.name, null, c.key in on, null) { a.setCheat(c, it) } }
        }
    }
    if (type) TypeCheat(a) { type = false }
    drop?.let { c -> Ask(text(R.string.cheat_delete), c.name, text(R.string.delete), danger = true, onNo = { drop = null }) { drop = null; a.dropCheat(c) } }
}

@Composable
private fun CheatRow(name: String, code: String?, on: Boolean, delete: (() -> Unit)?, set: (Boolean) -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.bleed(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Toggle(name, code?.let { if (it.length > 48) it.take(48) + "…" else it }, on, set) }
        if (delete != null) Icon(Icons.Rounded.DeleteOutline, text(R.string.delete), Modifier.padding(end = 6.dp).clip(CircleShape).press(onClick = delete).padding(12.dp).size(22.dp), tint = s.muted)
    }
}

@Composable
private fun TypeCheat(a: GameActivity, close: () -> Unit) {
    val s = LocalSkin.current; var name by rememberSaveable { mutableStateOf("") }; var code by rememberSaveable { mutableStateOf("") }; var wrong by remember { mutableStateOf(false) }; val kind = Cheats.kind(a.sys.id); val like = Cheats.example(a.sys.id)
    Sheet(close) { hide -> Column(Modifier.padding(horizontal = 24.dp).imePadding()) {
        Text(text(R.string.cheat_type), color = s.text, style = MaterialTheme.typography.headlineSmall)
        Text(if (kind.isEmpty()) text(R.string.cheat_help_place, like) else text(R.string.cheat_help, kind), Modifier.padding(top = 4.dp, bottom = 12.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
        Entry(name, { name = it }, text(R.string.cheat_name), text(R.string.cheat_name_like))
        Entry(code, { code = it; wrong = false }, text(R.string.cheat_code), like, lines = 2, code = true)
        if (wrong) Text(text(R.string.cheat_wrong, like), Modifier.padding(top = 4.dp), color = s.danger, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(14.dp)); val plain = text(R.string.cheat_plain, a.cheats.value.mine.size + 1)
        BigButton(text(R.string.add), null, Modifier.fillMaxWidth()) { val t = Cheats.tidy(a.sys.id, code); if (t == null) wrong = true else { a.addCheat(Cheat(name.trim().replace('\t', ' ').ifEmpty { plain }, t, mine = true)); hide {} } }
    } }
}

// ---------------------------------------------------------------------- playing with another phone
@Composable
internal fun PartyPage(a: GameActivity, modifier: Modifier) {
    val s = LocalSkin.current; val p = a.party
    Column(modifier) {
        Top(text(R.string.party)) { a.extra = null }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 26.dp)) {
            item {
                Words(text(R.string.party_about))
                Card(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) { Toggle(text(R.string.party_let), text(R.string.party_let_sub), p != null) { a.letIn(it) } }
                if (p != null) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(s.a1.copy(alpha = 0.24f), s.a2.copy(alpha = 0.18f)))).border(1.dp, s.line, RoundedCornerShape(22.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text(R.string.party_code), color = s.muted, style = MaterialTheme.typography.titleSmall)
                        Text(a.partyCode.toList().joinToString(" "), Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = s.text, fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.ExtraBold, fontFamily = uk.jj.oneemulator.ui.theme.Outfit)
                        Text(text(R.string.party_how, p.name), color = s.text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        a.partyAddress?.let { Text(text(R.string.party_address, it), Modifier.padding(top = 8.dp), color = s.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) } ?: Text(text(R.string.party_no_network), Modifier.padding(top = 8.dp), color = s.warn, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                    Text(text(R.string.party_here), Modifier.padding(start = 20.dp, top = 14.dp, bottom = 8.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.titleMedium)
                    Card(Modifier.padding(horizontal = 18.dp)) {
                        Person(1, text(R.string.party_you)); a.partyPeople.forEach { (n, who) -> Line(); Person(n, who) }
                    }
                    if (a.partyPeople.isEmpty()) Words(text(R.string.party_waiting))
                    if (!a.partyRoom) Words(text(R.string.party_one_player))
                }
            }
        }
    }
}
@Composable
private fun Person(n: Int, who: String) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(s.accent), Alignment.Center) { Text(n.toString(), color = s.onAccent, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(14.dp)); Text(who, color = s.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------------- achievements
@Composable
internal fun TrophiesPage(a: GameActivity, modifier: Modifier) {
    val s = LocalSkin.current; val list = a.trophyList; val won = list.count { it.won }
    LaunchedEffect(Unit) { a.readTrophies() }
    Column(modifier) {
        Top(text(R.string.trophies)) { a.extra = null }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 26.dp)) {
            item {
                val state = a.trophyState
                if (list.isEmpty()) Text(text(when (state) { "none" -> R.string.trophies_none; "signin" -> R.string.trophies_signin; "failed" -> R.string.trophies_failed; else -> R.string.trophies_wait }), Modifier.padding(vertical = 8.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge)
                else Column(Modifier.padding(bottom = 14.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) { Text(text(R.string.trophies_count, won, list.size), Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.titleLarge); Text(text(R.string.trophies_points, list.filter { it.won }.sumOf { it.points }, list.sumOf { it.points }), color = s.muted, style = MaterialTheme.typography.bodyMedium) }
                    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(s.cardHi)) { Box(Modifier.fillMaxWidth(won.toFloat() / list.size).height(8.dp).background(Brush.horizontalGradient(listOf(s.a1, s.a2)))) }
                    if (a.cheatsOn) Text(text(R.string.trophies_held), Modifier.padding(top = 10.dp), color = s.warn, style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(list, key = { it.id }) { t -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge(a, t, 52); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = if (t.won) s.text else s.muted, style = MaterialTheme.typography.titleMedium); Text(t.words, color = s.muted, style = MaterialTheme.typography.bodyMedium)
                    if (!t.won && t.progress.isNotEmpty()) Text(t.progress, color = s.a1, style = MaterialTheme.typography.labelMedium)
                    if (t.unsure) Text(text(R.string.trophies_unsure), color = s.faint, style = MaterialTheme.typography.bodySmall)
                }
                Text(t.points.toString(), Modifier.padding(start = 10.dp), color = if (t.won) s.a2 else s.faint, style = MaterialTheme.typography.titleMedium)
            } }
        }
    }
}
@Composable
internal fun Badge(a: GameActivity, t: Trophy, size: Int) {
    val s = LocalSkin.current; val f = remember(t.picture, a.badges) { a.badge(t.picture) }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(s.cardHi), Alignment.Center) { if (f != null) Pic(f, Modifier.size(size.dp)) else Icon(Icons.Rounded.EmojiEvents, null, Modifier.size((size * 0.5f).dp), tint = if (t.won) s.a2 else s.faint) }
}

/** One just won, sliding in at the top. */
@Composable
internal fun WonBanner(a: GameActivity, modifier: Modifier) {
    val s = LocalSkin.current; val calm = LocalCalm.current; val t = a.trophyNow; var last by remember { mutableStateOf<Trophy?>(null) }; if (t != null && last != t) last = t
    LaunchedEffect(t) { if (t != null) { delay(4600); a.nextTrophy() } }
    AnimatedVisibility(t != null, modifier, enter = (if (calm) fadeIn() else slideInVertically(tween(380)) { -it } + fadeIn()), exit = (if (calm) fadeOut() else slideOutVertically(tween(300)) { -it } + fadeOut())) {
        val x = last ?: return@AnimatedVisibility
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).widthIn(max = 460.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xF2121628)).border(1.5.dp, Brush.linearGradient(listOf(s.a1, s.a2)), RoundedCornerShape(20.dp)).padding(10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            Badge(a, x, 48); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f, fill = false)) { Text(if (x.id == 0) text(R.string.trophies_all) else text(R.string.trophies_won), color = s.a2, style = MaterialTheme.typography.labelMedium); Text(x.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); if (x.words.isNotEmpty()) Text(x.words, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (x.points > 0) { Spacer(Modifier.width(12.dp)); Text(x.points.toString(), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Spacer(Modifier.width(4.dp)) }
        }
    }
}

/** Sends a saved clip to another app. */
internal fun shareClip(a: GameActivity) { val u = a.clipSaved ?: return; runCatching { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) } }
