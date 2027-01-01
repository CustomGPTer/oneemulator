package uk.jj.oneemulator.core

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import uk.jj.oneemulator.R

/** Quiet menu sounds (off unless switched on in Settings) and the chime under the opening. */
object Sound {
    enum class Fx { TAP, BACK, LAUNCH }
    private var pool: SoundPool? = null
    private val ids = HashMap<Fx, Int>()

    fun init(c: Context) {
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attrs).build().also { p ->
            ids[Fx.TAP] = p.load(c, R.raw.ui_select, 1); ids[Fx.BACK] = p.load(c, R.raw.ui_back, 1); ids[Fx.LAUNCH] = p.load(c, R.raw.ui_launch, 1)
        }
    }

    fun play(fx: Fx) {
        if (!Store.settings.value.menuSounds) return
        val v = when (fx) { Fx.TAP -> 0.35f; Fx.BACK -> 0.3f; Fx.LAUNCH -> 0.55f }
        ids[fx]?.let { pool?.play(it, v, v, 1, 0, 1f) }
    }

    private var chime: MediaPlayer? = null
    /** The opening's own chime. It follows the media volume, and stays silent when the phone is set to silent. */
    fun chime(c: Context) {
        if (!Store.settings.value.introSound) return
        val am = c.getSystemService(android.media.AudioManager::class.java)
        if (am?.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL || am.isMusicActive) return
        runCatching {
            chime = MediaPlayer.create(c, R.raw.opening, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(), 0)?.apply {
                setVolume(0.65f, 0.65f); setOnCompletionListener { it.release(); if (chime === it) chime = null }; start()
            }
        }
    }
    fun hush() { runCatching { chime?.release() }; chime = null }
}
