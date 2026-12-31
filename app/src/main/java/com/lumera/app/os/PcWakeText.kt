package com.lumera.app.os

/** What [PcWake] sends and how it counts, as plain Kotlin (no Android), so the tests can hold it to Moonlight's own. */
object PcWakeText {
    /** A PC's network card, from what Moonlight keeps ("a1:b2:c3:d4:e5:f6"); null where it never learned it (all noughts). */
    fun mac(text: String?): ByteArray? {
        val parts = text?.trim()?.split(':', '-')?.takeIf { it.size == 6 } ?: return null
        val bytes = parts.map { it.toIntOrNull(16)?.takeIf { b -> it.length in 1..2 && b in 0..255 } ?: return null }
        return ByteArray(6) { bytes[it].toByte() }.takeIf { m -> m.any { it != 0.toByte() } }
    }

    /** The packet a sleeping card listens for: six bytes of FF, then its own number sixteen times. */
    fun packet(mac: ByteArray): ByteArray = ByteArray(102) { i -> if (i < 6) -1 else mac[(i - 6) % 6] }

    /** The ports it is sent to, as Moonlight does: Wake-on-LAN's own, the hosting tool's, and the stream's beside its [http] port. */
    fun ports(http: Int): List<Int> = (listOf(9, 47009) + listOf(47998, 47999, 48000, 48002, 48010).map { it - PcFreshText.DEFAULT_HTTP_PORT + http }).filter { it in 1..65535 }

    /** How far along waking looks after [ms], where it took [takes] the last time: quick at first, never quite there until it is. */
    fun along(ms: Long, takes: Long): Float = (1.0 - Math.exp(-2.0 * ms.coerceAtLeast(0L) / takes.coerceAtLeast(1_000L))).toFloat().coerceAtMost(0.94f)

    /** What is left of it, in words: rounded to five seconds; past its time, only that it goes on. */
    fun leftSaid(ms: Long, takes: Long): String {
        val left = (takes - ms) / 1000
        return when {
            left > 90 -> "about ${(left + 30) / 60} min"
            left >= 3 -> "about ${((left + 4) / 5 * 5)} s"
            else -> "any moment now"
        }
    }
}
