package com.lumera.app.os

/**
 * Neon Tokyo OS: a game sent from the phone that was cut off half way (the Wi-Fi lost, the
 * phone's screen gone dark, the page closed) goes on from where it stopped when it is sent
 * again, rather than crossing the network from the first byte: a 4 GB Wii disc cut at 90 % sends
 * its last 400 MB (function critic 7). The box keeps what came as a pending part; these are the
 * rules for when that part is kept and when a file goes on from it.
 */
object DropResume {
    /** A part shorter than this is sent again whole: not worth the bookkeeping. */
    const val LEAST = 4L * 1024 * 1024

    /**
     * Where a file of [size] goes on from: the bytes kept of it, when the part kept was of that
     * very size ([keptTotal]) and holds at least [LEAST] but not all of it; 0 to send it whole.
     */
    fun from(size: Long, keptTotal: Long?, onDisk: Long): Long =
        if (size <= 0L || keptTotal == null || keptTotal != size || onDisk < LEAST || onDisk >= size) 0L else onDisk

    /** Whether what came of a file that stopped arriving is kept to go on from (not when the box failed to write it). */
    fun worthKeeping(written: Long, total: Long, cutOff: Boolean): Boolean =
        cutOff && written >= LEAST && written < total

    /**
     * Whether a send that says it goes on [from] a byte, with [rest] bytes in its body, fits the
     * part kept ([keptTotal] in all, [onDisk] here): the two make the whole file, and the part
     * holds at least as much as it is told.
     */
    fun fits(from: Long, rest: Long, keptTotal: Long, onDisk: Long): Boolean =
        from > 0L && rest > 0L && from + rest == keptTotal && from <= onDisk
}
