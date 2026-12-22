package com.lumera.app.os

import android.util.Log
import java.util.concurrent.TimeUnit

/**
 * Commands as root on the SK3, where Magisk is part of the firmware. The first call makes Magisk
 * ask once on the TV whether Neon Tokyo OS may use root; Adrian answers that himself, nothing
 * grants it behind his back. A refusal, or a box without root (the emulator), is remembered until
 * the app restarts so the TV is not asked again and again; callers then fall back to what an
 * ordinary app can do. OS app only: the Google TV app never runs su. Never on the main thread.
 */
object RootShell {
    private const val TAG = "NeonRoot"

    @Volatile private var refused = false

    /** Root has answered yes at least once in this process (so asking again shows no prompt). */
    @Volatile var granted = false
        private set

    val possible: Boolean get() = NeonOs.active && !refused

    /** Runs [command] through `su -c`, its output, or null without root or after [timeoutMs]. */
    fun run(command: String, timeoutMs: Long = 4_000): String? {
        if (!possible) return null
        return try {
            // (errors to nowhere: a command that wrote much there filled the unread pipe and hung)
            val p = ProcessBuilder("su", "-c", command).redirectError(ProcessBuilder.Redirect.to(java.io.File("/dev/null"))).start()
            val out = StringBuilder()
            val reader = Thread {
                runCatching { p.inputStream.bufferedReader().use { r -> r.forEachLine { out.appendLine(it) } } }
            }.apply { isDaemon = true; start() }
            // The first ask may be Magisk's prompt on the TV, waiting for Adrian's answer
            if (!p.waitFor(if (granted) timeoutMs else maxOf(timeoutMs, 20_000L), TimeUnit.MILLISECONDS)) {
                p.destroy()
                Log.w(TAG, "timeout: ${command.take(60)}")
                return null
            }
            reader.join(500)
            if (p.exitValue() != 0) {
                // su says no (denied, or su is only for the shell user as on the emulator)
                if (out.isEmpty()) {
                    refused = true
                    Log.i(TAG, "no root (exit ${p.exitValue()}); using what an app can do")
                }
                return null
            }
            granted = true
            synchronized(out) { out.toString() }
        } catch (e: Exception) {
            refused = true
            Log.i(TAG, "no su: ${e.message}")
            null
        }
    }

    /** [s] in single quotes for the shell, its own quotes closed and reopened round an escaped one. */
    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
