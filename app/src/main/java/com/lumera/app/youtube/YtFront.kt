package com.lumera.app.youtube

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Whether YouTube is the screen on the TV, for the small watches its pages keep (where the focus is,
 * how far a Short has come, which song plays): Compose goes on running them behind Home and other
 * apps, so an evening's YouTube left behind woke the box five times a second until the morning
 * (the speed critic, round 21).
 */
internal object YtFront {
    val on = MutableStateFlow(false)
}

/**
 * Waits [ms], and in the OS for as long as YouTube is away from the TV after that: for a watch that
 * has nothing to look at while nobody sees the page. Only from pages of YouTube's own screen.
 */
internal suspend fun delayInFront(ms: Long) {
    delay(ms)
    if (com.lumera.app.os.NeonOs.active && !YtFront.on.value) YtFront.on.first { it }
}
