package com.lumera.app.os

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.ViewTreeObserver

/**
 * Neon Tokyo OS: how long the way from one window to the next takes, for every OK or play that opens
 * one: to the first frame the new window has on the screen ("first"), and to where it is seen, when a
 * picture was held over it meanwhile ("seen": [com.lumera.app.overlay.OpeningHold], GameHold). A press
 * that only changed its own page is [OsAnswer]'s. For another app's window only its coming is known.
 *
 * Log tag NeonWay (CI: part l gathers them in ANSWERS-l.md); on the box a slow one goes to the health
 * journal. Main thread.
 */
object OsWay {
    private const val TAG = "NeonWay"
    /**
     * A window that comes later than this has nothing to do with the press: a switch turned, then a
     * window that opened by itself twenty seconds on, was that press's "late answer" (critic round 33).
     */
    private val forgetMs get() = (8_000L * OsHealth.patience).coerceAtMost(25_000L)
    private const val LATE_MS = 1_500L
    private const val KEEP = 24

    private class Press(val at: Long, val from: String)

    private val main = Handler(Looper.getMainLooper())
    private var press: Press? = null
    /** Opened under a held picture, not seen yet. */
    private var under: Pair<Press, String>? = null
    private val ways = ArrayDeque<String>()

    /** A key as a screen or a sheet got it. */
    fun key(e: KeyEvent) {
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount != 0) return
        press = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> Press(e.eventTime, OsAnswer.front)
            // (anything else pressed meanwhile: what comes may be that key's)
            else -> null
        }
    }

    private fun taken(name: String): Press? {
        val p = press?.takeIf { SystemClock.uptimeMillis() - it.at < forgetMs && it.from.isNotEmpty() && it.from != name } ?: return null
        press = null
        return p
    }

    /** [activity] comes to the front (before [OsAnswer] hears it is there). */
    fun opened(activity: Activity) {
        if (!NeonOs.active) return
        val name = activity.javaClass.simpleName
        // (Home is come back to, never opened from a button)
        if (name == "NeonHomeActivity") { press = null; return }
        val p = taken(name) ?: return
        val root = activity.window?.decorView ?: return
        val tree = root.viewTreeObserver
        tree.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val now = root.viewTreeObserver
                now.removeOnPreDrawListener(this)
                val done = Runnable { main.post { first(p, name) } }
                if (Build.VERSION.SDK_INT >= 29 && root.isHardwareAccelerated) runCatching { now.registerFrameCommitCallback(done) }.onFailure { done.run() } else done.run()
                return true
            }
        })
        root.invalidate()
    }

    /** Another app's window ([pkg]) came to the front. */
    fun window(pkg: String) {
        if (!NeonOs.active || press == null) return
        val p = taken(pkg) ?: return
        told("${p.from} > $pkg: its window after ${SystemClock.uptimeMillis() - p.at} ms", SystemClock.uptimeMillis() - p.at)
    }

    private fun first(p: Press, name: String) {
        val ms = SystemClock.uptimeMillis() - p.at
        told("${p.from} > $name: first frame after $ms ms" + if (com.lumera.app.overlay.OpeningHold.up) ", under its picture" else "", ms)
        if (com.lumera.app.overlay.OpeningHold.up) under = p to name
    }

    /** The held picture goes: what it was held over is seen. */
    fun seen() {
        val (p, name) = under ?: return
        under = null
        Log.i(TAG, "${p.from} > $name: seen after ${SystemClock.uptimeMillis() - p.at} ms")
    }

    private fun told(line: String, ms: Long) {
        Log.i(TAG, line)
        ways.addLast(line)
        if (ways.size > KEEP) ways.removeFirst()
        if (ms >= LATE_MS * OsHealth.patience) OsHealth.lateAnswer(line)
    }

    /** The last ways in, for a health sample. */
    fun summary(): List<String> = ways.toList()
}
