package com.lumera.app.youtube

/**
 * Whether two titles name one song in different takes (official video, audio, live, remaster),
 * used to keep Up next and the end of a song from playing the same song again. Plain words only,
 * so it is tested on the JVM (SongMatchTest).
 */
internal object SongMatch {
    /** Words every upload of a song carries, left out when two titles are compared for the same song. */
    private val SAME_SONG_STOP = setOf(
        "official", "video", "music", "audio", "lyric", "lyrics", "visualizer", "visualiser", "hd", "4k", "hq",
        "remaster", "remastered", "live", "mv", "ft", "feat", "the", "version", "clip", "performance"
    )
    // (numbers kept, one digit too: "Part 1" and "Part 2" lost theirs and read as one; function critic round 33)
    // (sizes, rates and lengths taken out first, "1080p", "60fps", "8D", "432Hz", "1 hour", which
    // split real takes; numbers glued to letters, "EP10", "S01E02", "Part2", read apart, and leading
    // zeros dropped: function critic round 34)
    private val NOISE_NUMBER = Regex("(?i)(?<![\\p{L}\\p{N}])\\d+\\s*(p|fps|k|d|hz|khz|kbps|bit|bits|hours?|hrs?|h|mins?|minutes?)(?![\\p{L}\\p{N}])")
    private val LETTER_DIGIT = Regex("(?<=\\p{L})(?=\\p{N})|(?<=\\p{N})(?=\\p{L})")
    // (file and codec names, "MP3", "x264", "H.265", and a year written short, "'86", taken out too:
    // their digits read as episode numbers; function critic round 35)
    private val CODEC = Regex("(?i)(?<![\\p{L}\\p{N}])(mp3|mp4|m4a|x264|x265|h\\.?264|h\\.?265|av1|aac)(?![\\p{L}\\p{N}])")
    private val SHORT_YEAR = Regex("['\u2019]\\d\\d(?!\\d)")
    /** A title's words in order, lowercase, numbers without leading zeros. */
    internal fun titleTokens(t: String) = t.lowercase().replace(CODEC, " ").replace(SHORT_YEAR, " ").replace(NOISE_NUMBER, " ").replace(LETTER_DIGIT, " ")
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length > 1 || (it.isNotEmpty() && it[0].isDigit()) }
        .map { if (it[0].isDigit()) it.trimStart('0').ifEmpty { "0" } else it }
    internal fun titleWords(t: String) = titleTokens(t).toSet()
    private val YEAR = Regex("(19|20)\\d\\d")

    /**
     * Neon Tokyo OS: whether [otherTitle] is the song or video titled [title] (by [channels]) in another
     * take: their titles' own words compared, without the channel's name and the words every upload
     * of a song carries. The same when 60 % or more of the larger core is shared, or when the first
     * one's whole core, two words or more, stands inside the other's ("Glass Tide (Live at the Hall)").
     */
    fun same(title: String, channels: List<String>, otherTitle: String): Boolean {
        val own = channels.flatMap { titleWords(it) }.toSet() + SAME_SONG_STOP
        // (a year written short is no episode number, but two different ones are two different
        // songs, "Summer of '69" and "'89"; and a title that is only one, "'39", is that word:
        // function critic round 36 found it emptied and never matched)
        val ya = shortYears(title)
        val yb = shortYears(otherTitle)
        // (none shared, that is: a live take adding the year it was played, "(Live '85)", is still
        // the song; function critic round 37)
        if (ya.isNotEmpty() && yb.isNotEmpty() && (ya intersect yb).isEmpty()) return false
        val core = titleWords(title) - own
        val a = core.ifEmpty { ya.map { "yr$it" }.toSet() }
        if (a.isEmpty()) return false
        val b = (titleWords(otherTitle) - own).let { if (core.isEmpty()) it + yb.map { y -> "yr$y" } else it }
        if (b.isEmpty()) return false
        // (a number one has and the other lacks, other than a year, is another part, episode or
        // day of a series, never the same song: function critic round 33 found YouTube's next
        // episode moved to the end of Up next)
        // (in their order: "S02E01" is not "S01E02"; function critic round 35)
        val na = titleTokens(title).filter { it[0].isDigit() && !YEAR.matches(it) && it !in own }.distinct()
        val nb = titleTokens(otherTitle).filter { it[0].isDigit() && !YEAR.matches(it) && it !in own }.distinct()
        if (na != nb) return false
        val shared = (a intersect b).size
        if (core.isEmpty()) return shared == a.size
        return shared >= 0.6f * maxOf(a.size, b.size) || (a.size >= 2 && shared == a.size)
    }

    /** The years a title writes short ("'86"), as their two digits. */
    private fun shortYears(t: String) = SHORT_YEAR.findAll(t).map { it.value.takeLast(2) }.toSet()
}
