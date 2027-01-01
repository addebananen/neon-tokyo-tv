package com.lumera.app.launcher

import android.content.Context

/**
 * Neon Tokyo OS: which colour each phone in the house has, the same the next time it comes. Six of
 * them; a seventh phone takes the place of the one not seen for longest.
 */
internal object PhoneSeats {
    /** A phone by the word it made up for itself, and when it was last here. */
    class Kept(val who: String, val seen: Long)

    val WHO = Regex("[a-z0-9]{8,32}")

    /** The seat of [who], or null when it doesn't say who it is. */
    @Synchronized
    fun of(context: Context, who: String?): Int? {
        if (who == null || !WHO.matches(who)) return null
        // (a guest has one for tonight, none of the house's own)
        com.lumera.app.remote_input.phone.PhoneGuests.seatOf(context, who)?.let { return it }
        val p = prefs(context)
        val kept = read(p.getString("seats", null))
        val now = System.currentTimeMillis()
        val seat = seat(kept, who)
        // (written when it is new, and otherwise at most once an hour)
        if (kept[seat]?.let { it.who == who && now - it.seen < 3_600_000L } != true) {
            val next = kept.toMutableList().also { it[seat] = Kept(who, now) }
            p.edit().putString("seats", next.joinToString("|") { k -> if (k == null) "" else "${k.who},${k.seen}" }).apply()
        }
        return seat
    }

    /** The house's own phones, by seat. */
    fun kept(context: Context): List<Kept?> = read(prefs(context).getString("seats", null))

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("neon_phone_seats", Context.MODE_PRIVATE)

    internal fun read(said: String?): List<Kept?> {
        val all = said?.split('|').orEmpty().map { s -> s.split(',').takeIf { it.size == 2 }?.let { Kept(it[0], it[1].toLongOrNull() ?: 0L) } }
        return List(SeatColours.size) { all.getOrNull(it) }
    }

    /** Its own, else the first free one, else the one not seen for longest. */
    internal fun seat(kept: List<Kept?>, who: String): Int =
        kept.indexOfFirst { it?.who == who }.takeIf { it >= 0 }
            ?: kept.indexOfFirst { it == null }.takeIf { it >= 0 }
            ?: kept.indices.minByOrNull { kept[it]!!.seen }!!

    /** [seat]'s colour as a page writes it. */
    fun css(seat: Int): String = SeatColours[seat % SeatColours.size].let { c ->
        String.format(java.util.Locale.ROOT, "#%02x%02x%02x", Math.round(c.red * 255), Math.round(c.green * 255), Math.round(c.blue * 255))
    }
}
