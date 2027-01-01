package com.lumera.app.youtube

import android.content.Context

/**
 * Neon Tokyo OS: the Shorts played on this TV, by their ids alone, so the tab goes on with new ones:
 * it began on its row's first Short every time (function critic round 46). Shorts are in no history
 * here; this is only for leaving them out, and it goes with "Clear History on this TV".
 */
internal object YtShortsSeen {
    const val PREFS = "yt_shorts_seen"
    private const val KEY = "ids"
    private const val MOST = 500

    @Volatile private var app: Context? = null
    private var ids: LinkedHashSet<String>? = null

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        // (read before the rail's Shorts asks for it, which read it on the main thread: StrictMode, 1 Jan)
        if (com.lumera.app.os.NeonOs.active) kotlin.concurrent.thread(name = "yt-shorts-seen", isDaemon = true) { synchronized(this) { runCatching { all() } } }
    }

    private fun all(): LinkedHashSet<String> = ids ?: LinkedHashSet<String>().also { s ->
        app?.let { ctx -> YtGuest.prefs(ctx, PREFS).getString(KEY, null)?.split(',')?.filter { it.isNotBlank() }?.let { s.addAll(it) } }
        ids = s
    }

    /** [id] is playing now. */
    @Synchronized fun add(id: String) {
        val s = all()
        if (s.lastOrNull() == id) return
        s.remove(id)
        s.add(id)
        while (s.size > MOST) s.remove(s.first())
        val ctx = app ?: return
        // (with the history paused it is known for this visit alone)
        if (YtSettings.get(ctx).keepHistory) runCatching { YtGuest.prefs(ctx, PREFS).edit().putString(KEY, s.joinToString(",")).apply() }
    }

    /** [row] without those played here; [row] as it is when nothing else is left. */
    @Synchronized fun fresh(row: List<YtVideo>): List<YtVideo> = all().let { s -> row.filter { it.id !in s } }

    /** Another's from now on, read when next asked for ([YtGuest]). */
    @Synchronized fun turned() { ids = null }

    @Synchronized fun clear() {
        ids = LinkedHashSet()
        app?.let { runCatching { YtGuest.prefs(it, PREFS).edit().clear().apply() } }
    }
}

/**
 * Neon Tokyo OS: what was taken out of Continue watching, for whoever has the TV and signed in or
 * out: YouTube's own list has no way to let one go, and "Not interested" held for the visit alone
 * (function critic round 46). One watched further since, here or on a phone, is back.
 */
internal object YtLetGo {
    const val PREFS = "yt_let_go"
    private const val MOST = 200

    @Volatile private var app: Context? = null
    fun init(context: Context) { if (app == null) app = context.applicationContext }

    private fun prefs() = app?.let { YtGuest.prefs(it, PREFS) }

    fun let(v: YtVideo) {
        val p = prefs() ?: return
        val e = p.edit().putString(v.id, "${v.watchedPercent}:${System.currentTimeMillis()}")
        p.all.entries.takeIf { it.size > MOST }?.sortedBy { (it.value as? String)?.substringAfter(':')?.toLongOrNull() ?: 0L }?.take(20)?.forEach { e.remove(it.key) }
        e.apply()
    }

    /** The history cleared: so is what was let go of. */
    fun clear() { prefs()?.edit()?.clear()?.apply() }

    /** [v] was let go, and has not been watched since. */
    fun gone(v: YtVideo): Boolean = prefs()?.getString(v.id, null)?.substringBefore(':')?.toIntOrNull() == v.watchedPercent

    /** What Continue watching holds on Home now, for a card's menu to offer the way out of it. */
    @Volatile var offered: Set<String> = emptySet()
}
