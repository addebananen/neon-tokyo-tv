package com.lumera.app.data.tmdb

/**
 * A streaming service by the name its own app wears, from TMDB's (JustWatch's) wording: "Disney
 * Plus" is "Disney+", "Netflix basic with Ads" and "Netflix Kids" are Netflix, "Amazon Prime
 * Video" is "Prime Video". A plan of a service is the service, so the list names each once.
 */
internal fun osServiceName(name: String): String {
    val n = name.trim()
        .replace(Regex("""\s+(basic|standard|premium)?\s*with ads$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+(Kids|Amazon Channel|Apple TV Channel|Roku Premium Channel)$""", RegexOption.IGNORE_CASE), "")
        .trim()
    return when {
        n.equals("Amazon Prime Video", true) || n.equals("Amazon Video", true) -> "Prime Video"
        n.endsWith(" Plus", true) -> n.dropLast(5) + "+"
        else -> n
    }
}
