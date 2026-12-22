package com.lumera.app.launcher

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import com.lumera.app.R

/**
 * The home screen's little synth sounds: a soft tick as the focus moves, a blip on OK and a
 * city-pop chime when a console wakes. Quiet, and off in Settings › Personalization for anyone
 * who wants the TV silent. Made by tools/sounds/make_sounds.py.
 */
internal class HomeSounds(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val appContext = context.applicationContext
    private var pool: SoundPool? = null
    private val ready = mutableSetOf<Int>()
    private var move = 0
    private var select = 0
    private var wake = 0
    private var lastMove = 0L
    @Volatile private var released = false

    // Neon Tokyo OS: Home and the Control Center speak with the OS's own calm set (OsSounds)
    private val os = com.lumera.app.os.NeonOs.active

    init {
        // Neon Tokyo OS: the sound sets are read just after Home's first frame, not inside it
        // (the speed thread's critic: two SoundPools built in composition on that frame)
        if (os) android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (released) return@post
            com.lumera.app.os.OsSounds.init(appContext)
            build()
        } else build()
    }

    private fun build() {
        val p = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready += id }
        // (the OS plays its own move and select sounds: only the console wake chime is its here)
        move = if (os) 0 else p.load(appContext, R.raw.nt_ui_move, 1)
        select = if (os) 0 else p.load(appContext, R.raw.nt_ui_select, 1)
        wake = p.load(appContext, R.raw.nt_ui_wake, 1)
        pool = p
    }

    /** The focus moved. Held arrows tick at most every 60 ms, so a fast run stays a soft patter. */
    fun move() {
        if (os) return com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Move)
        val now = SystemClock.uptimeMillis()
        if (now - lastMove < 60) return
        lastMove = now
        play(move, 0.32f)
    }

    fun select() = if (os) com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Select) else play(select, 0.45f)

    /** Back out of a page: in the OS the drop falls lower; elsewhere the move tick as before. */
    fun back() = if (os) com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Back) else move()

    /** A panel opens or closes (OS only; the Google TV app stays as it was). */
    fun open() { if (os) com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Open) }
    fun close() { if (os) com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Close) }

    /** A switch turned on or off (OS only). */
    fun toggle(on: Boolean) { if (os) com.lumera.app.os.OsSounds.play(if (on) com.lumera.app.os.OsSounds.Kind.On else com.lumera.app.os.OsSounds.Kind.Off) }

    /** The focus can't go further that way (OS only). */
    fun edge() { if (os) com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Edge) }

    fun wake() = play(wake, 0.5f)

    fun release() {
        released = true
        pool?.release()
        pool = null
    }

    private fun play(id: Int, volume: Float) {
        if (id !in ready || !enabled(prefs)) return
        pool?.play(id, volume, volume, 1, 0, 1f)
    }

    companion object {
        private const val PREFS = "neon_home"
        private const val KEY = "sounds"

        private fun enabled(prefs: android.content.SharedPreferences) = prefs.getBoolean(KEY, true)

        fun enabled(context: Context) = enabled(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

        fun setEnabled(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        }
    }
}
