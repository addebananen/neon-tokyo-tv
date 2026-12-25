package com.lumera.app.os

/**
 * Neon Tokyo OS on the box: whether the process lives on after an exception nobody caught. Home,
 * the Control Center, the film app and YouTube share one process there, so a fault in a phone
 * page's thread or a film page's lookup took Home and the film playing down with it. Where only a
 * background thread or one coroutine ends, that work is lost, the journal says so, and the box
 * goes on; anything the box can't go on without still ends the process, and Android brings Home
 * back fresh.
 */
internal object OsSurvive {
    /** What the CI's health pass throws to see that the process lives on. */
    const val TEST = "neon-health-test"

    /**
     * [main]: the exception reached the main thread. [looper]: the thread runs a Handler's queue
     * (the glass, a player's own thread). [ends]: the thread itself is ending (against a
     * coroutine's exception, which its machinery hands over with the thread going on).
     */
    fun keeps(main: Boolean, looper: Boolean, ends: Boolean, e: Throwable): Boolean {
        if (fatal(e)) return false
        // Work a screen launched itself takes the whole of Compose's drawing with it, whichever
        // thread it failed on: the process would live on behind a picture that never changes
        // again. Such a coroutine names the screen's frame clock among its context
        if (e.suppressed.any { it.toString().contains("FrameClock") }) return false
        // A thread with a queue leaves everything posted to it later unanswered (the box's own
        // go on by themselves, see OsLane; this is one that kept failing, or a library's)
        if (!main) return !(looper && ends)
        // The main thread ending is the app ending. A coroutine on it is not, unless it is
        // Compose's own, which draws the screen: that one names no Dispatchers.Main
        return !ends && e.suppressed.any { it.toString().contains("Dispatchers.Main") }
    }

    /**
     * Whether a queue goes on after a fault at [now]: not after more than [most] in a minute (the
     * whole process: [LOOPING], a fault that comes back as fast as it is lived through).
     */
    fun again(faults: ArrayDeque<Long>, now: Long, e: Throwable, most: Int = FAULTS): Boolean {
        if (fatal(e)) return false
        while (faults.isNotEmpty() && now - faults.first() > 60_000) faults.removeFirst()
        faults.addLast(now)
        return faults.size <= most
    }

    private const val FAULTS = 5
    const val LOOPING = 30

    /** Out of memory, or a stack run out: a fresh process is the cure. */
    private fun fatal(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(8).any { it is VirtualMachineError }

    /** Whether [stack], taken in the handler, is the end of the thread itself. */
    fun ends(stack: Array<StackTraceElement>): Boolean =
        stack.any { it.className == "java.lang.Thread" && it.methodName == "dispatchUncaughtException" }
}
