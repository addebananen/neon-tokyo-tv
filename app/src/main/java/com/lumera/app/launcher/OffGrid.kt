package com.lumera.app.launcher

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.os.OsAccess

/*
 * No network, as the city shows it: the lights go out. Window by window in the cities on Home, and
 * tile by tile in the row of apps that need it; what plays without it stays lit, so a look at Home
 * says what there is to do meanwhile. They come on again the same way.
 */
internal object OffGrid {
    /** How far the dark has come, from 0 (all lit) to 1. */
    var out by mutableFloatStateOf(0f)
        private set

    suspend fun turn(down: Boolean) {
        val to = if (down) 1f else 0f
        if (out == to) return
        if (OsAccess.still) { out = to; return }
        animate(out, to, animationSpec = tween(if (down) 1_300 else 800, easing = LinearEasing)) { v, _ -> out = v }
    }

    /** What is left of light number [n], from 1 to 0: each goes at a moment of its own, in a blink. */
    fun lit(n: Int, out: Float = this.out): Float {
        if (out <= 0f) return 1f
        val at = Math.floorMod(n * 2_654_435 + 7_919, 1_000) / 1_000f * 0.86f
        return 1f - ((out - at) / 0.14f).coerceIn(0f, 1f)
    }

    /** What is left of the light that goes last. */
    fun last(): Float = 1f - ((out - 0.88f) / 0.12f).coerceIn(0f, 1f)

    /** Whether the app on a tile has nothing to show without the network: one the catalogue knows as a service, never one of the box's own. */
    fun needs(slot: HomeSlot): Boolean = slot.known != null && HomeExtraApps.of(slot.key) == null
}
