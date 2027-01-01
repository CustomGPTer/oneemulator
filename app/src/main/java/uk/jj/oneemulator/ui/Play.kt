package uk.jj.oneemulator.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.oneemulator.library.Scanner
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.remember
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.ResumeMode
import uk.jj.oneemulator.core.Sound
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.Txt
import uk.jj.oneemulator.emu.GameActivity
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Partner
import uk.jj.oneemulator.library.Sources
import uk.jj.oneemulator.library.Where

/** Starting games, and the few messages that can come of it. */
object Play {
    /** A short message shown over whatever page is open. */
    var note by mutableStateOf<String?>(null)
    /** The partner app to offer when it isn't on the phone. */
    var offer by mutableStateOf<GameSystem?>(null)

    /** A game left half way, when the player has asked to be asked. */
    var ask by mutableStateOf<Game?>(null)

    /** [resume]: carry on where it was left (true), from the beginning (false), or whatever Settings says (null). [slot]: a saved moment. */
    fun start(c: Context, g: Game, resume: Boolean? = null, slot: Int = 0) {
        val sys = g.gameSystem
        when {
            sys == null -> { Nav.open(Page.Game(g.id)); return }
            g.source in Library.offline.value -> { note = Txt.s(R.string.away_long); return }
            sys.partner != null -> { partner(c, sys, g); return }
        }
        val left = Saves.freshResume(g)
        if (resume == null && slot == 0 && left && Store.settings.value.resume == ResumeMode.ASK) { ask = g; return }
        Sound.play(Sound.Fx.LAUNCH)
        run(c, GameActivity.intent(c, g, slot, slot == 0 && (resume ?: (left && Store.settings.value.resume == ResumeMode.AUTO))))
    }

    /** Opens the game screen over the library. The answer comes back to [MainActivity]. */
    @Suppress("DEPRECATION")
    fun run(c: Context, i: Intent) {
        // The game has a process of its own and reads these for itself.
        Store.flushAll(); Sources.playing.value = true
        var x = c; while (x is ContextWrapper && x !is Activity) x = x.baseContext
        runCatching { (x as Activity).startActivityForResult(i, PLAY); x.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out) }.onFailure { Sources.playing.value = false; note = Txt.s(R.string.err_open) }
    }
    const val PLAY = 71

    /** A game tapped on the home screen, waiting for the lock to be opened. */
    var waiting by mutableStateOf<String?>(null)
    /** Starts a game tapped on the home screen. If another was still open, it's given time to finish saving first. */
    suspend fun fromHome(c: Context, id: String) {
        val g = uk.jj.oneemulator.library.Library.game(id) ?: return
        val am = c.getSystemService(android.app.ActivityManager::class.java); var n = 0
        while (n++ < 120 && am.runningAppProcesses?.any { it.processName.endsWith(":game") && it.importance < android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED } == true) kotlinx.coroutines.delay(100)
        start(c, g)
    }

    fun installed(c: Context, p: Partner): Boolean = runCatching { c.packageManager.getPackageInfo(p.pkg, 0) }.isSuccess

    /** Hands a game to the Torus app that plays its system: the file itself where that app takes one, else the app is just opened. */
    internal fun partner(c: Context, sys: GameSystem, g: Game) {
        val p = sys.partner ?: return
        if (!installed(c, p)) { offer = sys; return }
        // A network game can't be handed over: the other app has no way to reach it.
        if (g.location.startsWith("smb://")) { note = Txt.s(R.string.partner_network, g.title, p.app); return }
        Sound.play(Sound.Fx.LAUNCH)
        // One in a zipped file, or that has to be installed there first, can't be handed over as it is.
        val files = (listOf(g.location) + g.discs).distinct().map { handed(c, it) }.takeIf { null !in it && g.fileName.substringAfterLast('.', "").lowercase() !in setOf("cia", "wad") }?.filterNotNull()
        if (files != null && g.fileName.endsWith(".cue", true)) MainScope().launch { hand(c, g, p, files + withContext(Dispatchers.IO) { beside(c, g.location) }) }
        else hand(c, g, p, files)
    }

    /** A game's file as another app can be given it. */
    private fun handed(c: Context, at: String): Uri? = when {
        Scanner.archiveEnd(at) != null -> null
        at.startsWith("content://") -> Where.uri(at)
        else -> runCatching { androidx.core.content.FileProvider.getUriForFile(c, "uk.jj.oneemulator.games", java.io.File(at)) }.getOrNull()
    }

    /** The files a cue sheet names, beside it in the same folder. */
    private fun beside(c: Context, cue: String): List<Uri> = runCatching {
        val text = (if (cue.startsWith("content://")) c.contentResolver.openInputStream(Where.uri(cue))!! else java.io.File(cue).inputStream()).use { i -> val b = ByteArray(1 shl 16); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; String(b, 0, n) }
        val folder = if (cue.startsWith("content://")) uk.jj.oneemulator.emu.DocFolder(c, cue) else null
        uk.jj.oneemulator.emu.Content.cueFiles(text).distinct().map(uk.jj.oneemulator.emu.Content::safeRel).mapNotNull { n -> if (folder != null) folder.find(n) else java.io.File(java.io.File(cue).parentFile, n).takeIf { it.isFile }?.let { handed(c, it.path) } }
    }.getOrDefault(emptyList())

    /** What PSX2 Pro, Wee Pro and 3DS Pro answer to. */
    const val PLAY_THERE = "uk.jj.torusapps.PLAY_GAME"

    private fun hand(c: Context, g: Game, p: Partner, files: List<Uri>?) {
        // The right to read it is given for good where it can be, so the game stays in that app's own library too.
        if (files != null) for (keep in listOf(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION, 0)) try {
            c.startActivity(Intent(PLAY_THERE).setPackage(p.pkg).setDataAndType(files.first(), "application/octet-stream").putExtra(Intent.EXTRA_TITLE, g.title)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or keep)
                .apply { clipData = ClipData.newRawUri(null, files.first()).apply { files.drop(1).forEach { addItem(ClipData.Item(it)) } } })
            Store.markPlayed(g.id, 0); return
        } catch (_: ActivityNotFoundException) { break } catch (_: SecurityException) { }
        // An older copy of that app can't be handed a game, so it's opened and the player is told which one to pick there.
        c.packageManager.getLaunchIntentForPackage(p.pkg)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Store.markPlayed(g.id, 0); android.widget.Toast.makeText(c.applicationContext, Txt.s(R.string.partner_pick, g.title, p.app), android.widget.Toast.LENGTH_LONG).show() }
    }

    fun web(c: Context, url: String) { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/** Opens Android's own folder picker; the folder chosen joins the library. */
@Composable
fun rememberFolderPicker(): () -> Unit {
    val c = LocalContext.current
    val l = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> if (u != null && !Sources.onPicked(c, u)) Play.note = Txt.s(R.string.folder_refused) }
    // Starts at the phone's own storage: left to itself the picker often opens at an empty Downloads page, and Android 10 even hides the storage in a menu.
    val home = remember { DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:") }
    return { runCatching { l.launch(home) }.recoverCatching { l.launch(null) }.onFailure { Play.note = Txt.s(R.string.no_picker) } }
}

/** Opens Android's file picker for one or more single games. */
@Composable
fun rememberFilesPicker(): () -> Unit {
    val c = LocalContext.current
    val l = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { us ->
        if (us.isNotEmpty()) Sources.importFiles(c, us) { g -> if (g != null) Nav.open(Page.Game(g.id)) else Play.note = Txt.s(R.string.files_none) }
    }
    return { runCatching { l.launch(arrayOf("*/*")) }.onFailure { Play.note = Txt.s(R.string.no_picker) } }
}

/** Follows whether a game is on screen, so scans hold off. */
val gameOnScreen: MutableStateFlow<Boolean> get() = Sources.playing
