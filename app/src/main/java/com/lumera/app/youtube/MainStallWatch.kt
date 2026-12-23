package com.lumera.app.youtube

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * Neon Tokyo OS, test boxes only: tells when the main thread stops answering for a while, with
 * what it was doing. Run 422's player took no keys for minutes while its video went on playing,
 * and the app's process was later replaced with no crash written: this names the culprit.
 * Logs under "NeonStall" (W): the stall's length and the main thread's stack, once per stall.
 */
internal object MainStallWatch {
    private const val TAG = "NeonStall"
    private const val TICK_MS = 500L
    private const val STALL_MS = 4_000L

    @Volatile private var lastTick = 0L
    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        val main = Handler(Looper.getMainLooper())
        lastTick = SystemClock.uptimeMillis()
        val tick = object : Runnable {
            override fun run() {
                lastTick = SystemClock.uptimeMillis()
                main.postDelayed(this, TICK_MS)
            }
        }
        main.post(tick)
        Thread({
            var reported = 0L
            while (true) {
                try { Thread.sleep(TICK_MS) } catch (_: InterruptedException) { return@Thread }
                val since = SystemClock.uptimeMillis() - lastTick
                if (since >= STALL_MS && reported != lastTick) {
                    reported = lastTick
                    val stack = Looper.getMainLooper().thread.stackTrace.take(28).joinToString("\n    at ")
                    Log.w(TAG, "main thread stalled ${since} ms, now in:\n    at $stack")
                } else if (since < STALL_MS && reported != 0L && reported != lastTick) {
                    reported = 0L
                }
            }
        }, "neon-stall-watch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
        Log.i(TAG, "watching the main thread")
    }
}
