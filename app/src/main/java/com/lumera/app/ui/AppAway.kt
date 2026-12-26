package com.lumera.app.ui

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * When the film app came back to the screen after a while away (behind Home, or the box asleep):
 * its page looks then whether what it shows has grown old (HomeViewModel.loadScreen).
 */
internal object AppAway {
    private const val AWHILE_MS = 30 * 60_000L

    private var leftAt = 0L

    /** Elapsed realtime of the last such return; 0 before the first. */
    var backAt = 0L
        private set

    /** Counts the returns, for the page to look at its age by. */
    var returns by mutableIntStateOf(0)
        private set

    fun left(now: Long = SystemClock.elapsedRealtime()) {
        leftAt = now
    }

    fun back(now: Long = SystemClock.elapsedRealtime()) {
        if (leftAt == 0L || now - leftAt < AWHILE_MS) return
        leftAt = 0L
        backAt = now
        returns++
    }
}
