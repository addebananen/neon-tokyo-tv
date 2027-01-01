package com.lumera.app.ui.search

import java.time.DayOfWeek
import java.time.ZonedDateTime

/** One wish the search has ready before a letter is typed: how it is said, and the search it is. */
internal data class OsTonightWish(val said: String, val query: String)

/** Neon Tokyo OS: a search by one's own word for a film: "the ones I called beautiful" ([com.lumera.app.ui.watchlist.OsStamps]). */
internal object OsCalled {
    private val SAID = Regex("^\\s*(?:show me |find )?(?:the |all )?(?:ones|films|movies|series|everything|what) (?:that )?(?:i|we|you) (?:called|said was|said were|stamped)\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)

    /** When each of the titles last asked for so was seen, "15 Dec", by id: under its poster in place of a year the tickets don't know. */
    @Volatile var days: Map<String, String> = emptyMap()

    /**
     * "Seen 16 Dec" under a poster, from the ticket's own words for the day ([said]). The year only once
     * the day alone could be another year's, and then without the day: "Seen 16 Dec 2026" ended in dots.
     */
    fun seen(said: String, at: Long, now: Long): String = "Seen " + when {
        said in listOf("Today", "Yesterday", "Earlier tonight", "Last night") -> said.replaceFirstChar { it.lowercaseChar() }
        !said.matches(Regex(".* \\d{4}")) -> said
        now - at < 330L * 24 * 60 * 60_000L -> said.substringBeforeLast(' ')
        else -> "in " + said.substringAfterLast(' ')
    }

    fun query(word: String): String = "the ones I called ${word.lowercase()}"

    /** The stamp's word [query] asks for, null when it asks for something else. */
    fun of(query: String): String? = SAID.find(query)?.groupValues?.get(1)?.let { w -> com.lumera.app.ui.watchlist.OsStamps.WORDS.firstOrNull { it.equals(w, ignoreCase = true) } }

    /** Of [stamps] (the word on each title) the one to offer: on three titles or more, and a good one. */
    fun offered(stamps: Collection<String>): String? =
        stamps.filter { it in com.lumera.app.ui.watchlist.OsStamps.WORDS.take(6) }.groupingBy { it }.eachCount().filter { it.value >= 3 }.maxByOrNull { it.value }?.key
}

/**
 * Neon Tokyo OS: the search opens on the evening it is and on who sits there: "Thursday night", then
 * a film that is over by bedtime, what this profile watches most, something the day asks for and a
 * decade to go back to. Each is a wish the search already understands ([osMoodOf]), so OK on one
 * writes it in the field, where it can be changed.
 */
internal object OsTonight {
    /** "Thursday night", as one says it: the small hours belong to the evening before. */
    fun head(now: ZonedDateTime): String {
        // (the evenings with a name of their own: the last of the year was "Thursday night", critic film
        // round 70)
        eve(now)?.let { return it }
        // (and the year's first day, which said only "Friday morning", critic film round 71)
        if (firstDay(now)) return "New Year\u2019s Day"
        val day = (if (now.hour < 5) now.minusDays(1) else now).dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
        return day + when (now.hour) {
            in 5..11 -> " morning"
            in 12..16 -> " afternoon"
            in 17..20 -> " evening"
            else -> " night"
        }
    }

    private fun firstDay(now: ZonedDateTime): Boolean = now.dayOfYear == 1 && now.hour in 5..23

    /** The two evenings a year that are called something else than their day; the night after midnight is still theirs. */
    internal fun eve(now: ZonedDateTime): String? {
        val of = if (now.hour < 5) now.minusDays(1) else now
        if (now.hour in 5..11 || of.monthValue != 12) return null
        return when (of.dayOfMonth) { 24 -> "Christmas Eve"; 31 -> "New Year\u2019s Eve"; else -> null }
    }

    /** [favourites]: the genres the profile watches most, as [com.lumera.app.domain.SmartHome] names them. */
    // ([called]: the word most often stamped on this profile's tickets, once it is on three: what one
    // has said oneself comes back as a wish, critic film round 70)
    fun wishes(now: ZonedDateTime, favourites: List<String>, called: String? = null): List<OsTonightWish> = buildList {
        overBy(now)?.let { add(it) }
        called?.let { add(OsTonightWish("You called it $it", OsCalled.query(it))) }
        val taken = HashSet<String>()
        favourites.firstNotNullOfOrNull { g -> SAID[g]?.let { g to it } }?.let { (g, w) ->
            taken += g
            add(OsTonightWish("Your kind of ${w.first}", w.second))
        }
        val (genre, wish) = when {
            firstDay(now) && now.hour < 22 -> "Comedy" to OsTonightWish("Start the year laughing", "funny films")
            now.hour >= 22 || now.hour < 5 -> "Horror" to OsTonightWish("Something scary", "scary films")
            now.dayOfWeek == DayOfWeek.SUNDAY -> "Family" to OsTonightWish("For the whole sofa", "family films")
            now.dayOfWeek == DayOfWeek.FRIDAY || now.dayOfWeek == DayOfWeek.SATURDAY -> "Thriller" to OsTonightWish("Edge of your seat", "tense thrillers")
            else -> "Comedy" to OsTonightWish("Need a laugh", "funny films")
        }
        if (genre !in taken) add(wish) else add(OsTonightWish("Need a laugh", "funny films").takeIf { genre != "Comedy" } ?: OsTonightWish("Edge of your seat", "tense thrillers"))
        // (a different decade each day, the neon ones most often)
        val decade = listOf("80s", "90s", "80s", "70s", "90s", "80s", "60s")[(now.dayOfYear % 7)]
        add(OsTonightWish("The $decade", "$decade films"))
    }

    /**
     * A film that is over by bedtime, half past eleven before a working day and one o'clock before a
     * free one: only while that leaves room for one, and not for nearly any.
     */
    private fun overBy(now: ZonedDateTime): OsTonightWish? {
        if (now.hour !in 18..23) return null
        // (everyone looks up at twelve that night)
        if (now.monthValue == 12 && now.dayOfMonth == 31) {
            val before = (23 * 60 + 50 - now.hour * 60 - now.minute) / 10 * 10
            return if (before in 80..170) OsTonightWish("By midnight", "films under $before minutes") else null
        }
        val free = now.dayOfWeek == DayOfWeek.FRIDAY || now.dayOfWeek == DayOfWeek.SATURDAY
        val bed = if (free) now.toLocalDate().plusDays(1).atTime(1, 0) else now.toLocalDate().atTime(23, 30)
        val left = java.time.Duration.between(now.toLocalDateTime(), bed).toMinutes().toInt()
        val most = left / 10 * 10
        if (most !in 80..170) return null
        return OsTonightWish("Over by ${if (free) "01:00" else "23:30"}", "films under $most minutes")
    }

    private val SAID = mapOf(
        "Action" to ("action" to "action films"), "Adventure" to ("adventure" to "adventure films"),
        "Animation" to ("animation" to "animated films"), "Comedy" to ("comedy" to "funny films"),
        "Crime" to ("crime" to "crime films"), "Documentary" to ("documentary" to "documentaries"),
        "Drama" to ("drama" to "drama films"), "Family" to ("family film" to "family films"),
        "Fantasy" to ("fantasy" to "fantasy films"), "History" to ("history" to "historical films"),
        "Horror" to ("horror" to "scary films"), "Mystery" to ("mystery" to "mystery films"),
        "Romance" to ("romance" to "romantic films"), "Sci-Fi" to ("sci-fi" to "sci-fi films"),
        "Thriller" to ("thriller" to "tense thrillers"), "War" to ("war film" to "war films"), "Western" to ("western" to "westerns")
    )
}
