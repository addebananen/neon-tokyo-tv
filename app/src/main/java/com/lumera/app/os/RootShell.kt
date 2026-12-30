package com.lumera.app.os

import android.util.Log
import java.io.InputStream
import java.io.Writer
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Commands as root on the SK3, where Magisk is part of the firmware. The first call makes Magisk
 * ask once on the TV whether Neon Tokyo OS may use root; Adrian answers that himself, nothing
 * grants it behind his back. A refusal, or a box without root (the emulator), is remembered until
 * the app restarts so the TV is not asked again and again (only su's own no counts, never a
 * command that failed); callers then fall back to what an ordinary app can do. OS app only: the
 * Google TV app never runs su. Never on the main thread.
 *
 * One root shell is kept open and each command is piped into it (as libsu does), so Magisk shows
 * its "granted" toast once per start of the app rather than over every game as it opens (a classic
 * game made three to five calls). Each command runs in its own `sh -c`, so one never changes
 * another's directory or variables; a second shell opens only while the first is busy.
 */
object RootShell {
    private const val TAG = "NeonRoot"

    /** Shells kept open between commands (more open only while two callers overlap). */
    private const val KEEP = 2

    @Volatile private var refused = false

    /** Root has answered yes at least once in this process (so asking again shows no prompt). */
    @Volatile var granted = false
        private set

    val possible: Boolean get() = NeonOs.box && !refused

    private val idle = ArrayDeque<RootPipe>()
    private val firstAsk = Any()

    /** Runs [command] as root, its output, or null without root, when it failed, or after [timeoutMs]. */
    fun run(command: String, timeoutMs: Long = 4_000): String? {
        if (!possible) return null
        // Until root has said yes, one caller at a time: two at once put two prompts on the TV
        return if (granted) runOnce(command, timeoutMs) else synchronized(firstAsk) {
            if (!possible) null else runOnce(command, timeoutMs)
        }
    }

    /**
     * After a no: forget it, so the next [run] asks su once more (the owner may have allowed the
     * OS in Magisk's Superuser list since). For a deliberate action (Play pressed on a game that
     * needs root), never on a timer: where Magisk is set to ask, each call may put its prompt on
     * the TV again. One caller at a time, as for the first ask.
     */
    fun askAgain() {
        if (!NeonOs.box || !refused) return
        synchronized(firstAsk) {
            if (!refused) return
            refused = false
            granted = false
            Log.i(TAG, "root asked for again")
        }
    }

    private fun runOnce(command: String, timeoutMs: Long): String? {
        // The first ask may be Magisk's prompt on the TV, waiting for Adrian's answer
        val wait = if (granted) timeoutMs else maxOf(timeoutMs, 20_000L)
        repeat(2) { attempt ->
            val shell = take() ?: return null
            when (val a = shell.exec(command, wait)) {
                is RootAnswer.Done -> {
                    granted = true
                    give(shell)
                    // A command of ours that merely failed (a test on a missing file, a grep that
                    // found nothing) says nothing of root: null for the caller, root stays on
                    return if (a.code == 0) a.out else null
                }
                RootAnswer.Late -> {
                    shell.close()
                    Log.w(TAG, "timeout: ${command.take(60)}")
                    return null
                }
                is RootAnswer.Unsent -> {
                    shell.close()
                    if (said(a.err)) return null
                    // The shell had gone before the command reached it: once more on a new one
                    if (attempt == 1) return null
                }
                is RootAnswer.Gone -> {
                    shell.close()
                    if (!said(a.err)) Log.w(TAG, "root shell ended during: ${command.take(60)}")
                    return null
                }
            }
        }
        return null
    }

    private fun take(): RootPipe? {
        synchronized(idle) {
            while (idle.isNotEmpty()) {
                val s = idle.pop()
                if (s.alive()) return s
                s.close()
            }
        }
        return try {
            RootPipe(ProcessBuilder("su").start())
        } catch (e: Exception) {
            // (no su on the box says no for good; a start that failed just then, for want of memory
            // or open files, is only that one: the speed critic, round 15)
            val none = e.message.orEmpty().let { "error=2," in it || "error=13," in it || "No such file" in it || "Permission denied" in it }
            if (!granted && none) refused = true
            Log.i(TAG, "no su: ${e.message}")
            null
        }
    }

    private fun give(s: RootPipe) {
        synchronized(idle) {
            if (!refused && idle.size < KEEP) { idle.push(s); return }
        }
        s.close()
    }

    /**
     * Only su saying no turns root off for the session (Magisk: "Permission denied"; the
     * emulator's su: "not allowed"), and only before it ever said yes.
     */
    private fun said(err: String): Boolean {
        if (granted || !refusal(err)) return false
        refused = true
        synchronized(idle) { while (idle.isNotEmpty()) idle.pop().close() }
        Log.i(TAG, "no root (${err.trim().take(80)}); using what an app can do")
        return true
    }

    private fun refusal(err: String): Boolean {
        val e = err.lowercase()
        return "denied" in e || "not allowed" in e || "not permitted" in e
    }

    /** [s] in single quotes for the shell, its own quotes closed and reopened round an escaped one. */
    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}

internal sealed class RootAnswer {
    class Done(val code: Int, val out: String) : RootAnswer()
    object Late : RootAnswer()
    /** The shell had ended before the command could be written (with what it said). */
    class Unsent(val err: String) : RootAnswer()
    class Gone(val err: String) : RootAnswer()
}

/**
 * One root shell (an su process; any shell in the tests) that takes commands one after another,
 * read on two daemon threads so neither of its pipes can fill and stall it. Plain JVM, no Android.
 */
internal class RootPipe(private val p: Process) {
    private val out = LinkedBlockingQueue<Any>()
    private val err = LinkedBlockingQueue<Any>()
    private val input: Writer = p.outputStream.bufferedWriter()

    init {
        pump(p.inputStream, out, "neon-root-out")
        pump(p.errorStream, err, "neon-root-err")
    }

    @Volatile private var closed = false

    fun alive(): Boolean = !closed && try { p.exitValue(); false } catch (e: IllegalThreadStateException) { true }

    fun exec(command: String, waitMs: Long): RootAnswer {
        val mark = "__neon_" + UUID.randomUUID().toString().replace("-", "")
        // stdin from /dev/null so no command reads the next one; a new line before each mark
        // so output without a last new line still ends where it should
        try {
            input.write("sh -c ${RootShell.quote(command)} </dev/null; printf '\\n$mark %s\\n' \"\$?\"; printf '\\n$mark\\n' >&2\n")
            input.flush()
        } catch (e: Exception) {
            return RootAnswer.Unsent(drainErr(500))
        }
        val deadline = now() + waitMs
        val lines = ArrayList<String>()
        var code = -1
        while (true) {
            val left = deadline - now()
            if (left <= 0) return RootAnswer.Late
            val got = out.poll(left, TimeUnit.MILLISECONDS) ?: return RootAnswer.Late
            // (the pipe ended: su said no, or the shell went)
            val line = got as? String ?: return RootAnswer.Gone(drainErr(500))
            if (line.startsWith("$mark ")) { code = line.substringAfter(' ').trim().toIntOrNull() ?: -1; break }
            lines += line
        }
        // (the new line written before the mark)
        if (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.size - 1)
        // Errors up to the mark: read so the pipe stays empty, and so a shell that lost step
        // with its marks is not used again
        val synced = skipErrTo(mark, 1_000)
        if (!synced) close()
        return RootAnswer.Done(code, buildString { lines.forEach { appendLine(it) } })
    }

    private fun skipErrTo(mark: String, waitMs: Long): Boolean {
        val deadline = now() + waitMs
        while (true) {
            val left = deadline - now()
            if (left <= 0) return false
            val line = err.poll(left, TimeUnit.MILLISECONDS) as? String ?: return false
            if (line == mark) return true
        }
    }

    /** What su wrote before it ended (its own no, when it said no), at most 2000 characters. */
    private fun drainErr(waitMs: Long): String {
        val text = StringBuilder()
        val deadline = now() + waitMs
        while (true) {
            val left = deadline - now()
            if (left <= 0) break
            val line = err.poll(left, TimeUnit.MILLISECONDS) as? String ?: break
            if (text.length < 2_000) text.appendLine(line)
        }
        return text.toString()
    }

    fun close() {
        closed = true
        runCatching { input.close() }
        p.destroy()
    }

    private fun now(): Long = System.nanoTime() / 1_000_000L

    private fun pump(stream: InputStream, into: LinkedBlockingQueue<Any>, name: String) {
        Thread({
            runCatching { stream.bufferedReader().use { r -> r.forEachLine { into.put(it) } } }
            into.put(End)
        }, name).apply { isDaemon = true; start() }
    }

    /** Put after a pipe's last line. */
    private object End
}
