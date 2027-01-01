package uk.jj.oneemulator

import android.app.ActivityManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import uk.jj.oneemulator.core.Lang
import uk.jj.oneemulator.core.Lock
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.emu.Crash
import uk.jj.oneemulator.emu.GameActivity
import uk.jj.oneemulator.emu.PlayLog
import uk.jj.oneemulator.library.Backup
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Sources
import uk.jj.oneemulator.ui.Keys
import uk.jj.oneemulator.ui.Nav
import uk.jj.oneemulator.ui.OneRoot
import uk.jj.oneemulator.ui.Page
import uk.jj.oneemulator.ui.Play
import uk.jj.oneemulator.ui.Steer
import uk.jj.oneemulator.ui.Tab
import uk.jj.oneemulator.widget.ContinueWidget

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(c: Context) { super.attachBaseContext(c); Lang.attach(this, c) }
    override fun onConfigurationChanged(now: Configuration) { super.onConfigurationChanged(now); Lang.hold(this) }
    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(state)
        Lock.hide(this)
        if (state == null && elsewhere()) { overridePendingTransition(0, 0); return }
        // The opening plays when the app is really started, not when it comes back or the phone is turned.
        val fresh = state == null && !opened
        opened = true
        // Android closed the library to make room for the game: back to the page that was open.
        state?.getStringArrayList(PAGES)?.let(Nav::restore)
        setContent { OneRoot(opening = fresh && Store.settings.value.intro) }
        if (state == null) take(intent)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putStringArrayList(PAGES, Nav.keep()) }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); take(i) }

    /** There's only ever one library and one game. True when this copy isn't the one to use, and has closed. */
    @Suppress("DEPRECATION")
    private fun elsewhere(): Boolean {
        // A file shared from another app opens in that app's own stack: it's handed to the real one (closing a paused game,
        // which saves its place first).
        if (intent.action == Intent.ACTION_SEND) {
            val u = shared(intent); finish()
            if (u != null) startActivity(front(this).putExtra(SHARED, u).apply { clipData = ClipData.newRawUri(null, u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            return true
        }
        // First opened by an installer's Open button, say, and then by its icon, Android lays a second library over the
        // game that's still there. What was open is what's wanted.
        if (isTaskRoot || intent.hasExtra(ContinueWidget.EXTRA) || intent.hasExtra(SHARED)) return false
        val ours = getSystemService(ActivityManager::class.java).appTasks.any { t -> runCatching { t.taskInfo.let { it.taskId == taskId && it.numActivities > 1 && it.baseActivity?.packageName == packageName } }.getOrDefault(false) }
        if (ours) finish()
        return ours
    }

    @Suppress("DEPRECATION")
    private fun shared(i: Intent): Uri? = (if (i.action == Intent.ACTION_SEND) Intent.EXTRA_STREAM else SHARED).let { k -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(k, Uri::class.java) else i.getParcelableExtra(k) }

    /** A game tapped on the home screen is started. A game file shared to the app is copied in and its page opened. */
    private fun take(i: Intent?) {
        // Opened again from the list of recent apps, it isn't being asked for a second time.
        if (i == null || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        i.getStringExtra(ContinueWidget.EXTRA)?.let { if (Library.game(it) != null) { Nav.reset(); Play.waiting = it }; i.removeExtra(ContinueWidget.EXTRA); return }
        val u = shared(i) ?: return; i.removeExtra(SHARED)
        Sources.importFiles(this, listOf(u)) { g -> if (g != null) Nav.open(Page.Game(g.id)) else Nav.open(Page.Add) }
    }

    /** Back from a game. One whose picture Android threw away is started again, carrying on where it was. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(code, result, data)
        if (code != Play.PLAY) return
        data?.getStringExtra(GameActivity.EXTRA_RESTART)?.let { json -> GameActivity.restart(this, json)?.let { Play.run(this, it) } }
    }

    override fun onStart() {
        super.onStart(); Lock.back()
        Sources.playing.value = false
        // What was played, and any choices made in the pause menu. A game that ended by itself is owned up to.
        // (Always read again: a game on another phone isn't in the log, but its pause menu has the same choices.)
        Store.play.reload()
        val plays = PlayLog.take(this)
        if (plays.isNotEmpty()) { plays.forEach { Store.markPlayed(it.game, it.seconds, it.at) }; Covers.version.value++; Backup.run(this) }
        ContinueWidget.refresh(this)
        Crash.take(this)?.let { Covers.version.value++; Play.note = getString(R.string.game_crashed, it) }
        // New files in the folders show up by themselves. Only files that changed are read, so this is quick.
        val now = System.currentTimeMillis()
        if (Library.data.value.sources.isNotEmpty() && now - lastLook > 60_000) { lastLook = now; Sources.scanAll(this) }
    }

    /** Controllers work here too: A opens, B goes back, L1 and R1 change tab, and the cross moves about. */
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (Keys.key?.invoke(e) == true || Steer.press(e)) return true
        val up = e.action == KeyEvent.ACTION_UP
        if (Lock.locked.value) return if (e.keyCode == KeyEvent.KEYCODE_BUTTON_A) super.dispatchKeyEvent(KeyEvent(e.downTime, e.eventTime, e.action, KeyEvent.KEYCODE_DPAD_CENTER, e.repeatCount)) else super.dispatchKeyEvent(e)
        when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> return super.dispatchKeyEvent(KeyEvent(e.downTime, e.eventTime, e.action, KeyEvent.KEYCODE_DPAD_CENTER, e.repeatCount))
            KeyEvent.KEYCODE_BUTTON_B -> { if (up) onBackPressedDispatcher.onBackPressed(); return true }
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> { if (up) { val n = Tab.entries.size; Nav.go(Tab.entries[(Nav.tab.ordinal + (if (e.keyCode == KeyEvent.KEYCODE_BUTTON_R1) 1 else n - 1)) % n]) }; return true }
            KeyEvent.KEYCODE_BUTTON_Y -> { if (up) Nav.open(Page.Search); return true }
        }
        return super.dispatchKeyEvent(e)
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean = Keys.motion?.invoke(e) == true || super.dispatchGenericMotionEvent(e)

    override fun onPause() { super.onPause(); Lock.left() }

    override fun onStop() { super.onStop(); Store.flushAll(); Library.store.flush(); ContinueWidget.refresh(this) }

    companion object {
        /** Opens the library just as its icon does. Asked for in any other way, the icon would later open a second one over the game. */
        fun front(c: Context): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        private const val SHARED = "shared"; private const val PAGES = "pages"
        private var opened = false; private var lastLook = 0L
    }
}
