package com.lumera.app.launcher

import android.os.SystemClock
import android.util.Log

/**
 * Neon Tokyo OS: the remote's Home presses as the overlay saw them go down, so Home tells one
 * press from two by the presses themselves rather than by when each reaches the screen. Back from
 * an app the system can hand Home the second press long after the first (a slow transition), and
 * timed on arrival the two read as two single presses: the switcher never opened.
 *
 * Each press Home gets takes the oldest one seen (first in, first out); a press older than five
 * seconds never reached Home (a held Home opens the Control Center instead) and is dropped. With
 * none seen (the overlay off, keys injected by the shell), Home times the presses itself as before.
 */
object HomePress {
    // (a slow switch can hand Home the second of two presses two seconds after it went down)
    private const val FRESH_MS = 5_000L

    private class Press(val at: Long, val twice: Boolean)

    private val presses = ArrayDeque<Press>()
    private var lastAt = 0L

    /** Home went down on the remote at [at] (uptime). */
    fun pressed(at: Long = SystemClock.uptimeMillis()) = synchronized(this) {
        val twice = lastAt > 0L && at - lastAt < BtRules.DOUBLE_HOME_MS
        Log.i("AppLeave", "Home down, ${if (twice) "the second" else "a first"}${if (lastAt > 0L) " (${at - lastAt} ms after the last)" else ""}")
        // A third press starts over rather than closing what the second opened
        lastAt = if (twice) 0L else at
        presses.addLast(Press(at, twice))
        while (presses.size > 4) presses.removeFirst()
    }

    /** As Home gets a press: whether it is the second of two, or null when the overlay saw none. */
    fun take(now: Long = SystemClock.uptimeMillis()): Boolean? = synchronized(this) {
        while (presses.isNotEmpty() && now - presses.first().at > FRESH_MS) presses.removeFirst()
        presses.removeFirstOrNull()?.twice
    }
}
