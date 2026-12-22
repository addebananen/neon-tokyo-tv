package com.lumera.app.launcher

import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first

/**
 * Neon Tokyo OS: Home goes quiet when nobody touches the remote for a while, as a TV left on
 * should: the rows, the shelves and the glass fade slowly away and only the film and a large
 * clock stay, long before the screensaver. Any key brings everything back and is used up doing
 * so, so the first press never opens something by surprise.
 *
 * Only over the home film drawn by NeonGlass (never over a painting, which would just go dark).
 */
internal object HomeAmbient {
    /**
     * How long Home waits with no key before it goes quiet: Settings › Screen saver & sleep
     * (90 s unless changed; Long.MAX_VALUE when set to never). The 4K pass's hook keeps 90 s.
     */
    val AFTER_MS: Long get() = if (force) FORCE_MS else com.lumera.app.os.OsRest.quietMs

    private const val FORCE_MS = 90_000L

    /** When a key last reached Home. */
    @Volatile
    var lastKey = SystemClock.uptimeMillis()

    /** Home is quiet now: only the film and the clock show. */
    var on by mutableStateOf(false)

    /** For the 4K pass: quiet even over the stand-in painting (the emulator can't play the film). */
    var force by mutableStateOf(false)

    /** The key that woke Home, whose release is used up too. */
    private var waking = -1

    /** When someone last used the remote on Home, or Home came back in front ([stir]). */
    @Volatile
    var stirredAt = SystemClock.uptimeMillis()
        private set

    /** Counts [stir]s: what a focus scene at rest ([FocusRest]) waits for. */
    val stirs = kotlinx.coroutines.flow.MutableStateFlow(0)

    /** A key, or Home back in front: the focus scenes at rest play on. */
    fun stir() {
        stirredAt = SystemClock.uptimeMillis()
        stirs.value = stirs.value + 1
    }

    /** Every key Home gets; true when it only woke Home and must go no further. */
    fun key(event: KeyEvent): Boolean {
        lastKey = SystemClock.uptimeMillis()
        if (event.action == KeyEvent.ACTION_DOWN) stir()
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == waking) {
            waking = -1
            return true
        }
        if (!on || event.keyCode == KeyEvent.KEYCODE_HOME) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            on = false
            force = false
            waking = event.keyCode
            Log.i("HomeAmbient", "woke")
        }
        return true
    }

    /**
     * The TV has just come on (the wake intro plays): Home wakes with it, and its 90 s start from
     * the intro's end (round 30: the tide wake's last moments showed the quiet clock, Home having
     * gone quiet under the intro).
     */
    fun woken() {
        lastKey = SystemClock.uptimeMillis()
        if (on) Log.i("HomeAmbient", "woke with the TV")
        on = false
        force = false
        waking = -1
    }

    /** Quiet within a second (the 4K pass's hook). */
    fun soon() {
        force = true
        lastKey = SystemClock.uptimeMillis() - FORCE_MS
    }
}

/**
 * Neon Tokyo OS: the pace of a little scene on the tile in focus (a record turning, the sky on
 * the weather card, the aura). It plays while someone uses the remote; [PLAY_MS] after the last
 * key it slows to a rest over [EASE_S], so a Home left on for hours with a tile in focus doesn't
 * draw the whole 4K screen 30 times a second for it (the CI's settled Home spent 6.7% of a core
 * on it, the glass 0.8%), and the next key, or Home coming back in front, plays it on.
 * Elsewhere (the Google TV app) the pace stays 1.
 */
internal class FocusRest {
    private val from = SystemClock.uptimeMillis()
    private var pace = 1f

    /**
     * The pace for a step of [dt] seconds, 0..1. At 0 it first waits for the next [HomeAmbient.stir]
     * and returns 0: the caller then takes a fresh frame time, as the time asleep is no step.
     */
    suspend fun pace(dt: Float): Float {
        if (!com.lumera.app.os.NeonOs.active) return 1f
        val seen = HomeAmbient.stirs.value
        val still = SystemClock.uptimeMillis() - maxOf(from, HomeAmbient.stirredAt) > PLAY_MS
        pace = (pace + (if (still) -1f else 1f) * dt.coerceIn(0f, 0.1f) / EASE_S).coerceIn(0f, 1f)
        if (pace > 0f) return pace
        HomeAmbient.stirs.first { it != seen }
        return 0f
    }

    private companion object {
        const val PLAY_MS = 20_000L
        const val EASE_S = 1.5f
    }
}
