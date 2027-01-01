package uk.jj.oneemulator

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
        // A file shared from another app opens in that app's own stack: it's handed to the real one (closing a paused game, which
        // saves its place first), so there's only ever one library and one game.
        if (state == null && intent?.action == Intent.ACTION_SEND && !isTaskRoot) { startActivity(Intent(intent).setClass(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION)); finish(); return }
        // The opening plays when the app is really started, not when it comes back or the phone is turned.
        val fresh = state == null && !opened
        opened = true
        setContent { OneRoot(opening = fresh && Store.settings.value.intro) }
        if (state == null) take(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); take(i) }

    /** A game file shared to the app is copied in and its page opened. */
    @Suppress("DEPRECATION")
    private fun take(i: Intent?) {
        if (i?.action == ContinueWidget.PLAY) { i.getStringExtra(ContinueWidget.EXTRA)?.let { if (Library.game(it) != null) { Nav.reset(); Play.waiting = it } }; i.action = Intent.ACTION_MAIN; return }
        if (i?.action != Intent.ACTION_SEND) return
        val u = (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)) ?: return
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
        val plays = PlayLog.take(this)
        if (plays.isNotEmpty()) { Store.play.reload(); plays.forEach { Store.markPlayed(it.game, it.seconds, it.at) }; Covers.version.value++; Backup.run(this) }
        ContinueWidget.refresh(this)
        Crash.take(this)?.let { Store.play.reload(); Covers.version.value++; Play.note = getString(R.string.game_crashed, it) }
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

    companion object { private var opened = false; private var lastLook = 0L }
}
