package uk.jj.oneemulator.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.jj.oneemulator.R
import uk.jj.oneemulator.library.BiosFiles
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Source
import uk.jj.oneemulator.library.SourceKind
import uk.jj.oneemulator.library.Sources
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.ui.theme.LocalSkin

/** Adding games: three ways in, the folders already here, and which start-up files have been found. */
@Composable
fun AddPage() {
    val s = LocalSkin.current; val c = LocalContext.current
    val d by Library.data.collectAsState(); val scan by Library.scan.collectAsState(); val off by Library.offline.collectAsState(); val bios by BiosFiles.changed.collectAsState()
    val folder = rememberFolderPicker(); val files = rememberFilesPicker()
    var net by remember { mutableStateOf<Source?>(null) }; var netOpen by remember { mutableStateOf(false) }; var drop by remember { mutableStateOf<Source?>(null) }
    Box(Modifier.fillMaxSize().background(s.bg)) {
        Glow(s.a1, strength = 0.7f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 720.dp)) {
                BackButton(Modifier.padding(top = 8.dp))
                Text(text(R.string.add_games), Modifier.padding(top = 14.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.displaySmall)
                Text(text(R.string.add_sub), Modifier.padding(top = 4.dp, bottom = 18.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge)
                Way(Icons.Rounded.FolderOpen, text(R.string.way_folder), text(R.string.way_folder_sub), true, folder)
                Way(Icons.Rounded.Lan, text(R.string.way_network), text(R.string.way_network_sub), false) { net = null; netOpen = true }
                Way(Icons.Rounded.InsertDriveFile, text(R.string.way_files), text(R.string.way_files_sub), false, files)
                if (d.sources.none { it.kind == SourceKind.INCLUDED }) Way(Icons.Rounded.CardGiftcard, text(R.string.free_games), text(R.string.free_games_sub), false) { Sources.addFree(c) }

                if (scan.running) Card(Modifier.padding(top = 8.dp), PaddingValues(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(26.dp), color = s.a1, trackColor = s.line, strokeWidth = 3.dp); Spacer(Modifier.width(16.dp))
                        Column { Text(text(R.string.scanning_count, scan.found), color = s.text, style = MaterialTheme.typography.titleMedium); Text(listOf(scan.source, scan.folder.trim('/')).filter { it.isNotBlank() }.joinToString(" › "), color = s.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                } else if (scan.message.isNotBlank() && d.sources.isNotEmpty()) Text(scan.message, Modifier.padding(top = 10.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)

                if (d.sources.isNotEmpty()) {
                    Row(Modifier.padding(top = 26.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(text(R.string.your_folders), Modifier.weight(1f).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall)
                        RoundButton(Icons.Rounded.Refresh, text(R.string.look_again), size = 44.dp) { Sources.scanAll(c) }
                    }
                    Card { d.sources.forEachIndexed { i, x ->
                        if (i > 0) Line()
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(when (x.kind) { SourceKind.NETWORK -> Icons.Rounded.Lan; SourceKind.FILES -> Icons.Rounded.InsertDriveFile; SourceKind.INCLUDED -> Icons.Rounded.CardGiftcard; else -> Icons.Rounded.FolderOpen }, null, Modifier.size(24.dp), tint = if (x.id in off) s.warn else s.a1); Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(label(x), color = s.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (x.id in off) text(R.string.away) else pluralStringResource(R.plurals.games, x.games, x.games), color = if (x.id in off) s.warn else s.muted, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (x.kind == SourceKind.NETWORK) Icon(Icons.Rounded.Edit, text(R.string.change), Modifier.clip(CircleShape).press { net = x; netOpen = true }.padding(12.dp).size(21.dp), tint = s.muted)
                            Icon(Icons.Rounded.Close, text(R.string.remove), Modifier.clip(CircleShape).press { drop = x }.padding(12.dp).size(21.dp), tint = s.muted)
                        }
                    } }
                }

                Text(text(R.string.startup_files), Modifier.padding(top = 28.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.headlineSmall)
                Text(text(R.string.startup_files_sub), Modifier.padding(top = 4.dp, bottom = 12.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
                val needs = Systems.builtIn.filter { it.bios.isNotEmpty() }
                Card { needs.forEachIndexed { i, y ->
                    if (i > 0) Line()
                    val n = remember(bios) { y.bios.count { BiosFiles.present(it) } }
                    Row(Modifier.fillMaxWidth().press(scale = 0.99f) { Nav.open(Page.System(y.id)) }.heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(if (n > 0) s.ok else s.faint)); Spacer(Modifier.width(14.dp))
                        Text(y.name, Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.titleSmall)
                        Text(if (n > 0) text(R.string.found) else text(R.string.not_found), color = if (n > 0) s.ok else s.faint, style = MaterialTheme.typography.bodyMedium)
                    }
                } }
                Text(text(R.string.law), Modifier.padding(top = 20.dp), color = s.faint, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp))
            }
        }
    }
    if (netOpen) NetworkSheet(net) { netOpen = false }
    drop?.let { x -> Ask(text(R.string.remove_title, label(x)), text(when (x.kind) { SourceKind.FILES -> R.string.remove_files_body; SourceKind.INCLUDED -> R.string.remove_free_body; else -> R.string.remove_body }), text(R.string.remove), danger = true, onNo = { drop = null }) { drop = null; Sources.remove(c, x) } }
}

@Composable
private fun Way(icon: ImageVector, title: String, sub: String, main: Boolean, onClick: () -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.padding(bottom = 10.dp).fillMaxWidth().press(scale = 0.98f, onClick = onClick).clip(RoundedCornerShape(22.dp)).background(if (main) s.accent else androidx.compose.ui.graphics.SolidColor(s.card))
        .border(1.dp, if (main) Color.White.copy(alpha = 0.25f) else s.line, RoundedCornerShape(22.dp)).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        val on = if (main) s.onAccent else s.text
        Icon(icon, null, Modifier.size(32.dp), tint = if (main) on else s.a1); Spacer(Modifier.width(16.dp))
        Column { Text(title, color = on, style = MaterialTheme.typography.titleLarge); Text(sub, color = if (main) on.copy(alpha = 0.88f) else s.muted, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun NetworkSheet(old: Source?, onClose: () -> Unit) {
    val s = LocalSkin.current; val c = LocalContext.current; val scope = rememberCoroutineScope()
    var where by remember { mutableStateOf(old?.location?.removePrefix("smb://")?.replace('/', '\\')?.let { "\\\\$it" } ?: "") }
    var user by remember { mutableStateOf(old?.user ?: "") }; var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var wrong by remember { mutableStateOf<String?>(null) }
    Sheet(onClose) { hide ->
        Column(Modifier.padding(horizontal = 24.dp).imePadding()) {
            Text(text(if (old == null) R.string.way_network else R.string.net_change), color = s.text, style = MaterialTheme.typography.headlineSmall)
            Text(text(R.string.net_help), Modifier.padding(top = 4.dp, bottom = 14.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
            Field(where, { where = it }, text(R.string.net_where), "\\\\192.168.1.20\\Games")
            Field(user, { user = it }, text(R.string.net_user), text(R.string.net_optional))
            Field(pass, { pass = it }, text(R.string.net_pass), text(R.string.net_optional), secret = true)
            wrong?.let { Text(it, Modifier.padding(top = 6.dp), color = s.danger, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(16.dp))
            BigButton(text(if (busy) R.string.net_checking else if (old == null) R.string.add else R.string.save), null, Modifier.fillMaxWidth()) {
                if (busy || where.isBlank()) return@BigButton
                busy = true; wrong = null
                scope.launch { val r = Sources.addNetwork(c, where, user.trim(), pass, old?.id); busy = false; if (r == null) hide {} else wrong = r }
            }
        }
    }
}

@Composable
private fun Field(v: String, on: (String) -> Unit, label: String, hint: String, secret: Boolean = false) {
    val s = LocalSkin.current
    OutlinedTextField(v, on, Modifier.fillMaxWidth().padding(vertical = 5.dp), label = { Text(label) }, placeholder = { Text(hint, color = s.faint) }, singleLine = true, shape = RoundedCornerShape(16.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = s.a1, unfocusedBorderColor = s.line, focusedLabelColor = s.a1, unfocusedLabelColor = s.muted, cursorColor = s.a1, focusedTextColor = s.text, unfocusedTextColor = s.text))
}

/** A folder's own name. The app's own two are in whatever language it's in now. */
@Composable
internal fun label(x: Source): String = when (x.kind) { SourceKind.FILES -> text(R.string.src_files); SourceKind.INCLUDED -> text(R.string.free_games); else -> x.label }
