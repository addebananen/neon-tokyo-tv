package com.lumera.app.launcher

import kotlin.math.sin

/**
 * Neon Tokyo OS: the box's "playing" meter, three bars that rise and fall: one clock for every
 * place that shows it (the Control Center's tile and Up next, the app switcher's header).
 */
internal object MeterBars {
    /**
     * The three bars' heights (0..1 of the meter) [t] seconds in. The middle one is always the
     * tallest, clear of the other two, so the three never stand level and read as "III", a pause
     * mark (h4, again h8 in Up next and the switcher).
     */
    fun levels(t: Float): FloatArray {
        val left = 0.36f + 0.16f * sin(t * 3.1f)
        val right = 0.55f + 0.14f * sin(t * 5.7f + 3.4f)
        val middle = maxOf(0.78f + 0.22f * sin(t * 4.4f + 1.7f), maxOf(left, right) + 0.2f).coerceAtMost(1f)
        return floatArrayOf(left, middle, right)
    }
}
