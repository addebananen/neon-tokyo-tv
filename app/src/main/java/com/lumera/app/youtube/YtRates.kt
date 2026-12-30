package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import kotlin.math.abs

/**
 * Neon Tokyo OS: the TV's mode is chosen before the picture, not into it (gap critic, 25 Dec).
 * YouTube names a video's frame rate rounded (23.976 is "24", 29.97 "30", 59.94 "60") and the real
 * one shows only once frames are timed, a few seconds in, where a switch blanks a picture already
 * playing. So the rate is foretold from the name and from what the channel's last video measured,
 * and the measuring only teaches the next one.
 */
object YtRates {
    /** A foretold rate: [learned] when the channel's own videos measured so. */
    data class Told(val fps: Float, val learned: Boolean)

    /** What a stream YouTube names [named] most likely runs at: films and studio cameras count in the NTSC way. */
    fun foretell(named: Float, learned: Float?): Told? {
        if (named < 10f || named > 121f) return null
        // (only where it is the same named rate in another count: a channel's 24 says nothing of its 60)
        if (learned != null && sameName(learned, named)) return Told(learned, true)
        val near = NTSC.firstOrNull { sameName(it, named) }
        return Told(near ?: named, false)
    }

    /** Whether [a] and [b] go by one name on YouTube (23.976 and 24; 59.94 and 60). */
    fun sameName(a: Float, b: Float): Boolean = b > 0f && abs(a - b) / b < 0.004f

    /**
     * Whether a TV already at [hz] shows [fps] evenly enough to be left alone: each frame a whole
     * number of times, a repeated one every half minute at most (29.97 at 60 Hz).
     */
    fun fits(hz: Float, fps: Float): Boolean {
        if (hz <= 0f || fps <= 0f) return false
        val times = Math.round(hz / fps)
        return times >= 1 && abs(hz - fps * times) / hz < 0.0025f
    }

    /** [measured] rounded to the rate it stands for, so a channel's note is a real mode's (23.9759 is 24000/1001). */
    fun real(measured: Float): Float = ALL.minByOrNull { abs(it - measured) }?.takeIf { abs(it - measured) / it < 0.0006f } ?: measured

    private val NTSC = listOf(24000f / 1001f, 30000f / 1001f, 60000f / 1001f, 120000f / 1001f)
    private val ALL = NTSC + listOf(24f, 25f, 30f, 50f, 60f, 120f)

    // ---- what the channels taught ----

    private const val KEEP = 300
    private var prefs: android.content.SharedPreferences? = null
    private fun store(context: Context) = prefs ?: context.applicationContext.getSharedPreferences("yt_rates", Context.MODE_PRIVATE).also { prefs = it }

    private fun nameOf(fps: Float) = Math.round(fps).toString()

    fun learned(context: Context, channelId: String?, named: Float): Float? {
        val id = channelId?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { store(context).getFloat("$id:${nameOf(named)}", 0f) }.getOrDefault(0f).takeIf { it > 0f }
    }

    fun learn(context: Context, channelId: String?, named: Float, measured: Float) {
        val id = channelId?.takeIf { it.isNotBlank() } ?: return
        val real = real(measured)
        val p = store(context)
        val key = "$id:${nameOf(named)}"
        if (p.getFloat(key, 0f) == real) return
        val edit = p.edit()
        // (three hundred channels at most; past that it starts afresh, a channel teaches again in one video)
        if (p.all.size >= KEEP) edit.clear()
        edit.putFloat(key, real).apply()
        Log.i("NeonYouTube", "frame rate: $id's ${nameOf(named)} fps videos run at ${"%.3f".format(java.util.Locale.US, real)}")
    }
}
