package com.lumera.app.ui.player.os

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.lumera.app.launcher.HomeSounds

/**
 * The film start's sound, cued from scene time so it stays on the picture even when a slow GPU
 * plays the start in slow motion: the spark and the tube catching, its hum through the hold,
 * the overcharge, and the tear. Made by tools/sounds/make_film_start.py (OS assets only).
 * Silent when the home sounds are off in Settings › Personalization.
 */
internal class NeonStartSound(context: Context) {
    private val on = HomeSounds.enabled(context)
    private val pool: SoundPool? = if (!on) null else SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val ready = HashSet<Int>()
    private val ignite = load(context, "sounds/film_start_ignite.ogg")
    private val hum = load(context, "sounds/film_start_hum.wav")
    private val overcharge = load(context, "sounds/film_start_overcharge.ogg")
    private val tear = load(context, "sounds/film_start_tear.ogg")

    private var ignited = false
    private var humStream = 0
    private var humStartedAt = -1f
    private var overcharged = false
    private var torn = false
    private var tornAt = 0f

    init {
        pool?.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready += id }
    }

    private fun load(context: Context, path: String): Int {
        val p = pool ?: return 0
        return runCatching { context.assets.openFd(path).use { p.load(it, 1) } }.getOrDefault(0)
    }

    private fun play(id: Int, vol: Float, loop: Int = 0): Int {
        val p = pool ?: return 0
        if (id == 0 || id !in ready) return 0
        return p.play(id, vol, vol, 1, loop, 1f)
    }

    /** Called every drawn frame with the scene's clock; [reveal] is when the overcharge starts. */
    fun tick(t: Float, reveal: Float, pre: Float) {
        if (pool == null) return
        // a cue that is late by more than a moment is dropped: a sound must never trail its picture
        // the pool loads while the first frames draw: each cue is tried until its moment has passed
        if (!ignited && t < .3f && play(ignite, .095f) != 0) ignited = true
        if (humStream == 0 && humStartedAt < 0f && t >= 1.1f && t < reveal + pre) {
            humStream = play(hum, 0f, loop = -1)
            if (humStream != 0) humStartedAt = t
        }
        if (humStream != 0) {
            // at the tear the hum goes in 150 ms, never cut (a stop mid-wave clicks)
            val v = if (!torn) humVol(t) else humVol(tornAt) * (1f - (t - tornAt) / .15f)
            if (torn && v <= 0f) { pool.stop(humStream); humStream = 0 } else pool.setVolume(humStream, v, v)
        }
        if (!overcharged && t >= reveal && t < reveal + .15f && play(overcharge, .11f) != 0) overcharged = true
        if (!torn && t >= reveal + pre) {
            torn = true
            tornAt = t
            if (t < reveal + pre + .15f) play(tear, .12f)   // one try: by now everything has loaded
        }
    }

    private fun humVol(t: Float) = .055f * ((t - humStartedAt) / .3f).coerceIn(0f, 1f)

    /** The scene is gone: the hum loop must not outlive it. */
    fun quiet() {
        if (humStream != 0) { pool?.stop(humStream); humStream = 0 }
    }

    fun release() {
        pool?.release()
    }
}
