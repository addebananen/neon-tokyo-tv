package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Neon Tokyo OS, signed in: where a video goes on from. Three places know: the card (as old as the
 * rows it stands in), YouTube's own history (as new as it was read) and this TV (to the second, for
 * what was watched here). The card alone was asked: a film stopped at 1:10 began at 0:48 again, and
 * one gone on with on the phone began where the TV had left it (critic of the signed-in evening,
 * 25 Dec). The history is asked as a video opens, beside its streams, so it costs no wait.
 */
internal object YtResume {
    /** What YouTube says of a video: seconds in (0: not said), and how much of it in percent. */
    data class Told(val sec: Int, val percent: Int)

    /** Read this lately, the history is not asked again. */
    private const val FRESH_MS = 20_000L
    /** How long a start waits for the history past its streams. */
    private const val WAIT_MS = 450L
    /** Two places this near each other are one place, and the TV's own is the exact one. */
    private const val NEAR_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val told = HashMap<String, Told>()
    @Volatile private var readAt = 0L
    @Volatile private var asking: Deferred<*>? = null
    /** The videos whose last place here never reached YouTube. */
    private val unsent = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    /** The account's history as just read, asked for at [askedAt]. */
    @Synchronized fun read(row: YtRow?, askedAt: Long) {
        row ?: return
        told.clear()
        row.items.forEach { v -> if (v.playable && v.id !in told) told[v.id] = of(v) }
        readAt = askedAt
    }

    fun of(v: YtVideo): Told = Told(v.raw?.startTimeSeconds?.coerceAtLeast(0) ?: 0, v.watchedPercent)

    /** Another account's, or nobody's, from now on. */
    @Synchronized fun turned() {
        told.clear()
        readAt = 0L
        unsent.clear()
    }

    /** The place of [id] sent to YouTube, or not ([ok]). */
    fun sent(id: String, ok: Boolean) {
        if (ok) unsent.remove(id) else { unsent.add(id); if (unsent.size > 50) synchronized(unsent) { unsent.firstOrNull() }?.let { unsent.remove(it) } }
    }

    /** [video] opens (or its card is rested on): the history read, unless it just was. */
    fun ask(video: YtVideo) {
        if (!com.lumera.app.os.NeonOs.active || YtEngine.account.value == null || YtGuest.has()) return
        if (video.isLive || video.isShorts || video.kind == YtVideo.Kind.Music || video.durationMs in 1..180_000L) return
        if (System.currentTimeMillis() - readAt < FRESH_MS || asking?.isActive == true) return
        // (YtEngine.history hands what it read to [read])
        asking = scope.async { withTimeoutOrNull(5_000L) { runCatching { YtEngine.history() } } }
    }

    /** Where [video], [lengthMs] long, begins (0: from its start). Waits a moment for the history asked for. */
    suspend fun start(video: YtVideo, lengthMs: Long): Long {
        // (read less than a minute ago, as its card was rested on: nothing to wait for; critic round 80)
        asking?.takeIf { it.isActive && System.currentTimeMillis() - readAt > 60_000L }?.let { a -> withTimeoutOrNull(WAIT_MS) { runCatching { a.await() } } }
        val (theirs, at) = synchronized(this) { told[video.id] to readAt }
        val done = LocalResume.done(video.id)
        val here = LocalResume.get(video.id) ?: lengthMs.takeIf { done && it > 0L }
        val newer = here != null && (video.id in unsent || LocalResume.whenSeen(video.id) > at)
        val ms = pick(lengthMs, of(video), theirs, here, newer)
        if (ms > 0L || here != null) Log.i("NeonYouTube", "start: ${video.id} at ${ms / 1000} s (card ${of(video)}, history $theirs, here ${here?.div(1000)}${if (newer) ", newer" else ""})")
        return ms
    }

    /**
     * The place of the three: [theirs] (the history's) before the [card]'s; this TV's own [here] when
     * it is the newer, or the same place said exactly. In its last seconds, or [YtLists.over], a video begins
     * from its start.
     */
    fun pick(lengthMs: Long, card: Told, theirs: Told?, here: Long?, hereNewer: Boolean): Long {
        fun ms(t: Told?): Long? = when {
            t == null -> null
            YtLists.over(t.percent, lengthMs) -> if (lengthMs > 0L) lengthMs else 0L
            t.sec > 0 -> t.sec * 1000L
            t.percent >= 3 && lengthMs > 0L -> lengthMs * t.percent / 100
            else -> null
        }
        val account = ms(theirs) ?: ms(card)
        val left = here
        @Suppress("NAME_SHADOWING") val here = left?.let { if (lengthMs > 0L && YtLists.over((it * 100 / lengthMs).toInt(), lengthMs)) lengthMs else it }
        // (a share of the length alone is only right to a percent or two of it)
        val exact = (theirs?.takeIf { ms(it) != null } ?: card).sec > 0
        val near = if (exact) NEAR_MS else maxOf(NEAR_MS, lengthMs / 40)
        val place = when {
            here == null -> account
            account == null || hereNewer -> here
            kotlin.math.abs(account - here) <= near -> here
            else -> account
        } ?: return 0L
        return if (place < 1_000L || lengthMs > 0L && place >= lengthMs - 15_000L) 0L else place
    }
}
