package com.lumera.app.assist

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Hears when one begins and stops speaking, from how loud each tenth of a second is against the
 * room's own noise (a fan, a film turned down). Quick where it is sure, patient where a sentence
 * may go on.
 */
class Ending {
    private var floor = 0.02f
    private var loud = 0
    private var quiet = 0
    private var steps = 0
    var top = 0f
        private set
    /** One has begun to speak. */
    var began = false
        private set
    /** Tenths of a second since the last word. */
    val silence get() = if (began) quiet else 0

    /** One tenth of a second of sound; its loudness 0..1 for the picture. */
    fun step(x: FloatArray, from: Int, to: Int): Float {
        var s = 0.0
        for (i in from until to) s += x[i] * x[i]
        val rms = sqrt(s / max(1, to - from)).toFloat()
        steps++
        // (the room: falls at once to what is quieter, rises slowly, and never by one's own voice)
        floor = if (rms < floor) floor * 0.5f + rms * 0.5f else min(floor * 1.02f + 0.00002f, rms)
        top = max(top * 0.995f, rms)
        val over = rms > max(floor * 2.6f, 0.006f) && rms > top * 0.09f
        if (over) { loud++; quiet = 0 } else { quiet++; if (!began) loud = 0 }
        if (loud >= 2) began = true
        return ((20 * kotlin.math.log10(max(rms, 1e-5f)) + 50) / 40).coerceIn(0f, 1f)
    }

    /** Nothing more is coming: seven tenths of quiet after words, or five seconds with none. */
    val over: Boolean get() = began && quiet >= 7 || !began && steps >= 50
}
