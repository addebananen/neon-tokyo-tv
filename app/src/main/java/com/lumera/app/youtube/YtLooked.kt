package com.lumera.app.youtube

import android.content.Context

/**
 * Neon Tokyo OS: when Subscriptions was last looked at, by each account (and by the TV with none), so
 * what came since stands first in it under "New since Tuesday" ([YtWhen.paper]). A look goes on for as
 * long as the tab is come back to within three hours: what was new as the evening began stays new
 * until it is over.
 */
internal object YtLooked {
    const val PREFS = "yt_looked"
    private const val AWAY_MS = 3 * 3_600_000L

    /** [at]: the last look, [since]: the one before this evening's (0: none is known). */
    data class Look(val at: Long, val since: Long)

    /** Whether [now] is another look than the one last kept ([l]). */
    private fun another(l: Look, now: Long) = l.at > 0L && now - l.at > AWAY_MS

    /** What came after this is new, looked at [now]. */
    fun line(l: Look, now: Long): Long = if (another(l, now)) l.at else l.since

    /** [l] once it has been looked at [now] too. */
    fun after(l: Look, now: Long): Look = Look(now, line(l, now))

    @Volatile private var app: Context? = null
    fun init(context: Context) { if (app == null) app = context.applicationContext }

    private fun read(who: String): Look = runCatching {
        val p = app?.let { YtGuest.prefs(it, PREFS) } ?: return Look(0L, 0L)
        Look(p.getLong("at_$who", 0L), p.getLong("since_$who", 0L))
    }.getOrDefault(Look(0L, 0L))

    /** What came after this is new to [who] (0: Subscriptions was never looked at here before). */
    fun since(who: String, now: Long = System.currentTimeMillis()): Long = line(read(who), now)

    /** [who] opened all that [channel] had put up: from now on that is no longer new. */
    fun opened(who: String, channel: String, now: Long = System.currentTimeMillis()) {
        val ctx = app ?: return
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putLong("open_${who}_$channel", now).apply() }
    }

    /** When [who] last did (0: never). */
    fun openedAt(who: String, channel: String?): Long =
        if (channel == null) 0L else runCatching { app?.let { YtGuest.prefs(it, PREFS).getLong("open_${who}_$channel", 0L) } }.getOrNull() ?: 0L

    /** [who] has Subscriptions in front of them. */
    fun looked(who: String, now: Long = System.currentTimeMillis()) {
        val ctx = app ?: return
        val l = after(read(who), now)
        runCatching { YtGuest.prefs(ctx, PREFS).edit().putLong("at_$who", l.at).putLong("since_$who", l.since).apply() }
    }
}
