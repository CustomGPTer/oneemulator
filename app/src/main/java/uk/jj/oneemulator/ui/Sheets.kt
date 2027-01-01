package uk.jj.oneemulator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.jj.oneemulator.R
import uk.jj.oneemulator.TorusLinks
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.ui.theme.LocalSkin

/** A sheet that slides up from the bottom edge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable (hide: (() -> Unit) -> Unit) -> Unit) {
    val s = LocalSkin.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = state, containerColor = s.card, contentColor = s.text, scrimColor = Color.Black.copy(alpha = 0.6f), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp)) { content { after -> scope.launch { state.hide(); onClose(); after() } } }
    }
}

@Composable
fun SheetRow(icon: ImageVector, label: String, sub: String? = null, tint: Color? = null, onClick: () -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = tint ?: s.muted); Spacer(Modifier.width(18.dp))
        Column { Text(label, color = tint ?: s.text, style = MaterialTheme.typography.titleMedium); if (sub != null) Text(sub, color = s.muted, style = MaterialTheme.typography.bodySmall) }
    }
}

/** What holding a game offers. */
@Composable
fun QuickMenu(g: Game, onClose: () -> Unit) {
    val s = LocalSkin.current; val c = LocalContext.current
    val p by Store.player.flow.collectAsState()
    Sheet(onClose) { hide ->
        Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Cover(g, Modifier.width(62.dp).aspectRatio(0.74f), corner = 10.dp, small = true)
            Column(Modifier.weight(1f)) {
                Text(g.title, color = s.text, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(g.gameSystem?.name ?: "", g.year).filter { it.isNotBlank() }.joinToString(" · "), color = s.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        }
        SheetRow(Icons.Rounded.PlayArrow, text(R.string.play)) { hide { Play.start(c, g) } }
        SheetRow(Icons.Rounded.Info, text(R.string.details)) { hide { Nav.open(Page.Game(g.id)) } }
        val fav = g.id in p.favourites
        SheetRow(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, text(if (fav) R.string.unfavourite else R.string.favourite_add), tint = if (fav) s.a2 else null) { Store.toggleFavourite(g.id); hide {} }
        if (g.id in p.recent) SheetRow(Icons.Rounded.HistoryToggleOff, text(R.string.forget_recent), text(R.string.forget_recent_sub)) { Store.forgetRecent(g.id); hide {} }
        Spacer(Modifier.height(6.dp))
    }
}

/** Yes or no, for things that can't be undone. */
@Composable
fun Ask(title: String, body: String, yes: String, danger: Boolean = false, onNo: () -> Unit, onYes: () -> Unit) {
    val s = LocalSkin.current
    AlertDialog(onDismissRequest = onNo, containerColor = s.card, titleContentColor = s.text, textContentColor = s.muted, shape = RoundedCornerShape(26.dp),
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) }, text = { Text(body, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onYes) { Text(yes, color = if (danger) s.danger else s.a1, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onNo) { Text(text(R.string.cancel), color = s.muted, style = MaterialTheme.typography.labelLarge) } })
}

/** One of two ways on. */
@Composable
fun Choose(title: String, body: String, first: String, other: String, onClose: () -> Unit, second: () -> Unit, onFirst: () -> Unit) {
    val s = LocalSkin.current
    AlertDialog(onDismissRequest = onClose, containerColor = s.card, titleContentColor = s.text, textContentColor = s.muted, shape = RoundedCornerShape(26.dp),
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) }, text = { Text(body, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onFirst) { Text(first, color = s.a1, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(second) { Text(other, color = s.text, style = MaterialTheme.typography.labelLarge) } })
}

/** Messages and the partner app offer, over every page. */
@Composable
fun Overlays() {
    val s = LocalSkin.current; val c = LocalContext.current
    Play.offer?.let { sys ->
        val p = sys.partner!!
        Ask(text(R.string.partner_title, p.app), text(R.string.partner_body, sys.name, p.app), text(R.string.partner_get, p.app), onNo = { Play.offer = null }) { Play.offer = null; Play.web(c, TorusLinks.app(p.slug)) }
    }
    Play.ask?.let { g -> Choose(text(R.string.ask_resume_title, g.title), text(R.string.ask_resume_body), text(R.string.resume), text(R.string.from_start), onClose = { Play.ask = null }, second = { Play.ask = null; Play.start(c, g, resume = false) }) { Play.ask = null; Play.start(c, g, resume = true) } }
    val note = Play.note
    LaunchedEffect(note) { if (note != null) { delay(3800); Play.note = null } }
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        androidx.compose.animation.AnimatedVisibility(note != null, enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut()) {
            val keep = androidx.compose.runtime.remember { note ?: "" }
            androidx.compose.material3.Surface(Modifier.padding(horizontal = 18.dp), RoundedCornerShape(18.dp), color = if (s.light) Color(0xFF1A1E2E) else Color(0xFFF2F4FC), shadowElevation = 14.dp) {
                Text(note ?: keep, Modifier.padding(horizontal = 18.dp, vertical = 14.dp), color = if (s.light) Color.White else Color(0xFF0B0E1A), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
