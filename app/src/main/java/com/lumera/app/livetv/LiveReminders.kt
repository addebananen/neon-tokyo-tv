package com.lumera.app.livetv

import androidx.compose.runtime.mutableStateListOf

/**
 * Neon Tokyo OS: "Remind me" on a programme still to come (hold OK on its channel in the guide).
 * A minute before it starts a notice stands over the guide or the channel being watched, and OK
 * there tunes to it (critic film round 3: YouTube TV's reminders). Kept while the app runs.
 */
object LiveReminders {
    data class Reminder(val channelId: String, val channelName: String, val title: String, val start: Long)

    val all = mutableStateListOf<Reminder>()

    /** How long before its start a reminder comes up; the CI's OS pass makes it longer (nt_remind_lead). */
    @Volatile var leadMs = 60_000L

    fun has(channelId: String, start: Long) = all.any { it.channelId == channelId && it.start == start }

    /** Sets the reminder, or takes it off when it is already set; true when it is now set. */
    fun toggle(r: Reminder): Boolean {
        val had = all.removeAll { it.channelId == r.channelId && it.start == r.start }
        if (!had) all.add(r)
        android.util.Log.i("NeonLive", "reminder ${if (had) "off" else "on"}: ${r.title} on ${r.channelName}")
        return !had
    }

    /** The reminder whose programme starts within [leadMs] or began under five minutes ago, soonest first. */
    fun due(now: Long): Reminder? =
        all.filter { it.start - now <= leadMs && now - it.start < 5 * 60_000L }.minByOrNull { it.start }

    fun dismiss(r: Reminder) {
        all.remove(r)
    }

    /** Drops those whose programmes are long under way. */
    fun sweep(now: Long) {
        all.removeAll { now - it.start >= 5 * 60_000L }
    }
}
