package uk.jj.oneemulator.ui

import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Accounts
import uk.jj.oneemulator.core.Lock
import uk.jj.oneemulator.core.Txt
import uk.jj.oneemulator.emu.GameActivity
import uk.jj.oneemulator.emu.Party
import uk.jj.oneemulator.emu.PartyFinder
import uk.jj.oneemulator.library.Backup
import uk.jj.oneemulator.ui.theme.LocalSkin
import uk.jj.oneemulator.widget.ContinueWidget
import java.util.Date

/** A page opened from Settings: a title, a line about it, and what's on it. */
@Composable
private fun Sheeted(title: String, about: String, content: @Composable () -> Unit) {
    val s = LocalSkin.current
    Box(Modifier.fillMaxSize().background(s.bg)) {
        Glow(s.a1, strength = 0.7f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 720.dp).imePadding()) {
                BackButton(Modifier.padding(top = 8.dp))
                Text(title, Modifier.padding(top = 14.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.displaySmall)
                Text(about, Modifier.padding(top = 4.dp, bottom = 14.dp), color = s.muted, style = MaterialTheme.typography.bodyLarge)
                content(); Spacer(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------- joining a game on another phone
@Composable
fun JoinPage() {
    val s = LocalSkin.current; val c = LocalContext.current; val finder = remember { PartyFinder(c.applicationContext) }; val found by finder.found.collectAsState(); var to by remember { mutableStateOf<PartyFinder.Found?>(null) }; var type by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { finder.start(); onDispose { finder.stop() } }
    Sheeted(text(R.string.join), text(R.string.join_about)) {
        Card {
            found.forEach { f -> Row(Modifier.fillMaxWidth().press(scale = 0.99f) { to = f }.heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PhoneAndroid, null, Modifier.size(26.dp), tint = s.a1); Spacer(Modifier.width(14.dp)); Text(f.name, Modifier.weight(1f), color = s.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = s.faint)
            }; Line() }
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), color = s.a1, trackColor = s.line, strokeWidth = 3.dp); Spacer(Modifier.width(16.dp)); Text(text(R.string.join_looking), color = s.muted, style = MaterialTheme.typography.bodyMedium) }
        }
        QuietButton(text(R.string.join_type), null, Modifier.padding(top = 14.dp).fillMaxWidth()) { type = true }
        Text(text(R.string.join_steps), Modifier.padding(top = 20.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
    }
    to?.let { f -> JoinSheet(f.name, f) { to = null } }
    if (type) JoinSheet(text(R.string.join_by_address), null) { type = false }
}

@Composable
private fun JoinSheet(title: String, f: PartyFinder.Found?, close: () -> Unit) {
    val s = LocalSkin.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); var where by rememberSaveable { mutableStateOf("") }; var code by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var wrong by remember { mutableStateOf<String?>(null) }
    Sheet(close) { hide -> Column(Modifier.padding(horizontal = 24.dp).imePadding()) {
        Text(title, color = s.text, style = MaterialTheme.typography.headlineSmall)
        Text(text(if (f == null) R.string.join_address_help else R.string.join_code_help), Modifier.padding(top = 4.dp, bottom = 10.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
        if (f == null) Entry(where, { where = it.trim() }, text(R.string.join_address), "192.168.1.20")
        Entry(code, { code = it.filter(Char::isDigit).take(4) }, text(R.string.join_code), "0000", digits = true)
        wrong?.let { Text(it, Modifier.padding(top = 4.dp), color = s.danger, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(14.dp))
        BigButton(text(if (busy) R.string.join_asking else R.string.join_go), null, Modifier.fillMaxWidth()) {
            val host = f?.host ?: where.substringBeforeLast(':', where); val port = f?.port ?: where.substringAfterLast(':', "").toIntOrNull() ?: Party.PORT
            if (busy || code.length < 4 || host.isEmpty()) return@BigButton
            busy = true; wrong = null; scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { Party.ask(host, port, code, Party.phoneName(c)) } }; busy = false
                r.onSuccess { w -> hide { Play.run(c, GameActivity.join(c, host, port, code, w)) } }.onFailure { e -> wrong = Txt.s(when ((e as? Party.Refused)?.why) { "code" -> R.string.join_code_wrong; "full" -> R.string.join_full; "version" -> R.string.join_version; else -> R.string.join_gone }, f?.name ?: host) }
            }
        }
    } }
}

// ---------------------------------------------------------------------- backups and the lock
@Composable
fun SafetyPage() {
    val s = LocalSkin.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val copies by Backup.copies.flow.collectAsState(); val copying by Backup.busy.collectAsState(); val lock by Lock.store.flow.collectAsState()
    var busy by remember { mutableStateOf<Int?>(null) }; var back by remember { mutableStateOf<Uri?>(null) }; var pin by rememberSaveable { mutableStateOf(false) }; var off by remember { mutableStateOf(false) }
    val home = remember { DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents") }
    val make = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u -> if (u != null) { busy = R.string.backup_making; scope.launch {
        val n = withContext(Dispatchers.IO) { runCatching { Backup.write(c.contentResolver.openOutputStream(u, "wt")!!) }.onFailure { runCatching { DocumentsContract.deleteDocument(c.contentResolver, u) } }.getOrNull() }
        busy = null; Play.note = if (n != null) c.resources.getQuantityString(R.plurals.backup_made, n, n) else Txt.s(R.string.backup_failed)
    } } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> back = u }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> if (u != null && !Backup.choose(c, u)) Play.note = Txt.s(R.string.folder_refused) }
    if (pin) { NewPin { pin = false }; return }
    Sheeted(text(R.string.safety), text(R.string.safety_about)) {
        Section(text(R.string.copies))
        Card {
            Column(Modifier.padding(18.dp)) {
                Text(text(R.string.copies_title), color = s.text, style = MaterialTheme.typography.titleMedium)
                Text(if (copies.folder.isEmpty()) text(R.string.copies_off) else if (copies.failed) text(R.string.copies_failed, copies.label) else if (copying) text(R.string.copies_now) else if (copies.last > 0) text(R.string.copies_on, copies.label, ago(copies.last)) else text(R.string.copies_ready, copies.label), Modifier.padding(top = 2.dp), color = if (copies.failed) s.warn else s.muted, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp)) {
                    SmallButton(text(if (copies.folder.isEmpty()) R.string.copies_choose else R.string.copies_change), Modifier.weight(1f).heightIn(min = 48.dp)) { runCatching { folder.launch(home) }.onFailure { Play.note = Txt.s(R.string.no_picker) } }
                    if (copies.folder.isNotEmpty()) QuietButton(text(R.string.copies_stop), null, Modifier.weight(1f)) { Backup.stop(c) }
                }
            }
        }
        Section(text(R.string.backup))
        Card {
            Link(text(R.string.backup_make), text(busy.takeIf { it == R.string.backup_making } ?: R.string.backup_make_sub)) { if (busy == null) runCatching { make.launch("One Emulator backup ${DateFormat.format("yyyy-MM-dd", Date())}.zip") }.onFailure { Play.note = Txt.s(R.string.no_picker) } }
            Line(); Link(text(R.string.backup_open), text(busy.takeIf { it == R.string.backup_opening } ?: R.string.backup_open_sub)) { if (busy == null) runCatching { open.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }.onFailure { Play.note = Txt.s(R.string.no_picker) } }
        }
        Text(text(R.string.backup_note), Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp), color = s.faint, style = MaterialTheme.typography.bodySmall)

        Section(text(R.string.lock))
        Card {
            Toggle(text(R.string.lock_on), text(if (lock.on) R.string.lock_on_sub else R.string.lock_off_sub), lock.on) { b -> if (b) pin = true else off = true }
            if (lock.on) {
                if (remember { Lock.canFinger(c) }) { Line(); Toggle(text(R.string.lock_finger), text(R.string.lock_finger_sub), lock.finger) { b -> Lock.store.update { it.copy(finger = b) } } }
                Line(); Column(Modifier.padding(18.dp)) {
                    Text(text(R.string.lock_when), color = s.text, style = MaterialTheme.typography.titleMedium)
                    Segments(listOf(0 to text(R.string.lock_now), 60 to text(R.string.time_min, 1), 300 to text(R.string.time_min, 5), 1800 to text(R.string.time_min, 30)), lock.grace, Modifier.padding(top = 12.dp)) { n -> Lock.store.update { it.copy(grace = n) } }
                }
                Line(); Link(text(R.string.lock_change), null) { pin = true }
            }
        }
        Text(text(if (android.os.Build.VERSION.SDK_INT >= 33) R.string.lock_note else R.string.lock_note_old), Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp), color = s.faint, style = MaterialTheme.typography.bodySmall)
    }
    back?.let { u -> Ask(text(R.string.backup_open_title), text(R.string.backup_open_body), text(R.string.backup_open_yes), onNo = { back = null }) { back = null; busy = R.string.backup_opening; scope.launch {
        val r = withContext(Dispatchers.IO) { runCatching { c.contentResolver.openInputStream(u)!!.use { Backup.restore(c, it) } } }; busy = null
        Play.note = r.fold({ x -> c.resources.getQuantityString(R.plurals.backup_back, x.games, x.games) }, { e -> Txt.s(if (e is Backup.NotOurs) R.string.backup_not else R.string.backup_unread) }); uk.jj.oneemulator.library.Covers.version.value++; ContinueWidget.refresh(c)
    } } }
    if (off) Ask(text(R.string.lock_off_title), text(R.string.lock_off_body), text(R.string.lock_off_yes), onNo = { off = false }) { off = false; Lock.clear(); (c as? android.app.Activity)?.let(Lock::hide); ContinueWidget.refresh(c) }
}

/** Choosing a PIN: once, and again to be sure. */
@Composable
private fun NewPin(close: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var first by remember { mutableStateOf<String?>(null) }; var bad by remember { mutableStateOf(0) }
    androidx.activity.compose.BackHandler { close() }
    Box(Modifier.fillMaxSize()) {
        Pin(text(if (first == null) R.string.lock_choose else R.string.lock_again), if (bad > 0 && first == null) text(R.string.lock_differ) else null, bad, hint = text(R.string.lock_length), note = text(R.string.lock_warn)) { p, clear ->
            val f = first; if (f == null) { first = p; clear() } else if (f != p) { first = null; bad++; clear() } else scope.launch { withContext(Dispatchers.Default) { Lock.set(p) }; (c as? android.app.Activity)?.let(Lock::hide); ContinueWidget.refresh(c); Play.note = Txt.s(R.string.lock_done); close() }
        }
        RoundButton(Icons.Rounded.Close, text(R.string.cancel), Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp), onClick = close)
    }
}

// ---------------------------------------------------------------------- achievements
@Composable
fun AccountPage() {
    val s = LocalSkin.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val me by Accounts.store.flow.collectAsState(); var user by rememberSaveable { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var wrong by remember { mutableStateOf<Int?>(null) }
    Sheeted(text(R.string.trophies), text(R.string.account_about)) {
        if (me.on) {
            Card(pad = PaddingValues(18.dp)) { Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(38.dp), tint = s.a2); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) { Text(me.user, color = s.text, style = MaterialTheme.typography.titleLarge); Text(text(R.string.account_ready), color = s.muted, style = MaterialTheme.typography.bodyMedium) }
            } }
            Card(Modifier.padding(top = 12.dp)) { Link(text(R.string.account_profile), "retroachievements.org") { Play.web(c, Accounts.SITE + "user/" + Uri.encode(me.user)) }; Line(); Link(text(R.string.account_out), text(R.string.account_out_sub)) { Accounts.signOut() } }
        } else {
            Card(pad = PaddingValues(18.dp)) {
                Text(text(R.string.account_in_title), color = s.text, style = MaterialTheme.typography.titleLarge)
                Entry(user, { user = it; wrong = null }, text(R.string.account_user), modifier = Modifier.padding(top = 8.dp)); Entry(pass, { pass = it; wrong = null }, text(R.string.account_pass), secret = true)
                wrong?.let { Text(text(it), Modifier.padding(top = 4.dp), color = s.danger, style = MaterialTheme.typography.bodyMedium) }
                Spacer(Modifier.height(12.dp))
                BigButton(text(if (busy) R.string.account_going else R.string.account_go), null, Modifier.fillMaxWidth()) { if (!busy && user.isNotBlank() && pass.isNotEmpty()) { busy = true; wrong = null; scope.launch {
                    val r = withContext(Dispatchers.IO) { Accounts.signIn(user.trim(), pass) }; busy = false; when (r) { Accounts.Result.IN -> { pass = ""; user = "" }; Accounts.Result.WRONG -> wrong = R.string.account_wrong; Accounts.Result.OFFLINE -> wrong = R.string.account_offline }
                } } }
                Spacer(Modifier.height(8.dp)); QuietButton(text(R.string.account_join), null, Modifier.fillMaxWidth()) { Play.web(c, Accounts.JOIN) }
            }
        }
        Text(text(R.string.account_note), Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
    }
}
