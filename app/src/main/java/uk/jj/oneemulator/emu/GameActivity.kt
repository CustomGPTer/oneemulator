package uk.jj.oneemulator.emu

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Accounts
import uk.jj.oneemulator.core.Fit
import uk.jj.oneemulator.core.JsonStore
import uk.jj.oneemulator.core.Lock
import uk.jj.oneemulator.core.PadStyle
import uk.jj.oneemulator.core.Spot
import uk.jj.oneemulator.core.Tilt
import uk.jj.oneemulator.core.PlayPrefs
import uk.jj.oneemulator.core.ResumeMode
import uk.jj.oneemulator.core.Secret
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.Turn
import uk.jj.oneemulator.core.Twin
import uk.jj.oneemulator.library.BiosFiles
import uk.jj.oneemulator.library.Cheat
import uk.jj.oneemulator.library.Cheats
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Look
import uk.jj.oneemulator.library.Smb
import uk.jj.oneemulator.library.SourceKind
import uk.jj.oneemulator.ui.Extra
import uk.jj.oneemulator.ui.GameLayer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The game screen. It runs in its own process (":game"), so every engine starts from a clean slate and leaving a game
 * always frees everything. The library hears back how long you played.
 */
class GameActivity : ComponentActivity() {
    override fun attachBaseContext(c: Context) { super.attachBaseContext(c); uk.jj.oneemulator.core.Lang.attach(this, c) }
    lateinit var game: Game; internal set
    lateinit var sys: GameSystem; internal set
    private var slot = 0
    /** Use the automatic resume point (the library decided: automatic, or Resume chosen). */
    private var useResume = false
    /** Carry on from the moment kept when Android threw the picture away. */
    private var recovering = false
    private var painter: Painter? = null
    private var phonePicture: SurfaceView? = null
    private lateinit var stage: Stage
    private lateinit var pad: PadView
    private val content by lazy { Content(this) }
    private lateinit var input: Input
    private lateinit var motion: Motion
    private lateinit var shake: Shake
    @Volatile private var running = false
    private var lastSram = 0L
    @Volatile private var lastSramBytes: ByteArray? = null
    @Volatile private var lastRtcBytes: ByteArray? = null
    private var sramFailing = false
    /** Set when an existing in-game save couldn't be read: nothing is written over it this time. */
    @Volatile private var sramBlocked = false
    /** Set when the resume point couldn't be read: it's not written over this time. */
    @Volatile private var resumeBlocked = false
    private var quitting = false
    /** A saved moment is waiting for the engine to finish starting: until it's in, the game's own state isn't worth keeping. */
    @Volatile private var waitingLoad = false
    /** Started again by Android or after a lost picture, to carry on from when it was last on screen. */
    private var putBack = false
    /** The game went into the background, so it comes back paused, with the menu up. */
    private var wentAway = false

    /** Playing time: the clock runs only while the game is really being played. */
    private var playedMs = 0L
    private var playingSince = 0L
    private fun clockOn() { if (playingSince == 0L && running) playingSince = SystemClock.elapsedRealtime() }
    private fun clockOff() { if (playingSince > 0) { playedMs += SystemClock.elapsedRealtime() - playingSince; playingSince = 0 } }
    private fun played(): Long = playedMs + if (playingSince > 0) SystemClock.elapsedRealtime() - playingSince else 0
    private var logged = 0L
    private fun logPlay() {
        if (joined || !running && logged == 0L && played() == 0L) return
        val s = played() / 1000 - logged; logged += s
        PlayLog.add(this, PlayLog.Play(game.id, s, System.currentTimeMillis()))
    }
    val sessionSeconds: Long get() = played() / 1000

    private fun awake(on: Boolean) { if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    // ------------------------------------------------------------------ what the screens over the game show
    enum class Phase { LOADING, PLAYING, FAILED }
    var phase by mutableStateOf(Phase.LOADING); internal set
    var loadingText by mutableStateOf(""); internal set
    var loadingProgress by mutableFloatStateOf(-1f); internal set
    var error by mutableStateOf<String?>(null); internal set
    var menuOpen by mutableStateOf(false); internal set
    /** The paused picture, for the menu's previews. */
    var menuShot by mutableStateOf<Bitmap?>(null); internal set
    var toast by mutableStateOf<String?>(null); internal set
    var fast by mutableStateOf(false); internal set
    /** The speed the game runs at when fast-forward isn't on: its own, or slow motion. */
    var slow by mutableStateOf(false); internal set
    var rewinding by mutableStateOf(false); internal set
    var discs by mutableIntStateOf(0); internal set
    var disc by mutableIntStateOf(0); internal set
    var slotsVersion by mutableIntStateOf(0); internal set
    var busySlot by mutableIntStateOf(0); internal set
    /** Set while leaving when something couldn't be saved: the player is asked what to do. */
    var leaveProblem by mutableStateOf<String?>(null); internal set
    var leaving by mutableStateOf(false); internal set
    var multitap by mutableStateOf(false); internal set
    /** The moment just before a save was loaded, so loading the wrong one can be taken back. */
    private var undo: ByteArray? = null
    var canUndo by mutableStateOf(false); internal set
    /** The toast has something to press. */
    var toastUndo by mutableStateOf(false); internal set
    /** How sharply a 3D game is being drawn: 1 to 4. */
    var step by mutableIntStateOf(2); internal set
    /** Set by the pause menu: goes back one page, or returns false when there's none. */
    var menuBack: (() -> Boolean)? = null
    var upright by mutableStateOf(true); internal set
    /** Which page of the pause menu is showing. */
    var menuTab by mutableIntStateOf(0)

    val leaveNote: Int get() = when {
        Store.settings.value.resume == ResumeMode.FRESH -> R.string.leave_note_off
        resumeBlocked -> R.string.leave_note_blocked
        else -> R.string.leave_note
    }

    /** Sends each touch to the pad while the game is being played, and to the screens over it otherwise. */
    private inner class Stage(c: Context) : FrameLayout(c) {
        private var toPad = false
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            // Decided as the first finger lands, and kept until the last one lifts.
            if (e.actionMasked == MotionEvent.ACTION_DOWN) toPad = phase == Phase.PLAYING && !menuOpen && !leaving && leaveProblem == null && !Lock.locked.value && !(toastUndo && toastAt?.has(e.x, e.y) == true) && !(editing && editorAt?.has(e.x, e.y) == true)
            return if (toPad) pad.dispatchTouchEvent(e) else super.dispatchTouchEvent(e)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); if (changed) { val was = upright; upright = b - t >= r - l; post { if (editing && was != upright) { editOwn = Engines.ownSpots(sys, game, upright); pad.spots = Engines.spots(sys, game, upright); editPick = null; pad.chosen = null }; arrange() } } }
    }
    /** Where the message with its Undo button is, so a touch there isn't taken as the game's. */
    var toastAt: Box4? = null

    // ------------------------------------------------------------------ moving the buttons about
    /** The pad editor is open: the game waits, and the buttons can be picked up. */
    var editing by mutableStateOf(false); internal set
    /** The changes are for this game alone, rather than for every game on this machine. */
    var editOwn by mutableStateOf(false); internal set
    var editPick by mutableStateOf<String?>(null); internal set
    var editSpot by mutableStateOf(Spot()); internal set
    var editFade by mutableIntStateOf(80); internal set
    /** Where the editor's own panel is. */
    var editorAt: Box4? = null

    fun startEditing() {
        if (phase != Phase.PLAYING) return
        menuOpen = false; editing = true; editOwn = Engines.ownSpots(sys, game, upright); editPick = null; editFade = Engines.fade(sys, game)
        pad.hidden = false; pad.animate().alpha(1f).setDuration(150).start(); arrange()
        pad.mover = object : PadView.Mover {
            override fun picked(id: String?) { editPick = id; editSpot = pad.spots[id] ?: Spot() }
            override fun moved(id: String, s: Spot, done: Boolean) { pad.spots = if (s.plain) pad.spots - id else pad.spots + (id to s); editSpot = s; if (done) keepSpots() }
        }
    }
    private fun keepSpots() { val k = Engines.spotKey(sys, game, editOwn, upright); val m = pad.spots; keep { it.copy(spots = if (m.isEmpty() && !editOwn) it.spots - k else it.spots + (k to m)) } }
    /** Changes the picked button's size, or whether it's hidden or fires by itself. */
    fun changeSpot(done: Boolean = true, f: (Spot) -> Spot) { val id = editPick ?: return; pad.mover?.moved(id, f(pad.spots[id] ?: Spot()), done) }
    /** For every game on this machine, or this one alone (which starts from how it is now). */
    fun chooseEditOwn(own: Boolean) {
        if (own == editOwn) return
        editOwn = own; if (own) keepSpots() else { val k = Engines.spotKey(sys, game, true, upright); keep { it.copy(spots = it.spots - k) }; pad.spots = Engines.spots(sys, game, upright) }
        editPick = null; pad.chosen = null
    }
    fun chooseEditFade(v: Int) { editFade = v; val k = if (editOwn) "g:" + game.id else sys.id; keepAndArrange { it.copy(fades = it.fades + (k to v)) } }
    fun resetSpots() { pad.spots = emptyMap(); editPick = null; pad.chosen = null; val k = Engines.spotKey(sys, game, editOwn, upright); val f = if (editOwn) "g:" + game.id else sys.id; keepAndArrange { it.copy(spots = it.spots - k, fades = it.fades - f) }; editOwn = Engines.ownSpots(sys, game, upright); editFade = Engines.fade(sys, game); arrange() }
    fun stopEditing() { keepSpots(); pad.mover = null; editing = false; editPick = null; editorAt = null; arrange(); openMenu(); menuTab = 2 }

    // ------------------------------------------------------------------ cheats
    /** A page of the pause menu opened from its first tab. */
    var extra by mutableStateOf<Extra?>(null)
    val cheats by lazy { Cheats.sheet(game) }
    val cheatsOffered get() = !joined && Cheats.offered(sys.id)
    var cheatsOn by mutableStateOf(false); internal set
    fun setCheat(c: Cheat, on: Boolean) { cheats.update { s -> val rest = s.on.filter { it.key != c.key }; s.copy(on = if (on) rest + c else rest) }; useCheats(true) }
    fun addCheat(c: Cheat) { cheats.update { s -> s.copy(on = s.on.filter { it.key != c.key } + c, mine = s.mine.filter { it.key != c.key } + c) }; useCheats(true) }
    fun dropCheat(c: Cheat) { cheats.update { s -> s.copy(on = s.on.filter { it.key != c.key }, mine = s.mine.filter { it.key != c.key }) }; useCheats(true) }
    /** The Spectrum's are written in once, so they only take when the game's already in memory: they start off, and go in again after a jump back. */
    val pokes get() = sys.id == "zx"
    private fun pokeAgain() { if (pokes && !joined && cheats.value.on.isNotEmpty()) useCheats() }
    fun cheatsOff() { cheats.update { it.copy(on = emptyList()) }; useCheats(true) }
    /** Tells the engine which cheats are on. Achievements wait while any are. */
    private fun useCheats(chosen: Boolean = false) {
        val on = cheats.value.on.map { it.code }; val any = on.isNotEmpty(); val before = cheatsOn; cheatsOn = any
        painter?.post { if (any) Engines.cheatSwitch(sys)?.let { Native.setOption(it.first, it.second) }; if (any || before) Native.cheats(on.toTypedArray()); Native.trophyHold(any) }
        if (chosen) JsonStore.scope.launch { cheats.flush() }
        // A DS game's cheats have already changed its memory, so what they did stays until it's started again.
        if (chosen && before && !any && sys.id == "nds") flash(getString(R.string.cheats_nds))
    }

    // ------------------------------------------------------------------ the last half minute
    private var clip: Clip? = null; @Volatile private var filmSoon = false
    var clipOn by mutableStateOf(false); internal set
    /** The phone couldn't keep up with both, so the clip was given up for this game. */
    var clipDropped by mutableStateOf(false); internal set
    /** The phone's video recorder kept giving up, or something else had it. */
    var clipBroke by mutableStateOf(false); internal set
    private var mends = 0
    /** Goes up each time it's turned on or off, so a recorder that's ready too late is let go of. */
    private var filmAsk = 0
    var clipBusy by mutableStateOf(false); internal set
    /** The clip just saved, so it can be shared. */
    var clipSaved by mutableStateOf<android.net.Uri?>(null); internal set
    val clipSeconds: Int get() = clip?.seconds ?: 0
    private fun film(on: Boolean) {
        val ask = ++filmAsk; if (!on) filmSoon = false
        if (!on) { val c = clip ?: return; clip = null; clipOn = false; painter?.record(null); painter?.post { Native.clipSound(false); c.stop() }; return }
        if (clip != null || !Store.play.value.clips || !Engines.films(this, sys)) return
        painter?.post {
            var mine: Clip? = null
            // A fresh one takes over, a few times at most.
            val c = Clip(this) { runOnUiThread { if (clip != null && clip === mine) { film(false); if (++mends <= 3) film(true) else clipBroke = true } } }; mine = c
            if (!c.start(Native.shape().coerceIn(0.4f, 3f))) { c.stop(); runOnUiThread { clipBroke = true }; return@post }
            Native.clipSound(true); runOnUiThread { if (isFinishing || ask != filmAsk) { painter?.post { Native.clipSound(false) }; c.stop() } else { clip = c; clipOn = true; painter?.record(c) } }
        }
    }
    fun chooseClips(on: Boolean) { clipDropped = false; clipBroke = false; mends = 0; keep { it.copy(clips = on) }; film(on) }
    fun saveClip() {
        val c = clip ?: return; if (clipBusy) return; clipBusy = true
        c.save(game.title) { u -> runOnUiThread { clipBusy = false; clipSaved = u; flash(getString(if (u != null) R.string.clip_saved else R.string.clip_failed)) } }
    }

    // ------------------------------------------------------------------ achievements
    internal var trophies by mutableStateOf<Trophies?>(null)
    val trophiesOn get() = trophies != null
    var trophyState by mutableStateOf("wait"); internal set
    var trophyList by mutableStateOf<List<Trophy>>(emptyList()); internal set
    var trophyNow by mutableStateOf<Trophy?>(null); internal set
    private val trophyNext = java.util.ArrayDeque<Trophy>()
    /** Goes up when a picture has arrived. */
    var badges by mutableIntStateOf(0); internal set
    fun badge(url: String): File? = if (url.isEmpty()) null else trophies?.picture(url) { runOnUiThread { badges++ } }
    fun nextTrophy() { trophyNow = trophyNext.poll() }
    fun readTrophies() { val t = trophies ?: return; painter?.post { val l = t.list(); runOnUiThread { trophyList = l } } }
    private fun trophyNews(n: Trophies.News) = runOnUiThread { when (n) {
        is Trophies.News.Won -> { if (trophyNow == null) trophyNow = n.t else trophyNext.add(n.t); if (Store.play.value.padHaptics) shake.nudge(); readTrophies() }
        is Trophies.News.All -> { val t = Trophy(0, game.title, "", 0, "", true); if (trophyNow == null) trophyNow = t else trophyNext.add(t) }
        is Trophies.News.Ready -> { trophyState = "ready"; readTrophies(); if (!menuOpen) flash(getString(R.string.trophies_ready, n.won, n.all)) }
        is Trophies.News.Progress -> if (!menuOpen && n.t.progress.isNotEmpty()) flash(n.t.title + " · " + n.t.progress)
        is Trophies.News.State -> { if (n.what != "offline" && n.what != "online") trophyState = n.what; if (n.what == "signin") flash(getString(R.string.trophies_signin)) }
    } }

    // ------------------------------------------------------------------ playing with another phone
    /** This phone's letting others in. */
    var party by mutableStateOf<PartyHost?>(null); internal set
    var partyCode by mutableStateOf(""); internal set
    var partyPeople by mutableStateOf<List<Pair<Int, String>>>(emptyList()); internal set
    var partyAddress by mutableStateOf<String?>(null); internal set
    val partyOffered get() = !joined && Party.offered(sys)
    val partyRoom get() = !::input.isInitialized || input.limit > 1
    fun letIn(on: Boolean) {
        party?.let { if (on) return; it.stop(); party = null; partyPeople = emptyList(); awake(!menuOpen); return }
        if (!on || !running) return
        painter?.post {
            val hz = Native.fps(); runOnUiThread {
                // Tapped twice before the first had been seen to.
                if (party != null || isFinishing) return@runOnUiThread
                val h = PartyHost(this, game, hz, { input.limit }, { input.taken() }, { p, m, x -> input.remote(p, m, x) }) { came, left -> runOnUiThread {
                    val x = party ?: return@runOnUiThread; partyCode = x.code; partyPeople = x.people
                    if (came != null) flash(getString(R.string.party_came, came)) else if (left != null) flash(getString(R.string.party_left, left))
                } }
                if (!h.start()) { flash(getString(R.string.party_cant)); return@runOnUiThread }
                party = h; partyCode = h.code; partyPeople = emptyList(); partyAddress = Party.address()?.let { if (h.port == Party.PORT) it else "$it:${h.port}" }; h.pause(menuOpen); awake(true)
            }
        }
    }

    /** This phone has joined a game on another: it shows the picture and sends its buttons. */
    var joined = false; private set
    private var guest: PartyGuest? = null
    var hostName by mutableStateOf(""); internal set
    var hostPaused by mutableStateOf(false); internal set
    private fun join() {
        hostName = intent.getStringExtra(EXTRA_HOST_NAME) ?: ""; loadingText = getString(R.string.join_joining, hostName)
        val at = intent.getStringExtra(EXTRA_JOIN)!!
        val g = PartyGuest(at.substringBeforeLast(':'), at.substringAfterLast(':').toIntOrNull() ?: Party.PORT, intent.getStringExtra(EXTRA_CODE) ?: "", Party.phoneName(this)) { t -> when (t) {
            is PartyGuest.Told.In -> { painter?.post { Native.guestStart(t.w.fps); begin(t.w.fps) }; runOnUiThread { flash(getString(R.string.player_joined, t.w.player)) } }
            is PartyGuest.Told.Paused -> runOnUiThread { hostPaused = t.on }
            is PartyGuest.Told.Gone -> if (!quitting) fail(getString(when (t.why) { "over" -> R.string.join_over; "lost" -> R.string.join_lost; "full" -> R.string.join_full; "code" -> R.string.join_code_wrong; "version" -> R.string.join_version; else -> R.string.join_gone }, hostName))
        } }
        guest = g
        input.out = object : Input.Out { override fun buttons(player: Int, mask: Int) { if (player == 0) g.buttons(mask) }; override fun axis(player: Int, axis: Int, value: Int) { if (player == 0) g.axis(axis, value) } }
        g.start()
    }

    // ------------------------------------------------------------------ feeling
    private var feeling = false; private var beats = 0
    /** Once a frame while the game's being played: shaking, and whether the game has asked for one of the phone's sensors. */
    private val pulse = object : Choreographer.FrameCallback { override fun doFrame(t: Long) { if (!feeling) return; shake.beat(SystemClock.uptimeMillis()); if (beats++ % 30 == 0) motion.check(); Choreographer.getInstance().postFrameCallback(this) } }
    private fun feel() { if (feeling || !running) return; feeling = true; motion.resume(); Choreographer.getInstance().postFrameCallback(pulse) }
    val canTilt get() = !::motion.isInitialized || motion.canTilt
    fun chooseTilt(t: Tilt) { keep { Engines.setTilt(game, t, it) }; motion.tilt = t }
    fun chooseReach(n: Int) { keep { it.copy(tiltReach = n) }; motion.reach = n.toFloat() }
    fun chooseRumble(n: Int) { keep { it.copy(rumble = n) }; shake.strength = n / 100f }
    fun choosePadStyle(x: PadStyle) = keepAndArrange { it.copy(padStyle = x) }
    fun chooseFade(n: Int) = keepAndArrange { Engines.setFade(sys, game, n, it) }
    fun chooseTvBoth(b: Boolean) { keep { it.copy(tvBoth = b) }; television() }
    fun chooseTv(b: Boolean) { keep { it.copy(tv = b) }; television() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val g = runCatching { JSON.decodeFromString(Game.serializer(), intent.getStringExtra(EXTRA_GAME)!!) }.getOrNull(); val s = g?.gameSystem
        if (g == null || s == null) { finish(); return }
        game = g; sys = s; Lock.hide(this)
        slot = intent.getIntExtra(EXTRA_SLOT, 0); useResume = intent.getBooleanExtra(EXTRA_RESUME, false); recovering = intent.getBooleanExtra(EXTRA_RECOVER, false)
        // Android closed the game in the background and is putting it back: carry on from when it was last on screen, not from
        // wherever it was first started.
        if (savedInstanceState != null) { slot = 0; recovering = Saves.recover(game).exists(); useResume = !recovering && Saves.freshResume(game) }
        joined = intent.hasExtra(EXTRA_JOIN)
        // Nothing of a game on another phone is saved here.
        if (joined) { slot = 0; useResume = false; recovering = false; sramBlocked = true; resumeBlocked = true }
        putBack = !joined && (savedInstanceState != null || recovering)
        Store.play.reload(); Store.settings.reload()
        step = Engines.step(this, sys)

        input = Input(Engines.triggersFree(sys), computer = sys.id in setOf("zx", "amiga", "c64"), setups = Store.play.value.controllers, hasStick = Engines.hasStick(sys))
        motion = Motion(this, Engines.hasStick(sys)) { windowManager.defaultDisplay.rotation }.apply {
            stick = { x, y -> input.touchStick(0, (x * 32767).roundToInt(), (y * 32767).roundToInt()) }; cross = { input.lean(it) }
            tilt = Engines.tilt(game); reach = Store.play.value.tiltReach.toFloat()
        }
        shake = Shake(this, input).apply { strength = Store.play.value.rumble / 100f }
        input.onAction = { a -> runOnUiThread { action(a) } }
        input.onPlayers = { n -> if (n > 1) runOnUiThread { flash(getString(R.string.player_joined, n)) } }
        input.onController = { runOnUiThread { if (!pad.hidden && !editing) { pad.hidden = true; arrange(); dim() } } }
        input.limit = if (joined) 1 else Players.limit(sys, game, false)
        input.onFull = { runOnUiThread { flash(getString(if (Players.offered(game) && !multitap) R.string.players_full_tap else R.string.players_full)) } }
        getSystemService(InputManager::class.java).registerInputDeviceListener(devices, null)
        screens.registerDisplayListener(displays, null)
        // Network games: the folder's sign-in comes with the game. Only that folder's own login is used.
        intent.getStringExtra(EXTRA_NET_ROOT)?.let { root ->
            val user = intent.getStringExtra(EXTRA_NET_USER) ?: ""; val secret = intent.getStringExtra(EXTRA_NET_SECRET) ?: ""; val r = Smb.parse(root)
            Smb.credentials = { loc -> val a = Smb.parse(loc); if (r != null && a != null && Smb.within(a, r)) user to Secret.open(secret) else null }
        }
        awake(true); turn()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        immerse()

        pad = PadView(this, Pads.of(sys), quicks(), Pads.shell(sys.id))
        // A controller that's already there (one the phone clips into, say) has the game to itself from the start.
        if (Input.controllers().isNotEmpty()) pad.hidden = true
        pad.ear = Hands(); pad.onPicture = ::onPicture
        stage = Stage(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            addView(pad, FrameLayout.LayoutParams(-1, -1)); pad.visibility = View.INVISIBLE
            addView(ComposeView(this@GameActivity).apply { setContent { GameLayer(this@GameActivity) } }, FrameLayout.LayoutParams(-1, -1))
        }
        setContentView(stage)
        ViewCompat.setOnApplyWindowInsetsListener(stage) { _, i ->
            val x = i.getInsets(WindowInsetsCompat.Type.displayCutout()); val b = i.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.statusBars())
            val tall = stage.height >= stage.width
            // Upright, the clock's strip and the swipe bar are kept clear; sideways only the camera is.
            safe = Box4(x.left.toFloat(), (if (tall) maxOf(x.top, b.top) else x.top).toFloat(), x.right.toFloat(), (if (tall) maxOf(x.bottom, minOf(b.bottom, (24 * resources.displayMetrics.density).toInt())) else x.bottom).toFloat())
            stage.post { arrange() }; i
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        lifecycleScope.launch { prepare() }
        lifecycleScope.launch { watch() }
    }

    private fun immerse() = WindowInsetsControllerCompat(window, window.decorView).run { hide(WindowInsetsCompat.Type.systemBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }

    private fun quicks() = if (joined) listOf(Quick.MENU) else buildList { if (Engines.canRewind(sys) && Store.play.value.rewind) add(Quick.REWIND); if (sys.id == "nds") add(Quick.SWAP); add(Quick.MENU); add(Quick.FAST) }

    /** Which way round the screen goes: as the phone is held, or always one way. */
    fun turn() { requestedOrientation = when (Store.play.value.turn) { Turn.AUTO -> ActivityInfo.SCREEN_ORIENTATION_SENSOR; Turn.UPRIGHT -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT; Turn.SIDEWAYS -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE } }

    /** Back: closes a page of the menu, then the menu; from the game it opens the menu. */
    private fun back() {
        when {
            Lock.locked.value -> moveTaskToBack(true)
            phase == Phase.FAILED || phase == Phase.LOADING -> quit(force = true)
            leaving -> {}
            leaveProblem != null -> stayInGame()
            editing -> stopEditing()
            menuOpen -> if (menuBack?.invoke() != true) closeMenu()
            else -> openMenu()
        }
    }

    // ------------------------------------------------------------------ where everything goes
    private var safe = Box4(0f, 0f, 0f, 0f)
    private var panes: List<TwinLayout.Pane> = emptyList()
    /** Where the picture really is, kept up to date by the drawing thread. */
    @Volatile private var pictureAt: FloatArray = FloatArray(0)

    /** Puts the picture and the pad in their places for the way the phone is held, and tells the engine's screen. */
    fun arrange() {
        if (!::stage.isInitialized || stage.width == 0) return
        val p = Store.play.value; val w = stage.width.toFloat(); val h = stage.height.toFloat(); val d = resources.displayMetrics.density; val tall = h >= w
        pad.style = p.padStyle; pad.strength = Engines.fade(sys, game, p) / 100f; pad.size = p.padSize / 100f; pad.haptics = p.padHaptics
        if (!editing) pad.spots = Engines.spots(sys, game, tall, p)
        pad.setSafe(safe.l, safe.t, safe.r, safe.b)
        val foot = if (tall && !pad.hidden) pad.footprint() else safe.b
        val fit = Engines.fit(sys, game, p); val style = Engines.look(sys, game, p); val gap = 8 * d; val corner = if (p.corners && fit != Fit.FILL) 10 * d else 0f
        val here = if (tall) Box4(safe.l, safe.t + 6 * d, w - safe.r, (h - foot).coerceAtLeast(h * 0.3f)) else Box4(if (fit == Fit.FILL) 0f else safe.l, 0f, if (fit == Fit.FILL) w else w - safe.r, h)
        val t = tvAt
        if (tv != null) {
            if (t == null) return
            // The television has the picture. A DS's lower screen stays here, as large as fits.
            val room = Box4(0f, 0f, t.w.toFloat(), t.h.toFloat()); panes = if (split) TwinLayout.panes(Twin.BOTTOM, here, gap) else emptyList()
            val far = if (sys.id != "nds") null else TwinLayout.numbers(TwinLayout.panes(if (split) Twin.TOP else p.twinSideways, room, t.h * 0.02f)); val near = if (panes.isEmpty()) null else TwinLayout.numbers(panes)
            painter?.post { Native.area(room.l, room.t, room.r, room.b, far); Native.look(style.code, fit.ordinal, p.glow / 100f, 0f, 0f, 0xFF000000.toInt()); Native.second(w.toInt(), h.toInt(), p.glow / 100f, near); looked = 0 }
        } else {
            panes = if (sys.id == "nds") TwinLayout.panes(if (tall) p.twinUpright else p.twinSideways, here, gap) else emptyList(); val numbers = if (panes.isEmpty()) null else TwinLayout.numbers(panes)
            painter?.post { Native.area(here.l, here.t, here.r, here.b, numbers); Native.look(style.code, fit.ordinal, p.glow / 100f, corner, 0f, 0xFF000000.toInt()); looked = 0 }
        }
        painter?.redraw(); showPicture()
    }

    /** Tells the pad where the picture is, so its realistic body can close round it. */
    private fun showPicture() {
        val r = pictureAt
        pad.picture = when {
            tv != null && !split -> null
            panes.isNotEmpty() -> android.graphics.RectF(panes.minOf { it.at.l }, panes.minOf { it.at.t }, panes.maxOf { it.at.r }, panes.maxOf { it.at.b })
            r.size >= 4 -> android.graphics.RectF(r[0], r[1], r[2], r[3])
            else -> null
        }
    }

    /** How the two screens are set out for the way the phone is held now. */
    var twin: Twin
        get() = Store.play.value.let { if (upright) it.twinUpright else it.twinSideways }
        set(t) { keep { if (upright) it.copy(twinUpright = t) else it.copy(twinSideways = t) }; arrange() }

    private fun onPicture(x: Float, y: Float): Boolean {
        if (panes.isNotEmpty()) return TwinLayout.touch(panes, x, y, false) != null
        if (tv != null) return false
        val r = pictureAt; return r.size >= 4 && x >= r[0] && y >= r[1] && x < r[2] && y < r[3]
    }

    /** What the touch pad's hands do. */
    private inner class Hands : PadView.Ear {
        private var lastX = 0f; private var lastY = 0f; private var moved = 0f; private var downAt = 0L; private var held = false
        override fun buttons(mask: Int) = input.touch(mask)
        override fun stick(which: Int, x: Int, y: Int) = input.touchStick(which, x, y)
        override fun picture(x: Float, y: Float, down: Boolean) {
            if (panes.isNotEmpty()) { val t = TwinLayout.touch(panes, x, y, true) ?: return; Native.setPointer(t.first, t.second, down); return }
            val r = pictureAt; if (r.size < 4) return
            Native.setPointer(((x - r[0]) / (r[2] - r[0])).coerceIn(0f, 0.9999f), ((y - r[1]) / (r[3] - r[1])).coerceIn(0f, 0.9999f), down)
            if (sys.id == "amiga") mouse(x, y, down, r)
        }
        /** Dragging on an Amiga's picture moves its mouse; a tap is a click. */
        private fun mouse(x: Float, y: Float, down: Boolean, r: FloatArray) {
            if (down) {
                if (!held) { held = true; downAt = SystemClock.uptimeMillis(); moved = 0f } else {
                    val k = 640f / (r[2] - r[0]).coerceAtLeast(1f); val dx = (x - lastX) * k; val dy = (y - lastY) * k; moved += hypot(dx, dy)
                    if (abs(dx) >= 1 || abs(dy) >= 1) Native.mouse(dx.roundToInt(), dy.roundToInt(), 0) else return
                }
                lastX = x; lastY = y
            } else {
                held = false
                if (moved < 12 && SystemClock.uptimeMillis() - downAt < 260) { Native.mouse(0, 0, 1); lifecycleScope.launch { delay(90); Native.mouse(0, 0, 0) } }
            }
        }
        override fun quick(q: Quick, down: Boolean, held: Long) {
            when (q) {
                Quick.MENU -> if (!down) openMenu()
                Quick.SWAP -> if (!down) { twin = TwinLayout.next(twin); }
                Quick.REWIND -> action(if (down) Input.Action.REWIND_ON else Input.Action.REWIND_OFF)
                // A tap leaves it on until the next tap; holding it is fast only while it's held.
                Quick.FAST -> if (down) { wasFast = fast; action(Input.Action.FF_ON) } else if (wasFast || held > 320) action(Input.Action.FF_OFF)
            }
        }
        private var wasFast = false
        override fun touched() { if (pad.hidden) { pad.hidden = false; arrange(); dim() } }
    }

    // ------------------------------------------------------------------ starting
    /** Finds the game (unpacking or copying if needed) and the engine's own data, then starts the picture. */
    private suspend fun prepare() {
        if (joined) { show(""); join(); return }
        val need = Engines.missingFirmware(game)
        if (need != null) { fail(getString(R.string.err_firmware, game.title, need.file)); return }
        val path = withContext(Dispatchers.IO) {
            runCatching {
                if (sys.id == "psp" && !Engines.pspReady()) withContext(Dispatchers.Main) { loadingText = getString(R.string.loading_psp) }
                Engines.prepare(this@GameActivity, sys)
                content.progress = { p, name -> runOnUiThread { loadingProgress = p; if (name.isNotBlank()) loadingText = getString(R.string.loading_copy, name) } }
                content.path(game)
            }
        }
        val p = path.getOrElse { fail(if (it is Content.Problem) it.message!! else getString(R.string.err_open)); return }
        loadingProgress = -1f; loadingText = ""
        show(p)
    }

    /** Puts the picture's place on the screen and starts the drawing thread, with the game at [p]. */
    private fun show(p: String) {
        val v = SurfaceView(this).apply { isFocusable = false }; phonePicture = v
        v.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {}
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { phoneAt = On(h.surface, w, hh); assign(); arrange() }
            override fun surfaceDestroyed(h: SurfaceHolder) { phoneAt = null; assign() }
        })
        painter = Painter(Worker(p)).also { it.start() }
        stage.addView(v, 0, FrameLayout.LayoutParams(-1, -1))
        television()
    }

    // ------------------------------------------------------------------ which screen the game is on
    private class On(val surface: Surface, val w: Int, val h: Int)
    private var phoneAt: On? = null; private var tvAt: On? = null; private var tv: Television? = null
    private val screens by lazy { getSystemService(DisplayManager::class.java) }
    /** The name of the television the game is on, or null when it's on the phone. */
    var onTv by mutableStateOf<String?>(null); internal set
    /** On a television, a DS's lower screen stays on the phone where it can be touched. */
    val split: Boolean get() = tv != null && sys.id == "nds" && !Store.play.value.tvBoth

    private fun assign() {
        val t = tvAt; val p = phoneAt
        if (tv == null) painter?.show(p?.surface, p?.w ?: 0, p?.h ?: 0) else painter?.show(t?.surface, t?.w ?: 0, t?.h ?: 0, p?.surface.takeIf { split }, p?.w ?: 0, p?.h ?: 0)
        steady(wanted)
    }

    /** Goes to a television that's been plugged in, or comes back from one that's gone. */
    fun television() {
        if (painter == null) return
        val d = if (Store.play.value.tv && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) Television.find(screens) else null
        if (d?.displayId != tv?.display?.displayId || tv?.isShowing == false) {
            val old = tv; tv = null; tvAt = null; if (old != null) { assign(); runCatching { old.dismiss() } }
            if (d != null) runCatching { Television(this, d) { h, w, hh -> tvAt = if (h == null) null else On(h.surface, w, hh); assign(); arrange() }.also { tv = it; it.show() } }.onFailure { android.util.Log.w("OneEmulator", "television", it); tv = null }
            val now = tv; if (now != null && onTv == null && phase == Phase.PLAYING) flash(getString(R.string.tv_on, now.name)); onTv = now?.name
        }
        phonePicture?.visibility = if (tv == null || split) View.VISIBLE else View.GONE
        pad.whole = tv != null && !split
        val hz = displayRate(); painter?.post { Native.setDisplayRate(hz) }
        assign(); arrange(); dim()
    }
    /** With a television and a controller in use there's nothing to see on the phone, so its screen all but goes out. */
    private fun dim() { val low = tv != null && !split && pad.hidden && !menuOpen && phase == Phase.PLAYING; window.attributes = window.attributes.apply { screenBrightness = if (low) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }

    private fun fail(msg: String) = runOnUiThread { error = msg; phase = Phase.FAILED; running = false; pad.visibility = View.INVISIBLE; awake(false) }

    private inner class Worker(private val path: String) : Painter.Work {
        override fun made(again: Boolean) {
            if (!again) { start(); return }
            // Android threw the graphics away. The older machines' pictures are simply drawn again.
            if (running && Engines.usesGpu(sys)) runOnUiThread { restartFromCheckpoint() } else Native.glInit()
        }
        override fun failed() = fail(getString(R.string.err_engine, sys.name))
        override fun second() = Native.paintSecond()
        override fun clip(w: Int, h: Int) = Native.paintClip(w, h)

        private fun start() {
            Native.glInit()
            if (joined) { Native.setDisplayRate(displayRate()); return }
            val read = { at: Long, n: Int -> content.peek(path, at, n) }
            val tap = Players.adapter(game, read)
            runOnUiThread { multitap = tap; input.limit = Players.limit(sys, game, tap) }
            val opts = Engines.options(sys, step, tap, light = motion.hasLight, cheats = cheats.value.on.isNotEmpty())
            if (!Native.open(Engines.library(this@GameActivity, sys), BiosFiles.systemDir().absolutePath, Saves.dir(game).apply { mkdirs() }.absolutePath, opts.keys.toTypedArray(), opts.values.toTypedArray())) { fail(getString(R.string.err_engine, sys.name)); return }
            Engines.devices(sys, game, tap, read).forEachIndexed { i, name -> if (name.isNotEmpty()) Native.setDevice(i, name) }
            Native.setDisplayRate(displayRate()); tune()
            val err = Native.load(path)
            if (err != null) {
                val short = Native.missingParts()
                fail(if (!short.isNullOrEmpty()) getString(R.string.err_parts, short) else if (err == "engine") getString(R.string.err_engine, sys.name) else getString(R.string.err_game, sys.name)); return
            }
            loadSaves()
            val account = Accounts.store.value
            if (account.on) { val t = Trophies(this@GameActivity, ::trophyNews); if (t.start(game, path, account)) runOnUiThread { trophies = t } }
            begin(Native.fps())
        }
        override fun sized(w: Int, h: Int) { Native.resize(w, h); runOnUiThread { arrange() } }
        override fun frame() {
            Native.frame(); painted++
            if (!running) return
            // The clip takes the picture's own shape, which isn't known until there's been one.
            if (filmSoon && Native.shape() > 0) { filmSoon = false; runOnUiThread { film(true) } }
            if (looked++ % 20 == 1) { val r = Native.rects(); if (!r.contentEquals(pictureAt)) { pictureAt = r; runOnUiThread { showPicture() } } }
            if (!joined && System.currentTimeMillis() - lastSram > 30_000) { lastSram = System.currentTimeMillis(); keepSram() }
        }
    }
    private var looked = 0
    /** Frames drawn on the screen, which is how a game on another phone is judged. */
    @Volatile private var painted = 0L

    /** The game's going: its picture and buttons come up. (Drawing thread.) */
    private fun begin(hz: Float) {
        running = true; lastSram = System.currentTimeMillis()
        val n = if (joined) 0 else Native.discCount(); val i = if (joined) 0 else Native.discIndex()
        runOnUiThread {
            if (isFinishing || phase == Phase.FAILED) return@runOnUiThread
            phase = Phase.PLAYING; discs = n; disc = i; wanted = hz
            pad.visibility = View.VISIBLE; pad.alpha = 0f; pad.animate().alpha(1f).setDuration(350).start()
            steady(hz); arrange(); dim(); Crash.playing(this, game.title)
            if (pad.hidden) flash(getString(R.string.controller_menu))
            if (!joined && cheats.value.on.isNotEmpty()) { if (pokes) cheats.update { it.copy(on = emptyList()) } else { useCheats(); flash(getString(R.string.cheats_are_on)) } }
            // Home was pressed while it was loading: it waits, silent and paused, until it's back in front.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) { clockOn(); feel() } else painter?.post { Native.setPaused(true); Native.background(true) }
            filmSoon = true
            // Put back after being closed in the background: paused, as it would have been.
            if (putBack && !waitingLoad || Lock.locked.value) { putBack = false; openMenu() }
        }
    }

    private var wanted = 0f
    /** Asks the phone for a refresh rate the game's own fits into evenly. */
    private fun steady(hz: Float) { if (Build.VERSION.SDK_INT >= 30 && hz > 20) runCatching { (if (tv != null) tvAt else phoneAt)?.surface?.takeIf { it.isValid }?.setFrameRate(hz, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) } }

    @Suppress("DEPRECATION")
    private fun displayRate(): Float = runCatching { (tv?.display ?: if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay)?.refreshRate }.getOrNull() ?: 60f
    private val displays = object : DisplayManager.DisplayListener {
        // A television often isn't quite ready the moment it's plugged in, so it's looked at again as it settles.
        override fun onDisplayAdded(id: Int) { television(); for (ms in longArrayOf(500, 1500, 4000)) pad.postDelayed({ if (tv == null && Television.find(screens) != null) television() }, ms) }
        override fun onDisplayRemoved(id: Int) = television()
        override fun onDisplayChanged(id: Int) { if (tv == null && Television.find(screens) == null) { val hz = displayRate(); painter?.post { Native.setDisplayRate(hz) } } else television() }
    }
    private val devices = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) {}
        override fun onInputDeviceChanged(id: Int) {}
        override fun onInputDeviceRemoved(id: Int) {
            val playing = input.plays(id); input.forget(id)
            // Batteries run out mid-jump: the game waits, and the touch pad is there again.
            if (playing && phase == Phase.PLAYING) { pad.hidden = false; arrange(); dim(); flash(getString(R.string.controller_gone)); openMenu() }
        }
    }

    private fun tune(p: PlayPrefs = Store.play.value) = Native.tune(p.rewind && Engines.canRewind(sys), Engines.rewindMb(sys), p.quick && Engines.canQuick(sys))

    /** Things worth looking at now and then: words from the engine, an engine that gave up, and whether the phone keeps up. */
    private suspend fun watch() {
        var frames = 0L; var at = 0L; var behind = 0
        while (true) {
            delay(700)
            if (phase != Phase.PLAYING) continue
            // What was won just before the menu came up still has to be sent.
            if (trophies != null && menuOpen) painter?.post { Native.trophyIdle() }
            if (!joined) Native.message()?.takeIf { it.isNotBlank() && !it.contains("BIOS") && !it.contains("Kickstart") }?.let { flash(it) } // (Add games already says what start-up files are for)
            if (running && !joined && Native.stopped()) { clockOff(); logPlay(); fail(getString(R.string.err_stopped)); continue }
            // Sharpness: only judged while the game runs at its own speed with nothing in the way.
            val now = SystemClock.elapsedRealtime()
            val hot = getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
            if (hot && clip != null) { film(false); clipDropped = true }
            if (Engines.steps(sys).isEmpty() && clip == null || menuOpen || fast || slow || rewinding || waitingLoad || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || played() < 8000) { at = 0; behind = 0; continue }
            val f = if (joined) painted else Native.gameFrames()
            if (at == 0L) { at = now; frames = f; continue }
            if (now - at < 4000) continue
            val speed = (f - frames) * 1000f / (now - at) / (if (joined) minOf(wanted, displayRate()) * 0.8f else wanted).coerceAtLeast(1f); at = now; frames = f
            behind = if (speed < 0.96f) behind + 1 else 0
            // Keeping the clip is the first thing to go when the phone can't keep up; then sharpness, where the app decides it.
            if (behind >= 2 && clip != null) { behind = 0; film(false); clipDropped = true; at = 0; continue }
            if ((behind >= 2 || hot) && step > 1 && Engines.auto(sys)) { behind = 0; sharper(step - 1, learn = !hot); at = 0 }
        }
    }

    /** Changes how sharply a 3D game is drawn, straight away where its engine can. */
    private fun sharper(n: Int, learn: Boolean) {
        val before = Engines.sharpness(sys, step); step = n; val now = Engines.sharpness(sys, n)
        if (learn) keep { it.copy(learned = it.learned + (sys.id to n)) }
        if (now != null && now != before && Engines.sharpensLive(sys)) painter?.post { Native.setOption(now.first, now.second) }
    }
    /** The player's own choice: 0 lets the app decide. */
    fun chooseQuality(n: Int) {
        keep { it.copy(quality = it.quality + (sys.id to n)) }; val s = Engines.step(this, sys)
        if (s != step) { sharper(s, learn = false); if (!Engines.sharpensLive(sys)) flash(getString(R.string.from_next_time)) }
    }

    /** Changes a play setting and writes it straight away: the game's process can end at any time. */
    fun keep(f: (PlayPrefs) -> PlayPrefs) { Store.play.update(f); saveSoon?.cancel(); saveSoon = lifecycleScope.launch(Dispatchers.IO) { delay(250); Store.play.flush() } }
    private var saveSoon: Job? = null
    /** A play setting that the engine has to be told about. */
    fun keepAndTune(f: (PlayPrefs) -> PlayPrefs) { keep(f); val p = Store.play.value; painter?.post { tune(p) } }
    fun keepAndArrange(f: (PlayPrefs) -> PlayPrefs) { keep(f); arrange() }

    // ------------------------------------------------------------------ saves
    /**
     * In-game saves first, then the moment asked for (a slot, the resume point, or the moment kept in case). Nothing that
     * can't be read is written over: it's kept beside the game and the player is told. (Drawing thread.)
     */
    private fun loadSaves() {
        val sramFile = Saves.sram(game)
        if (sramFile.exists()) {
            val bytes = runCatching { sramFile.readBytes() }.getOrNull()
            if (bytes == null) { sramBlocked = true; say(R.string.sram_unread) }
            else when (Native.setMemory(Native.SAVES, bytes)) { 1 -> lastSramBytes = Native.getMemory(Native.SAVES); -1 -> { Saves.quarantine(sramFile); say(R.string.sram_bad) } }
        }
        // A cartridge's clock (Game Boy games with one).
        Saves.rtc(game).takeIf { it.exists() }?.let { f -> runCatching { f.readBytes() }.getOrNull()?.let { if (Native.setMemory(Native.CLOCK, it) == 1) lastRtcBytes = it } }
        val l = when {
            recovering && Saves.recover(game).exists() -> Load(Kind.RECOVER, Saves.recover(game))
            slot > 0 -> Load(Kind.SLOT, Saves.slot(game, slot), slot)
            useResume -> Load(Kind.RESUME, Saves.resume(game))
            else -> null
        }
        if (l == null || !l.file.exists()) { if (recovering) say(R.string.recover_none); return }
        load(l)
    }
    private fun say(id: Int, vararg a: Any) = runOnUiThread { flash(getString(id, *a)) }

    private enum class Kind { SLOT, RESUME, RECOVER }
    /** A saved moment being put in, and whether it's the [earlier] copy of the resume point or one picked [inGame]. */
    private class Load(val kind: Kind, val file: File, val slot: Int = 0, val earlier: Boolean = false, val inGame: Boolean = false)

    private fun readMoment(f: File): ByteArray? = runCatching { f.takeIf { it.length() in 1..(512L shl 20) }?.readBytes() }.getOrNull()

    private fun load(l: Load) {
        val file = readMoment(l.file)
        if (file == null) { if (l.kind == Kind.RESUME) resumeBlocked = true; say(R.string.moment_unread); return }
        val bytes = States.unpack(file); if (bytes == null) { refused(l); return }
        settle(l, Native.loadState(bytes))
    }

    /** What the engine said about a saved moment. (Drawing thread.) */
    private fun settle(l: Load, result: Int) { when (result) { 1 -> loaded(l); 2 -> { waitingLoad = true; runOnUiThread { watchLoad(l) } }; -2 -> outOfTime(l); else -> refused(l) } }

    private fun loaded(l: Load) {
        if (l.kind == Kind.RECOVER) Saves.recover(game).delete()
        if (l.kind == Kind.RESUME) Saves.clearStale(game)
        // The earlier copy is the resume point now that the newer one was no good.
        if (l.earlier) runCatching { l.file.readBytes() }.getOrNull()?.let { b -> writer.submit { if (!Saves.resume(game).exists()) Saves.writeSafely(Saves.resume(game), b) } }
        val d = Native.discIndex()
        runOnUiThread { disc = d; flash(getString(when { l.kind == Kind.SLOT -> R.string.moment_loaded; l.earlier -> R.string.resumed_earlier; else -> R.string.resumed })) }
    }

    /** The engine wouldn't take it. The file is kept (a resume point is moved aside), and the earlier copy of a resume point is tried. */
    private fun refused(l: Load) {
        if (l.kind == Kind.RESUME) {
            Saves.quarantine(l.file); val prev = File(Saves.resume(game).path + ".prev")
            if (!l.earlier && prev.exists()) { load(Load(Kind.RESUME, prev, earlier = true)); return }
        }
        say(if (l.inGame) R.string.moment_refused_in_game else if (l.kind == Kind.SLOT) R.string.moment_refused else R.string.resume_refused)
    }

    /** The engine was still starting after a minute, so nothing is known to be wrong with the save: it's left exactly as it is. */
    private fun outOfTime(l: Load) { if (l.kind == Kind.RESUME) resumeBlocked = true; say(R.string.moment_late) }

    /** Engines that finish starting over a few seconds (PSP) take the saved moment late: say what happened once it's known. */
    private fun watchLoad(l: Load) = lifecycleScope.launch {
        flash(getString(R.string.moment_loading))
        while (isActive) {
            delay(100); val r = Native.lastLoad(); if (r == 2) continue
            waitingLoad = false; if (r != 0) painter?.post { settle(l, r) }
            // Put back after being closed in the background: paused, now that it's back where it was.
            if (putBack) { putBack = false; openMenu() }
            return@launch
        }
    }

    private class Memory(val sram: ByteArray?, val rtc: ByteArray?)
    private fun memory() = Memory(Native.getMemory(Native.SAVES), Native.getMemory(Native.CLOCK))

    /** Takes a copy of the in-game save (drawing thread) and has it written if it's changed, without holding the game up. */
    private fun keepSram(): Future<Boolean>? { if (sramBlocked) return null; val m = memory(); return runCatching { writer.submit<Boolean> { writeSram(m) } }.getOrNull() }

    /** Writes in-game saves when they've changed. A failed write is tried again next time (every 30 seconds, on pause and on leaving). */
    private fun writeSram(m: Memory): Boolean {
        m.rtc?.let { r -> if (lastRtcBytes?.contentEquals(r) != true && Saves.writeSafely(Saves.rtc(game), r)) lastRtcBytes = r }
        val b = m.sram ?: return true
        if (lastSramBytes?.contentEquals(b) == true) return true
        val ok = Saves.writeSafely(Saves.sram(game), b)
        if (ok) { lastSramBytes = b; sramFailing = false } else if (!sramFailing) { sramFailing = true; say(R.string.sram_failing) }
        return ok
    }

    /**
     * Runs [block] on the drawing thread and waits for it. If it hasn't started by the time limit it's cancelled and never
     * runs; if it has started it's waited for, so nothing lands after the player has been told it failed. With [strict] the
     * time limit is the time limit: the block still runs to its end, but isn't waited for.
     */
    private fun onGl(timeoutMs: Long = 4000, strict: Boolean = false, block: () -> Unit): Boolean {
        val v = painter ?: return false; val state = AtomicInteger(0) // 0 waiting, 1 running, 2 done, 3 cancelled
        val latch = CountDownLatch(1)
        v.post { if (state.compareAndSet(0, 1)) { try { block() } finally { state.set(2); latch.countDown() } } else latch.countDown() }
        if (latch.await(timeoutMs, TimeUnit.MILLISECONDS)) return state.get() == 2
        if (strict) return false
        if (state.compareAndSet(0, 3)) return false
        latch.await(15, TimeUnit.SECONDS)
        return state.get() == 2
    }

    /** The picture as it is now, no larger than a page needs. A DS game is shown by its top screen. */
    private fun shot(): Bitmap? = runCatching {
        val px = Native.screenshot() ?: return null; val w = px[px.size - 2]; var h = px[px.size - 1]; if (w <= 0 || h <= 0) return null
        if (sys.id == "nds" && h > w) h /= 2
        val b = Bitmap.createBitmap(px, 0, w, w, h, Bitmap.Config.ARGB_8888)
        if (w <= 640) b else Bitmap.createScaledBitmap(b, 640, 640 * h / w, true)
    }.getOrNull()

    /** One writer for every save, so they land in the order they were asked for. */
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "saves") }

    private class Moment(val state: ByteArray, val pic: Bitmap?)
    private fun capture(withPicture: Boolean = true, timeoutMs: Long = 4000): Moment? {
        var data: ByteArray? = null; var pic: Bitmap? = null
        val done = onGl(timeoutMs) { data = Native.saveState(); if (withPicture) pic = shot(); keepSram() }
        val d = data
        return if (done && d != null && d.isNotEmpty()) Moment(d, pic) else null
    }

    /** Writes a moment and its picture. The picture belongs to the moment: if a new one can't be made, the old one goes. */
    private fun writeMoment(m: Moment, state: File, png: File?): Boolean {
        if (!Saves.writeSafely(state, States.pack(m.state))) return false
        if (png != null) {
            val b = m.pic
            val ok = b != null && runCatching { val pt = File(png.path + ".tmp"); pt.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }; if (!pt.renameTo(png)) { pt.delete(); error("rename") } }.isSuccess
            if (!ok) png.delete()
        }
        return true
    }

    private fun resumeWanted() = running && Store.settings.value.resume != ResumeMode.FRESH && !resumeBlocked && !waitingLoad
    private fun resumeShot() = File(Saves.dir(game), "resume.png")

    fun saveSlot(n: Int) {
        if (busySlot != 0) return
        // Until the last moment is in, there's only a game starting up to save.
        if (waitingLoad) { flash(getString(R.string.moment_loading)); return }
        busySlot = n
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = capture()?.let { m -> runCatching { writer.submit<Boolean> { writeMoment(m, Saves.slot(game, n), Saves.slotShot(game, n)) }.get() }.getOrDefault(false) } ?: false
            withContext(Dispatchers.Main) { busySlot = 0; if (ok) { slotsVersion++; flash(getString(R.string.moment_saved)) } else flash(getString(R.string.moment_not_saved)) }
        }
    }
    fun deleteSlot(n: Int) { writer.submit { Saves.slot(game, n).delete(); File(Saves.slot(game, n).path + ".prev").delete(); Saves.slotShot(game, n).delete(); runOnUiThread { slotsVersion++ } } }

    fun loadSlot(n: Int) {
        val f = Saves.slot(game, n); if (busySlot != 0 || !f.exists()) return
        busySlot = n
        lifecycleScope.launch(Dispatchers.IO) {
            val bytes = readMoment(f)?.let { States.unpack(it) }
            if (bytes == null) { withContext(Dispatchers.Main) { busySlot = 0; flash(getString(R.string.moment_refused_in_game)) }; return@launch }
            var r = -1; var d = disc; var before: ByteArray? = null
            val ran = onGl { before = if (waitingLoad) null else Native.saveState(); r = Native.loadState(bytes); if (r == 1) d = Native.discIndex() }
            withContext(Dispatchers.Main) {
                busySlot = 0
                when {
                    !ran -> flash(getString(R.string.moment_no_answer))
                    r == 1 -> { disc = d; pokeAgain(); undo = before; canUndo = before != null; closeMenu(); flash(getString(R.string.moment_loaded), undoable = canUndo) }
                    // Still starting (PSP): the menu closes so it can finish, then the save goes in.
                    r == 2 -> { closeMenu(); waitingLoad = true; watchLoad(Load(Kind.SLOT, f, n, inGame = true)) }
                    else -> flash(getString(R.string.moment_refused_in_game))
                }
            }
        }
    }

    /** Back to the moment before the last save was loaded. */
    fun undoLoad() {
        val b = undo ?: return; undo = null; canUndo = false; toast = null; toastUndo = false
        painter?.post { val r = Native.loadState(b); val d = Native.discIndex(); runOnUiThread { disc = d; if (r == 1) pokeAgain(); closeMenu(); flash(getString(if (r == 1) R.string.undone else R.string.moment_refused_in_game)) } }
    }

    // ------------------------------------------------------------------ choices from the menu
    private fun keyFor(gameOnly: Boolean) = if (gameOnly) "g:" + game.id else sys.id
    /** Whether this game has a picture style or size of its own. */
    fun ownPicture(p: PlayPrefs = Store.play.value) = "g:" + game.id in p.looks || "g:" + game.id in p.fits
    fun ownPicture(on: Boolean) = keepAndArrange { p -> val k = "g:" + game.id
        if (on) p.copy(looks = p.looks + (k to Engines.look(sys, game, p).name), fits = p.fits + (k to Engines.fit(sys, game, p).name)) else p.copy(looks = p.looks - k, fits = p.fits - k) }
    fun chooseLook(l: Look) = keepAndArrange { p -> p.copy(looks = p.looks + (keyFor(ownPicture(p)) to l.name)) }
    fun chooseFit(f: Fit) = keepAndArrange { p -> p.copy(fits = p.fits + (keyFor(ownPicture(p)) to f.name)) }
    fun chooseTurn(t: Turn) { keep { it.copy(turn = t) }; turn() }

    /** Plugs the multi-player adapter in or out for this game. The engine only looks at the start. */
    fun chooseMultitap(on: Boolean) { multitap = on; keep { it.copy(multitap = it.multitap + (game.id to on)) }; flash(getString(R.string.from_next_time)) }
    fun choose(ch: Engines.Choice, value: String) {
        keep { it.copy(choices = it.choices + ("${sys.id}/${ch.option}" to value)) }
        if (ch.restart) flash(getString(R.string.from_next_time)) else painter?.post { Native.setOption(ch.option, value) }
    }
    fun chooseVolume(v: Int) { keep { it.copy(volume = v) }; painter?.post { Native.setVolume(v / 100f) } }

    /** The game's speed from now on: under 1 slow motion, 1 its own, over 1 fast. */
    fun chooseSpeed(t: Float) { slow = t < 1f; if (t > 1f) keep { it.copy(fast = t) }; fast = t > 1f; speed() }
    private fun speed() { val t = if (fast) Store.play.value.fast else if (slow) Store.play.value.slow else 1f; pad.lit = buildSet { if (fast) add(Quick.FAST); if (rewinding) add(Quick.REWIND) }; painter?.post { Native.setSpeed(t) } }

    fun changeDisc(i: Int) { painter?.post { val ok = Native.setDisc(i); val now = Native.discIndex(); runOnUiThread { disc = now; flash(if (ok) getString(R.string.disc_in, i + 1) else getString(R.string.disc_failed, now + 1)) } } }
    fun restart() { if (pokes && cheatsOn) cheatsOff(); painter?.post { Native.reset(); val d = Native.discIndex(); runOnUiThread { disc = d } }; closeMenu() }

    // ------------------------------------------------------------------ the pause menu
    fun openMenu() {
        if (phase != Phase.PLAYING || menuOpen || editing) return
        extra = null; clip?.pause(); party?.pause(true)
        pad.letGo(); input.releaseAll(); input.suspended = true
        if (rewinding) { rewinding = false; speed() }
        clockOff(); awake(party != null); motion.pause(); shake.stop(); feeling = false
        painter?.post { Native.setRewinding(false); Native.setPaused(true); val b = shot(); runOnUiThread { menuShot = b } }
        menuTab = 0; menuOpen = true; dim(); pad.animate().alpha(0.25f).setDuration(180).start()
        lifecycleScope.launch { delay(300); if (menuOpen) painter?.live(false) }
    }

    fun closeMenu() {
        if (phase != Phase.PLAYING) return
        menuOpen = false; input.releaseAll(); input.suspended = false
        painter?.live(true)
        speed(); painter?.post { Native.setPaused(false) }; party?.pause(false)
        clockOn(); awake(true); immerse(); pad.animate().alpha(1f).setDuration(180).start(); feel(); dim()
    }

    /**
     * Leaving: the place and in-game saves are written and checked first. If something couldn't be saved the player chooses:
     * try again, go back to the game, or leave anyway.
     */
    fun quit(force: Boolean = false) {
        if (quitting) return
        quitting = true; leaving = running && !joined; leaveProblem = null; clockOff()
        lifecycleScope.launch(Dispatchers.IO) {
            var problem: Int? = null
            if (!force && running && !joined) {
                runCatching { writer.submit {}.get(20, TimeUnit.SECONDS) } // every save asked for so far lands first
                if (resumeWanted()) {
                    val m = capture()
                    val ok = m != null && runCatching { writer.submit<Boolean> { writeMoment(m, Saves.resume(game), resumeShot()) }.get(30, TimeUnit.SECONDS) }.getOrDefault(false)
                    if (ok) Saves.clearStale(game) else problem = R.string.leave_no_place
                } else if (Store.settings.value.resume == ResumeMode.FRESH) Saves.markResumeStale(game)
                if (problem == null && !sramBlocked) {
                    var kept: Future<Boolean>? = null
                    if (!(onGl { kept = keepSram() } && runCatching { kept?.get(20, TimeUnit.SECONDS) ?: false }.getOrDefault(false))) problem = R.string.leave_no_sram
                }
            }
            if (problem != null) { withContext(Dispatchers.Main) { leaving = false; quitting = false; leaveProblem = getString(problem) }; return@launch }
            runCatching { Store.play.flush() }
            party?.stop(); guest?.stop(); trophies?.stop(); withContext(Dispatchers.Main) { film(false) }
            logPlay(); Crash.clear(this@GameActivity)
            // Everything's saved, so the moments kept in case the game was closed in the background have done their job.
            if (!joined) runCatching { writer.submit { Saves.tidy(game) }.get(10, TimeUnit.SECONDS) }
            if (running) onGl { running = false; Native.close() }
            withContext(Dispatchers.Main) { runCatching { tv?.dismiss() }; painter?.finish(); setResult(RESULT_OK, Intent().putExtra(EXTRA_ID, if (joined) "" else game.id)); finish() }
        }
    }
    fun stayInGame() { leaveProblem = null; leaving = false; quitting = false; closeMenu() }

    /**
     * Android threw away the picture of a game its graphics chip draws (N64, PSP, Dreamcast) while it was in the background.
     * The library starts it again in a fresh process, carrying on from the moment kept when it went into the background.
     */
    private fun restartFromCheckpoint() {
        logPlay(); running = false; Crash.clear(this)
        setResult(RESULT_OK, Intent().putExtra(EXTRA_ID, game.id).putExtra(EXTRA_RESTART, intent.getStringExtra(EXTRA_GAME))); finish()
    }

    private var toastJob: Job? = null
    fun flash(msg: String, undoable: Boolean = false) { toast = msg; toastUndo = undoable; toastJob?.cancel(); toastJob = lifecycleScope.launch { delay(if (undoable) 7000 else 2800); toast = null; toastUndo = false } }

    private fun action(a: Input.Action) {
        when (a) {
            Input.Action.MENU -> back()
            Input.Action.FF_ON -> { if (menuOpen) return; fast = true; speed() }
            Input.Action.FF_OFF -> { fast = false; speed() }
            Input.Action.FF_TOGGLE -> { if (menuOpen) return; fast = !fast; speed() }
            Input.Action.REWIND_ON -> { if (menuOpen || !Engines.canRewind(sys) || !Store.play.value.rewind) return; rewinding = true; speed(); painter?.post { Native.setRewinding(true) } }
            Input.Action.REWIND_OFF -> if (rewinding) { rewinding = false; speed(); painter?.post { Native.setRewinding(false) } }
        }
    }

    // ------------------------------------------------------------------ controllers and Android
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val playing = phase == Phase.PLAYING && !menuOpen && !editing && leaveProblem == null && !leaving && !Lock.locked.value
        if (playing && e.keyCode != KeyEvent.KEYCODE_BACK && e.keyCode != KeyEvent.KEYCODE_VOLUME_UP && e.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return input.key(e) || super.dispatchKeyEvent(e)
        if (!playing && uk.jj.oneemulator.ui.Steer.press(e)) return true
        if (!playing) when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> return super.dispatchKeyEvent(KeyEvent(e.downTime, e.eventTime, e.action, KeyEvent.KEYCODE_DPAD_CENTER, e.repeatCount))
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> { if (menuOpen && extra == null && !Lock.locked.value && e.action == KeyEvent.ACTION_UP) menuTab = (menuTab + if (e.keyCode == KeyEvent.KEYCODE_BUTTON_R1) 1 else 2) % 3; return true }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_BUTTON_START -> { if (e.action == KeyEvent.ACTION_UP) back(); return true }
        }
        return super.dispatchKeyEvent(e)
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean = if (!menuOpen && !editing && phase == Phase.PLAYING && !Lock.locked.value && input.motion(e)) true else super.dispatchGenericMotionEvent(e)

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); uk.jj.oneemulator.core.Lang.hold(this); if (::stage.isInitialized) { immerse(); ViewCompat.requestApplyInsets(stage) } }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has) immerse()
        // Something else took the touch: releases that happen elsewhere never reach us, so let go of everything now.
        else if (running && !menuOpen) { pad.letGo(); input.releaseAll(); if (rewinding) action(Input.Action.REWIND_OFF) }
    }

    override fun onPause() {
        super.onPause(); Lock.left()
        if (!::motion.isInitialized) return
        clip?.pause(); party?.pause(true)
        motion.pause(); shake.stop(); feeling = false
        if (running && !quitting) {
            clockOff(); pad.letGo(); input.releaseAll(); rewinding = false
            val wantResume = resumeWanted()
            // Kept in case Android closes the game or throws its picture away meanwhile: always for games the graphics chip
            // draws, and for the rest when there's no resume point doing that job.
            val wantRecover = !joined && !waitingLoad && (Engines.usesGpu(sys) || !wantResume)
            onGl(1500, strict = true) {
                Native.setRewinding(false)
                val data = if (wantResume || wantRecover) Native.saveState() else null; val pic = if (wantResume) shot() else null
                keepSram(); Native.setPaused(true)
                if (data != null && data.isNotEmpty()) writer.submit {
                    if (wantResume && writeMoment(Moment(data, pic), Saves.resume(game), resumeShot())) Saves.clearStale(game)
                    if (wantRecover) Saves.writeSafely(Saves.recover(game), States.pack(data))
                }
            }
            if (Store.settings.value.resume == ResumeMode.FRESH) Saves.markResumeStale(game)
            logPlay(); writer.submit { runCatching { Store.play.flush() }; Crash.clear(this) }
        }
        painter?.post { Native.background(true) }; painter?.pause()
    }

    override fun onResume() {
        super.onResume()
        painter?.unpause()
        // A television is let go of while the game's away. (Android only counts the game as on screen again once onStart is over.)
        television()
        if (phase == Phase.PLAYING) { val hz = displayRate(); painter?.post { Native.setDisplayRate(hz); Native.background(false) } }
        if (running && !quitting) {
            Crash.playing(this, game.title)
            // Back from another app: paused, with the menu up, so nothing happens before you're ready.
            if (!menuOpen && !editing) party?.pause(false)
            if (editing) {} else if (wentAway && !menuOpen && leaveProblem == null) openMenu() else if (!menuOpen) { painter?.post { Native.setPaused(false) }; clockOn(); feel() }
        }
        wentAway = false
    }

    override fun onStart() { super.onStart(); Lock.back() }

    override fun onStop() { super.onStop(); wentAway = true; television() }

    override fun onDestroy() {
        runCatching { getSystemService(InputManager::class.java).unregisterInputDeviceListener(devices); screens.unregisterDisplayListener(displays) }
        // Let saves already asked for finish before the process goes.
        writer.shutdown(); runCatching { writer.awaitTermination(10, TimeUnit.SECONDS) }
        super.onDestroy()
        // A fresh process for the next game (or for this one, if Android puts it back): engines don't all clean up after themselves.
        if (!isChangingConfigurations) Process.killProcess(Process.myPid())
    }

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        const val EXTRA_GAME = "game"; const val EXTRA_SLOT = "slot"; const val EXTRA_RESUME = "resume"; const val EXTRA_RECOVER = "recover"
        /** In the answer: the game to start again, carrying on from the moment kept. */
        const val EXTRA_RESTART = "restart"
        const val EXTRA_ID = "id"
        private const val EXTRA_JOIN = "join"; private const val EXTRA_CODE = "code"; private const val EXTRA_HOST_NAME = "hostName"
        /** Joins a game on another phone, at an address and with the code it's showing. */
        fun join(c: Context, host: String, port: Int, code: String, w: Party.Welcome): Intent = Intent(c, GameActivity::class.java).putExtra(EXTRA_GAME, JSON.encodeToString(Game.serializer(), Game(id = "joined", system = w.system, title = w.title, fullName = w.title, location = "", source = "")))
            .putExtra(EXTRA_JOIN, "$host:$port").putExtra(EXTRA_CODE, code).putExtra(EXTRA_HOST_NAME, w.host)
        private const val EXTRA_NET_ROOT = "netRoot"; private const val EXTRA_NET_USER = "netUser"; private const val EXTRA_NET_SECRET = "netSecret"

        fun intent(c: Context, g: Game, slot: Int, resume: Boolean, recover: Boolean = false): Intent {
            val i = Intent(c, GameActivity::class.java).putExtra(EXTRA_GAME, JSON.encodeToString(Game.serializer(), g)).putExtra(EXTRA_SLOT, slot).putExtra(EXTRA_RESUME, resume).putExtra(EXTRA_RECOVER, recover)
            Library.data.value.sources.firstOrNull { it.id == g.source && it.kind == SourceKind.NETWORK }?.let { s -> i.putExtra(EXTRA_NET_ROOT, s.location).putExtra(EXTRA_NET_USER, s.user).putExtra(EXTRA_NET_SECRET, Secret.forGame(s.secret)) }
            return i
        }
        fun restart(c: Context, json: String): Intent? = runCatching { intent(c, JSON.decodeFromString(Game.serializer(), json), 0, resume = false, recover = true) }.getOrNull()
    }
}

/** Notices a game that ended by itself while it was on screen, so the library can say so rather than leave you wondering. */
object Crash {
    private fun file(c: Context) = File(c.filesDir, "playing.txt")
    fun playing(c: Context, title: String) { runCatching { file(c).writeText(title) } }
    fun clear(c: Context) { file(c).delete() }
    /** The game that ended by itself, if one did. */
    fun take(c: Context): String? = runCatching { file(c).takeIf { it.exists() }?.let { f -> f.readText().also { f.delete() } } }.getOrNull()
}
