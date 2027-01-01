package uk.jj.oneemulator.emu

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Keeps the last half a minute of a game, ready to be saved as a video. The phone's own video chip squeezes each frame as
 * it's drawn and only the newest 32 seconds are held, in memory: nothing is written until the player asks for it.
 *
 * Its clock runs only while the game does, so a clip never has the pause menu's silence in it. If the video chip gives up,
 * or something else on the phone takes it, [broke] is told once so another can be started.
 */
class Clip(private val c: Context, private val broke: () -> Unit) {
    private class Packet(val data: ByteArray, val at: Long, val key: Boolean)
    private val thread = HandlerThread("clip").apply { start() }; private val hand = Handler(thread.looper)
    private var video: MediaCodec? = null; private var audio: MediaCodec? = null
    private var videoFormat: MediaFormat? = null; private var audioFormat: MediaFormat? = null
    private val pictures = ArrayDeque<Packet>(); private val sounds = ArrayDeque<Packet>()
    /** Where the drawing thread paints each frame, and how large. */
    var surface: Surface? = null; private set
    var w = 0; private set
    var h = 0; private set
    @Volatile private var clock = 0L; private var last = 0L; private var heard = 0L
    @Volatile private var on = false
    private val buf = ShortArray(9600); private var full = 0L

    /** Starts the video chip for a picture of this shape. False if this phone can't. */
    fun start(shape: Float): Boolean {
        for (lines in intArrayOf(720, 480)) {
            var hh = lines; var ww = (lines * shape).roundToInt()
            if (shape < 1f) { ww = lines; hh = (lines / shape).roundToInt().coerceAtMost(1280) }
            w = (ww.coerceIn(160, 1280) + 8) / 16 * 16; h = (hh + 8) / 16 * 16
            val ok = runCatching {
                val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface); setInteger(MediaFormat.KEY_BIT_RATE, w * h * 6); setInteger(MediaFormat.KEY_FRAME_RATE, 60); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    setInteger(MediaFormat.KEY_PRIORITY, 1)
                }
                val v = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC); video = v
                v.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); surface = v.createInputSurface(); v.start()
                val a = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC); audio = a
                a.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48000, 2).apply { setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 160_000); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 9600 * 2) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); a.start()
            }.onFailure { Log.w("Clip", "$w x $h: ${it.message}"); free() }.isSuccess
            if (ok) { on = true; hand.post(::turn); return true }
        }
        return false
    }

    /** The moment the frame being painted belongs to, in nanoseconds: called once for each, on the drawing thread. */
    fun tick(): Long { val now = System.nanoTime(); if (last != 0L) clock += (now - last).coerceIn(0, 100_000_000); last = now; return clock }
    /** The game stopped or carried on: the time between doesn't count. */
    fun pause() { last = 0 }

    /** Takes what's been heard and what's been squeezed, over and over. */
    private fun turn() {
        if (!on) return
        runCatching { whole(); hear(); drain(video!!, true); drain(audio!!, false); trim() }.onFailure { if (on) { Log.w("Clip", "stopped: $it"); on = false; broke() } }
        if (on) hand.postDelayed(::turn, 30)
    }
    /** A clip can only begin at a whole picture, and some video chips never make another unless they're asked: one a second. */
    private fun whole() { val now = clock; if (now - full < 1_000_000_000) return; full = now; video?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
    private fun hear() {
        val a = audio ?: return
        while (true) {
            var n = Native.takeClipSound(buf); val behind = clock / 1000 * 48 / 1000 - heard
            // Quiet where there was none (fast-forward, or a game that hasn't made a sound yet), so sound and picture stay together.
            if (n <= 0) { if (behind < 7200) return; n = minOf(behind - 2400, 4800).toInt(); buf.fill(0) }
            // More sound than there's been picture: it's from before a jump, and would push everything after it late.
            else if (behind < -9600) continue
            val i = a.dequeueInputBuffer(10_000); if (i < 0) return
            val b = a.getInputBuffer(i)!!; b.clear(); b.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().put(buf, 0, n * 2)
            a.queueInputBuffer(i, 0, n * 4, heard * 1_000_000 / 48000, 0); heard += n
        }
    }
    private val info = MediaCodec.BufferInfo()
    private fun drain(m: MediaCodec, isVideo: Boolean) {
        while (true) {
            val i = m.dequeueOutputBuffer(info, 0)
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { if (isVideo) videoFormat = m.outputFormat else audioFormat = m.outputFormat; continue }
            if (i < 0) return
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val b = ByteArray(info.size); m.getOutputBuffer(i)!!.apply { position(info.offset); limit(info.offset + info.size) }.get(b)
                (if (isVideo) pictures else sounds).add(Packet(b, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0))
            }
            m.releaseOutputBuffer(i, false)
        }
    }
    private fun trim() { val from = clock / 1000 - 32_000_000; for (q in listOf(pictures, sounds)) while (q.isNotEmpty() && q.peekFirst()!!.at < from) q.removeFirst() }

    /** How many seconds are held. */
    val seconds: Int get() = (clock / 1_000_000_000).toInt().coerceAtMost(30)

    /** Writes the last 30 seconds to the phone's videos. [done] is told where it is, or null when it couldn't be. */
    fun save(name: String, done: (Uri?) -> Unit) = hand.post {
        val uri = runCatching {
            val end = clock / 1000; val from = pictures.firstOrNull { it.key && it.at >= end - 30_500_000 } ?: pictures.lastOrNull { it.key } ?: error("nothing yet")
            val v = pictures.filter { it.at >= from.at }; val a = sounds.filter { it.at >= from.at }; val tmp = File(c.cacheDir, "clip.mp4")
            val m = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); val i = MediaCodec.BufferInfo()
            try {
                val vt = m.addTrack(videoFormat!!); val at = audioFormat?.let { m.addTrack(it) } ?: -1; m.start(); var was = -1L
                fun put(t: Int, p: Packet, time: Long) { i.set(0, p.data.size, time, if (p.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); m.writeSampleData(t, ByteBuffer.wrap(p.data), i) }
                for (p in v) { val time = maxOf(p.at - from.at, was + 1); was = time; put(vt, p, time) }
                was = -1; if (at >= 0) for (p in a) { val time = maxOf(p.at - from.at, was + 1); was = time; put(at, p, time) }
                m.stop()
            } finally { m.release() }
            val now = Date(); val file = name.replace(Regex("[/\\\\:*?\"<>|\\x00-\\x1F]"), "").trim().take(80).ifEmpty { "One Emulator" } + SimpleDateFormat(" yyyy-MM-dd HH.mm.ss", Locale.UK).format(now) + ".mp4"
            val r = c.contentResolver; val place = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4"); put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/One Emulator"); put(MediaStore.Video.Media.IS_PENDING, 1); put(MediaStore.Video.Media.DATE_TAKEN, now.time)
            }
            val u = r.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), place)!!
            try { r.openOutputStream(u)!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }; r.update(u, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) } catch (e: Exception) { r.delete(u, null, null); throw e } finally { tmp.delete() }
            u
        }.onFailure { Log.w("Clip", "save: ${it.message}") }.getOrNull()
        done(uri)
    }

    private fun free() { runCatching { video?.release() }; runCatching { audio?.release() }; runCatching { surface?.release() }; video = null; audio = null; surface = null }
    /** Stops, once whatever's being saved is done. */
    fun stop() { on = false; hand.post { free(); pictures.clear(); sounds.clear(); thread.quitSafely() } }
}
