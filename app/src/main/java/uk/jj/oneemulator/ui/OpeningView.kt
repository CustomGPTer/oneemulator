package uk.jj.oneemulator.ui

import android.content.Context
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.view.SurfaceHolder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * The opening: glowing outlines of games machines rush out of the light, break into thousands of lines and gather into a
 * glass "1". Drawn live on the graphics chip from assets/opening (four small programs and one file of lines made by
 * tools/make_opening.py), so it's sharp on every screen.
 *
 * [start] is the moment to begin from; [onTime] is told the time (in seconds) of each frame; [onFail] is called if this
 * phone's graphics can't do it, or are far too slow for it, and the app opens straight away instead.
 */
class OpeningView(c: Context, private val bg: FloatArray, private val start: Float, private val onTime: (Float) -> Unit, private val onFail: () -> Unit) : GLSurfaceView(c), GLSurfaceView.Renderer {
    /** 0 to 1 as the 1 opens out into the app. */
    @Volatile var exit = 0f
    private var line = 0; private var body = 0; private var blur = 0; private var last = 0
    private var lineVao = 0; private var bodyVao = 0; private var empty = 0
    private var lines = 0; private var verts = 0; private var machines = 14
    private var w = 0; private var h = 0
    private class Target(val tex: Int, val fbo: Int, val w: Int, val h: Int)
    private var targets = emptyList<Target>()
    private var born = 0L
    private var seen = 0L
    private var clock = start
    private var hdr = false
    @Volatile private var failed = false
    private val proj = FloatArray(16)

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    // Drawn at no more than about 1080 pixels across: finer than the eye can tell for something this soft, and quick everywhere.
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, sw: Int, sh: Int) {
        val short = min(width, height)
        if (short > 1080 && width > 0) {
            val k = 1080f / short; val nw = (width * k).toInt(); val nh = (height * k).toInt()
            if (sw != nw || sh != nh) { holder.setFixedSize(nw, nh); return }
        }
        super.surfaceChanged(holder, format, sw, sh)
    }

    private fun fail(e: Throwable) { if (!failed) { failed = true; android.util.Log.w("Opening", "not shown: ${e.message}"); post(onFail) } }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            fun text(n: String) = context.assets.open("opening/$n").bufferedReader().use { it.readText() }
            hdr = (glGetString(GL_EXTENSIONS) ?: "").let { "GL_EXT_color_buffer_float" in it || "GL_EXT_color_buffer_half_float" in it }
            line = program(text("line.vert"), text("line.frag")); body = program(text("body.vert"), text("body.frag"))
            val quad = text("quad.vert"); blur = program(quad, text("blur.frag")); last = program(quad, text("final.frag"))
            val raw = context.assets.open("opening/lines.bin").use { it.readBytes() }
            val head = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            lines = head.getInt(0); verts = head.getInt(4); machines = head.getInt(8)
            val vao = IntArray(3); glGenVertexArrays(3, vao, 0); lineVao = vao[0]; bodyVao = vao[1]; empty = vao[2]
            val vbo = IntArray(3); glGenBuffers(3, vbo, 0)
            glBindVertexArray(lineVao)
            val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).apply { floatArrayOf(0f, -1f, 0f, 1f, 1f, -1f, 1f, 1f).forEach { putFloat(it) }; position(0) }
            glBindBuffer(GL_ARRAY_BUFFER, vbo[0]); glBufferData(GL_ARRAY_BUFFER, 32, corners, GL_STATIC_DRAW)
            glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0)
            fun direct(from: Int, n: Int) = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder()).put(raw, from, n).also { it.position(0) }
            glBindBuffer(GL_ARRAY_BUFFER, vbo[1]); glBufferData(GL_ARRAY_BUFFER, lines * 64, direct(12, lines * 64), GL_STATIC_DRAW)
            for (i in 0 until 4) { glEnableVertexAttribArray(1 + i); glVertexAttribPointer(1 + i, 3, GL_FLOAT, false, 64, i * 12); glVertexAttribDivisor(1 + i, 1) }
            glEnableVertexAttribArray(5); glVertexAttribPointer(5, 4, GL_FLOAT, false, 64, 48); glVertexAttribDivisor(5, 1)
            glBindVertexArray(bodyVao)
            glBindBuffer(GL_ARRAY_BUFFER, vbo[2]); glBufferData(GL_ARRAY_BUFFER, verts * 24, direct(12 + lines * 64, verts * 24), GL_STATIC_DRAW)
            glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0)
            glEnableVertexAttribArray(1); glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12)
        } catch (e: Exception) { fail(e) }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        if (failed) return
        try {
            w = width; h = height
            targets.forEach { glDeleteFramebuffers(1, intArrayOf(it.fbo), 0); glDeleteTextures(1, intArrayOf(it.tex), 0) }
            fun all() = listOf(target(w, h), target(w / 4, h / 4), target(w / 4, h / 4), target(w / 16, h / 16), target(w / 16, h / 16))
            targets = try { all() } catch (e: IllegalStateException) { if (!hdr) throw e; hdr = false; all() }
            val f = 1f / tan(FOV / 2); val near = 0.1f; val far = 120f
            proj.fill(0f); proj[0] = f / (w.toFloat() / h); proj[5] = f; proj[10] = (far + near) / (near - far); proj[11] = -1f; proj[14] = 2 * far * near / (near - far)
        } catch (e: Exception) { fail(e) }
    }

    private fun target(tw: Int, th: Int): Target {
        val t = IntArray(1); glGenTextures(1, t, 0); glBindTexture(GL_TEXTURE_2D, t[0])
        glTexStorage2D(GL_TEXTURE_2D, 1, if (hdr) GL_RGBA16F else GL_RGBA8, max(1, tw), max(1, th))
        for ((k, v) in listOf(GL_TEXTURE_MIN_FILTER to GL_LINEAR, GL_TEXTURE_MAG_FILTER to GL_LINEAR, GL_TEXTURE_WRAP_S to GL_CLAMP_TO_EDGE, GL_TEXTURE_WRAP_T to GL_CLAMP_TO_EDGE)) glTexParameteri(GL_TEXTURE_2D, k, v)
        val f = IntArray(1); glGenFramebuffers(1, f, 0); glBindFramebuffer(GL_FRAMEBUFFER, f[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t[0], 0)
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "no picture buffer" }
        return Target(t[0], f[0], max(1, tw), max(1, th))
    }

    override fun onDrawFrame(gl: GL10?) {
        if (failed || targets.isEmpty()) return
        // A slow frame (the first ones, while the programs are being readied) holds the opening up; it never makes it jump.
        val now = System.nanoTime()
        if (born == 0L) { born = now; seen = now }
        clock += min((now - seen) / 1e9f, STEP); seen = now
        val t = clock
        draw(t)
        if (now - born > LIMIT && !patient) { fail(IllegalStateException("too slow here")); return }
        post { onTime(t) }
    }

    private fun draw(t: Float) {
        val out = exit
        val hy = 7.6f * tan(FOV / 2); val hx = hy * w / h
        val size = min(1f, min(hx / 1.75f, hy / 2.6f))
        glBindFramebuffer(GL_FRAMEBUFFER, targets[0].fbo); glViewport(0, 0, w, h); glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)
        glEnable(GL_BLEND)
        for (p in intArrayOf(body, line)) {
            if (p == body && t < 2.1f) continue
            glUseProgram(p)
            glUniformMatrix4fv(u(p, "uProj"), 1, false, proj, 0); glUniform1f(u(p, "uT"), t); glUniform1f(u(p, "uExit"), out)
            glUniform2f(u(p, "uHalf"), hx, hy); glUniform1f(u(p, "uSize"), size)
            if (p == body) {
                glBindVertexArray(bodyVao); glEnable(GL_CULL_FACE); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
                glDrawArrays(GL_TRIANGLES, 0, verts); glDisable(GL_CULL_FACE)
            } else {
                glUniform2f(u(p, "uRes"), w.toFloat(), h.toFloat()); glUniform1f(u(p, "uPx"), min(w, h) / 400f); glUniform1f(u(p, "uCount"), machines.toFloat())
                glBlendFunc(GL_ONE, GL_ONE); glBindVertexArray(lineVao); glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, lines)
            }
        }
        glDisable(GL_BLEND); glBindVertexArray(empty)
        glUseProgram(blur); glActiveTexture(GL_TEXTURE0); glUniform1i(u(blur, "uTex"), 0)
        val (s, n1, n2, f1, f2) = targets
        fun pass(from: Target, to: Target, x: Float, y: Float) {
            glBindFramebuffer(GL_FRAMEBUFFER, to.fbo); glViewport(0, 0, to.w, to.h); glBindTexture(GL_TEXTURE_2D, from.tex); glUniform2f(u(blur, "uStep"), x, y); glDrawArrays(GL_TRIANGLES, 0, 3)
        }
        pass(s, n1, 2.4f / w, 0f); pass(n1, n2, 0f, 1f / n1.h); pass(n2, n1, 1f / n1.w, 0f); pass(n1, n2, 0f, 1f / n1.h)
        pass(n2, f1, 1.6f / n1.w, 0f); pass(f1, f2, 0f, 1f / f1.h); pass(f2, f1, 1f / f1.w, 0f); pass(f1, f2, 0f, 1.8f / f1.h); pass(f2, f1, 1.8f / f1.w, 0f)
        glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h); glUseProgram(last)
        listOf(s, n2, f1).forEachIndexed { i, x -> glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_2D, x.tex) }
        glActiveTexture(GL_TEXTURE0)
        glUniform1i(u(last, "uScene"), 0); glUniform1i(u(last, "uNear"), 1); glUniform1i(u(last, "uFar"), 2)
        glUniform1f(u(last, "uT"), t); glUniform1f(u(last, "uExit"), out); glUniform2f(u(last, "uRes"), w.toFloat(), h.toFloat())
        glUniform2f(u(last, "uMid"), 0.5f, 0.585f); glUniform3f(u(last, "uBg"), bg[0], bg[1], bg[2])
        glDrawArrays(GL_TRIANGLES, 0, 3)
    }

    private val places = HashMap<Long, Int>()
    private fun u(p: Int, n: String) = places.getOrPut(p.toLong() shl 32 or (n.hashCode().toLong() and 0xFFFFFFFFL)) { glGetUniformLocation(p, n) }

    private fun program(v: String, f: String): Int {
        val p = glCreateProgram()
        for ((type, src) in listOf(GL_VERTEX_SHADER to v, GL_FRAGMENT_SHADER to f)) {
            val s = glCreateShader(type); glShaderSource(s, src); glCompileShader(s)
            val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { glGetShaderInfoLog(s) ?: "shader" }
            glAttachShader(p, s); glDeleteShader(s)
        }
        glLinkProgram(p)
        val ok = IntArray(1); glGetProgramiv(p, GL_LINK_STATUS, ok, 0); check(ok[0] != 0) { glGetProgramInfoLog(p) ?: "program" }
        return p
    }

    /** For looking at the opening frame by frame on a slow test machine: adb shell setprop log.tag.OneOpening DEBUG */
    private val patient = android.util.Log.isLoggable("OneOpening", android.util.Log.DEBUG)

    private companion object {
        const val FOV = (50 * PI / 180).toFloat()
        const val STEP = 0.05f
        const val LIMIT = 9_000_000_000L
    }
}
