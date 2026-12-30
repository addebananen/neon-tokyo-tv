package com.lumera.app.os

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.KeyEvent

/**
 * Neon Tokyo OS: how long the box takes to answer a press, measured on every press: from the
 * remote's key to the end of the first frame drawn after it, and how much of that the press's own
 * work held the main thread. A TV feels direct up to about a tenth of a second.
 *
 * The CI's health pass reads it (log tag NeonAnswer, and the "answers" lines of a sample); on the
 * box a press that took longer than [LATE_MS] goes to the health journal with its screen.
 */
object OsAnswer {
    private const val TAG = "NeonAnswer"
    private const val SLOW_MS = 100L
    private const val LATE_MS = 400L
    private const val KEEP = 512

    enum class Press(val says: String) { Down("OK down"), Up("OK up"), Move("arrow"), Back("Back") }

    private class Times {
        val shown = IntArray(KEEP)
        val held = IntArray(KEEP)
        var n = 0
        var worst = 0
        var worstAt = ""
    }

    private val times = Press.entries.associateWith { Times() }
    private val main = Handler(Looper.getMainLooper())
    private var pending: Press? = null

    /** Buttons that gave under a press (OsPress). None at all on a page of buttons: the build's transform missed them. */
    @Volatile var gave = 0

    /** The screen in front, for the log. */
    @Volatile var front = ""

    /** Each key as a screen or a sheet gets it, before it is handled (KeyPace calls it). Main thread. */
    fun key(e: KeyEvent) {
        if (!NeonOs.active) return
        val down = e.action == KeyEvent.ACTION_DOWN
        val press = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (!down) Press.Up else if (e.repeatCount == 0) Press.Down else return
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) Press.Move else return
            KeyEvent.KEYCODE_BACK -> if (down) return else Press.Back
            else -> return
        }
        // (one at a time: what comes while a frame is late is answered by the same frame)
        if (pending != null) return
        pending = press
        val at = e.eventTime
        val began = SystemClock.uptimeMillis()
        val where = front
        var held = 0L
        // (runs as the press has been handled, before anything else)
        main.postAtFrontOfQueue { held = SystemClock.uptimeMillis() - began }
        Choreographer.getInstance().postFrameCallback {
            // (runs as this frame has been measured, laid out and handed on to be drawn)
            main.postAtFrontOfQueue {
                pending = null
                told(press, SystemClock.uptimeMillis() - at, held, where)
            }
        }
    }

    private fun told(press: Press, shown: Long, held: Long, where: String) {
        val t = times.getValue(press)
        synchronized(t) {
            t.shown[t.n % KEEP] = shown.toInt()
            t.held[t.n % KEEP] = held.toInt()
            t.n++
            if (shown > t.worst) { t.worst = shown.toInt(); t.worstAt = where }
        }
        if (shown >= SLOW_MS || OsHealth.testing) Log.i(TAG, "${press.says} answered in $shown ms, $held of them its own work, $where")
        if (shown >= LATE_MS * OsHealth.patience) OsHealth.lateAnswer("${press.says} answered in $shown ms ($held ms its own work) on $where")
    }

    /** Counts from here (a test's own stretch of presses). */
    fun again() {
        gave = 0
        times.values.forEach { synchronized(it) { it.n = 0; it.worst = 0; it.worstAt = "" } }
    }

    /** "OK up: 120 presses, half within 18 ms, 95 of 100 within 40, slowest 210 on MainActivity (its own work 95 of 100 within 12)" */
    fun summary(): List<String> = Press.entries.mapNotNull { p ->
        val t = times.getValue(p)
        synchronized(t) {
            val n = minOf(t.n, KEEP)
            if (n == 0) return@mapNotNull null
            val s = t.shown.copyOf(n).apply { sort() }
            val h = t.held.copyOf(n).apply { sort() }
            "${p.says}: ${t.n} presses, half within ${s[n / 2]} ms, 95 of 100 within ${s[(n * 95 / 100).coerceAtMost(n - 1)]}, slowest ${t.worst} on ${t.worstAt} " +
                "(its own work: half ${h[n / 2]}, 95 of 100 within ${h[(n * 95 / 100).coerceAtMost(n - 1)]})"
        }
    } + "$gave buttons gave under a press"
}
