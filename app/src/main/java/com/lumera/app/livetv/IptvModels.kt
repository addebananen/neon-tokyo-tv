package com.lumera.app.livetv

/**
 * Where the channels come from: the household's own IPTV service, either as a playlist link or
 * as an Xtream login. It is the same for every profile, like the addons; what each profile keeps
 * for itself is its favourites and the groups it hides.
 */
sealed class IptvSource {
    data class M3u(val url: String, val epgUrl: String = "") : IptvSource()
    data class Xtream(val server: String, val username: String, val password: String) : IptvSource() {
        /** The server as typed on a phone, made into a base address: a scheme, no slash at the end. */
        val base: String
            get() {
                val trimmed = server.trim().trimEnd('/')
                return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed else "http://$trimmed"
            }
    }
}

/** One channel. [id] stays the same across reloads of the same service, so favourites survive them. */
data class IptvChannel(
    val id: String,
    val name: String,
    val group: String,
    val logo: String,
    val url: String,
    val epgId: String,
    val number: Int,
    /** How many days back the provider keeps the channel to play again (0: no catch-up). */
    val archiveDays: Int = 0,
    /** Where a programme of it plays from its start, with stand-ins for the times ([Catchup]). */
    val catchup: String? = null,
    /** The time zone the catch-up address's date and time are in (an Xtream server's own). */
    val catchupZone: String? = null,
    /** Neon Tokyo OS: the country its name began with ("NO"), where that is not the box's own ([OsChannelNames]). */
    val country: String? = null
) {
    /** Its name with that country after it, where there is one line for both: "Discovery · NO". */
    val said: String get() = if (country == null) name else "$name  \u00B7  $country"
}

/** One programme in the guide, times in epoch milliseconds. */
data class Programme(val start: Long, val stop: Long, val title: String, val description: String = "") {
    fun isOn(now: Long) = now in start until stop
    fun progress(now: Long) = if (stop > start) ((now - start).toFloat() / (stop - start)).coerceIn(0f, 1f) else 0f
}

/** What is on now on a channel, and what comes after it. */
data class NowNext(val now: Programme?, val next: Programme?)

fun List<Programme>.nowNext(time: Long): NowNext {
    val index = indexOfFirst { it.isOn(time) }
    return if (index >= 0) NowNext(this[index], getOrNull(index + 1))
    else NowNext(null, firstOrNull { it.start > time })
}
