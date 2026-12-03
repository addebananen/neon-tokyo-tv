package com.lumera.app.youtube

import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * A lag finder, off unless asked for (YouTubeActivity's "watch_main" extra, used by the CI
 * performance run): logs every piece of main-thread work that holds the screen up for 50 ms or
 * more, and, while one runs long, samples where the main thread is stuck. The whole app shares
 * this thread (Neon Home too), so a stall leaving YouTube shows here as well.
 */
object MainWatch {
    private const val TAG = "NeonLag"
    @Volatile private var started = false
    @Volatile private var since = 0L
    @Volatile private var what: String? = null

    fun start() {
        if (started) return
        started = true
        val main = Looper.getMainLooper()
        main.setMessageLogging { line ->
            if (line.startsWith(">")) {
                what = line
                since = SystemClock.uptimeMillis()
            } else {
                val s = since
                since = 0L
                val took = SystemClock.uptimeMillis() - s
                if (s > 0 && took >= 50) Log.w(TAG, "slow main $took ms: ${short(what)}")
            }
        }
        Thread({
            var sampled = 0L
            var samples = 0
            while (true) {
                try { Thread.sleep(25) } catch (_: InterruptedException) { return@Thread }
                val s = since
                if (s == 0L) continue
                if (s != sampled) { sampled = s; samples = 0 }
                val running = SystemClock.uptimeMillis() - s
                // at 60 ms and then every 75 ms, up to six looks per stall
                if (running >= 60 + samples * 75L && samples < 6) {
                    samples++
                    val stack = main.thread.stackTrace
                    val ours = stack.filter { f -> OURS.any { f.className.startsWith(it) } }.take(8)
                    Log.w(TAG, "stuck ${running} ms at: " + (ours.ifEmpty { stack.take(8).toList() }).joinToString(" < ") { f -> "${f.className.substringAfterLast('.')}.${f.methodName}:${f.lineNumber}" } +
                        " | top: " + stack.take(6).joinToString(" < ") { f -> "${f.className.substringAfterLast('.')}.${f.methodName}" })
                }
            }
        }, "neon-main-watch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
        Log.i(TAG, "watching the main thread")
    }

    private val OURS = listOf("com.lumera.", "com.liskovsoft.", "androidx.media3.")

    private fun short(line: String?): String = line.orEmpty().removePrefix(">>>>> Dispatching to ").take(180)
}
