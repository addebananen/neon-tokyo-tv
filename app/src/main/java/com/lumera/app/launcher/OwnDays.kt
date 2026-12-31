package com.lumera.app.launcher

import android.content.Context

/**
 * Neon Tokyo OS: the days the people here wait for, as they put them up on Home (the Countdown
 * widget), for the box to know them elsewhere too: the fish write how many are left at a full hour,
 * and the wake says it under its greeting as the day comes near.
 */
internal object OwnDays {
    /** The nearest day counted down to on the board of the profile that is home, from [within] days off to the day itself. */
    fun next(context: Context, within: Int): Countdown? = runCatching {
        val board = HomeBoard.get(context, HomeProfiles.get(context).active().id)
        nearest(board.items.filter { it.kind == BoardKind.Countdown }.map { Countdown.of(it.opts, System.currentTimeMillis()) }, within)
    }.getOrNull()

    /** (one put up by hand goes before one everybody waits for, the same number of days away) */
    internal fun nearest(all: List<Countdown>, within: Int): Countdown? =
        all.filter { it.days in 0..within && it.name.isNotBlank() }.minByOrNull { it.days }

    /** "3 days to Greece", "Greece is tomorrow", "Greece is today". */
    fun says(c: Countdown): String = when (c.days) {
        0 -> "${c.name} is today"
        1 -> "${c.name} is tomorrow"
        else -> "${c.days} days to ${c.name}"
    }

    /** What the fish stand as for it: the days left, or on the day itself the day's own number. */
    fun figure(c: Countdown): String = if (c.days > 0) "${c.days}" else "${Countdown.parts(c.day).third}"
}
