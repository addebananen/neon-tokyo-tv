package com.lumera.app.livetv

/**
 * Neon Tokyo OS: a channel's name as one says it. Providers write the country first ("SE: TV4 HD",
 * "[SE] TV4", "SWE | TV4"), and in a narrow column that was what one read, a guide of "SE: Channel …"
 * (whole-OS critic rounds 63 and 64). The country goes from every name; the box's own is not said at
 * all, another's stands beside the name as a small tag, as it tells two channels of one name apart,
 * except in a list that holds only that country.
 */
internal object OsChannelNames {
    private val codes: Map<String, String> = mapOf(
        "SE" to "SE", "SWE" to "SE", "NO" to "NO", "NOR" to "NO", "DK" to "DK", "DEN" to "DK", "DNK" to "DK", "FI" to "FI", "FIN" to "FI",
        "UK" to "GB", "GB" to "GB", "US" to "US", "USA" to "US", "CA" to "CA", "IE" to "IE", "AU" to "AU", "DE" to "DE", "GER" to "DE", "AT" to "AT", "CH" to "CH",
        "FR" to "FR", "FRA" to "FR", "BE" to "BE", "NL" to "NL", "ES" to "ES", "ESP" to "ES", "PT" to "PT", "IT" to "IT", "ITA" to "IT", "PL" to "PL",
        "TR" to "TR", "GR" to "GR", "RO" to "RO", "HU" to "HU", "CZ" to "CZ", "SK" to "SK", "BG" to "BG", "RS" to "RS", "HR" to "HR", "BA" to "BA", "AL" to "AL",
        "RU" to "RU", "UA" to "UA", "IS" to "IS", "BR" to "BR", "MX" to "MX", "IN" to "IN", "AR" to "AR", "JP" to "JP", "KR" to "KR"
    )

    /** The country [name] starts with and where its own words begin; null with none. (No Regex: lists of tens of thousands.) */
    fun lead(name: String): Pair<String, Int>? {
        var i = 0
        while (i < name.length && (name[i] == ' ' || name[i] == '[' || name[i] == '|' || name[i] == '(')) i++
        val from = i
        while (i < name.length && i - from < 4 && name[i] in 'A'..'Z') i++
        if (i - from !in 2..3) return null
        val country = codes[name.substring(from, i)] ?: return null
        val opened = from > 0 && name.substring(0, from).any { it != ' ' }
        // (then a mark that sets it off: "SE: ", "SE | ", "SE - ", "[SE] "; "US Open" is a name)
        var marked = false
        while (i < name.length) {
            val c = name[i]
            if (c == ':' || c == '|' || c == ']' || c == ')' || c == '\u2022' || c == '\u25CF') marked = true
            else if ((c == '-' || c == '\u2013') && i + 1 < name.length && name[i + 1] == ' ') marked = true
            else if (c != ' ') break
            i++
        }
        return if ((marked || opened) && i < name.length) country to i else null
    }

    /** [name] without the country it starts with. */
    fun plain(name: String): String = lead(name)?.let { name.substring(it.second) } ?: name

    /** The box's own country, by its clock where the language says another (an English box in Sweden). */
    fun home(zone: String = java.util.TimeZone.getDefault().id, locale: String = java.util.Locale.getDefault().country): String = when (zone) {
        "Europe/Stockholm" -> "SE"; "Europe/Oslo" -> "NO"; "Europe/Copenhagen" -> "DK"; "Europe/Helsinki" -> "FI"; "Europe/London" -> "GB"
        "Europe/Berlin" -> "DE"; "Europe/Paris" -> "FR"; "Europe/Madrid" -> "ES"; "Europe/Rome" -> "IT"; "Europe/Amsterdam" -> "NL"; "Europe/Warsaw" -> "PL"
        else -> locale.uppercase()
    }

    /** [channels] with their names said plainly, those of another country than [home] with it beside the name. */
    fun atHome(channels: List<IptvChannel>, home: String = home()): List<IptvChannel> =
        channels.map { c -> lead(c.name)?.let { (country, at) -> c.copy(name = c.name.substring(at), country = country.takeIf { it != home }) } ?: c }

    /** Every channel here that names a country names the same one, and most do: the list itself says it. */
    fun oneCountry(channels: List<IptvChannel>): Boolean {
        if (channels.isEmpty()) return false
        var only: String? = null
        var named = 0
        for (c in channels) {
            val at = c.country ?: lead(c.name)?.first ?: continue
            if (only != null && at != only) return false
            only = at
            named++
        }
        return named * 2 > channels.size
    }
}
