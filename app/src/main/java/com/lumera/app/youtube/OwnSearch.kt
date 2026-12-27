package com.lumera.app.youtube

import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions
import java.text.Normalizer

/**
 * Neon Tokyo OS: the search remembers what was watched and heard on this TV. Before a letter is
 * typed it shows the latest of both, and what one is looking for again comes before what YouTube
 * finds, with when it was: "that one about the lighthouse, last Tuesday" (gap critic, 25 Dec: a
 * video half remembered had to be found among all of YouTube).
 */
internal object OwnSearch {
    /** Enough to tell a word by. */
    private const val LEAST = 3
    private const val ROW = 12

    private val MARKS = Regex("\\p{Mn}+")
    private val GAPS = Regex("[^\\p{L}\\p{N}]+")

    private fun enough(ask: String) = ask.length >= LEAST || (ask.length == 2 && ask.all { it.code >= 0x2E80 })

    /** [t] as it is compared: small letters, their marks off, words with one gap between. */
    internal fun plain(t: String): String = GAPS.replace(MARKS.replace(Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD), ""), " ").trim()

    /**
     * How well [q] finds something called [title] by [by]: 0 not at all (each word typed must begin
     * a word of either), 3 when the title begins with it all, 2 when the title holds it as typed.
     */
    internal fun finds(q: String, title: String, by: String, loose: Boolean = false): Int {
        val ask = plain(q)
        if (!enough(ask)) return 0
        val t = " " + plain(title)
        val whole = t + " " + plain(by)
        // (Japanese and Chinese run their words together: found anywhere in them)
        val gap = if (ask.any { it.code >= 0x2E80 }) "" else " "
        if (ask.split(' ').any { gap + it !in whole }) return if (loose && gap.isNotEmpty() && nearly(ask, whole)) 1 else 0
        return if (t.startsWith(" $ask")) 3 else if (gap + ask in t) 2 else 1
    }

    /** Long enough that one letter wrong is still that word. */
    private const val SURE = 5

    /**
     * Every word typed is there, some of them with one letter wrong or inside a longer word: "ligthouse"
     * and "house" find the lighthouse (function critic round 45: a slip on the remote's keyboard found
     * nothing). Short words stay exact.
     */
    private fun nearly(ask: String, whole: String): Boolean {
        val words = whole.split(' ').filter { it.isNotEmpty() }
        return ask.split(' ').all { w -> words.any { it.startsWith(w) || (w.length >= SURE && (w in it || slip(w, it) || slip(w, it.take(w.length)))) } }
    }

    /** Whether [a] is [b] but for one letter wrong, missing, or too many, or two that changed places. */
    internal fun slip(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        if (i == a.length || i == b.length) return true
        val x = a.substring(i); val y = b.substring(i)
        return x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1) ||
            (x.length >= 2 && y.length >= 2 && x[0] == y[1] && x[1] == y[0] && x.drop(2) == y.drop(2))
    }

    /**
     * Which of [names] (channels among the first hits, in their order) is the one [q] names: by its
     * very name, else with one letter wrong (-1: none). A slip on the keys lost the channel its place
     * at the top (critic of finding something to watch, 27 Dec).
     */
    internal fun named(q: String, names: List<String>, near: Int = names.size): Int {
        val ask = plain(q).replace(" ", "")
        if (ask.length < 3) return -1
        val all = names.map { plain(it).replace(" ", "") }
        return all.indexOf(ask).takeIf { it >= 0 } ?: if (ask.length < SURE) -1 else all.take(near).indexOfFirst { it.length >= SURE && slip(ask, it) }
    }

    private class Kept(val video: YtVideo, val at: Long, val word: String, val account: Boolean = false)

    /**
     * Signed in, what the account has: its history, Watch later, likes and playlists, as the Library
     * last read them, and the playlists by their names (critics, round 47: a film saved on the phone
     * was found among all of YouTube, not first).
     */
    private fun theirs(music: Boolean): List<Kept> = YtLists.library().flatMap { r ->
        val word = when {
            r.list == YtLists.HISTORY -> "Watched before"
            r.list == YtLists.LATER -> "In Watch later"
            r.list == YtLists.LIKES -> "Liked"
            r.list != null -> "In ${r.title.take(32)}"
            r.items.all { it.kind == YtVideo.Kind.Playlist } -> "Playlist"
            else -> return@flatMap emptyList<Kept>()
        }
        r.items.filter { (it.playable || it.kind == YtVideo.Kind.Playlist) && (!music || HomeRows.looksLikeMusic(it)) }.map { Kept(it, 0L, word, account = true) }
    }

    private val SAID = Regex("^(?:(?:Watched|Heard|Played) (?:here|today|yesterday|before|[A-Z]|\\d)|(?:Liked|In Watch later)(?: \u00B7|$))")

    /**
     * [v] without what a card of these says under its name ("Watched Tuesday \u00B7 Harbour Days"),
     * for it to be kept: kept so, last week's word stood on it for good. [was]: as it was kept before.
     */
    internal fun bare(v: YtVideo, was: YtVideo?): YtVideo =
        if (!SAID.containsMatchIn(v.subtitle)) v else v.copy(subtitle = was?.subtitle?.takeUnless { SAID.containsMatchIn(it) }.orEmpty())

    /** Whether a card's own line already says that it was watched. */
    internal fun saysWatched(v: YtVideo): Boolean = v.subtitle.startsWith("Watched ") && SAID.containsMatchIn(v.subtitle)

    /** The history's cards, each with the day it was watched (critic of finding something to watch, 26 Dec: they never said when). */
    fun dated(items: List<YtVideo>): List<YtVideo> = items.map { v -> LocalResume.whenSeen(v.id).takeIf { it > 0L }?.let { Kept(v, it, "Watched").card() } ?: v }

    /**
     * What of this TV's own the search's filter [bits] lets through (null: nothing here can be told
     * apart by it): a length is known here, but not when it was put up, nor whether it streams now.
     */
    internal fun passes(bits: Int): ((YtVideo) -> Boolean)? {
        if (bits == 0 || bits == -1) return { true }
        val no = SearchOptions.TYPE_CHANNEL or SearchOptions.FEATURE_LIVE or SearchOptions.FEATURE_4K or SearchOptions.FEATURE_HDR or
            SearchOptions.UPLOAD_DATE_LAST_HOUR or SearchOptions.UPLOAD_DATE_TODAY or SearchOptions.UPLOAD_DATE_THIS_WEEK or SearchOptions.UPLOAD_DATE_THIS_MONTH or SearchOptions.UPLOAD_DATE_THIS_YEAR
        if (bits < 0 || bits and no != 0) return null
        val min = 60_000L
        return { v ->
            (bits and SearchOptions.TYPE_PLAYLIST == 0 || v.kind == YtVideo.Kind.Playlist) && (bits and SearchOptions.TYPE_VIDEO == 0 || v.kind == YtVideo.Kind.Video) &&
                (bits and SearchOptions.DURATION_UNDER_4 == 0 || v.durationMs in 1 until 4 * min) && (bits and SearchOptions.DURATION_BETWEEN_4_20 == 0 || v.durationMs in 4 * min..20 * min) &&
                (bits and SearchOptions.DURATION_OVER_20 == 0 || v.durationMs > 20 * min)
        }
    }

    private fun watched(): List<Kept> = LocalResume.history(200).map { Kept(it, LocalResume.whenSeen(it.id), "Watched") }

    private fun heard(): List<Kept> {
        val lately = MusicListens.all().map { Kept(it, MusicListens.whenHeard(it.id), "Heard") }
        // (and all the diary knows, a year of evenings: [MusicDiary])
        val heard = (lately + MusicDiary.known().asReversed().map { Kept(it.song, it.at, "Heard") }).distinctBy { it.video.id }
        val ids = heard.mapTo(HashSet()) { it.video.id }
        return heard + MusicListens.liked().filter { it.id !in ids }.map { Kept(it, 0L, "Liked") }
    }

    /** The albums and playlists of songs saved on this TV: named, they come first, not YouTube's look at the name. */
    private fun shelf(): List<Kept> = MusicListens.saved().filter { !MusicListens.isVideoList(it.id) }
        .map { Kept(it, 0L, if (YtMusicApi.pageTypeOf(it.id) == YtMusicParse.Type.Album) "Album saved here" else "Playlist saved here") }

    /** The albums and playlists played here, saved or not: "Played yesterday" (critic of an evening with music, round 5: an album heard to its middle was found only among all there are). */
    private fun played(but: List<Kept>): List<Kept> = but.mapTo(HashSet()) { it.video.id }.let { ids -> MusicListens.playedPages().filter { it.first.id !in ids }.map { Kept(it.first, it.second, "Played") } }

    private fun later(but: Set<String>): List<Kept> =
        (YtLocalLists.items(YtLocalLists.WATCH_LATER).map { Kept(it, 0L, "In Watch later") } + YtLocalLists.items(YtLocalLists.LIKED).map { Kept(it, 0L, "Liked") })
            .filter { it.video.id !in but }.distinctBy { it.video.id }

    private fun Kept.card(): YtVideo {
        val said = if (at > 0L) "$word ${KeptPages.dayWas(at)}" else if (word == "Watched" || word == "Heard") "$word here" else word
        val who = video.channel.trim()
        return video.copy(subtitle = if (who.isEmpty()) said else "$said \u00B7 $who")
    }

    /** What the empty search shows: the latest watched and heard here, the music first in a music search. */
    fun recent(music: Boolean): List<YtRow> {
        val videos = watched().take(ROW).takeIf { it.isNotEmpty() }?.let { l -> YtRow("Watched on this TV", l.map { it.card() }, null, 0) }
        val songs = heard().filter { it.word == "Heard" }.take(ROW).takeIf { it.isNotEmpty() }?.let { l -> YtRow("Heard on this TV", l.map { it.card() }, null, 0) }
        return if (music) listOfNotNull(songs) else listOfNotNull(videos, songs)
    }

    // ── The history, searched in by itself ([IN_HISTORY]) ──

    /** The history as a place to search in, beside the channels ([YtScreen.ChannelSearch]). */
    const val IN_HISTORY = "neon-history"

    /** What a look through the history can be narrowed to. */
    enum class Past(val word: String) { All("All"), Yesterday("Yesterday"), Week("This week"), LastWeek("Last week"), Half("Half watched"), Long("Over 20 min") }

    /**
     * [theirs], the account's history in its own order, with each of [mine] it doesn't have (watched
     * here before signing in) put in where its time [at] says; both newest first.
     */
    internal fun merged(theirs: List<YtVideo>, mine: List<YtVideo>, at: (String) -> Long): List<YtVideo> {
        val ids = theirs.mapTo(HashSet()) { it.id }
        val left = mine.filter { it.id !in ids }
        val out = ArrayList<YtVideo>(theirs.size + left.size)
        var n = 0
        for (v in theirs) {
            val t = at(v.id)
            if (t > 0L) while (n < left.size && at(left[n].id) > t) out += left[n++]
            out += v
        }
        for (i in n until left.size) out += left[i]
        return out
    }

    /**
     * What [q] (blank: anything) finds in [all], the whole history newest first, narrowed to [past].
     * One whose time isn't known here (watched on a phone) is at least as new as the next that is.
     */
    internal fun past(all: List<YtVideo>, q: String, past: Past, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault(), at: (String) -> Long): List<YtVideo> {
        fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), 24 * 3_600_000L)
        val when_ = LongArray(all.size)
        var next = 0L
        for (i in all.indices.reversed()) { next = maxOf(next, at(all[i].id)); when_[i] = next }
        val fits = all.filterIndexed { i, v ->
            when (past) {
                Past.All -> true
                // (nothing of it watched here, so no time known: then all of it, rather than none)
                Past.Yesterday -> next == 0L || day(now) - day(when_[i]) == 1L
                Past.Week -> next == 0L || now - when_[i] < 7L * 24 * 3_600_000
                Past.LastWeek -> next == 0L || now - when_[i] in 7L * 24 * 3_600_000 until 14L * 24 * 3_600_000
                Past.Half -> v.watchedPercent in 5..94 && !YtLists.over(v.watchedPercent, v.durationMs)
                Past.Long -> v.durationMs > 20 * 60_000L
            }
        }
        if (!enough(plain(q))) return fits
        fun hits(loose: Boolean) = fits.filter { finds(q, it.title, it.channel, loose) > 0 }
        return hits(false).ifEmpty { hits(true) }
    }

    /** What [q] finds among what was watched, heard, liked or put away here (null: nothing); songs alone in a music search. */
    fun find(q: String, music: Boolean, filter: Int = 0): YtRow? {
        if (!enough(plain(q))) return null
        val passes = passes(filter) ?: return null
        val songs = heard()
        val all = ((if (music) songs else { val w = watched(); w + songs + later(w.mapTo(HashSet()) { it.video.id }) }) + shelf().let { s -> s + played(s) } + theirs(music)).filter { passes(it.video) }
        // (and what it nearly says, when nothing here says it)
        fun hits(loose: Boolean) = all.mapNotNull { k -> finds(q, k.video.title, k.video.channel, loose).takeIf { it > 0 }?.let { it to k } }
        val found = hits(false).ifEmpty { hits(true) }
            .sortedWith(compareByDescending<Pair<Int, Kept>> { it.first }.thenByDescending { it.second.at })
            .map { it.second }.distinctBy { it.video.id.ifEmpty { it.video.key } }.take(ROW)
        return if (found.isEmpty()) null else YtRow(if (found.any { it.account }) "From your library" else if (music && found.none { it.video.kind == YtVideo.Kind.Playlist }) "Heard on this TV" else "From this TV", found.map { it.card() }, null, 0)
    }

    /** Whether [songs] (YouTube Music's answer to [q]) are what was asked for: the words are in one of the first. */
    fun musical(q: String, songs: List<YtVideo>): Boolean = songs.size >= 3 && songs.take(3).any { finds(q, it.title, it.channel.ifBlank { it.subtitle }) > 0 }
}
