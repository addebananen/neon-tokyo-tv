package com.lumera.app.os

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference

/**
 * Neon Tokyo OS: how long the box takes to answer a press, measured on every press: from the
 * remote's key to the first frame that changed anything on the screen after it, handed on to the
 * display; to when that frame was begun (what the app itself took, before any drawing); and how
 * much of that the press's own work held the main thread. A TV feels direct up to
 * about a tenth of a second. A press nothing changed after is counted by itself ([SILENT_MS]): a
 * button that waits for something before it says a thing.
 *
 * (A picture that moves by itself, a page's drifting artwork, draws whether the press did anything
 * or not: there a dead button can't be told from here.)
 *
 * The CI's health pass reads it (log tag NeonAnswer, and the "answers" lines of a sample); on the
 * box a press that took longer than [LATE_MS] goes to the health journal with its screen.
 */
object OsAnswer {
    private const val TAG = "NeonAnswer"
    private const val SLOW_MS = 100L
    private const val SILENT_MS = 100L
    private const val LATE_MS = 400L
    private const val KEEP = 512

    enum class Press(val says: String) { Down("OK down"), Up("OK up"), Move("arrow"), Back("Back") }

    private class Times {
        val shown = IntArray(KEEP)
        val held = IntArray(KEEP)
        val begun = IntArray(KEEP)
        var n = 0
        /** Of [begun]: these frames were begun, some never said they reached the display. */
        var m = 0
        var worst = 0
        var worstAt = ""
        var silent = 0
        /** Answered by a frame, with no button giving under it: what moved may not have been the answer. */
        var bare = 0
        var silentAt = ""
    }

    /** A press on its way to the screen. */
    private class Waiting(val press: Press, val at: Long, val where: String, val tree: ViewTreeObserver?, view: View) {
        private val pressed = WeakReference(view)
        /** What was pressed on is still there; a panel that closed for the press has answered it. */
        val stands: Boolean get() = pressed.get()?.isAttachedToWindow == true
        var held = 0L
        /** A button gave under it, so the frame that came was its answer. */
        var gave = false
        var seen = false
        var draw: ViewTreeObserver.OnPreDrawListener? = null
    }

    private val times = Press.entries.associateWith { Times() }
    private val main = Handler(Looper.getMainLooper())
    private var pending: Waiting? = null

    /** Buttons that gave under a press (OsPress). None at all on a page of buttons: the build's transform missed them. */
    @Volatile var gave = 0
        private set

    /** A button gives under the press now on its way. Main thread. */
    fun gives() { gave++; pending?.gave = true }

    /** The screen in front, for the log, and its window. */
    @Volatile var front = ""
        private set
    private var window: WeakReference<View>? = null

    @Volatile private var lastAt = 0L

    /** How long ago the last key reached any of the OS's screens. */
    val quietFor: Long get() = SystemClock.uptimeMillis() - lastAt

    fun frontIs(name: String, decor: View?) {
        front = name
        window = decor?.let { WeakReference(it) }
    }

    /**
     * Each key as a screen or a sheet gets it, before it is handled (KeyPace calls it). [on] is the
     * sheet's or panel's own window, named [where]. Main thread.
     */
    fun key(e: KeyEvent, on: View? = null, where: String = front) {
        if (!NeonOs.active) return
        lastAt = SystemClock.uptimeMillis()
        OsWay.key(e)
        val down = e.action == KeyEvent.ACTION_DOWN
        val press = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (!down) Press.Up else if (e.repeatCount == 0) Press.Down else return
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) Press.Move else return
            KeyEvent.KEYCODE_BACK -> if (down) return else Press.Back
            else -> return
        }
        // (one at a time: what comes while a frame is late is answered by the same frame)
        pending?.let { if (it.seen || SystemClock.uptimeMillis() - it.at <= SILENT_MS) return else quit(it) }
        val began = SystemClock.uptimeMillis()
        val view = on ?: window?.get() ?: return
        val w = Waiting(press, minOf(e.eventTime, began), where, view.viewTreeObserver?.takeIf { it.isAlive } ?: return, view)
        pending = w
        // (runs as the press has been handled, before anything else)
        main.postAtFrontOfQueue { w.held = SystemClock.uptimeMillis() - began }
        // (asked only when something on the screen has changed and is about to be drawn)
        val draw = ViewTreeObserver.OnPreDrawListener {
            if (!w.seen) {
                w.seen = true
                times.getValue(w.press).let { t -> synchronized(t) { t.begun[t.m % KEEP] = (SystemClock.uptimeMillis() - w.at).toInt(); t.m++ } }
                val done = Runnable {
                    if (pending === w) pending = null
                    told(w, SystemClock.uptimeMillis() - w.at)
                }
                // (drawn and handed to the display; before Android 10 as the frame's main-thread part is over)
                if (Build.VERSION.SDK_INT >= 29) runCatching { w.tree?.registerFrameCommitCallback(done) }.onFailure { main.postAtFrontOfQueue(done) }
                else main.postAtFrontOfQueue(done)
                main.post { off(w) }
            }
            true
        }
        w.draw = draw
        w.tree?.addOnPreDrawListener(draw)
        // (a press that changed nothing at all is let go of, so it never waits for the next one's frame)
        main.postDelayed({ if (pending === w && !w.seen) quit(w) }, 1_500L)
        // (a window put away as its frame was on its way never says it was drawn)
        main.postDelayed({ if (pending === w) { off(w); pending = null } }, 4_000L)
    }

    private fun off(w: Waiting) {
        val d = w.draw ?: return
        w.draw = null
        w.tree?.takeIf { it.isAlive }?.removeOnPreDrawListener(d)
    }

    /** Nothing changed after [w]. */
    private fun quit(w: Waiting) {
        off(w)
        if (pending === w) pending = null
        if (!w.stands) return
        val t = times.getValue(w.press)
        synchronized(t) { t.silent++; t.silentAt = w.where }
        if (OsHealth.testing || OsHealth.timing) Log.i(TAG, "${w.press.says}: nothing changed after it, ${w.where}")
    }

    private fun told(w: Waiting, shown: Long) {
        val t = times.getValue(w.press)
        synchronized(t) {
            t.shown[t.n % KEEP] = shown.toInt()
            t.held[t.n % KEEP] = w.held.toInt()
            t.n++
            if (w.press == Press.Down && !w.gave) t.bare++
            if (shown > t.worst) { t.worst = shown.toInt(); t.worstAt = w.where }
        }
        if (shown >= SLOW_MS || OsHealth.testing || OsHealth.timing) Log.i(TAG, "${w.press.says} answered in $shown ms, ${w.held} of them its own work, ${w.where}")
        if (shown >= LATE_MS * OsHealth.patience) OsHealth.lateAnswer("${w.press.says} answered in $shown ms (${w.held} ms its own work) on ${w.where}")
    }

    /** Counts from here (a test's own stretch of presses). */
    fun again() {
        gave = 0
        times.values.forEach { synchronized(it) { it.n = 0; it.m = 0; it.worst = 0; it.worstAt = ""; it.silent = 0; it.bare = 0; it.silentAt = "" } }
    }

    /** "OK up: 120 presses, half within 18 ms, 95 of 100 within 40, slowest 210 on MainActivity (its own work: half 3, 95 of 100 within 12), its frame begun: half 9, 95 of 100 within 17" */
    fun summary(): List<String> = Press.entries.mapNotNull { p ->
        val t = times.getValue(p)
        synchronized(t) {
            val n = minOf(t.n, KEEP)
            val m = minOf(t.m, KEEP)
            if (n == 0 && m == 0 && t.silent == 0) return@mapNotNull null
            val b = t.begun.copyOf(m).apply { sort() }
            // (a frame that was begun and is on nobody's display four seconds later: this machine's drawing, not the app's)
            val quiet = (if (m > 0) ", its frame begun: half ${b[m / 2]}, 95 of 100 within ${b[(m * 95 / 100).coerceAtMost(m - 1)]}" else "") +
                (if (t.m > t.n) " (${t.m - t.n} more than were seen drawn)" else "") +
                (if (t.silent > 0) ", nothing changed after ${t.silent} more (last on ${t.silentAt})" else "") +
                (if (t.bare > 0) ", no button gave under ${t.bare}" else "")
            if (n == 0) return@mapNotNull "${p.says}: 0 presses$quiet"
            val s = t.shown.copyOf(n).apply { sort() }
            val h = t.held.copyOf(n).apply { sort() }
            "${p.says}: ${t.n} presses, half within ${s[n / 2]} ms, 95 of 100 within ${s[(n * 95 / 100).coerceAtMost(n - 1)]}, slowest ${t.worst} on ${t.worstAt} " +
                "(its own work: half ${h[n / 2]}, 95 of 100 within ${h[(n * 95 / 100).coerceAtMost(n - 1)]})$quiet"
        }
    } + "$gave buttons gave under a press"
}
