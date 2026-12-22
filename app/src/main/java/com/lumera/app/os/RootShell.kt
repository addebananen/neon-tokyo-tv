package com.lumera.app.os

import android.util.Log
import java.util.concurrent.TimeUnit

/**
 * Commands as root on the SK3, where Magisk is part of the firmware. The first call makes Magisk
 * ask once on the TV whether Neon Tokyo OS may use root; Adrian answers that himself, nothing
 * grants it behind his back. A refusal, or a box without root (the emulator), is remembered until
 * the app restarts so the TV is not asked again and again (only su's own no counts, never a
 * command that failed); callers then fall back to what an ordinary app can do. OS app only: the
 * Google TV app never runs su. Never on the main thread.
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
            val p = ProcessBuilder("su", "-c", command).start()
            val out = StringBuilder()
            val err = StringBuilder()
            val reader = Thread {
                runCatching { p.inputStream.bufferedReader().use { r -> r.forEachLine { synchronized(out) { out.appendLine(it) } } } }
            }.apply { isDaemon = true; start() }
            // (errors read as well, but only the first few kept: a command that wrote much there
            // filled the unread pipe and hung)
            val errReader = Thread {
                runCatching { p.errorStream.bufferedReader().use { r -> r.forEachLine { synchronized(err) { if (err.length < 2_000) err.appendLine(it) } } } }
            }.apply { isDaemon = true; start() }
            // The first ask may be Magisk's prompt on the TV, waiting for Adrian's answer
            if (!p.waitFor(if (granted) timeoutMs else maxOf(timeoutMs, 20_000L), TimeUnit.MILLISECONDS)) {
                p.destroy()
                Log.w(TAG, "timeout: ${command.take(60)}")
                return null
            }
            reader.join(500)
            errReader.join(200)
            if (p.exitValue() != 0) {
                // Only su saying no turns root off for the session (Magisk: "Permission denied";
                // the emulator's su: "not allowed"). A command of ours that merely failed (a test
                // on a missing file, a grep that found nothing) says nothing of root: the games
                // thread saw one such script switch root off for every later caller
                val why = synchronized(err) { err.toString() }
                if (!granted && refusal(why)) {
                    refused = true
                    Log.i(TAG, "no root (exit ${p.exitValue()}: ${why.trim().take(80)}); using what an app can do")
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

    private fun refusal(err: String): Boolean {
        val e = err.lowercase()
        return "denied" in e || "not allowed" in e || "not permitted" in e
    }

    /** [s] in single quotes for the shell, its own quotes closed and reopened round an escaped one. */
    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
