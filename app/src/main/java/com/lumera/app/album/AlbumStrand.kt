package com.lumera.app.album

import kotlin.math.exp

/**
 * An endless row of things that drifts past: made as they are about to come in, at whichever end,
 * and let go once they are well past. Moved by its own drift and by a push from the remote, which
 * runs out softly.
 */
internal class Strand<T : Strand.Thing>(
    private val span: Float,
    private val margin: Float,
    /** The next thing for the far end ([forward]) or the near one, or null when there is none. */
    private val make: (forward: Boolean) -> T?,
    private val leave: (T) -> Unit
) {
    abstract class Thing(val length: Float) {
        var at = 0f
        /** Up to 1 once its pictures are here: it comes up out of the dark rather than popping in. */
        var lit = 0f
        abstract val settled: Boolean
    }

    val things = ArrayDeque<T>()
    var offset = 0f
        private set
    private var push = 0f

    fun shove(by: Float) { push += by }

    fun step(drift: Float, dt: Float, start: Float = 0f) {
        val pushed = push * (1f - exp(-2.2f * dt))
        push -= pushed
        offset += drift * dt + pushed
        if (things.isEmpty()) make(true)?.let { it.at = offset + start; things.add(it) } ?: return
        var guard = 0
        while (things.last().let { it.at + it.length } < offset + span + margin && guard++ < 24) {
            val end = things.last().let { it.at + it.length }
            make(true)?.let { it.at = end; things.addLast(it) } ?: break
        }
        while (things.first().at > offset - margin && guard++ < 24) {
            val from = things.first().at
            make(false)?.let { it.at = from - it.length; things.addFirst(it) } ?: break
        }
        while (things.size > 1 && things.first().let { it.at + it.length } < offset - margin * 1.6f) leave(things.removeFirst())
        while (things.size > 1 && things.last().at > offset + span + margin * 1.6f) leave(things.removeLast())
        for (t in things) if (t.settled && t.lit < 1f) t.lit = (t.lit + dt / 1.1f).coerceAtMost(1f)
    }

    inline fun visible(each: (T, Float) -> Unit) {
        for (t in things) { val x = t.at - offset; if (x < shownSpan && x + t.length > 0f) each(t, x) }
    }

    @PublishedApi internal val shownSpan: Float get() = span

    val ready: Boolean get() = things.isNotEmpty() && things.all { it.settled || it.at > offset + span || it.at + it.length < offset }

    /** What stands there already as the curtain goes up is lit from the start. */
    fun lightAll() { things.forEach { if (it.settled) it.lit = 1f } }

    fun clear() { things.forEach(leave); things.clear() }
}
