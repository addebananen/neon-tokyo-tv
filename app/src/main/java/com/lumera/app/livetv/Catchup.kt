package com.lumera.app.livetv

import java.util.Calendar
import java.util.TimeZone

/**
 * Catch-up ("archive", "timeshift"): a programme that has already begun, played from its start
 * off the provider's archive. A channel that has one carries [IptvChannel.catchup], an address
 * with stand-ins for the times; this fills them in.
 *
 * Stand-ins, as the playlists in use write them: `{utc}` `{start}` `${start}` (the programme's
 * start, Unix seconds), `{utcend}` `{end}` `${end}` (its end), `{lutc}` `{now}` `${now}`
 * `{timestamp}` (now), `{duration}` (its length in seconds; `{duration:60}` in minutes),
 * `{offset}` (how long ago it began, seconds; `{offset:60}` minutes), and `{Y}` `{m}` `{d}` `{H}`
 * `{M}` `{S}` (its start's date and time, in [IptvChannel.catchupZone], UTC when none is known).
 */
object Catchup {

    /** How long after a programme's start "Start over" is offered (before it, it is live anyway). */
    const val MIN_IN_MS = 60_000L

    /** Whether [programme] on [channel] can be played from its start at [now]. */
    fun canStartOver(channel: IptvChannel, programme: Programme?, now: Long): Boolean {
        if (programme == null || channel.catchup.isNullOrBlank() || channel.archiveDays <= 0) return false
        if (programme.start <= 0L || programme.stop <= programme.start) return false
        if (now - programme.start < MIN_IN_MS) return false
        return now - programme.start <= channel.archiveDays * 86_400_000L
    }

    /** Whether [programme], over or on now, can be played again off [channel]'s archive at [now]. */
    fun canReplay(channel: IptvChannel, programme: Programme?, now: Long): Boolean {
        if (programme == null || channel.catchup.isNullOrBlank() || channel.archiveDays <= 0) return false
        if (programme.start <= 0L || programme.stop <= programme.start || programme.start >= now) return false
        return now - programme.start <= channel.archiveDays * 86_400_000L
    }

    /** What [channel] showed before [now] that its archive still keeps, the latest first. */
    fun earlier(channel: IptvChannel, programmes: List<Programme>?, now: Long, max: Int = 8): List<Programme> =
        programmes.orEmpty()
            .filter { it.stop <= now && canReplay(channel, it, now) }
            .sortedByDescending { it.start }
            .take(max)

    /** Where [programme] on [channel] plays from its start, or null when the channel keeps none. */
    fun url(channel: IptvChannel, programme: Programme, now: Long): String? {
        val template = channel.catchup?.takeIf { it.isNotBlank() } ?: return null
        return fill(template, programme.start, programme.stop, now, channel.catchupZone)
    }

    internal fun fill(template: String, start: Long, stop: Long, now: Long, zone: String?): String {
        val s = start / 1000L
        val e = stop / 1000L
        val n = now / 1000L
        val cal = Calendar.getInstance(zone?.takeIf { it.isNotBlank() }?.let { TimeZone.getTimeZone(it) } ?: TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = start
        fun two(v: Int) = v.toString().padStart(2, '0')
        return stand.replace(template) { m ->
            val key = m.groupValues[1]
            val per = m.groupValues[2].toLongOrNull()?.takeIf { it > 0 } ?: 1L
            when (key) {
                "utc", "start" -> "$s"
                "utcend", "end" -> "$e"
                "lutc", "now", "timestamp" -> "$n"
                "duration" -> "${((e - s) / per).coerceAtLeast(1)}"
                "offset" -> "${((n - s) / per).coerceAtLeast(0)}"
                "Y" -> "${cal.get(Calendar.YEAR)}"
                "m" -> two(cal.get(Calendar.MONTH) + 1)
                "d" -> two(cal.get(Calendar.DAY_OF_MONTH))
                "H" -> two(cal.get(Calendar.HOUR_OF_DAY))
                "M" -> two(cal.get(Calendar.MINUTE))
                "S" -> two(cal.get(Calendar.SECOND))
                else -> m.value
            }
        }
    }

    private val stand = Regex("""\$?\{(utc|start|utcend|end|lutc|now|timestamp|duration|offset|Y|m|d|H|M|S)(?::(\d+))?\}""")

    /**
     * The catch-up address of an M3U entry, from its `catchup`, `catchup-source` and live [url]
     * (the kinds IPTV players know: default, append, shift, flussonic, xc), or null.
     */
    fun fromM3u(kind: String?, source: String?, url: String): String? {
        val k = kind?.trim()?.lowercase().orEmpty()
        val src = source?.trim().orEmpty()
        return when (k) {
            "default" -> src.takeIf { it.isNotEmpty() }
            "append" -> src.takeIf { it.isNotEmpty() }?.let { url + it }
            "shift", "timeshift" -> url + (if ('?' in url) "&" else "?") + "utc={utc}&lutc={lutc}"
            "flussonic", "flussonic-hls", "flussonic-ts", "fs" -> flussonic(url)
            "xc" -> xtream(url)
            "" -> src.takeIf { it.isNotEmpty() && stand.containsMatchIn(it) }
            else -> src.takeIf { it.isNotEmpty() }
        }
    }

    /** How many days an M3U entry's archive goes back (`catchup-days`, `timeshift`), 1 when it only says it has one. */
    fun daysOf(days: String?, timeshift: String?, hasCatchup: Boolean): Int =
        days?.trim()?.toIntOrNull()?.takeIf { it > 0 }
            ?: timeshift?.trim()?.toIntOrNull()?.takeIf { it > 0 }
            ?: if (hasCatchup) 1 else 0

    /** Xtream Codes: `/timeshift/user/pass/minutes/YYYY-MM-DD:HH-MM/id.ts`, from a live address. */
    fun xtream(liveUrl: String): String? {
        val m = Regex("""^(https?://[^/]+)/(?:live/)?([^/]+)/([^/]+)/(\d+)(?:\.\w+)?$""").find(liveUrl.substringBefore('?')) ?: return null
        val (base, user, pass, id) = m.destructured
        return "$base/timeshift/$user/$pass/{duration:60}/{Y}-{m}-{d}:{H}-{M}/$id.ts"
    }

    /** Flussonic: the stream's archive from its start (`index-<start>-<length>.m3u8`, `timeshift_abs-<start>.ts`). */
    private fun flussonic(liveUrl: String): String? {
        val path = liveUrl.substringBefore('?')
        val query = liveUrl.substringAfter('?', "").let { if (it.isEmpty()) "" else "?$it" }
        val cut = path.lastIndexOf('/')
        if (cut <= "https://".length) return null
        val dir = path.substring(0, cut)
        val last = path.substring(cut + 1)
        return when {
            last.endsWith(".m3u8") -> "$dir/${last.substringBefore('.').ifBlank { "index" }}-{utc}-{duration}.m3u8$query"
            last == "mpegts" || last.endsWith(".ts") -> "$dir/timeshift_abs-{utc}.ts$query"
            else -> "$path/timeshift_abs-{utc}.ts$query"
        }
    }
}
