package com.lumera.app.ui.search

/**
 * Neon Tokyo OS: a search said or typed as a wish, not a title: "funny 90s films under two
 * hours", "scary series", "romantic comedies from the 80s". Read into genres, a decade, a longest
 * length and a kind, which the search then finds at TMDB (critic film round 21: Google TV takes
 * "funny 90s films" by voice; the box only matched titles). Every word has to be one of these or
 * a small word round them, so a title ("Dune", "Love Actually") is never taken for a wish.
 */
internal data class OsMood(
    /** TMDB's genre names, as [OS_MOOD_GENRES] keys them. */
    val genres: List<String>,
    /** "movie", "series" or null for both. */
    val type: String?,
    val fromYear: Int?,
    val toYear: Int?,
    val maxMinutes: Int?,
    /** What was understood, kind of story first: "Comedy", "1990s", "Under 2 h", "Films". */
    val words: List<String>
)

/** TMDB genre ids by name: (film id, series id); a series genre TMDB folds into another uses that. */
internal val OS_MOOD_GENRES: Map<String, Pair<Int, Int>> = mapOf(
    "Action" to (28 to 10759),
    "Adventure" to (12 to 10759),
    "Animation" to (16 to 16),
    "Comedy" to (35 to 35),
    "Crime" to (80 to 80),
    "Documentary" to (99 to 99),
    "Drama" to (18 to 18),
    "Family" to (10751 to 10751),
    "Fantasy" to (14 to 10765),
    "History" to (36 to 10768),
    "Horror" to (27 to 9648),
    "Music" to (10402 to 10402),
    "Mystery" to (9648 to 9648),
    "Romance" to (10749 to 18),
    "Science Fiction" to (878 to 10765),
    "Thriller" to (53 to 80),
    "War" to (10752 to 10768),
    "Western" to (37 to 37)
)

private val GENRE_WORDS: Map<String, String> = mapOf(
    "funny" to "Comedy", "comedy" to "Comedy", "comedies" to "Comedy", "hilarious" to "Comedy", "laugh" to "Comedy",
    "scary" to "Horror", "horror" to "Horror", "creepy" to "Horror", "spooky" to "Horror",
    "romantic" to "Romance", "romance" to "Romance", "romances" to "Romance", "love" to "Romance",
    "action" to "Action",
    "adventure" to "Adventure", "adventures" to "Adventure",
    "animated" to "Animation", "animation" to "Animation", "cartoon" to "Animation", "cartoons" to "Animation", "anime" to "Animation",
    "crime" to "Crime", "heist" to "Crime", "gangster" to "Crime",
    "documentary" to "Documentary", "documentaries" to "Documentary", "docs" to "Documentary",
    "drama" to "Drama", "dramas" to "Drama", "sad" to "Drama",
    "family" to "Family", "kids" to "Family",
    "fantasy" to "Fantasy",
    "historical" to "History", "history" to "History",
    "musical" to "Music", "musicals" to "Music",
    "mystery" to "Mystery", "mysteries" to "Mystery", "detective" to "Mystery",
    "scifi" to "Science Fiction", "space" to "Science Fiction",
    "thriller" to "Thriller", "thrillers" to "Thriller", "tense" to "Thriller",
    "war" to "War",
    "western" to "Western", "westerns" to "Western"
)

private val FILM_WORDS = setOf("film", "films", "movie", "movies")
private val SERIES_WORDS = setOf("series", "show", "shows", "tv")

private val DECADE_WORDS = mapOf(
    "sixties" to 1960, "seventies" to 1970, "eighties" to 1980, "nineties" to 1990,
    "noughties" to 2000, "aughts" to 2000, "twenties" to 2020
)

/** Small words round a wish: what may stand there without making it a title. */
private val FILLER = setOf(
    "a", "an", "the", "some", "something", "anything", "i", "im", "want", "wanna", "to", "watch", "see",
    "with", "for", "tonight", "good", "best", "great", "top", "me", "show", "find", "from", "in", "of",
    "and", "or", "that", "is", "are", "really", "very", "please", "like", "old", "classic", "classics",
    "new", "recent", "fun", "light", "lighthearted", "feel", "feelgood", "about", "set", "era"
)

private val NUMBER_WORDS = mapOf(
    "one" to 1, "an" to 1, "a" to 1, "two" to 2, "three" to 3, "ninety" to 90, "hundred" to 100
)

private val LENGTH_START = setOf("under", "less", "shorter", "max", "at")
private val LENGTH_ON = setOf(
    "than", "most", "an", "a", "one", "two", "three", "ninety", "hundred",
    "hours", "hour", "h", "minutes", "minute", "mins", "min"
)

/** Every word a wish knows, so a last word half typed ("fil") can be told from a title's. */
private val KNOWN_WORDS: Set<String> by lazy {
    GENRE_WORDS.keys + FILM_WORDS + SERIES_WORDS + FILLER + DECADE_WORDS.keys + setOf("short", "quick") +
        // (the first word of a length half typed, "unde": the wish fell to "Nothing found", critic film round 33)
        LENGTH_START
}

/**
 * [tokens] without a length begun at their end and not ended ("under", "under tw", "less than
 * 9"): whole ones were read before this ("under two hours"), so one still here is being typed.
 */
internal fun osUnfinishedLengthOff(tokens: List<String>): List<String> {
    val at = tokens.indexOfLast { it in LENGTH_START }
    if (at < 0) return tokens
    val rest = tokens.drop(at + 1)
    val unfinished = rest.size <= 3 && rest.all { w -> w.all(Char::isDigit) || LENGTH_ON.any { it.startsWith(w) } }
    return if (unfinished) tokens.take(at) else tokens
}

/** Words before a number that make it a length, not a decade ("under 90", "less than 90"). */
private val BARE_NUMBER_LEADS = setOf("under", "than", "most", "max", "least", "over", "about")

internal fun osMoodOf(query: String): OsMood? {
    var q = " " + query.lowercase()
        .replace("sci-fi", "scifi").replace("sci fi", "scifi").replace("science fiction", "scifi")
        .replace("feel-good", "feelgood").replace("feel good", "feelgood")
        .replace("light-hearted", "lighthearted")
        .replace(Regex("[^a-z0-9' ]"), " ") + " "
    q = q.replace(" show me ", " ").replace(" give me ", " ").replace(" find me ", " ")
    var maxMinutes: Int? = null
    var fromYear: Int? = null
    var toYear: Int? = null

    // "under two hours", "less than 90 minutes", "under 2 h", "short"
    Regex(""" (under|less than|shorter than|at most|max) (an?|one|two|three|ninety|hundred|\d+) ?(hours?|h|minutes?|mins?|min) """).find(q)?.let { m ->
        val n = m.groupValues[2].let { NUMBER_WORDS[it] ?: it.toIntOrNull() } ?: return@let
        val mins = if (m.groupValues[3].startsWith("h")) n * 60 else n
        if (mins in 30..300) {
            maxMinutes = mins
            q = q.replaceRange(m.range, " ")
        }
    }
    Regex(""" (short|quick) """).find(q)?.let { m ->
        if (maxMinutes == null) maxMinutes = 100
        q = q.replaceRange(m.range, " ")
    }
    // "90s", "1990s", "the 80's", "nineties", "2010s"
    Regex(""" (19|20)?(\d)0'?s """).find(q)?.let { m ->
        val digit = m.groupValues[2].toInt()
        val century = m.groupValues[1].ifEmpty { if (digit <= 2) "20" else "19" }
        val decade = (century + digit + "0").toInt()
        fromYear = decade; toYear = decade + 9
        q = q.replaceRange(m.range, " ")
    }
    if (fromYear == null) DECADE_WORDS.entries.firstOrNull { q.contains(" ${it.key} ") }?.let { (w, decade) ->
        fromYear = decade; toYear = decade + 9
        q = q.replaceFirst(" $w ", " ")
    }
    // "funny 90", "comedy 1980": a bare decade, read as soon as it is typed, not once its "s" is
    // (critic film round 50: "funny 90" made Funny Games, a crime film, the top result); never a
    // length's number being typed ("under 90")
    if (fromYear == null) Regex(""" (19[0-9]0|20[0-2]0|[5-9]0|00) """).findAll(q).firstOrNull { m ->
        q.substring(0, m.range.first).trimEnd().substringAfterLast(' ') !in BARE_NUMBER_LEADS
    }?.let { m ->
        val n = m.groupValues[1]
        val decade = when {
            n.length == 4 -> n.toInt()
            n == "00" -> 2000
            else -> 1900 + n.toInt()
        }
        fromYear = decade; toYear = decade + 9
        q = q.replaceRange(m.range, " ")
    }

    // A wish read as it is typed (critic film round 30: "funny 90s films under" found nothing
    // until "two hours" was typed too): a length begun at its end and not yet ended is left out
    // until it is whole, and so is a last word half typed, while what is read says two things
    var tokens = osUnfinishedLengthOff(q.split(' ').filter { it.isNotEmpty() })
    // "funny 9": the 1990s being typed, read from its first digit, as the rest of a wish is read
    // while it is typed (critic film round 51: until the "0" came Funny Games, a crime film, stood
    // as the top result)
    val digit = tokens.lastOrNull()?.singleOrNull()
    if (fromYear == null && !query.endsWith(" ") && digit != null && digit in '5'..'9' &&
        tokens.size >= 2 && tokens[tokens.size - 2] !in BARE_NUMBER_LEADS
    ) {
        fromYear = 1900 + (digit - '0') * 10; toYear = 1900 + (digit - '0') * 10 + 9
        tokens = tokens.dropLast(1)
    }
    var partial = false
    val last = tokens.lastOrNull()
    if (last != null && !query.endsWith(" ") && last !in KNOWN_WORDS && KNOWN_WORDS.any { it.length > last.length && it.startsWith(last) }) {
        tokens = tokens.dropLast(1)
        partial = true
    }
    val genres = LinkedHashSet<String>()
    var type: String? = null
    for (token in tokens) {
        val genre = GENRE_WORDS[token]
        when {
            genre != null -> genres.add(genre)
            token in FILM_WORDS -> if (type == null) type = "movie"
            token in SERIES_WORDS -> if (type == null) type = "series"
            token in FILLER -> Unit
            else -> return null // a word that is no wish: a title, a name
        }
    }
    // A wish says at least what kind of story, or a decade or a length with films or series
    if (genres.isEmpty() && !((fromYear != null || maxMinutes != null) && type != null)) return null
    if (partial && genres.size.coerceAtMost(2) + listOfNotNull(fromYear, type, maxMinutes).size < 2) return null
    val picked = genres.toList().take(2)
    return OsMood(
        genres = picked,
        type = type,
        fromYear = fromYear,
        toYear = toYear,
        maxMinutes = maxMinutes,
        words = picked.map(::osGenreWord) +
            listOfNotNull(
                fromYear?.let { "${it}s" },
                maxMinutes?.let(::osLengthWord),
                when (type) { "movie" -> "Films"; "series" -> "Series"; else -> null }
            )
    )
}

/** "Under 2 h", "Under 90 min", "Under 2 h 30 min" (minutes alone up to two hours, as it is said). */
internal fun osLengthWord(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return "Under " + when {
        m == 0 && h > 0 -> "$h h"
        minutes < 120 -> "$minutes min"
        else -> "$h h $m min"
    }
}

/** A genre as the wish's head says it: "Sci-fi" for TMDB's "Science Fiction". */
internal fun osGenreWord(genre: String): String = if (genre == "Science Fiction") "Sci-fi" else genre

/**
 * The wish with some of what was understood left out ("Comedy · 1990s · Under 2 h · Films" less
 * "1990s"), as OK on one of the head's chips asks; never with nothing left.
 */
internal fun OsMood.without(dropped: Set<String>): OsMood {
    val left = words.filter { it !in dropped }
    if (dropped.isEmpty() || left.isEmpty()) return this
    val decade = fromYear?.let { "${it}s" }
    val length = maxMinutes?.let(::osLengthWord)
    val kind = when (type) { "movie" -> "Films"; "series" -> "Series"; else -> null }
    val dropDecade = decade != null && decade in dropped
    return OsMood(
        genres = genres.filter { osGenreWord(it) !in dropped },
        type = if (kind != null && kind in dropped) null else type,
        fromYear = if (dropDecade) null else fromYear,
        toYear = if (dropDecade) null else toYear,
        maxMinutes = if (length != null && length in dropped) null else maxMinutes,
        words = left
    )
}


/** The chip of a word stamped on one's tickets: "Stamped Beautiful". */
internal const val OS_STAMPED = "Stamped "

/**
 * What the titles under a wish's chips are, said as a sentence: "Comedy films from the 1990s,
 * under 2 h, best known first" (critic film round 26: the posters stood under the chips with no
 * line saying what they were). Built from the chips' own words, so it follows what is left out.
 */
internal fun osWishLine(words: List<String>): String {
    // (the word on one's own tickets is no genre: "Stamped Beautiful films and series" stood there)
    words.firstOrNull { it.startsWith(OS_STAMPED) }?.let { return "What you called ${it.removePrefix(OS_STAMPED)}" }
    val kind = when {
        "Films" in words -> "films"
        "Series" in words -> "series"
        else -> "films and series"
    }
    val genres = words.filter { w -> w != "Films" && w != "Series" && !w.startsWith("Under ") && !Regex("^\\d{4}s$").matches(w) }
    val decade = words.firstOrNull { Regex("^\\d{4}s$").matches(it) }
    val length = words.firstOrNull { it.startsWith("Under ") }
    val head = when (genres.size) {
        0 -> kind.replaceFirstChar { it.uppercase() }
        1 -> "${genres[0]} $kind"
        else -> genres.dropLast(1).joinToString(", ") + " and " + genres.last().lowercase() + " $kind"
    }
    return buildString {
        append(head)
        if (decade != null) append(" from the $decade")
        if (length != null) append(", ").append(length.replaceFirstChar { it.lowercase() })
        append(", best known first")
    }
}

/**
 * A two-line caption's name broken after its colon when both halves fit a line ([fits] letters):
 * "Dune:" over "Part Three"; a long half keeps the plain wrap ("Spider-Man: Across" / "the
 * Spider-Verse"), and so does a name that fits one line.
 */
internal fun osCaptionBreak(name: String, fits: Int = 14): String {
    val at = name.indexOf(": ")
    // ("Dune: Part Two", 14 letters, already wrapped in a cell: shorter ones keep one line)
    if (at < 0 || name.length < fits) return name
    val head = name.substring(0, at + 1)
    val tail = name.substring(at + 2)
    return if (head.length <= fits && tail.length <= fits) "$head\n$tail" else name
}

/**
 * A two-line caption too long for its cell, cut in its middle rather than at its end, so the words
 * that tell titles apart stay: line one as it was laid out ([head]), then the dots and the last
 * words of the rest that fit [cap] letters: "Home Alone 2:" over "… New York", not "Lost in N…".
 * Null (the plain end cut then) when the rest is one word, or its end that fits is too short to
 * say anything ("… Back" for "The Empire Strikes Back").
 */
// (the end cut fell on exactly the words that told the titles apart, "Back to the Future Par…",
// "Spider-Man: Brand Ne…", critic film round 38)
// (never cutting out a word that was typed: "The '90s … and Loud" for "funny 90" took away
// "Funny", the word that found it, critic film round 39; [typed] is the search as typed)
internal fun osMiddleCut(head: String, rest: String, cap: Int, typed: String = ""): String? {
    val words = rest.split(' ', '\n').filter { it.isNotBlank() }
    if (words.size < 2 || cap < 4) return null
    fun from(i: Int) = words.subList(i, words.size).joinToString(" ")
    var tailFrom = words.size
    while (tailFrom > 1 && from(tailFrom - 1).length + 2 <= cap) tailFrom--
    if (tailFrom == words.size) return null
    val tail = from(tailFrom)
    if (tail.length * 2 < cap) return null
    val asked = typed.lowercase().split(' ', ',').map { it.trim('\'', '"') }.filter { it.length >= 2 }
    fun bare(w: String) = w.lowercase().trim(',', '.', ':', ';', '!', '?', '\'', '"', '(', ')')
    if (asked.isNotEmpty() && words.subList(0, tailFrom).any { w -> asked.any { a -> bare(w).startsWith(a) || (bare(w).length >= 3 && a.startsWith(bare(w))) } }) return null
    return if (head.isBlank()) "\u2026 $tail" else "${head.trimEnd()}\n\u2026 $tail"
}
