package com.lumera.app.data.subtitle

import com.lumera.app.domain.AddonSubtitle

/**
 * Neon Tokyo OS: which addon subtitles the player offers. Swedish and English always, the best
 * of each first (OpenSubtitles lists them most downloaded first, and its own list comes before the
 * other addons'), a few of each so the list stays short. Other languages are left out.
 */
object SubtitlePicker {
    const val OPEN_SUBTITLES_URL = "https://opensubtitles-v3.strem.io"
    const val OPEN_SUBTITLES_NAME = "OpenSubtitles"
    const val PER_LANGUAGE = 3

    /** "sv", "en" or null, from the codes addons send ("swe", "sv-SE", "English", "en_US" ...). */
    fun baseLanguage(raw: String?): String? {
        val code = raw?.trim()?.lowercase()?.replace('_', '-')?.takeIf { it.isNotEmpty() } ?: return null
        val head = code.substringBefore('-')
        return when (head) {
            "sv", "swe", "sve", "swedish", "svenska" -> "sv"
            "en", "eng", "english" -> "en"
            else -> null
        }
    }

    fun isOpenSubtitlesAddon(transportUrl: String): Boolean =
        transportUrl.contains("opensubtitles", ignoreCase = true)

    /**
     * Swedish first, then English, at most [perLanguage] each. Within a language OpenSubtitles comes
     * first and every addon keeps its own best-first order. One file never shows twice.
     */
    fun pick(subtitles: List<AddonSubtitle>, perLanguage: Int = PER_LANGUAGE): List<AddonSubtitle> {
        val unique = subtitles.distinctBy { it.url.lowercase() }
        fun of(lang: String) = unique
            .filter { baseLanguage(it.lang) == lang }
            .sortedBy { if (it.addonName.contains("opensubtitles", ignoreCase = true)) 0 else 1 }
            .take(perLanguage)
            .map { it.copy(lang = lang) }
        val ours = of("sv") + of("en")
        if (ours.isNotEmpty()) return ours
        // None in Swedish or English: rather than nothing, the best file of each of the languages
        // offered most (up to [OTHER_LANGUAGES]), so a film with only Spanish and French ones still has
        // words to read (critic film round 18: "None…" was a dead end)
        return unique
            .filter { !it.lang.isNullOrBlank() }
            .groupBy { it.lang!!.trim().lowercase().replace('_', '-').substringBefore('-') }
            .entries
            .sortedByDescending { it.value.size }
            .take(OTHER_LANGUAGES)
            .map { (_, subs) -> subs.minBy { if (it.addonName.contains("opensubtitles", ignoreCase = true)) 0 else 1 } }
    }

    /** How many other languages [pick] offers when there are none in Swedish or English. */
    const val OTHER_LANGUAGES = 4
}
