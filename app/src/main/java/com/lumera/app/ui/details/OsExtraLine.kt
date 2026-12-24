package com.lumera.app.ui.details

/**
 * Neon Tokyo OS: a trailer card's grey second line, what it is and when it came out:
 * "Trailer  ·  Feb 2024", "Behind the scenes  ·  Mar 2024", or the kind alone with no date
 * (critic film round 18: the cards gave no kind or age, and their names alone repeated the still's
 * own title).
 */
internal fun osExtraLine(type: String, publishedAt: String?): String {
    val kind = type.trim().lowercase().replaceFirstChar { it.uppercase() }.ifEmpty { "Video" }
    val month = publishedAt?.trim()?.takeIf { it.length >= 7 && it[4] == '-' }?.let { d ->
        val year = d.substring(0, 4).toIntOrNull()
        val m = d.substring(5, 7).toIntOrNull()
        if (year == null || m == null || m !in 1..12) null else "${MONTHS[m - 1]} $year"
    }
    return if (month == null) kind else "$kind  ·  $month"
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** A trailer card's kind set in type, "TRAILER 2" from "Official Trailer 2", "TEASER", "CLIP". */
internal fun osExtraKind(type: String, name: String): String {
    val kind = type.trim().ifBlank { "Video" }
    val n = Regex("\\b(\\d{1,2})\\b").find(name)?.groupValues?.get(1)
    return (if (n != null && name.contains(kind, ignoreCase = true)) "$kind $n" else kind).uppercase()
}
