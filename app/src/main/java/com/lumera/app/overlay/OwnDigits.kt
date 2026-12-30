package com.lumera.app.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Neon Tokyo OS: the box's own screens that use the number keys themselves (a channel's number in
 * Live TV, 5 to the middle of a film, the bass sounds in Bass Dojo). The number keys are shortcuts
 * over any app, taken before the app hears them, so those screens never got one: 5 in a film
 * opened the Wi-Fi page (the speed critic, round 24). While one of them is in front and wants
 * them, the keys are its own; with the Control Center up they are the Control Center's as ever.
 */
internal object OwnDigits {
    private val asks = CopyOnWriteArrayList<() -> Boolean>()

    /** Whether the screen in front takes the digits now. Asked on the key filter's thread. */
    val wanted: Boolean get() = asks.any { it() }

    /** From now on [ask] is asked; the same one ends it with [let]. */
    fun take(ask: () -> Boolean) { asks += ask }
    fun let(ask: () -> Boolean) { asks -= ask }
}

/** The number keys are this screen's own while it is in front and [wants] them. */
@Composable
internal fun KeepDigits(wants: () -> Boolean = { true }) {
    val now by rememberUpdatedState(wants)
    LifecycleResumeEffect(Unit) {
        val ask = { now() }
        OwnDigits.take(ask)
        onPauseOrDispose { OwnDigits.let(ask) }
    }
}
