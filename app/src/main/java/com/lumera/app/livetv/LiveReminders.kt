package com.lumera.app.livetv

import androidx.compose.runtime.mutableStateListOf

/**
 * Neon Tokyo OS: "Remind me" on a programme still to come (hold OK on its channel in the guide).
 * A minute before it starts a notice stands over the guide or the channel being watched, and OK
 * there tunes to it (critic film round 3: YouTube TV's reminders). Kept across restarts once
 * [attach]ed (OS: the overlay service does, and a reminder set from a phone), and away from Live
 * TV the overlay's banner says it over any app (phone function critic 5).
 */
object LiveReminders {
    data class Reminder(val channelId: String, val channelName: String, val title: String, val start: Long)

    val all = mutableStateListOf<Reminder>()

    /** How long before its start a reminder comes up; the CI's OS pass makes it longer (nt_remind_lead). */
    @Volatile var leadMs = 60_000L

    /**
     * When a Live TV screen last asked [due]: the guide and the player ask every 5 s while they
     * show, and then their own notice stands there, so the overlay's banner keeps out of it.
     */
    @Volatile var askedAt = 0L
        private set

    private var prefs: android.content.SharedPreferences? = null

    /** Told when a reminder is set (any thread): the overlay's tick, which rests while there is none, runs again. */
    @Volatile var onSet: (() -> Unit)? = null

    /** Keeps the reminders in the app's preferences from now on, with those kept before (main thread). */
    fun attach(context: android.content.Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("neon_live_reminders", android.content.Context.MODE_PRIVATE)
        prefs = p
        val now = System.currentTimeMillis()
        runCatching {
            val a = org.json.JSONArray(p.getString("all", "[]"))
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val r = Reminder(o.optString("channel"), o.optString("name"), o.optString("title"), o.optLong("start"))
                if (r.channelId.isNotEmpty() && now - r.start < 5 * 60_000L && !has(r.channelId, r.start)) all.add(r)
            }
        }
        save()
    }

    private fun save() {
        val p = prefs ?: return
        val a = org.json.JSONArray()
        all.forEach { r -> a.put(org.json.JSONObject().put("channel", r.channelId).put("name", r.channelName).put("title", r.title).put("start", r.start)) }
        p.edit().putString("all", a.toString()).apply()
    }

    fun has(channelId: String, start: Long) = all.any { it.channelId == channelId && it.start == start }

    /** Sets the reminder, or takes it off when it is already set; true when it is now set. */
    fun toggle(r: Reminder): Boolean {
        val had = all.removeAll { it.channelId == r.channelId && it.start == r.start }
        if (!had) all.add(r)
        save()
        if (!had) onSet?.invoke()
        android.util.Log.i("NeonLive", "reminder ${if (had) "off" else "on"}: ${r.title} on ${r.channelName}")
        return !had
    }

    /** Sets those of [some] not set yet, kept as [toggle] keeps one (main thread); how many. */
    fun addAll(some: List<Reminder>): Int {
        val new = some.filterNot { has(it.channelId, it.start) }
        if (new.isEmpty()) return 0
        all.addAll(new)
        save()
        onSet?.invoke()
        return new.size
    }

    /** Takes off those [gone] names, for good (they came back after a restart); how many. */
    fun removeIf(gone: (Reminder) -> Boolean): Int {
        val was = all.size
        if (all.removeAll { gone(it) }) save()
        return was - all.size
    }

    /** The reminder whose programme starts within [leadMs] or began under five minutes ago, soonest first. */
    fun due(now: Long): Reminder? {
        askedAt = System.currentTimeMillis()
        return dueQuietly(now)
    }

    /** [due] without saying a Live TV screen asked (the overlay's own look). */
    fun dueQuietly(now: Long): Reminder? =
        all.filter { it.start - now <= leadMs && now - it.start < 5 * 60_000L }.minByOrNull { it.start }

    fun dismiss(r: Reminder) {
        all.remove(r)
        save()
    }

    /** Drops those whose programmes are long under way. */
    fun sweep(now: Long) {
        if (all.removeAll { now - it.start >= 5 * 60_000L }) save()
    }
}
