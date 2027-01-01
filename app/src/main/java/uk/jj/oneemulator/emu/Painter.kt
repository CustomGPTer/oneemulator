package uk.jj.oneemulator.emu

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.util.Log
import android.view.Surface
import java.util.ArrayDeque

/**
 * The drawing thread. It keeps one graphics context for as long as the game lasts, whichever screen the picture is on, so
 * a game can go from the phone to a television and back, or into the background and out again, without losing anything.
 * The engine runs here too.
 */
class Painter(private val work: Work) : Thread("game") {
    interface Work {
        /** The graphics are up: for the first time, or [again] after the phone threw them away. */
        fun made(again: Boolean)
        fun sized(w: Int, h: Int)
        fun frame()
        /** Draws the phone's own screen, while the main one is a television. */
        fun second()
        /** Draws one frame of the video clip, this large. */
        fun clip(w: Int, h: Int)
        fun failed()
    }

    private class Place(val surface: Surface, val w: Int, val h: Int)
    private val lock = Object()
    private val events = ArrayDeque<() -> Unit>()
    private var wantMain: Place? = null; private var wantSecond: Place? = null; private var asked = 0; private var done = 0
    private var paused = false; private var live = true; private var dirty = false; private var quit = false

    /** Runs something on this thread, between frames. It runs whether or not there's a screen to draw on. */
    fun post(f: () -> Unit) = synchronized(lock) { events.add(f); lock.notifyAll() }
    /** Draws one frame when frames aren't being drawn all the time. */
    fun redraw() = synchronized(lock) { dirty = true; lock.notifyAll() }
    /** Frames all the time (playing), or only when asked for (the menu's up). */
    fun live(on: Boolean) = synchronized(lock) { live = on; dirty = true; lock.notifyAll() }
    fun pause() = synchronized(lock) { paused = true; lock.notifyAll() }
    fun unpause() = synchronized(lock) { paused = false; dirty = true; lock.notifyAll() }

    /**
     * Where to draw from now on: the main screen, and the phone's own beside it when the main one is a television. Android
     * takes a surface back the moment its callback returns, so this waits until the thread has let go of the old ones; not
     * for ever, because an engine can be busy loading.
     */
    fun show(main: Surface?, w: Int, h: Int, second: Surface? = null, w2: Int = 0, h2: Int = 0) = synchronized(lock) {
        wantMain = main?.takeIf { it.isValid && w > 0 && h > 0 }?.let { Place(it, w, h) }; wantSecond = second?.takeIf { it.isValid && w2 > 0 && h2 > 0 }?.let { Place(it, w2, h2) }
        val n = ++asked; dirty = true; lock.notifyAll(); val end = System.nanoTime() + 2_500_000_000
        while (done < n && isAlive && !quit) { val left = (end - System.nanoTime()) / 1_000_000; if (left <= 0) break; lock.wait(left) }
    }

    /** Keeps the last half minute in [c] from now on, or stops (null). */
    fun record(c: Clip?) = post {
        if (film != EGL14.EGL_NO_SURFACE) { use(if (main != EGL14.EGL_NO_SURFACE) main else tiny); drop(film); film = EGL14.EGL_NO_SURFACE }
        clip = c; val s = c?.surface ?: return@post
        film = runCatching { EGL14.eglCreateWindowSurface(display, config, s, intArrayOf(EGL14.EGL_NONE), 0) }.getOrNull() ?: EGL14.EGL_NO_SURFACE
        if (film != EGL14.EGL_NO_SURFACE && use(film)) EGL14.eglSwapInterval(display, 0) else Log.w("Painter", "no clip surface")
        use(if (main != EGL14.EGL_NO_SURFACE) main else tiny)
    }
    private var clip: Clip? = null; private var film: EGLSurface = EGL14.EGL_NO_SURFACE; private var filmed = 0L
    /** One frame of the clip, no more than sixty a second however fast the screen is. */
    private fun film() {
        val c = clip ?: return; val now = System.nanoTime(); if (now - filmed < 14_000_000) return; filmed = now
        if (!use(film)) return
        work.clip(c.w, c.h); EGLExt.eglPresentationTimeANDROID(display, film, c.tick()); EGL14.eglSwapBuffers(display, film); use(main)
    }

    fun finish() { synchronized(lock) { quit = true; lock.notifyAll() } }

    // ------------------------------------------------------------------ the thread
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY; private var context: EGLContext = EGL14.EGL_NO_CONTEXT; private var config: EGLConfig? = null
    private var tiny: EGLSurface = EGL14.EGL_NO_SURFACE; private var main: EGLSurface = EGL14.EGL_NO_SURFACE; private var other: EGLSurface = EGL14.EGL_NO_SURFACE
    private var mainAt: Place? = null; private var otherAt: Place? = null

    private fun start(again: Boolean): Boolean {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val v = IntArray(2)
        if (!EGL14.eglInitialize(display, v, 0, v, 1)) return false
        val want = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
        var found = arrayOfNulls<EGLConfig>(32); val n = IntArray(1)
        // One the video chip can take too, where there is one (EGL_RECORDABLE_ANDROID).
        if (!EGL14.eglChooseConfig(display, want.dropLast(1).toIntArray() + intArrayOf(0x3142, 1, EGL14.EGL_NONE), 0, found, 0, found.size, n, 0) || n[0] == 0) {
            found = arrayOfNulls(32); if (!EGL14.eglChooseConfig(display, want, 0, found, 0, found.size, n, 0) || n[0] == 0) return false
        }
        fun has(c: EGLConfig, k: Int): Int { val a = IntArray(1); EGL14.eglGetConfigAttrib(display, c, k, a, 0); return a[0] }
        // Eight bits a colour and nothing more: a depth buffer here would only cost memory.
        config = found.filterNotNull().filter { has(it, EGL14.EGL_RED_SIZE) == 8 }.minByOrNull { has(it, EGL14.EGL_DEPTH_SIZE) + has(it, EGL14.EGL_STENCIL_SIZE) + has(it, EGL14.EGL_SAMPLES) * 100 + if (has(it, EGL14.EGL_ALPHA_SIZE) == 8) 0 else 1 } ?: found[0]
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        if (context == EGL14.EGL_NO_CONTEXT) return false
        // Something to be current on when there's no screen, so saves and the engine's own graphics always work.
        tiny = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(display, tiny, tiny, context)) return false
        work.made(again)
        return true
    }

    private fun use(s: EGLSurface) = EGL14.eglMakeCurrent(display, s, s, context)
    private fun drop(s: EGLSurface) { if (s != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, s) }
    private fun window(p: Place?): EGLSurface = if (p == null) EGL14.EGL_NO_SURFACE else runCatching { EGL14.eglCreateWindowSurface(display, config, p.surface, intArrayOf(EGL14.EGL_NONE), 0) }.getOrNull() ?: EGL14.EGL_NO_SURFACE

    /** Moves to the screens asked for, keeping one that hasn't changed. */
    private fun move(m: Place?, s: Place?) {
        if (m?.surface !== mainAt?.surface || main == EGL14.EGL_NO_SURFACE) { use(tiny); drop(main); main = EGL14.EGL_NO_SURFACE }
        if (s?.surface !== otherAt?.surface || other == EGL14.EGL_NO_SURFACE) { if (main == EGL14.EGL_NO_SURFACE) use(tiny); drop(other); other = EGL14.EGL_NO_SURFACE }
        if (main == EGL14.EGL_NO_SURFACE) main = window(m)
        if (other == EGL14.EGL_NO_SURFACE) other = window(s)
        // The television sets the pace; the phone's own screen just shows whatever is newest.
        if (other != EGL14.EGL_NO_SURFACE && use(other)) EGL14.eglSwapInterval(display, 0)
        if (main != EGL14.EGL_NO_SURFACE && use(main)) EGL14.eglSwapInterval(display, 1) else use(tiny)
        if (m != null && (m.w != mainAt?.w || m.h != mainAt?.h)) work.sized(m.w, m.h)
        mainAt = m; otherAt = s
    }

    override fun run() {
        priority = MAX_PRIORITY - 1
        if (!start(false)) { work.failed(); synchronized(lock) { quit = true; lock.notifyAll() }; return }
        while (true) {
            var job: (() -> Unit)? = null; var going = 0; var m: Place? = null; var s: Place? = null; var paint = false
            synchronized(lock) {
                while (true) {
                    if (quit) return@synchronized
                    if (done != asked) { going = asked; m = wantMain; s = wantSecond; return@synchronized }
                    events.poll()?.let { job = it; return@synchronized }
                    if (!paused && mainAt != null && (live || dirty)) { dirty = false; paint = true; return@synchronized }
                    lock.wait()
                }
            }
            if (going != 0) { move(m, s); synchronized(lock) { done = going; lock.notifyAll() }; continue }
            val j = job; if (j != null) { j(); continue }
            if (!paint) { if (synchronized(lock) { quit }) break; continue }
            if (main == EGL14.EGL_NO_SURFACE) { sleep(16); continue }
            work.frame()
            if (!EGL14.eglSwapBuffers(display, main)) when (val e = EGL14.eglGetError()) {
                EGL14.EGL_CONTEXT_LOST -> { Log.w("Painter", "graphics lost"); main = EGL14.EGL_NO_SURFACE; other = EGL14.EGL_NO_SURFACE; film = EGL14.EGL_NO_SURFACE; clip = null; mainAt = null; otherAt = null; if (!start(true)) { work.failed(); break }; synchronized(lock) { asked++ } }
                else -> { Log.w("Painter", "swap: 0x${Integer.toHexString(e)}"); sleep(16) } // the surface is on its way out
            }
            if (other != EGL14.EGL_NO_SURFACE && main != EGL14.EGL_NO_SURFACE) { if (use(other)) { work.second(); EGL14.eglSwapBuffers(display, other) }; use(main) }
            if (film != EGL14.EGL_NO_SURFACE && main != EGL14.EGL_NO_SURFACE && synchronized(lock) { live }) film()
        }
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); drop(main); drop(other); drop(film); drop(tiny)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context); EGL14.eglReleaseThread(); EGL14.eglTerminate(display)
        }
        synchronized(lock) { events.clear(); quit = true; lock.notifyAll() }
    }
}
