package com.lumera.app.os

import com.lumera.app.data.RecentCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: fetched before it is needed. What a card opens is asked for while the card has
 * the focus, so the press finds it ready (Adrian, 30 December: perceived latency). Two halves:
 *
 * [OsAhead] keeps what was fetched for a while and shares a fetch under way: the page that opens
 * while its card's fetch is still running waits for that one instead of asking a second time.
 * Nothing is kept of a fetch that gave nothing, so the page asks again itself.
 */
class OsAhead<K : Any, V : Any>(
    private val scope: CoroutineScope,
    most: Int = 40,
    forMs: Long = 10 * 60_000L,
    clock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val fetch: suspend (K) -> V?
) {
    private val kept = RecentCache<K, V>(most, forMs, clock)
    private val underWay = HashMap<K, Deferred<V?>>()

    /** What is ready for [key] now, without asking for it. */
    fun ready(key: K): V? = kept[key]

    /** [key] ready, the fetch under way, or a fetch of its own. */
    suspend fun get(key: K): V? = kept[key] ?: start(key).await()

    /** Asks for [key] unless it is ready or on its way. */
    fun want(key: K) {
        if (kept[key] == null) start(key)
    }

    /** Lets go of everything kept: what it was made of has changed. */
    fun clear() = kept.clear()

    private fun start(key: K): Deferred<V?> {
        val job = synchronized(underWay) {
            underWay[key]?.let { return it }
            scope.async(start = CoroutineStart.LAZY) {
                try {
                    runCatching { fetch(key) }.getOrNull()?.also { kept[key] = it }
                } finally {
                    synchronized(underWay) { underWay.remove(key) }
                }
            }.also { underWay[key] = it }
        }
        job.start()
        return job
    }
}

/**
 * The other half: [on] a card's focus, [work] runs once the focus has rested there for [afterMs].
 * A row run through with the arrow held asks for nothing.
 */
class OsRested(private val scope: CoroutineScope, private val afterMs: Long = 350L) {
    private var key: Any? = null
    private var job: Job? = null

    /** The focus is on [what] now. */
    fun on(what: Any?, work: suspend () -> Unit) {
        if (what == key) return
        key = what
        job?.cancel()
        job = if (what == null) null else scope.launch {
            delay(afterMs)
            work()
        }
    }
}
