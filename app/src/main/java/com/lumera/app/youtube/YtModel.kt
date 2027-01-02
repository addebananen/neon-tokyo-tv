package com.lumera.app.youtube

import android.util.Log
import com.lumera.app.os.osEn
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** One screen's worth of rows, as they arrive. */
data class Feed(
    val rows: List<YtRow> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val loadedAt: Long = 0L,
    /** Neon Tokyo OS: when these rows were really fetched, where that is not [loadedAt] (0: it is) */
    val from: Long = 0L,
    /** Neon Tokyo OS: said beside the tab's name when a fresh answer didn't come and the last one stays */
    val note: String? = null,
    /** Neon Tokyo OS: empty because no answer came, not because there is nothing. */
    val unanswered: Boolean = false,
    /** Neon Tokyo OS: the last question's rows, standing dimmed until this one's come. */
    val old: Boolean = false
) {
    /** Worth fetching again: never while a fetch is running (that would cancel it), soon after an empty answer. */
    val stale: Boolean get() {
        if (loading) return false
        val age = System.currentTimeMillis() - loadedAt
        // (below nothing: the clock was set back since)
        return loadedAt == 0L || (rows.isEmpty() && age > 15_000L) || age > 20 * 60_000L || (age < -60_000L && com.lumera.app.os.NeonOs.active)
    }
}

/** What Home adds to YouTube's own feed: where you left off (on any device), and the Shorts. */
data class HomeExtras(
    val resume: YtRow? = null, val shorts: YtRow? = null, val ready: Boolean = false, val subs: YtRow? = null,
    /** Neon Tokyo OS: what streams live now (YouTube's Live page), a row after the Shorts. */
    val live: YtRow? = null,
    /** Neon Tokyo OS: the shows followed on this TV ([YtShows]), after where you left off. */
    val series: YtRow? = null,
    /**
     * Neon Tokyo OS: what goes with the last long videos watched on this TV ([YtBecause]);
     * [becauseFirst]: over YouTube's own rows, signed out, where those are the same for everyone.
     */
    val because: List<YtRow> = emptyList(), val becauseFirst: Boolean = false,
    /** Neon Tokyo OS: when [subs] was answered (0: now), so last week's page never leads with "New" ([HomeLead]). */
    val subsAt: Long = 0L,
    /** Neon Tokyo OS: what one let lead Home ([YtMine.leadsHome]), and its newest not seen here. */
    val chosen: Pair<YtVideo, YtVideo>? = null
)

/** How Home is laid out, apart from Compose so the tests can read it. */
/** Neon Tokyo OS: the network is back, for what waits for it with no page of its own to hear it from. */
internal object YtNet { val back = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

object HomeRows {
    private const val HEAD = 20

    /**
     * What a search in one channel found, as it is shown: among its first videos those whose name
     * holds every word come first, and its Shorts stand in a row of their own (function critic
     * round 46: six Shorts came before the one video asked for). Later pages stay as they come, so
     * nothing moves under the focus.
     */
    fun inChannel(found: Feed, query: String): Pair<Feed, YtRow?> {
        // (letters without their marks, as its suggestions are read: "malning" lifts a "M\u00E5lning")
        val words = OwnSearch.plain(query).split(' ').filter { it.isNotEmpty() }
        val shorts = found.rows.flatMap { r -> r.items.filter { it.isShorts } }.distinctBy { it.id }
        val rows = found.rows.map { r ->
            val (named, other) = r.items.take(HEAD).filterNot { it.isShorts }.partition { v -> v.playable && OwnSearch.plain(v.title).let { t -> words.all { it in t } } }
            r.copy(items = named + other + r.items.drop(HEAD).filterNot { it.isShorts })
        }
        return found.copy(rows = rows) to shorts.takeIf { it.isNotEmpty() }?.let { YtRow("Shorts", it.take(30), null, 0) }
    }

    /** A row of Shorts: named so, or mostly Shorts. */
    fun isShorts(row: YtRow): Boolean =
        // (never by the name of a video in it: "Because you watched ... shorts")
        (row.title.contains("shorts", ignoreCase = true) && !row.title.startsWith(YtBecause.WORDS)) ||
            (row.items.size >= 3 && row.items.count { it.isShorts } * 2 >= row.items.size)

    /** Videos started and not finished, here or on the phone: YouTube keeps the place for the account. */
    fun resume(history: YtRow?): YtRow? {
        val items = history?.items.orEmpty().filter { it.playable && !it.isLive && !it.isShorts && it.watchedPercent >= 3 && !(if (com.lumera.app.os.NeonOs.active) YtLists.over(it.watchedPercent, it.durationMs) else it.watchedPercent > 95) && goesOn(it) && !(com.lumera.app.os.NeonOs.active && YtLetGo.gone(it)) }.take(20)
        return if (items.isEmpty()) null else history!!.copy(title = osEn("Fortsätt titta", "Continue watching"), items = items, raw = null)
    }

    /**
     * [begun], newest first, with each of [next] (and when the episode before it was seen to its end)
     * where its time puts it: last night's film goes before a series left a month ago (function
     * critic round 44). A video whose time isn't known here (0, watched on a phone) keeps its place.
     */
    internal fun byTime(begun: List<YtVideo>, next: List<Pair<YtVideo, Long>>, seenAt: (String) -> Long): List<YtVideo> {
        val out = ArrayList(begun.map { it to seenAt(it.id) })
        next.sortedBy { it.second }.forEach { (v, at) ->
            val older = out.indexOfFirst { it.second in 1 until at }
            out.add(if (older >= 0) older else out.indexOfLast { it.second > 0L } + 1, v to at)
        }
        return out.map { it.first }
    }

    /** Neon Tokyo OS: [resume] with the next episodes of what was seen to its end here among them ([YtSeries]). */
    fun withNext(resume: YtRow?): YtRow? {
        if (!com.lumera.app.os.NeonOs.active) return resume
        val next = YtSeries.upNextAt(resume?.items.orEmpty().map { it.id }.toSet()).filterNot { YtLetGo.gone(it.first) }
            // (its show gone back to since, an earlier episode left part way: that one is what to go on
            // with, and the same show stood here twice; run 771, m-109)
            .filterNot { (v, at) -> resume?.items.orEmpty().any { r -> LocalResume.whenSeen(r.id) > at && YtSeries.oneShow(r, v) } }
        return if (next.isEmpty()) resume else (resume ?: YtRow(osEn("Fortsätt titta", "Continue watching"), emptyList(), null, 0)).let { r -> r.copy(items = byTime(r.items, next) { LocalResume.whenSeen(it) }) }
    }

    /**
     * Neon Tokyo OS: whether [v], left part way, is something to go on with: never a song (a dinner's
     * music filled Continue watching with half-heard songs), nor one so short it starts over anyway
     * (gap critic, 25 Dec).
     */
    fun goesOn(v: YtVideo): Boolean = !com.lumera.app.os.NeonOs.active ||
        !(v.durationMs in 1..180_000L || MusicListens.heard(v.id) ||
            // (a title written as a song's is only taken for one at a song's length: "Bread - a full day" goes on)
            (looksLikeMusic(v) && (v.kind == YtVideo.Kind.Music || v.durationMs <= 8 * 60_000L)))

    /**
     * Your own recommendations as YouTube sends them, with where you left off first and one row
     * of Shorts a few rows down ([SHORTS_AT]), whether YouTube put it there or not.
     */
    fun arrange(rows: List<YtRow>, extras: HomeExtras, focused: String? = null): List<YtRow> {
        val inFeed = rows.firstOrNull { isShorts(it) }
        // YouTube's own "continue watching" row goes when ours is there, whatever language it came in
        val rest = rows.filterNot { isShorts(it) }.filterNot { extras.resume != null && RESUME.containsMatchIn(it.title) }
            // (Neon Tokyo OS: with ours gone, theirs without what was let go of here)
            .let { l -> if (com.lumera.app.os.NeonOs.active && l.any { RESUME.containsMatchIn(it.title) }) l.mapNotNull { r -> if (!RESUME.containsMatchIn(r.title)) r else r.copy(items = r.items.filterNot { YtLetGo.gone(it) }).takeIf { it.items.isNotEmpty() } } else l }
        val shorts = (inFeed ?: extras.shorts)?.let { it.copy(title = "Shorts") }
        YtLetGo.offered = extras.resume?.items.orEmpty().map { it.id }.toSet()
        return buildList {
            extras.resume?.let { add(it) }
            extras.series?.takeIf { it.items.isNotEmpty() }?.let { add(it) }
            // (what one put in a row of one's own; critic round 77)
            if (com.lumera.app.os.NeonOs.active) YtMine.row().takeIf { it.isNotEmpty() }?.let { add(YtRow(YtMine.ROW, it, null, 0)) }
            // Neon Tokyo OS: the channels you chose come right after where you left off, what they
            // stream right now before what they have put up (gap critic, 25 Dec)
            extras.subs?.takeIf { it.items.isNotEmpty() }?.let { s ->
                val live = if (com.lumera.app.os.NeonOs.active) s.items.filter { it.isLive } else emptyList()
                if (live.isNotEmpty()) add(YtRow("Live from your channels", live, null, 0))
                s.copy(items = s.items - live.toSet()).takeIf { it.items.isNotEmpty() }?.let { add(it) }
            }
            // (never what another row on the page shows already: the same cartoon stood in two; looks critic round 46)
            val shown = if (extras.because.isEmpty()) emptySet() else (rest + listOfNotNull(extras.resume, extras.subs)).flatMap { r -> r.items.map { it.id } }.toHashSet()
            val because = extras.because.filter { it.items.isNotEmpty() }.mapNotNull { r ->
                // (nor does it lose the one in focus, or the row with it: a held Down had nothing under it; critic round 78)
                val left = r.items.filter { it.id !in shown || (focused != null && it.id == focused) }
                if (left.size == r.items.size) r else r.copy(items = left).takeIf { left.size >= 4 || (focused != null && left.any { it.id == focused }) }
            }
            if (extras.becauseFirst) addAll(because)
            addAll(rest.take(SHORTS_AT))
            if (!extras.becauseFirst && rest.isNotEmpty()) addAll(because)
            if (shorts != null && rest.isNotEmpty()) add(if (com.lumera.app.os.NeonOs.active) shorts.copy(seat = "shorts") else shorts)
            extras.live?.takeIf { it.items.isNotEmpty() && rest.isNotEmpty() }?.let { add(it) }
            addAll(rest.drop(SHORTS_AT))
        }.let { l -> if (com.lumera.app.os.NeonOs.active) once(l, listOfNotNull(extras.resume, extras.series, l.firstOrNull { it.raw == null && it.title == YtMine.ROW }), focused) else l }
    }

    /**
     * No card twice on the page: a later row gives up what a row over it shows, when four or more of
     * its own are left (function critic round 48). What is begun ([begun]) counts for none: a card just
     * watched from comes into Continue watching, and stays in its row for Back to land on. So does the
     * card in focus ([focused]), and a row whose first card goes keeps its key ([keys]) and its place.
     */
    internal fun once(rows: List<YtRow>, begun: List<YtRow> = emptyList(), focused: String? = null): List<YtRow> {
        val seen = HashSet<String>()
        return rows.map { r ->
            if (isShorts(r) || begun.any { it.title == r.title }) return@map r
            val left = r.items.filter { it.id.isEmpty() || it.id !in seen || it.id == focused }
            val row = if (left.size == r.items.size || left.size < 4) r
                else r.copy(items = left, seat = r.seat ?: if (r.raw != null) "${r.title}|${r.items.first().key}" else null)
            row.items.forEach { if (it.id.isNotEmpty()) seen += it.id }
            row
        }
    }

    /**
     * A film to rent or buy, or one with adverts, among a video's suggestions: its line says a kind
     * and a year ("Drama \u2022 1980") and no channel. It asks to be paid for, or never plays here.
     */
    fun forSale(v: YtVideo): Boolean = v.kind == YtVideo.Kind.Video && SALE.matches(cardLine(v.channel, v.subtitle).trim())
    private val SALE = Regex("\\p{L}[\\p{L} &/\u2019'-]{2,34}\\s*[\u2022\u00B7]\\s*(?:19|20)\\d\\d")

    /** A row's name as it is compared, whatever its capitals and marks. */
    fun nameKey(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }

    const val SHORTS_AT = 3

    private val RESUME = Regex("continue watching|fortsätt titta|fortsätt att titta|keep watching", RegexOption.IGNORE_CASE)

    /**
     * Keys for the rows that stay the same while rows arrive and move: a row keeps its key when
     * "Fortsätt titta" or the Shorts come in above it, so the card in focus and each row's place
     * survive. Two rows alike get a counter.
     */
    fun keys(rows: List<YtRow>): List<String> {
        val seen = HashMap<String, Int>()
        return rows.map { r ->
            // "Fortsätt titta" is one place whatever was watched last, so a fresh one never moves focus
            // (Neon Tokyo OS: so is any row the app makes itself, with no page of YouTube's behind it:
            // Listen again, Quick picks, Liked songs, what this TV kept, YouTube Music's shelves; their
            // first card changes with each song heard, and the focus on them was lost; function critic round 25)
            // (a row that took over another's place on the page keeps that place's key: [freshen])
            val base = if (r.seat != null) r.seat
                else if (r.title == osEn("Fortsätt titta", "Continue watching") && r.raw == null) "resume"
                else if (com.lumera.app.os.NeonOs.active && r.raw == null && r.title.isNotBlank()) "own|${r.title}"
                else "${r.title}|${r.items.firstOrNull()?.key.orEmpty()}"
            val n = seen.merge(base, 1, Int::plus)!!
            if (n == 1) base else "$base#$n"
        }
    }

    private val LIKED = Regex("liked music|gillad musik|gillade låtar|liked songs|liked videos|gillade videor|gillade videoklipp|videoklipp jag gillar|låtar du har gillat|videor jag gillar", RegexOption.IGNORE_CASE)

    /**
     * New rows as they arrive, but a row you already scrolled further into (it grew by more pages
     * while the rest was loading) stays grown, so the card in focus never disappears under you.
     */
    fun keepGrown(now: List<YtRow>, fresh: List<YtRow>): List<YtRow> {
        if (now.isEmpty()) return fresh
        return fresh.map { r ->
            val first = r.items.firstOrNull()?.key
            now.firstOrNull { it.title == r.title && it.items.firstOrNull()?.key == first && it.items.size > r.items.size && !(it.seat != null && it.raw == null) } ?: r
        }
    }

    /**
     * Neon Tokyo OS: a fresh answer in the place of the rows on screen ([now], from last time or from
     * the disk) without moving what is in focus: a row of the same name sits down in the old one's
     * place, and the card in focus ([row]: its row's key, [card]: its own) stays under the ring, with
     * the new cards round it. A row in focus that YouTube no longer sends stays where it is until the
     * next time. (gap critic, 25 Dec: a reload under the remote threw the focus away.)
     */
    fun freshen(now: List<YtRow>, fresh: List<YtRow>, row: String? = null, card: String? = null): List<YtRow> {
        if (now.isEmpty()) return fresh
        if (fresh.isEmpty()) return now
        val seats = keys(now)
        fun has(i: Int) = card != null && now[i].items.any { it.key == card }
        val held = now.indices.firstOrNull { seats[it] == row && has(it) } ?: now.indices.firstOrNull { has(it) } ?: -1
        val taken = HashSet<Int>()
        val out = fresh.mapTo(ArrayList()) { r ->
            val i = if (r.title.isBlank()) -1 else YtShelves.shelf(r.title).let { name -> now.indices.firstOrNull { it !in taken && YtShelves.shelf(now[it].title) == name } } ?: -1
            if (i < 0) r else {
                taken += i
                // (a row the app makes itself is known by its name already)
                (if (r.raw == null && now[i].seat == null && now[i].raw == null) r else r.copy(seat = seats[i])).let { if (i == held) pin(now[i], it, card) else it }
            }
        }
        if (held >= 0) {
            val key = keys(out)
            val at = key.indexOf(seats[held])
            val kept = if (at >= 0) out.removeAt(at) else now[held].copy(seat = seats[held])
            out.add(held.coerceAtMost(out.size), kept)
        }
        return out
    }

    /**
     * [fresh] with the rows of [old] that the account sent then and that didn't come now, each in its
     * old place: one list YouTube failed to answer for took its row off the page (critic of the
     * signed-in evening, 25 Dec).
     */
    fun filled(old: List<YtRow>, fresh: List<YtRow>): List<YtRow> {
        val there = fresh.mapTo(HashSet()) { it.title }
        val out = fresh.toMutableList()
        old.forEachIndexed { i, r ->
            if (r.title.isNotBlank() && r.title !in there && (r.raw != null || r.list != null || r.seat != null)) out.add(i.coerceAtMost(out.size), r)
        }
        return out
    }

    /** [fresh] in the place of [old], the card [card] kept where it was in the row (when it was there). */
    fun pin(old: YtRow?, fresh: YtRow, card: String?): YtRow {
        val i = old?.items?.indexOfFirst { it.key == card } ?: -1
        if (card == null || i < 0) return fresh
        val own = fresh.items.firstOrNull { it.key == card } ?: old!!.items[i]
        val rest = fresh.items.filterNot { it.key == card }
        val at = i.coerceAtMost(rest.size)
        return fresh.copy(items = rest.take(at) + own + rest.drop(at))
    }

    /**
     * The small line under a card: the channel once, then views and age. YouTube's own line often
     * repeats the channel and its @handle ("Taylor Swift • @TaylorSwift • Taylor Swift • 2M views").
     */
    fun cardLine(channel: String, subtitle: String): String {
        val seen = HashSet<String>()
        fun norm(x: String) = x.lowercase().filter { it.isLetterOrDigit() }
        // Either one can hold the whole line already ("Shakira • @Shakira • Shakira" as the channel)
        fun pieces(x: String) = x.split(Regex("""\s*[•·|]\s*""")).map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("@") }
        val parts = pieces(channel) + pieces(subtitle)
        return parts.filter { it.isNotEmpty() && seen.add(norm(it).ifEmpty { it }) }.joinToString(" • ")
    }

    /**
     * How long ago, the short way ("2 years ago" -> "2y", "Streamed 5 months ago" -> "5mo"), so a
     * card's grey line keeps its age whole; anything else as it came.
     */
    fun shortAge(part: String): String {
        val m = AGE.matchEntire(part.trim()) ?: return part
        val unit = when (m.groupValues[2].lowercase()) {
            "second" -> "s"
            "minute" -> " min"
            "hour" -> "h"
            "day" -> "d"
            "week" -> "w"
            "month" -> "mo"
            else -> "y"
        }
        return m.groupValues[1] + unit
    }

    private val AGE = Regex("(?i)(?:streamed |premiered |updated )?(\\d+) (second|minute|hour|day|week|month|year)s? ago")

    fun likedTitle(title: String): Boolean = LIKED.containsMatchIn(title)

    /** YouTube Music's liked songs (rather than all liked videos). */
    fun isMusicLikes(card: YtVideo): Boolean =
        card.id == "LM" || card.playlistId == "LM" || card.title.contains("music", true) || card.title.contains("musik", true) || card.title.contains("låtar", true)

    /**
     * Whether a liked video is music, for the music tab: a song of YouTube Music's, a "Topic" or VEVO
     * channel's, an official video or audio, or "Artist - Song" on the artist's own channel; never a
     * Short, a live stream, or a clip under 90 s or over 15 min. Adrian found his liked memes and
     * pranks on the music tab (24 Dec, from the TV): only liked music goes there.
     */
    fun looksLikeMusic(v: YtVideo): Boolean {
        if (v.kind == YtVideo.Kind.Music) return true
        if (!v.playable || v.isShorts || v.isLive || v.isUpcoming) return false
        val t = v.title
        val ch = v.channel.trim()
        // (a "Topic" channel's are YouTube's own song uploads, music whatever their names say or
        // however long, a short interlude too; talk about music is told by its phrases, never a word
        // that a song may be named, "Chain Reaction": function critic rounds 26 and 27)
        if (ch.endsWith("- Topic", true)) return true
        val d = v.durationMs
        if ((d in 1 until 90_000) || d > 15 * 60_000) return false
        if (NOT_MUSIC.containsMatchIn(t)) return false
        if (ch.contains("vevo", true)) return true
        if (MUSIC_TITLE.containsMatchIn(t)) return true
        // ("Artist - Song", and the Japanese "Artist「Song」" and "Artist / Song" of the same kind:
        // function critic round 27 found Japanese and Korean uploads missed)
        val dash = ARTIST_DASH.find(t) ?: QUOTED_SONG.find(t) ?: return false
        val artist = t.substring(0, dash.range.first).trim().removePrefix("\u3010").let { a -> if (a.contains('\u3011')) a.substringAfter('\u3011').trim() else a }
        return artist.length >= 2 && ch.length >= 2 && (ch.contains(artist, true) || artist.contains(ch, true))
    }

    private val MIX_WORDS = Regex("""\b(mix|mixtape|megamix|playlist|dj set|remix(es)?|lo-?fi|nightcore|songs|hits|soundtrack|ost|full album)\b""", RegexOption.IGNORE_CASE)

    /** Neon Tokyo OS: an hour of music under one name, by its title: something to have on, not a show or a film. */
    fun isMix(v: YtVideo): Boolean = MIX_WORDS.containsMatchIn(v.title)

    /**
     * Neon Tokyo OS: the liked songs the music tab found among the account's liked videos, for the
     * party's phones too (they had only the first page's; function critic round 26). Empty: none read.
     */
    @Volatile var likedSongsNow: List<YtVideo> = emptyList()
    /** Neon Tokyo OS: the cards taken out of the rows this session (Not interested, Remove), kept out of every feed. */
    val dropped: MutableSet<String> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    /** Counts up each time a card or a channel is turned down, for rows laid out once and kept. */
    val turned = MutableStateFlow(0)
    /** [rows] without the cards taken out ([dropped]), rows left empty gone. */
    fun withoutDropped(rows: List<YtRow>): List<YtRow> =
        if (dropped.isEmpty()) rows else rows.map { r -> if (r.items.any { it.id in dropped }) r.copy(items = r.items.filter { it.id !in dropped }) else r }.filter { it.items.isNotEmpty() }
    /**
     * What is put forward, not one's own: [rows] without the cards and the channels turned down (critic,
     * 26 Dec, round 3: said no to in one row, a video stood on in what fits the hour, on air now, a
     * subject's page and under the video playing).
     */
    fun recommended(rows: List<YtRow>): List<YtRow> = withoutDropped(YtLocalLists.without(rows))
    /** ... one row of it (null: nothing left). */
    fun recommended(row: YtRow): YtRow? = recommended(listOf(row)).firstOrNull()

    /** Whose liked songs [likedSongsNow] are (the account's key), so another account never gets them. */
    @Volatile var likedOwner: String? = null
    /** Whether every page of [likedOwner]'s liked videos was read (a reload then only reads the new ones). */
    @Volatile var likedComplete = false
    /** When [likedOwner]'s whole liked list was last read to its end (0: not this session). */
    @Volatile var likedFullAt = 0L
    /** Whether a whole read of the liked list is due: once a day the merge reads on to the end, so a
     *  song unliked elsewhere that no fresh page reaches still leaves (function critic round 32). */
    fun likedFullDue(): Boolean = System.currentTimeMillis() - likedFullAt > 24L * 60 * 60 * 1000
    /** The account's key, its address or name (null: signed out); kept on this TV only. */
    fun accountKey(): String? = YtEngine.account.value?.let { a -> if (com.lumera.app.os.NeonOs.active) a.key else a.email.ifBlank { a.name }.ifBlank { null } }
    /** The liked songs read for the account [key], none for any other. */
    fun likedSongsFor(key: String?): List<YtVideo> = if (key != null && key == likedOwner) likedSongsNow else emptyList()

    /** A row's name that says it is liked music, not all liked videos. */
    fun isMusicTitle(title: String): Boolean = title.contains("music", true) || title.contains("musik", true) || title.contains("låtar", true) || title.contains("songs", true)

    private val MUSIC_TITLE = Regex("""official\s+(music\s+)?(video|audio|visuali[sz]er|lyric\s+video)|\blyrics?\b|\blyric\s+video\b|\((official\s+)?audio\)|\bmusic\s+video\b|\bofficial\s+mv\b|\[mv]|\(mv\)|\u3010\s*(official\s+)?(mv|m/v|music\s+video|lyric\s+video|audio)\s*\u3011|\bm/v\b|\sm/?v\s*$""", RegexOption.IGNORE_CASE)
    // (and talk about music is not music: reacting, explained, interviews, Q&A, the making of; function critic round 25)
    private val NOT_MUSIC = Regex("""#(shorts?|memes?|funny|prank|comedy|tiktok)\b|\bpranks?\b|\brecipe\b|\breact(s|ing)?\s+to\b|\breactions?\s+(to|video)\b|[(\[]\s*reaction\s*[)\]]|\bfirst\s+time\s+(hearing|listening|reacting)\b|\btutorial\b|\b(album|song|music|track)\s+review\b|\breview\s*[:|]|\bpodcast\b|\bvlog\b|\bgameplay\b|\b(official\s+)?(movie|film|game|teaser)\s+trailer\b|\bunboxing\b|\bcompilation\b|\b(song|lyrics?|meaning)\s+explained\b|\binterview\b|\bq\s?&\s?a\b|\bbehind\s+the\s+scenes\b|\bmaking\s+of\b|\b(song|vocal|music|beat)\s+breakdown\b|^how\s+to\b""", RegexOption.IGNORE_CASE)
    private val ARTIST_DASH = Regex("""\s[-\u2013\u2014]\s""")
    private val QUOTED_SONG = Regex("""\s?[\u300C\u300E]|\s[/\uFF0F]\s|\uFF0F""")

    /** The liked-music playlist among the account's playlists: YouTube Music's own first, then liked videos. */
    fun liked(playlists: YtRow?): YtVideo? {
        val list = playlists?.items.orEmpty()
        return list.firstOrNull { it.title.contains("music", true) && LIKED.containsMatchIn(it.title) }
            ?: list.firstOrNull { it.title.contains("musik", true) && LIKED.containsMatchIn(it.title) }
            ?: list.firstOrNull { LIKED.containsMatchIn(it.title) || it.playlistId == "LM" || it.id == "LM" }
            ?: list.firstOrNull { it.playlistId == "LL" || it.id == "LL" }
    }
}

/** The screens on top of the tabs. */
sealed interface YtScreen {
    /** [library]: a Library row's own page (its See all), read again as what the TV keeps changes. */
    data class Grid(
        val title: String, val eyebrow: String?, val library: Boolean = false,
        /** Neon Tokyo OS: read again on each of its values (a page that grows while it is read) */
        val grows: kotlinx.coroutines.flow.Flow<*>? = null,
        /** Neon Tokyo OS: what its list is kept under when it is opened again ([YtPagesKept]) */
        val keep: String? = null,
        /** Neon Tokyo OS: the kinds its list can be narrowed to, each read on its own (More like this, by length); the first is the page as it opens */
        val kinds: List<Pair<String, suspend () -> YtRow?>> = emptyList(),
        val load: suspend () -> YtRow?
    ) : YtScreen {
        /** Neon Tokyo OS: which of [kinds] is chosen, for as long as the page is there. */
        @Volatile internal var kind = 0
        /** Neon Tokyo OS: the list as it stood when something opened over it. */
        @Volatile internal var stood: YtPagesKept.Kept? = null
    }
    /** Neon Tokyo OS: a subject's page, a shelf for each way of asking for it ([ui.SUBJECTS]). */
    data class SubjectPage(val name: String) : YtScreen {
        /** Which of its kinds is chosen, for as long as the page is there. */
        @Volatile internal var kind = 0
    }
    /** Neon Tokyo OS: a show's page, its episodes in order ([YtShows]). */
    data class Show(val show: YtShows.Show) : YtScreen
    /** A channel's page; [avatar] is the picture the card that opened it showed (Neon Tokyo OS header). */
    data class Channel(val channelId: String, val title: String, val avatar: String? = null) : YtScreen
    data object Player : YtScreen
    data object NowPlaying : YtScreen
    data object SignIn : YtScreen
    /** Neon Tokyo OS: the code for "Link with TV code" in a phone's YouTube app. */
    data object LinkPhone : YtScreen
    /** Neon Tokyo OS: just signed in, with things saved on this TV before: are they to go to the account ([YtMoveIn])? */
    data object MoveIn : YtScreen
    /** Neon Tokyo OS: "Play something" with three of what it dealt to choose from ([YtModel.hand]). */
    data object Hand : YtScreen
    /** Neon Tokyo OS: the frames kept out of videos, hung together ([YtFrames]). */
    data object Frames : YtScreen
    /** Neon Tokyo OS: a search in one channel's videos, from its page, or in the history ([OwnSearch.IN_HISTORY]). */
    data class ChannelSearch(val channelId: String, val title: String) : YtScreen
    /** Neon Tokyo OS: a YouTube Music page: an album, a playlist or an artist ([YtMusicApi]). */
    data class MusicPage(val id: String, val title: String) : YtScreen
}

enum class YtTab(val label: String) { Search(osEn("Sök", "Search")), Home(osEn("Hem", "Home")), Shorts("Shorts"), Subscriptions(osEn("Prenumerationer", "Subscriptions")), Music(osEn("Musik", "Music")), Library(osEn("Bibliotek", "Library")), Explore(osEn("Utforska", "Explore")), Account(osEn("Konto", "Account")) }

/**
 * What the YouTube screens show, kept for the whole visit so going back and forth between tabs is
 * instant. Feeds are fetched once and refreshed when they get old or the account changes.
 */
@OptIn(kotlinx.coroutines.FlowPreview::class)
class YtModel(private val scope: CoroutineScope) {
    private val tag = "YtModel"

    // The feeds outlive one visit: opening YouTube again shows the rows at once (and refreshes
    // them when they are old) instead of starting over from empty skeletons every time
    val home = Kept.home
    /** Neon Tokyo OS: Trending, Gaming, News, Sports and Live, as YouTube's own browse pages give them. */
    val explore = Kept.explore
    val music = Kept.music
    val library = Kept.library
    val subscriptions = Kept.subscriptions
    val searchResults = Kept.searchResults
    val homeExtras = Kept.homeExtras

    private object Kept {
        val home = MutableStateFlow(Feed())
        val music = MutableStateFlow(Feed())
        val library = MutableStateFlow(Feed())
        val subscriptions = MutableStateFlow(Feed())
        val explore = MutableStateFlow(Feed())
        val searchResults = MutableStateFlow(Feed())
        val homeExtras = MutableStateFlow(HomeExtras())
        // (Neon Tokyo OS: the music tab's moods kept with its rows: made again within the kept
        // feed's time, the tab had no chips, a chosen mood's shelves none to leave them by;
        // function critic round 27)
        val musicMoods = MutableStateFlow<List<YtMusicParse.Mood>>(emptyList())
        val musicMood = MutableStateFlow<YtMusicParse.Mood?>(null)
        var shownMood: YtMusicParse.Mood? = null
        val moodOrder = mutableListOf<String>()
        /** Whose feeds these are; null until a visit has read the account. */
        var email: String? = null
        var known = false
        /** Neon Tokyo OS: whose pages were read from the disk ([KeptPages.who]), until the account is known. */
        var diskWho: String? = null
        /** Neon Tokyo OS: whether these feeds are a guest's ([YtGuest]); null until the first visit. */
        var guest: Boolean? = null
    }

    /** Neon Tokyo OS: a guest came or went, and the feeds here are still the other's. */
    fun guestTurned(): Boolean = com.lumera.app.os.NeonOs.active && Kept.guest != YtGuest.on.value

    init {
        // (a guest who came or went while YouTube was closed: nothing of the other's is shown)
        if (com.lumera.app.os.NeonOs.active) {
            if (Kept.guest != null && Kept.guest != YtGuest.on.value) {
                listOf(Kept.home, Kept.music, Kept.library, Kept.subscriptions, Kept.explore, Kept.searchResults).forEach { it.value = Feed() }
                Kept.homeExtras.value = HomeExtras()
                YtPagesKept.clear()
                Kept.musicMood.value = null
                Kept.shownMood = null
                Kept.known = false
            }
            Kept.guest = YtGuest.on.value
        }
    }

    /** The account this visit found: kept feeds of another account are thrown away. */
    fun accountSeen(email: String?) {
        val another = com.lumera.app.os.NeonOs.active && Kept.diskWho.let { it != null && it != KeptPages.who(HomeRows.accountKey()) }
        if ((Kept.known && Kept.email != email) || another) resetAll()
        Kept.diskWho = null
        Kept.email = email
        Kept.known = true
    }

    /** Neon Tokyo OS: the row the focus is in, by its key ([HomeRows.keys]); the card is [focused]. */
    var focusedRow: String? = null
    /** The menu down the side has the focus. */
    private val railNow = androidx.compose.runtime.mutableStateOf(false)
    var railOpen: Boolean
        get() = railNow.value
        set(v) { railNow.value = v }
    /** Neon Tokyo OS: something on the tab's own page has the focus. */
    var pageHeld = false
    /** The tabs have the focus somewhere it may be: on the page, or in the menu one opened. */
    val held: Boolean get() = pageHeld || railOpen
    /** The key that is being looked at this very moment, 0: none; and whether anything had the focus as it came. */
    var keyNow = 0
    var keyHeld = false
    /** ... and how long it has been held down: a held Left stops at the row's first card, it doesn't run on into the menu (critic round 77). */
    var keyRepeat = 0

    /**
     * Whether the menu may take the focus: only from a key that goes there. As the card in focus left the
     * page, or a page its tab, Android gave the focus to the first thing on the screen, the menu, and it
     * stood open over the page with the arrows walking its tabs (critic round 76). Refused, the page's own
     * takes it ([focusLost]).
     */
    fun menuMay(): Boolean {
        if (pageHeld && keyRepeat > 0 && keyNow == android.view.KeyEvent.KEYCODE_DPAD_LEFT) return false
        if (keyNow != 0 && (keyHeld || keyNow == android.view.KeyEvent.KEYCODE_DPAD_LEFT || feedOf(tab.value)?.value?.rows?.isEmpty() == true)) return true
        focusLost.tryEmit(Unit)
        return false
    }

    fun feedOf(t: YtTab): MutableStateFlow<Feed>? = when (t) {
        YtTab.Home, YtTab.Shorts -> home; YtTab.Music -> music; YtTab.Library -> library; YtTab.Subscriptions -> subscriptions; YtTab.Explore -> explore
        else -> null
    }

    /** Neon Tokyo OS: which set of the tabs' places counts: a fresh start, or another account, begins them all from their tops. */
    val places = androidx.compose.runtime.mutableIntStateOf(0)

    /** To [t], from wherever one is but the menu: its page takes the focus as it stands. */
    fun goTab(t: YtTab) {
        val another = tab.value != t
        if (another && com.lumera.app.os.NeonOs.active) {
            lastFocus = null
            tabFocus = null
            scope.launch { delay(420); if (!held && stack.value.isEmpty() && tab.value == t) focusLost.tryEmit(Unit) }
        }
        tab.value = t
    }
    /** Neon Tokyo OS: a key has been pressed since the page opened: what is in focus was chosen, and stays. */
    private val touchedNow = androidx.compose.runtime.mutableStateOf(false)
    var touched: Boolean
        get() = touchedNow.value
        set(on) { touchedNow.value = on; if (on) touchedAt = android.os.SystemClock.uptimeMillis() }
    /** ... and when the last one was. */
    var touchedAt = 0L
        private set

    private var lead: HomeLead.Lead? = null
    private var leadSince = 0L
    private var musicLead: HomeLead.Lead? = null
    private var musicLeadSince = 0L
    /** A mix was asked for on the page itself ([likes]): it leads as it comes, though the page is in use. */
    private var mixAsked = false
    /** The mood the music tab's rows were last looked at in, and whether they stood without a lead then. */
    private var musicLeadMood: String? = "-"

    /**
     * Neon Tokyo OS: what the music tab leads with over [rows] ([HomeLead.music]). One that comes
     * once the page is in use waits for the next visit, so it never pushes the rows down under the
     * focus (after a mood it comes back: the focus is on the moods then).
     */
    internal fun musicLeadNow(rows: List<YtRow>): HomeLead.Lead? {
        if (!com.lumera.app.os.NeonOs.active || rows.isEmpty()) return null
        val mood = musicMood.value?.name.orEmpty()
        val fresh = HomeLead.music(rows, MusicListens.hourLine(), YtSession.fresh(), shelf = mood.isEmpty())
        val was = musicLead
        val now = android.os.SystemClock.uptimeMillis()
        // (a shelf that leads stays while the page fills in round it: "Your mix" came in its place with
        // the thumb on Play; critic of an evening with music, round 5)
        val stays = was != null && fresh != null && touched && !mixAsked && musicLeadMood == mood && was.kind == HomeLead.Kind.Shelf && fresh.video.id != was.video.id &&
            now - musicLeadSince < 90_000L && rows.any { r -> r.items.any { it.id == was.video.id } }
        val next = if (stays) was else if (fresh != null && was == null && touched && !mixAsked && musicLeadMood == mood) null else fresh
        if (next?.kind == HomeLead.Kind.Mix) mixAsked = false
        if (next?.video?.id != was?.video?.id) { musicLeadSince = now; Log.i("NeonYouTube", "music leads with ${next?.kind ?: "nothing"}") }
        musicLead = next
        musicLeadMood = mood
        return next
    }

    /** Neon Tokyo OS: what Home led with last (null: nothing, or Home not shown yet). */
    internal fun leads(): HomeLead.Lead? = lead

    /** Neon Tokyo OS: what Home leads with over [rows], its rows as they are laid out ([HomeLead]). */
    /** What leads Home as it stands: its picture is kept small beside the page ([YtSmall]). */
    @Volatile internal var leads: YtVideo? = null
    internal fun leadNow(rows: List<YtRow>): HomeLead.Lead? {
        if (!com.lumera.app.os.NeonOs.active || rows.isEmpty()) return null
        val now = System.currentTimeMillis()
        // (with a time chosen, only what fits in it leads: [YtWhen.Time])
        val time = homeTime.value
        val (feed, extras) = homeFits().let { (f, x) -> if (time == YtWhen.Time.Any) f to x else f to x.copy(chosen = null) }
        // (what was let lead has been seen: its next one is looked up)
        extras.chosen?.let { (_, v) -> if (LocalResume.seen(v.id) && chosenSeen != v.id) { chosenSeen = v.id; chosenNow() } }
        val fresh = (if (time == YtWhen.Time.Live) HomeLead.onAir(rows) else null) ?: HomeLead.pick(feed, extras, now, { LocalResume.whenSeen(it) }, { LocalResume.seen(it) }, { YtSeries.waits(it.id, HomeLead.LATELY_MS) }, { YtPassed.led(it) }, usual = if (time == YtWhen.Time.Any) usual() else null)
            // (the row it came from stands right under it by the same name)
            ?.let { l -> if (!l.why.equals(rows.firstOrNull()?.title?.trim(), ignoreCase = true)) l else if (l.kind == HomeLead.Kind.Pick) l.copy(why = "Picked for you") else if (l.kind == HomeLead.Kind.Resume) l.copy(why = "Where you left off") else l }
        val next = HomeLead.keep(lead, leadSince, fresh, rows, touched, now, onIt = focusedRow == "lead") { LocalResume.whenSeen(it) }
        if (next?.video?.id != lead?.video?.id) {
            leadSince = now
            Log.i("NeonYouTube", "home leads with ${next?.let { "${it.kind} ${it.video.id}, ${it.why}" } ?: "nothing"}")
        }
        lead = next
        return next
    }

    private var chosenSeen: String? = null
    private var chosenJob: Job? = null

    /** Neon Tokyo OS: the newest one hasn't seen of what was let lead Home ([YtMine.leadsHome]); none: Home chooses that day. */
    fun chosenNow() {
        if (!com.lumera.app.os.NeonOs.active) return
        chosenJob?.cancel()
        val card = YtMine.leadsHome()
        if (card == null) { homeExtras.update { it.copy(chosen = null) }; return }
        // (a frame one kept: itself, for as long as it is kept)
        if (card.id.startsWith(YtFrames.CARD)) {
            val f = YtFrames.of(card.id)
            if (f == null) YtMine.letLead(null)
            homeExtras.update { it.copy(chosen = f?.let { k -> YtFrames.card(k).let { c -> c to c.copy(channel = listOf(YtFrames.at(k), k.video.channel).filter { s -> s.isNotBlank() }.joinToString("  \u00B7  ")) } }) }
            return
        }
        chosenJob = scope.launch {
            fun of(l: List<YtVideo>) = l.firstOrNull { it.playable && it.kind == YtVideo.Kind.Video && it.id.length == 11 && !it.isShorts && !it.isUpcoming && it.watchedPercent < 5 && !LocalResume.seen(it.id) }
            val id = card.channelId ?: card.id
            val v = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                if (card.id.startsWith(YtShows.CARD)) YtShows.now().firstOrNull { it.id == card.id }?.on
                else YtLocalLists.keyOfCard(card.id)?.let { k -> of(YtLocalLists.items(k)) }
                    ?: if (card.kind != YtVideo.Kind.Channel) null else (YtPagesKept.channel(id)?.page as? YtPagesKept.Channel)?.let { c -> of(c.uploads?.items.orEmpty() + c.rows.flatMap { it.items }) }
                        .also { if (it != null) homeExtras.update { x -> x.copy(chosen = card to it) } }
                        .let { old -> runCatching { YtEngine.channelUploads(id) }.getOrNull()?.let { r -> of(r.items) } ?: old }
                        // (its feed refused, and no page of it kept: what the subscriptions have of it)
                        ?: of(subscriptions.value.rows.flatMap { it.items }.filter { it.channelId == id })
            }
            Log.i("NeonYouTube", "home: ${card.id} was let lead, ${v?.id ?: "nothing new of it"}")
            homeExtras.update { it.copy(chosen = v?.let { n -> card to n.copy(channel = n.channel.ifBlank { card.title }, channelId = n.channelId ?: card.channelId) }) }
        }
    }

    /** How long an evening like this one usually is, read again as the hours go ([YtUsual]); for the CI, as told. */
    internal var usualForTest: YtUsual.Evening? = null
    private var usualAt = 0L
    private var usualNow: YtUsual.Evening? = null
    internal fun usual(): YtUsual.Evening? {
        usualForTest?.let { return it }
        val now = System.currentTimeMillis()
        if (now - usualAt > 20 * 60_000L) {
            usualAt = now
            val e = YtUsual.of(LocalResume.sittings(), now)
            if (e != usualNow) Log.i("NeonYouTube", "home: an evening like this one, ${e?.word ?: "not known yet"}")
            usualNow = e
        }
        return usualNow
    }

    /** Neon Tokyo OS: how long one has to watch, chosen beside Home's name: Home shows what fits, until YouTube is come back to another time. */
    internal val homeTime = MutableStateFlow(YtWhen.Time.Any)

    /** What was found to fill Home with for [homeTime], when its own rows had little that long; [busy]: still looking. */
    internal data class ForTime(val time: YtWhen.Time = YtWhen.Time.Any, val rows: List<YtRow> = emptyList(), val busy: Boolean = false)
    internal val forTime = MutableStateFlow(ForTime())
    private var timeJob: Job? = null

    /** Home's rows and what stands beside them, as [homeTime] leaves them. */
    internal fun homeFits(): Pair<List<YtRow>, HomeExtras> = homeTime.value.let { t ->
        if (t == YtWhen.Time.Any) home.value.rows to homeExtras.value
        else YtWhen.fitting(home.value.rows + forTime.value.let { f -> if (f.time == t) f.rows else emptyList() }, t) to YtWhen.fitting(homeExtras.value, t)
    }

    /** Home as its tab shows it, for the rows under a video: they were YouTube's bare answer, a stranger's Home (critic, 26 Dec, round 2). */
    internal fun homeLaid(): List<YtRow> = if (!com.lumera.app.os.NeonOs.active) home.value.rows else homeFits().let { (rows, x) -> HomeRows.arrange(rows, x) }

    /** An evening dealt from what Home shows ([HomeLead.something]), in the time chosen; what lay on the table before tonight comes last. */
    internal fun something(order: (List<YtVideo>) -> List<YtVideo> = { l -> l.shuffled().partition { it.id !in laid }.let { (fresh, old) -> fresh + old }.let { a -> usual()?.takeIf { homeTime.value == YtWhen.Time.Any }?.let { u -> a.partition(u::fits).let { (fit, rest) -> fit + rest } } ?: a } }): List<YtVideo> = homeFits().let { (rows, extras) ->
        HomeLead.something(rows, extras, { LocalResume.seen(it) }, order, longest = if (homeTime.value == YtWhen.Time.Hour) Long.MAX_VALUE else 60 * 60_000L)
    }

    /** "Play something" on the table: the evening [run] dealt, three of it [up] at a time, each with [why] it is there; the [deal]th one. [later]: out of Watch later. */
    internal class Hand(val run: List<YtVideo>, val from: Int, val why: Map<String, String>, val deal: Int, val later: Boolean = false) {
        val up: List<YtVideo> = run.drop(from).take(UP)
        /** The one that was picked: Back from it lands there. */
        @Volatile var picked: String? = null
        companion object {
            const val UP = 3

            /**
             * [run] with the card [id], one of the three from [from], thrown away and another in its
             * place out of those not laid out yet, one there for the same reason if there is one (null:
             * none is left).
             */
            fun swapped(run: List<YtVideo>, from: Int, id: String, why: Map<String, String>): List<YtVideo>? {
                val at = run.indexOfFirst { it.id == id }
                if (at !in from until from + UP) return null
                val rest = run.drop(from + UP)
                val next = rest.firstOrNull { why[it.id] != null && why[it.id] == why[id] } ?: rest.firstOrNull() ?: return null
                return run.filterNot { it.id == next.id }.map { if (it.id == id) next else it }
            }
        }
    }
    internal val hand = MutableStateFlow<Hand?>(null)

    /** All that has lain on the table since YouTube was opened. */
    private val laid = HashSet<String>()

    /** What is put away for later and not yet seen, the longest waiting first: "From Watch later" on the table. */
    internal fun waiting(): List<YtVideo> =
        (if (YtEngine.account.value == null) YtLocalLists.items(YtLocalLists.WATCH_LATER) else YtLists.library().firstOrNull { it.list == YtLists.LATER }?.items.orEmpty())
            .filter { v -> v.playable && v.kind == YtVideo.Kind.Video && !v.isUpcoming && !LocalResume.seen(v.id) && !LocalResume.done(v.id) && v.watchedPercent < 5 && (homeTime.value == YtWhen.Time.Any || YtWhen.fits(v, homeTime.value)) }
            .distinctBy { it.id }.asReversed()

    /** Three from what is put away for later laid on the table. */
    internal fun dealLater(): Boolean {
        val run = waiting().partition { it.id !in laid }.let { (fresh, old) -> fresh + old }.take(15)
        if (run.size < Hand.UP) return false
        Log.i("NeonYouTube", "play something: ${run.size} from Watch later")
        lay(Hand(run, 0, run.associate { it.id to "In your Watch later" }, (hand.value?.deal ?: 0) + 1, later = true))
        return true
    }

    private fun lay(h: Hand) { laid += h.up.map { it.id }; hand.value = h }

    /** The card [id] thrown away, another of the evening in its place; false: there is none. */
    internal fun swap(id: String): Boolean {
        val h = hand.value ?: return false
        var why = h.why
        // (the last of them laid out: one more dealt, not one of these)
        val run = Hand.swapped(h.run, h.from, id, why) ?: run {
            val there = h.run.mapTo(HashSet()) { it.id }
            val more = (if (h.later) waiting() else something()).filterNot { it.id in there || it.id in laid }.take(6)
            if (more.isEmpty()) return false
            val (rows, extras) = homeFits()
            why = why + more.associate { it.id to if (h.later) "In your Watch later" else HomeLead.because(it, rows, extras) }
            Hand.swapped(h.run + more, h.from, id, why) ?: return false
        }
        Log.i("NeonYouTube", "play something: $id thrown away, ${run.size} left")
        lay(Hand(run, h.from, why, h.deal, h.later).also { it.picked = h.picked })
        return true
    }

    /** The next three of the evening dealt, or of a new one ([anew], or that one out); false: Home has too little for it. */
    internal fun deal(anew: Boolean = false): Boolean {
        val h = hand.value
        val n = (h?.deal ?: 0) + 1
        if (h != null && !anew && h.from + 2 * Hand.UP <= h.run.size) { lay(Hand(h.run, h.from + Hand.UP, h.why, n, h.later)); return true }
        // (what is put away all looked at: from the top of it again, where there is more of it than these)
        if (h?.later == true && !anew) return waiting().size > Hand.UP && dealLater()
        // (never the three just looked at first again)
        val seen = h?.up.orEmpty().mapTo(HashSet()) { it.id }
        val run = something().let { l -> l.filterNot { it.id in seen } + l.filter { it.id in seen } }
        // (only the ones just looked at: there is nothing more to deal)
        if (!anew && run.all { it.id in seen }) return false
        Log.i("NeonYouTube", "play something: ${run.size} videos dealt")
        if (run.size < Hand.UP) return false
        val (rows, extras) = homeFits()
        lay(Hand(run, 0, run.associate { it.id to HomeLead.because(it, rows, extras) }, n))
        return true
    }

    /** The next time in turn, or [to]. */
    internal fun stepTime(to: YtWhen.Time = homeTime.value.next()) {
        if (to == homeTime.value) return
        timeJob?.cancel()
        // (what led may be another now: chosen, not come by itself)
        lead = null
        forTime.value = ForTime(to, busy = to != YtWhen.Time.Any)
        homeTime.value = to
        Log.i("NeonYouTube", "home time: ${to.word}")
        if (to == YtWhen.Time.Any) return
        timeJob = scope.launch {
            // (passed by on the way to another: nothing asked for)
            delay(700)
            // (Home still on its way: what it brings is counted too, not only what came first)
            kotlinx.coroutines.withTimeoutOrNull(8_000) { home.first { !it.loading } }
            val named = home.value.rows.mapTo(HashSet()) { it.title.substringBefore(" \u00B7 ") }
            val have = homeFits().let { (rows, x) -> rows + listOfNotNull(x.subs, x.resume, x.live) + x.because }.flatMap { it.items }.filter { YtWhen.fits(it, to) }.map { it.id }.toHashSet()
            val found = ArrayList<YtRow>()
            fun add(row: YtRow?) {
                val r = row?.let { HomeRows.recommended(it) }
                if (r == null || homeTime.value != to) return
                found += r
                have += r.items.map { it.id }
                forTime.value = ForTime(to, found.toList(), busy = true)
            }
            if (to == YtWhen.Time.Live) {
                if (have.size < 8) add(runCatching { YtEngine.liveNow() }.getOrNull()?.let { r -> r.copy(items = r.items.filter { it.id !in have }) }?.takeIf { it.items.isNotEmpty() })
            } else if (have.size < TIME_ENOUGH) for ((query, name) in YtShelves.tonight(YtShelves.ALL.filterNot { it.second == "Music videos" || it.second == "Trailers" || it.second in named }, 3)) {
                val r = runCatching { kotlinx.coroutines.withTimeoutOrNull(12_000) { YtEngine.search(query, to.options).catch { }.firstOrNull() } }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it }.getOrNull()?.firstOrNull()
                add(r?.copy(title = name, items = r.items.filter { YtWhen.fits(it, to) && it.id !in have && !LocalResume.seen(it.id) }, raw = null)?.takeIf { it.items.size >= 3 })
                if (have.size >= TIME_ENOUGH) break
            }
            // (another time chosen meanwhile is still being looked for)
            forTime.update { if (it.time == to) it.copy(busy = false) else it }
            Log.i("NeonYouTube", "home time: ${to.word}, ${have.size} that fit, ${found.size} rows found for it")
        }
    }

    /** The row and the card a fresh answer must leave where they are (none before the first key). */
    private fun held(): Pair<String?, String?> = if (touched) focusedRow to focused.value?.key else null to null
    private fun freshen(now: List<YtRow>, fresh: List<YtRow>): List<YtRow> =
        if (!com.lumera.app.os.NeonOs.active) fresh else held().let { (r, c) -> HomeRows.freshen(now, fresh, r, c) }
    private fun pinned(old: YtRow?, fresh: YtRow?): YtRow? =
        if (fresh == null || !com.lumera.app.os.NeonOs.active) fresh else HomeRows.pin(old, fresh, held().second)

    /** What is said beside a tab's name when its rows are the last visit's: why, and from when. */
    private fun asItWas(at: Long): String =
        "${if (YtPlayback.onlineNow()) "YouTube isn\u2019t answering" else "Offline"}${if (at > 0L) " \u00B7 as it was ${KeptPages.whenWas(at)}" else ""}"

    /** How many times in a row each tab's fresh answer didn't come. */
    private val missed = HashMap<MutableStateFlow<Feed>, Int>()
    private val STAYS_MIN = listOf(1L, 3L, 10L, 20L)

    /** The rows of [f] left on screen after a fresh answer didn't come: said so, and asked for again in a minute. */
    private fun stays(f: MutableStateFlow<Feed>) {
        // (one minute, then three, then ten, then twenty: an evening YouTube doesn't answer isn't asked
        // for a page every minute)
        val n = if (f.value.note == null) 0 else (missed[f] ?: 0) + 1
        missed[f] = n
        val wait = STAYS_MIN.getOrElse(n) { STAYS_MIN.last() }
        f.update { x ->
            val at = if (x.from > 0L) x.from else x.loadedAt
            x.copy(loading = false, error = null, from = at, note = asItWas(at), loadedAt = System.currentTimeMillis() - (20 - wait) * 60_000L)
        }
        Log.i("NeonYouTube", "feed: no fresh answer, ${f.value.rows.size} rows stay (${f.value.note})")
    }

    internal companion object {
        /** Neon Tokyo OS: the Short the rail's button would open now, of those known; null: none is. */
        fun shortAhead(): YtVideo? = YtShortsSeen.fresh(Kept.homeExtras.value.shorts?.items.orEmpty().filter { it.playable }.map { if (it.isShorts) it else it.copy(isShorts = true) }).firstOrNull()
    }

    /**
     * Neon Tokyo OS: the tabs as they last looked, read from the disk after a restart, so YouTube
     * opens on its rows instead of on empty cards ([KeptPages]); the fresh answers take their places
     * as they come. The activity waits for this before it asks YouTube for anything.
     */
    val fromDisk: Job? = if (com.lumera.app.os.NeonOs.active) readDisk() else null

    private fun readDisk(): Job = scope.launch {
        val started = android.os.SystemClock.uptimeMillis()
        fun take(tab: String, f: MutableStateFlow<Feed>, also: suspend (KeptPages.Page) -> Unit = {}) = launch {
            if (f.value.rows.isNotEmpty() || f.value.loadedAt != 0L) return@launch
            fun dressed(p: KeptPages.Page): KeptPages.Page {
                // (what was turned down since stays out of what is recommended; one's own lists keep it)
                val rows = if (f === Kept.library || f === Kept.subscriptions) p.rows else HomeRows.withoutDropped(YtLocalLists.without(p.rows) { r -> f === Kept.music && ownMusic(r) }).let { l -> if (f === Kept.home) YtPassed.last(l) else l }
                return KeptPages.Page(p.at, rows.map { ownNow(it) }, p.extras, p.moods)
            }
            val page = KeptPages.takeAhead(tab)?.let(::dressed)
                ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { KeptPages.read(tab)?.let(::dressed)?.also { if (tab == "home") KeptPages.readPictures() } } ?: return@launch
            Kept.diskWho = KeptPages.lastWho()
            also(page)
            f.update { if (it.rows.isEmpty()) it.copy(rows = page.rows, from = page.at) else it }
            Log.i("NeonYouTube", "$tab from disk: ${page.rows.size} rows ${KeptPages.whenWas(page.at)}, ${android.os.SystemClock.uptimeMillis() - started} ms after opening")
            if (tab == "home") launch(kotlinx.coroutines.Dispatchers.Default) { Log.i("NeonYouTube", "home from disk: pictures in " + homeLaid().take(3).joinToString(", ") { r -> "${r.title} ${r.items.take(4).count { YtSmall.of(it.id) != null }} of ${r.items.take(4).size}" }) }
        }
        take("home", Kept.home) { p ->
            val x = p.extras
            val going = (if (Kept.diskWho == KeptPages.who(null)) localResume() else x["resume"])?.items.orEmpty()
            val series = runCatching { YtShows.row(going) }.getOrNull()
            if (Kept.homeExtras.value.ready) return@take
            Kept.homeExtras.value = HomeExtras(resume = if (Kept.diskWho == KeptPages.who(null)) localResume() else x["resume"], shorts = x["shorts"], ready = true, subs = x["subs"], live = x["live"], subsAt = p.at,
                series = series, because = listOfNotNull(x["because1"], x["because2"]), becauseFirst = Kept.diskWho == KeptPages.who(null))
        }
        take("music", Kept.music) { p -> if (Kept.musicMoods.value.isEmpty()) Kept.musicMoods.value = steadyMoods(p.moods) }
        take("subscriptions", Kept.subscriptions)
        take("explore", Kept.explore)
        take("library", Kept.library)
    }

    /** A row this TV makes itself, as it is now rather than as it was kept. */
    private fun ownNow(r: YtRow): YtRow = if (r.title == osEn("Lyssna igen", "Listen again")) runCatching { YtSession.lead(MusicListens.row()) }.getOrNull() ?: r else r

    /** Each tab written to the disk a moment after its answer settles, for [fromDisk]. */
    private fun keepOnDisk() {
        fun keep(tab: String, f: MutableStateFlow<Feed>, on: Flow<*>) = scope.launch {
            on.debounce(2_500).collect {
                val v = f.value
                if (!ready || v.loading || v.rows.isEmpty() || v.loadedAt == 0L || v.note != null) return@collect
                if (tab == "music" && Kept.musicMood.value != null) return@collect
                // (never a guest's: the owner's stay on the disk for when they are back)
                if (YtGuest.has() || YtGuest.turning || guestTurned()) return@collect
                val x = homeExtras.value
                val extras = if (tab == "home") listOf("resume" to x.resume, "shorts" to x.shorts, "subs" to x.subs, "live" to x.live, "because1" to x.because.getOrNull(0), "because2" to x.because.getOrNull(1)).mapNotNull { (k, r) -> r?.let { k to it } }.toMap() else emptyMap()
                val moods = if (tab == "music") Kept.musicMoods.value else emptyList()
                val who = HomeRows.accountKey()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { KeptPages.write(tab, who, KeptPages.Page(v.loadedAt, v.rows, extras, moods)) }
                // (and what its cards look like, once they have had time to come; critic round 79)
                if (tab == "home" && com.lumera.app.os.NeonOs.box) {
                    delay(4_000)
                    val leads = leads
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { KeptPages.keepPictures(KeptPages.Page(v.loadedAt, v.rows, extras, moods), leads, homeLaid().take(2).flatMap { it.items.take(5) }) }
                }
            }
        }
        keep("home", home, kotlinx.coroutines.flow.combine(home, homeExtras) { a, _ -> a })
        keep("music", music, music)
        keep("subscriptions", subscriptions, subscriptions)
        keep("explore", explore, explore)
        keep("library", library, library)
    }

    init {
        // A fetch cut off when the last visit ended would otherwise read as loading for good
        listOf(home, music, library, subscriptions, explore, searchResults).forEach { f ->
            f.update { if (it.loading) it.copy(loading = false, loadedAt = 0L) else it }
        }
        if (com.lumera.app.os.NeonOs.active) keepOnDisk()
        if (com.lumera.app.os.NeonOs.active) YtLists.library = { if (YtEngine.account.value != null && !YtGuest.has()) Kept.library.value.rows else emptyList() }
        // (Neon Tokyo OS: the moods YouTube Music sent before, should the kept tab show without them)
        // (Kept's own flow named: this model's properties further down are not set yet here)
        if (com.lumera.app.os.NeonOs.active && Kept.musicMoods.value.isEmpty() && YtMusicApi.moods.isNotEmpty()) Kept.musicMoods.value = steadyMoods(YtMusicApi.moods)
        // (Neon Tokyo OS: Listen again takes each song as it is heard, not at the tab's next
        // reload: function critic round 10 found the row a visit behind)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            // (later changes only: the first value comes while this model is still being made)
            MusicListens.changes.drop(1).collect { listenAgainNow(); libraryAnew() }
        }
        // (the way back to the music comes and goes as it stops and plays)
        if (com.lumera.app.os.NeonOs.active) scope.launch { YtSession.offer.drop(1).collect { listenAgainNow() } }
        // (a channel followed or let go here: the Subscriptions tab reads afresh on its next visit)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtFollows.changes.drop(1).collect {
                subscriptions.update { it.copy(loadedAt = 0L) }
                // (the page of all of them under what is in front, one let go on its own page)
                if (YtEngine.account.value == null) stack.value.filterIsInstance<YtScreen.Grid>().forEach { g ->
                    g.stood?.let { k -> if ((k.page as? YtRow)?.type == YtLists.CHANNELS_TYPE) g.stood = YtPagesKept.Kept(k.at, YtLists.aToZ(YtFollows.cards())) }
                }
            }
        }
        // (a video kept in this TV's Watch later or liked here: in the Library at once)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtLocalLists.changes.drop(1).collect { libraryAnew(); if (YtEngine.account.value == null) songListsNow() }
        }
        // (a video watched here: in the Library's history and Home's Continue watching at once,
        // not at the tab's next reload twenty minutes on: function critic round 19)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            // (made again only when what the rows show changes: a video added or gone, or its bar
            // moved a tenth; the player's save every 30 s rebuilt both each time: round 20)
            var shown: List<Pair<String, Int>>? = null
            LocalResume.version.drop(1).debounce(1_500).collect {
                val now = (LocalResume.history() + LocalResume.watching()).map { it.id to it.watchedPercent / 10 }
                if (now == shown) return@collect
                shown = now
                seriesNow()
                // (the first long video watched here, the history cleared, or a video a row is named
                // by taken out of it: at once, not at Home's next reload; one that brought nothing is
                // not asked for again at every save)
                val gone = LocalResume.history(1).isEmpty() || YtBecause.from.any { !LocalResume.inHistory(it) }
                val rows = homeExtras.value.because.isNotEmpty()
                if (if (gone) rows else !rows && android.os.SystemClock.uptimeMillis() - becauseAt > 5 * 60_000L) becauseNow()
                if (YtEngine.account.value != null) return@collect
                libraryAnew(); homeExtras.update { it.copy(resume = localResume()) }
                seriesNow()
            }
        }
        // (a channel followed or let go here: Home's row of its newest, signed out, made again)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtFollows.changes.drop(1).collect { if (YtEngine.account.value == null) { followedNow(); artistsNow() } }
        }
        // (a Short or video turned down from the player's More leaves the rows too, as from a card)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtPlayback.notWanted.collect { dropCard(it) }
        }
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtPlayback.wantedAgain.collect { undropCard(it) }
        }
        // (and a channel turned down there, its cards gone from every row: function critic round 42)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtPlayback.channelDropped.collect { dropWhere { YtLocalLists.channelTurnedDown(it) } }
        }
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtPlayback.channelLetBack.collect { channelLetBack() }
        }
        // (what is changed on the account from here, in the rows that show it at once)
        if (com.lumera.app.os.NeonOs.active) scope.launch {
            YtEngine.changes.collect { accountChanged(it) }
        }
    }

    /** Neon Tokyo OS: feeds that changed while they were being read: read once more when they are there. */
    private val changedMeanwhile: MutableSet<MutableStateFlow<Feed>> = java.util.Collections.synchronizedSet(HashSet())

    /** [f] is asked for again at its next look; what it shows stays till then. */
    private fun askAgain(f: MutableStateFlow<Feed>) {
        if (f.value.loading) changedMeanwhile += f
        f.update { if (it.loading || it.loadedAt == 0L) it else it.copy(loadedAt = minOf(it.loadedAt, justStale()), from = if (it.from > 0L) it.from else it.loadedAt) }
    }
    private fun justStale() = System.currentTimeMillis() - 20 * 60_000L - 1L

    /** When an answer that just came counts as read: at once old, if what it shows was changed while it was on its way. */
    private fun readAt(f: MutableStateFlow<Feed>, partly: Boolean = false): Long {
        // (part of it missing is asked for again in a minute, then three, then ten: as [stays] does)
        val n = if (partly) (missed[f] ?: -1) + 1 else -1
        if (partly) missed[f] = n else missed.remove(f)
        return if (changedMeanwhile.remove(f)) justStale() else System.currentTimeMillis() - if (partly) (20 - STAYS_MIN.getOrElse(n) { STAYS_MIN.last() }) * 60_000L else 0L
    }

    /** The cards [out] says go out of the rows [of] of [f]; a row left with nothing goes with them. */
    private fun takeOut(f: MutableStateFlow<Feed>, of: (YtRow) -> Boolean, c: YtChange? = null, out: (YtVideo) -> Boolean) = f.update { feed ->
        // (where it stood is kept, should YouTube say no)
        if (c != null) feed.rows.forEach { if (of(it)) YtLists.after(it, c) }
        if (feed.rows.none { r -> of(r) && r.items.any(out) }) feed
        else feed.copy(rows = feed.rows.map { r -> if (of(r) && r.items.any(out)) r.copy(items = r.items.filterNot(out)) else r }.filter { it.items.isNotEmpty() })
    }

    /**
     * Neon Tokyo OS, signed in: a like, a save, a follow or a playlist changed on this TV and taken
     * by YouTube: what went goes from the rows it stood in at once, what came is there at the tab's
     * next look, not up to twenty minutes on (critic of the signed-in evening, 25 Dec).
     */
    private fun accountChanged(c: YtChange) {
        YtPlayback.accountChanged(c)
        YtLists.changed(c)
        // (the lists' pages under what is in front, and those kept for next time)
        YtPagesKept.changed(c)
        stack.value.filterIsInstance<YtScreen.Grid>().forEach { g ->
            val k = g.stood ?: return@forEach
            val r = k.page as? YtRow ?: return@forEach
            YtLists.after(r, c)?.let { now -> if (now !== r) g.stood = YtPagesKept.Kept(k.at, now) }
        }
        if (c is YtChange.Dropped) popTo { it is YtScreen.Grid && (it.keep == c.list || (it.stood?.page as? YtRow)?.list == c.list) }
        when (c) {
            is YtChange.Listed -> {
                if (!c.on) {
                    takeOut(library, { it.list == c.list }, c) { it.id == c.videoId }
                    if (c.list == YtLists.HISTORY) homeExtras.update { x -> x.copy(resume = x.resume?.let { r -> r.copy(items = r.items.filterNot { it.id == c.videoId }) }?.takeIf { it.items.isNotEmpty() }) }
                }
                // (the history follows what is watched by itself)
                if (c.list != YtLists.HISTORY) askAgain(library)
            }
            is YtChange.Liked -> {
                if (!c.on) listOf(library, music).forEach { f -> takeOut(f, { it.list == YtLists.LIKES }, c) { it.id == c.video.id } }
                askAgain(library)
                likedHere(c.video, c.on)
            }
            is YtChange.Subscribed -> {
                if (!c.on) {
                    val its = { v: YtVideo -> (v.channelId ?: v.id) == c.channelId }
                    takeOut(subscriptions, { true }, c, its)
                    homeExtras.update { x -> x.copy(subs = x.subs?.let { r -> r.copy(items = r.items.filterNot(its)) }?.takeIf { it.items.isNotEmpty() }) }
                }
                askAgain(subscriptions)
            }
            is YtChange.Dropped -> {
                library.update { f -> f.copy(rows = f.rows.filter { it.list != c.list }) }
                // (the whole history: nothing of it to go on with on Home either)
                if (c.list == YtLists.HISTORY) homeExtras.update { it.copy(resume = null) }
                listOf(library, music).forEach { f -> takeOut(f, { true }) { YtLists.idOf(it) == c.list } }
                askAgain(library)
            }
            YtChange.Lists -> askAgain(library)
            // (back where it stood in the rows still there, and all of it at the tab's next look)
            is YtChange.Undone -> {
                val was = c.of
                if (was is YtChange.Liked && was.on) {
                    listOf(library, music).forEach { f -> takeOut(f, { it.list == YtLists.LIKES }) { it.id == was.video.id } }
                    likedHere(was.video, false)
                } else listOf(library, music, subscriptions).forEach { f ->
                    f.update { x -> x.copy(rows = x.rows.map { YtLists.after(it, c) ?: it }) }
                }
                // (in the music's own liked songs again as well, and the channel's latest on Home)
                if (was is YtChange.Liked && !was.on) likedHere(was.video, true)
                if (was is YtChange.Subscribed && !was.on) homeExtras.update { x -> x.copy(subs = x.subs?.let { YtLists.after(it, c) ?: it }) }
                askAgain(library)
                if (was is YtChange.Subscribed) askAgain(subscriptions)
            }
            // (its row and its card, in the Library and on the music tab)
            is YtChange.Renamed -> {
                // (and as it is read out at the page's top, from the card in focus)
                YtLists.renamed(c.list, (listOf(library, music).flatMap { f -> f.value.rows.flatMap { it.items } } + listOfNotNull(focused.value)).filter { YtLists.idOf(it) == c.list && it.title != c.name }.mapTo(HashSet()) { it.title }, c.name)
                listOf(library, music).forEach { f -> f.update { x -> x.copy(rows = x.rows.map { YtLists.after(it, c) ?: it }) } }
                askAgain(library)
            }
        }
    }

    /** The music's own Liked songs with [video] in front of them, or out of them. */
    private fun likedHere(video: YtVideo, on: Boolean) {
        if (HomeRows.likedOwner == null || HomeRows.likedOwner != HomeRows.accountKey()) return
        if (!on) { if (likedSongs.any { it.id == video.id }) likedSongs = likedSongs.filterNot { it.id == video.id }; return }
        if (video.kind != YtVideo.Kind.Music && !HomeRows.looksLikeMusic(video)) return
        val song = if (video.kind == YtVideo.Kind.Video) video.copy(kind = YtVideo.Kind.Music) else video
        likedSongs = (listOf(song) + likedSongs.filterNot { it.id == video.id }).take(LIKED_SONGS_MAX)
        music.update { f -> f.copy(rows = f.rows.map { r -> if (r.list == YtLists.LIKES) r.copy(items = (listOf(song) + r.items.filterNot { it.id == song.id }).take(LIKED_ROW_MAX)) else r }) }
    }

    /**
     * Neon Tokyo OS, signed out: the music tab's "Artists you follow" made again as an artist is
     * followed or let go, not at the tab's next load (function critic round 20 found it stale).
     */
    private fun artistsNow() {
        val row = YtFollows.artistsRow()
        val title = osEn("Artister du följer", "Artists you follow")
        music.update { f ->
            val at = f.rows.indexOfFirst { it.title == title }
            val after = listOf(osEn("Gillat på TV:n", "Liked on this TV"), osEn("Sparat på TV:n", "Saved on this TV"), osEn("Lyssna igen", "Listen again"))
                .firstNotNullOfOrNull { t -> f.rows.indexOfFirst { it.title == t }.takeIf { it >= 0 } } ?: -1
            when {
                at >= 0 && row == null -> f.copy(rows = f.rows.filterIndexed { i, _ -> i != at })
                at >= 0 && row != null -> f.copy(rows = f.rows.toMutableList().also { it[at] = row })
                row != null && f.rows.isNotEmpty() && !f.loading && musicMood.value == null ->
                    f.copy(rows = f.rows.toMutableList().also { it.add(if (after >= 0) after + 1 else minOf(1, it.size), row) })
                else -> f
            }
        }
    }

    /**
     * Neon Tokyo OS, signed out: the TV's own playlists of songs on the music tab, after the rows
     * the box keeps itself, made again as one is saved to (function critic round 20 found them in
     * the Library alone).
     */
    private fun songListsNow() {
        val rows = YtLocalLists.songListRows()
        music.update { f ->
            if (f.rows.isEmpty() || f.loading || musicMood.value != null) return@update f
            val kept = f.rows.filter { !YtLocalLists.isListType(it.type) }
            val mine = listOf(osEn("Artister du följer", "Artists you follow"), osEn("Gillat på TV:n", "Liked on this TV"), osEn("Sparat på TV:n", "Saved on this TV"), osEn("Lyssna igen", "Listen again"))
            val after = mine.firstNotNullOfOrNull { t -> kept.indexOfFirst { it.title == t }.takeIf { it >= 0 } } ?: 0
            val now = kept.toMutableList().also { it.addAll((after + 1).coerceAtMost(it.size), rows) }
            if (now.map { it.title to it.items.map { v -> v.id } } == f.rows.map { it.title to it.items.map { v -> v.id } }) f else f.copy(rows = now)
        }
    }

    private fun listenAgainNow() {
        // (Neon Tokyo OS: what was saved on this TV, shown as it is saved or taken out)
        // (signed out only, and right after Listen again, where the music home puts it: function
        // critic round 17 found it added at the foot, signed in too)
        val saved = if (YtEngine.account.value == null) MusicListens.savedRow() else null
        // (and the songs liked here, signed out, after it: function critic round 17)
        val liked = if (YtEngine.account.value == null) MusicListens.likedRow() else null
        music.update { f ->
            val title = osEn("Gillat på TV:n", "Liked on this TV")
            val at = f.rows.indexOfFirst { it.title == title }
            val after = f.rows.indexOfFirst { it.title == osEn("Sparat på TV:n", "Saved on this TV") }.takeIf { it >= 0 }
                ?: f.rows.indexOfFirst { it.title == osEn("Lyssna igen", "Listen again") }
            when {
                at >= 0 && liked == null -> f.copy(rows = f.rows.filterIndexed { i, _ -> i != at })
                at >= 0 && liked != null -> f.copy(rows = f.rows.toMutableList().also { it[at] = liked })
                liked != null && f.rows.isNotEmpty() && !f.loading && musicMood.value == null ->
                    f.copy(rows = f.rows.toMutableList().also { it.add(if (after >= 0) after + 1 else minOf(1, it.size), liked) })
                else -> f
            }
        }
        // (what was heard here cleared: the evenings of it go too)
        if (com.lumera.app.os.NeonOs.active && MusicDiary.empty) music.update { f ->
            if (f.rows.none { r -> r.items.firstOrNull()?.id?.startsWith(MusicDiary.CARD) == true }) f
            else f.copy(rows = f.rows.filterNot { r -> r.items.firstOrNull()?.id?.startsWith(MusicDiary.CARD) == true })
        }
        music.update { f ->
            val title = osEn("Sparat på TV:n", "Saved on this TV")
            val at = f.rows.indexOfFirst { it.title == title }
            val again = f.rows.indexOfFirst { it.title == osEn("Lyssna igen", "Listen again") }
            when {
                at >= 0 && saved == null -> f.copy(rows = f.rows.filterIndexed { i, _ -> i != at })
                at >= 0 && saved != null -> f.copy(rows = f.rows.toMutableList().also { it[at] = saved })
                saved != null && f.rows.isNotEmpty() && !f.loading && musicMood.value == null ->
                    f.copy(rows = f.rows.toMutableList().also { it.add(if (again >= 0) again + 1 else minOf(1, it.size), saved) })
                else -> f
            }
        }
        // (led by the way back to the music last played, while none plays: [YtSession])
        val row = YtSession.lead(MusicListens.row())
        if (row == null) {
            music.update { f -> f.copy(rows = f.rows.filterNot { it.title == osEn("Lyssna igen", "Listen again") && it.raw == null }) }
            return
        }
        music.update { f ->
            val at = f.rows.indexOfFirst { it.title == row.title }
            when {
                at >= 0 -> f.copy(rows = f.rows.toMutableList().also { it[at] = row })
                f.rows.isNotEmpty() && !f.loading && musicMood.value == null -> f.copy(rows = f.rows.take(1) + row + f.rows.drop(1))
                else -> f
            }
        }
    }

    val tab = MutableStateFlow(YtTab.Home)
    val stack = MutableStateFlow<List<YtScreen>>(emptyList())
    val focused = MutableStateFlow<YtVideo?>(null)

    /** Asked to put the focus in the search field (from the Search pill, or OK on Search in the menu). */
    val searchFocus = MutableStateFlow(0L)
    /** What is typed in Search, kept while you browse other tabs. */
    val searchQuery = MutableStateFlow("")

    /**
     * Neon Tokyo OS: the search was opened from the music (its tab, or Now Playing): YouTube Music's
     * own answer comes first. Read as it opens (function critic round 6: tested after the tab had
     * already become Search, it was never true, and YouTube Music could not be searched).
     */
    val searchMusic = MutableStateFlow(false)

    /** Neon Tokyo OS: when the words searched for came from outside the page ([find]): the first thing found takes the focus. */
    val landAsked = MutableStateFlow(0L)

    /** Neon Tokyo OS: what was said to the remote, or sent from the phone's, searched for with the filters it names ([YtAsk]). */
    fun find(said: String, music: Boolean) {
        // (said of the answer in front, never of one left behind another page)
        val inFront = tab.value == YtTab.Search && stack.value.isEmpty() && searchMusic.value == music
        openSearch(music = music, focus = false)
        val link = YtAsk.link(said)
        // (a video's link is opened by the search page itself, from its field, and is no word to look for)
        if (link is YtAsk.Link.Video) { searchFilter.value = 0; searchQuery.value = said.trim(); return }
        if (link != null) { openLink(link); return }
        // (something watched here before: looked for in the history, not in all of YouTube)
        if (!music) YtAsk.past(said)?.let { askPast(it); return }
        if (inFront && narrow(said)) { landAsked.value = System.nanoTime(); return }
        val asked = YtAsk.read(said, music)
        searchFilter.value = asked.filters.fold(0) { all, one -> com.lumera.app.youtube.ui.mixFilter(all, one) }
        searchQuery.value = asked.words
        landAsked.value = System.nanoTime()
        Log.i("NeonYouTube", "find: \"${asked.words.take(40)}\" filter ${searchFilter.value}${if (music) ", music" else ""}")
        search(asked.words)
    }

    /**
     * Neon Tokyo OS: [said] of the answer on the page ("only the long ones") puts its filters on it and
     * asks again for the same words ([YtAsk.narrows]); false: there is no answer, or it is said of
     * something else.
     */
    internal fun narrow(said: String): Boolean {
        val words = searchQuery.value.trim()
        if (!com.lumera.app.os.NeonOs.active || searchMusic.value || words.isEmpty() || searchedFor != words) return false
        val filters = YtAsk.narrows(said) ?: return false
        // (said, it is put on: a chip already chosen is not let go of by its own name)
        val to = if (0 in filters) 0 else filters.fold(searchFilter.value) { all, one -> if (all > 0 && all and one == one) all else com.lumera.app.youtube.ui.mixFilter(all, one) }
        Log.i("NeonYouTube", "find: \"${words.take(40)}\" narrowed to filter $to")
        if (to != searchFilter.value) { searchFilter.value = to; search(words) }
        return true
    }

    /** Neon Tokyo OS: a playlist's or a channel's link typed, pasted or sent into the search opens what it is. */
    internal fun openLink(link: YtAsk.Link) {
        scope.launch {
            when (link) {
                is YtAsk.Link.Video -> Unit
                is YtAsk.Link.Playlist -> if (link.music) push(YtScreen.MusicPage("VL" + link.id.removePrefix("VL"), "")) else {
                    val id = link.id.removePrefix("VL")
                    suspend fun read() = kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { YtMusicApi.page("VL$id") }.getOrNull() }
                    fun row(page: YtMusicApi.MusicPage) = YtRow(page.title.ifBlank { "Playlist" }, page.songs.mapIndexed { i, v -> v.copy(kind = YtVideo.Kind.Video, playlistId = id, playlistIndex = i) }, null, 0)
                    // (the page at once, its shape there while it is read: ten seconds of a line of words; critic round 74)
                    push(YtScreen.Grid("Playlist", "PLAYLIST") { read()?.let { row(it) }?.takeIf { it.items.isNotEmpty() } })
                }
                is YtAsk.Link.Channel -> {
                    toast("Opening the channel\u2026")
                    val name = kotlinx.coroutines.withTimeoutOrNull(6_000) { runCatching { YtEngine.channelUploads(link.id) }.getOrNull() }?.items?.firstOrNull { it.channel.isNotBlank() }?.channel.orEmpty()
                    push(YtScreen.Channel(link.id, name.ifBlank { "Channel" }))
                }
                // (a channel's name in its link is only found by a search for it)
                is YtAsk.Link.Handle -> {
                    if (searchMusic.value) openSearch(music = false, focus = false)
                    searchFilter.value = com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.TYPE_CHANNEL
                    searchQuery.value = link.name
                    landAsked.value = System.nanoTime()
                    search(link.name)
                }
            }
        }
    }

    fun openSearch(music: Boolean = tab.value == YtTab.Music || stack.value.any { it == YtScreen.NowPlaying }, focus: Boolean = true) {
        if (com.lumera.app.os.NeonOs.active && searchMusic.value != music) {
            searchMusic.value = music
            // (the other kind's chips: the chosen one starts from All)
            searchFilter.value = 0
            // (the other kind's answer to the same words would stand as this one's)
            searchedFor = ""
            Log.i("NeonYouTube", "search: ${if (music) "YouTube Music first" else "YouTube"}")
        }
        tab.value = YtTab.Search
        // (passing over the rail's Search shows it without taking the focus there)
        if (focus) searchFocus.value = System.nanoTime()
    }

    /** A song picked while music plays, waiting for "in the queue / next / now". */
    val pendingAdd = MutableStateFlow<Pair<YtVideo, YtRow?>?>(null)
    /** Neon Tokyo OS: the corner video stands over the page's foot now: a page of rows ends beside it. */
    val corner = MutableStateFlow(false)
    /** Neon Tokyo OS: the playlist whose card is being given another name. */
    val renaming = MutableStateFlow<YtVideo?>(null)
    /** ... with one's own word for it ([YtMine.call]), not a new name for a list of one's own */
    var renamingMine = false

    /** Neon Tokyo OS: the account's own playlist [id] called [name] from now on, its card and its row at once. */
    fun rename(id: String, name: String, was: String) {
        toast("Renamed")
        scope.launch { if (!YtAtOnce.rename(id, name, was)) toast("YouTube didn\u2019t take the name, try again") }
    }
    /** The "listen together" card over the tabs: the party's code and QR for the phones. */
    val partySheet = MutableStateFlow(false)

    /** A short note at the top ("Tillagd i kön"), with the time so the same text shows again. */
    val toast = MutableStateFlow<Pair<String, Long>?>(null)
    fun toast(text: String) { toast.value = text to System.nanoTime() }

    /**
     * Neon Tokyo OS: a card YouTube was told "Not interested" in, taken out of every tab's rows it
     * stands in, as YouTube's own app takes it away (function critic round 17: it stayed in its row).
     */
    /** Neon Tokyo OS: cards taken out this session, kept out of the music tab as its rows are made again (function critic round 26). */
    // (kept for the process, not this screen's model, and left out of every feed as it loads and
    // pages on: a card turned down came back on Home when it reloaded; function critic round 27)
    private val droppedIds = HomeRows.dropped

    /** Neon Tokyo OS: a card brought back (Restore): the rows may show it again. */
    /**
     * Neon Tokyo OS: where each turned-down card stood (its feed, its row's title, its place), so
     * taking the "no" back puts it back there at once, not at the next reload: function critic
     * round 27 found an undone card still missing from the row it was taken from.
     */
    private val droppedFrom = HashMap<String, List<Triple<MutableStateFlow<Feed>, String, Pair<Int, YtVideo>>>>()

    fun undropCard(id: String) {
        YtDropped.take(listOf(id))
        if (com.lumera.app.os.NeonOs.active) becauseNow()
        val places = droppedFrom.remove(id) ?: return
        places.forEach { (f, title, at) ->
            f.update { feed ->
                if (feed.rows.any { r -> r.items.any { it.id == id } }) feed
                else feed.copy(rows = feed.rows.map { r ->
                    if (r.title != title) r else r.copy(items = r.items.toMutableList().apply { add(at.first.coerceIn(0, size), at.second) })
                })
            }
        }
    }

    /** A row of the music tab that is one's own: what is turned down stays in it. */
    private fun ownMusic(r: YtRow): Boolean = YtLocalLists.isListType(r.type) || r.title in setOf("Listen again", "Lyssna igen", "Liked songs", "Gillade låtar", "Liked on this TV", "Gillat på TV:n",
        "Saved on this TV", "Sparat på TV:n", "Your playlists", "Dina spellistor")

    /** What was just turned down: a page that reads its own list (a subject's, "More like this") lets it go too. */
    internal val turnedDown = kotlinx.coroutines.flow.MutableSharedFlow<(YtVideo) -> Boolean>(extraBufferCapacity = 4)

    /** Neon Tokyo OS: what [out] says goes, out of all that is put forward beside the feeds' own rows: on air now, the Shorts, what fits the time one has, the three on the table, a subject's page. */
    private fun dropBeside(out: (YtVideo) -> Boolean) {
        fun YtRow.less(): YtRow? = if (items.none(out)) this else copy(items = items.filterNot(out)).takeIf { it.items.isNotEmpty() }
        homeExtras.update { x -> x.copy(live = x.live?.less(), shorts = x.shorts?.less()) }
        forTime.update { f -> if (f.rows.none { r -> r.items.any(out) }) f else f.copy(rows = f.rows.mapNotNull { it.less() }) }
        hand.update { h -> if (h == null || h.run.none(out)) h else Hand(h.run.filterNot(out), h.from - h.run.take(h.from).count(out), h.why, h.deal, h.later).also { it.picked = h.picked }.takeIf { it.up.isNotEmpty() } }
        turnedDown.tryEmit(out)
        HomeRows.turned.value++
    }

    /** Neon Tokyo OS: every card [out] says goes (a channel turned down), from every feed at once. */
    fun dropWhere(out: (YtVideo) -> Boolean) {
        // (what is recommended only: Library and Subscriptions are one's own and stay as they are,
        // as YouTube's "Don't recommend channel" leaves them; function critic round 40)
        dropBeside(out)
        homeExtras.update { x -> if (x.because.none { r -> r.items.any(out) }) x else x.copy(because = x.because.map { r -> r.copy(items = r.items.filterNot(out)) }) }
        // (and the music tab's rows of one's own keep their songs: Listen again, the likes, the
        // playlists and what is saved here; function critic round 43 found them stripped)
        listOf(home, explore, music).forEach { f ->
            val keep = { r: YtRow -> f === music && ownMusic(r) }
            f.update { feed ->
                if (feed.rows.none { r -> !keep(r) && r.items.any(out) }) feed
                else feed.copy(rows = feed.rows.map { r -> if (!keep(r) && r.items.any(out)) r.copy(items = r.items.filterNot(out)) else r }.filter { it.items.isNotEmpty() })
            }
        }
    }

    /** Whether [r] of [f] keeps what was turned down: one's own list, not what YouTube puts forward. (What was played lately is put forward again: it doesn't.) */
    private fun ownList(f: MutableStateFlow<Feed>, r: YtRow): Boolean = f === music && ownMusic(r) && r.title != osEn("Lyssna igen", "Listen again")

    fun dropCard(id: String) {
        val os = com.lumera.app.os.NeonOs.active
        if (os) YtDropped.put(id)
        // (nor on the table, where three are laid to choose from, or in what plays after them; nor
        // next by itself: turned down under the video playing, it began when that one ended)
        if (os) { dropBeside { it.id == id }; YtPlayback.dropped(id) }
        if (os) homeExtras.update { x -> x.copy(subs = x.subs?.let { r -> if (r.items.none { it.id == id }) r else r.copy(items = r.items.filterNot { it.id == id }).takeIf { it.items.isNotEmpty() } }) }
        if (os) homeExtras.update { x -> if (x.because.none { r -> r.items.any { it.id == id } }) x else x.copy(because = x.because.map { r -> r.copy(items = r.items.filterNot { it.id == id }) }) }
        val places = ArrayList<Triple<MutableStateFlow<Feed>, String, Pair<Int, YtVideo>>>()
        // (Neon Tokyo OS: what is recommended, and the page it was turned down on: a film in Watch
        // later or a playlist was gone from there too, as if taken out of it; critics, round 47)
        val from = if (!os) listOf(home, explore, music, library, subscriptions, searchResults)
            else listOf(home, explore, music) + when (tab.value) { YtTab.Subscriptions -> listOf(subscriptions); YtTab.Search -> listOf(searchResults); else -> emptyList() }
        from.forEach { f ->
            val its = { r: YtRow -> r.items.any { it.id == id } && !(os && ownList(f, r)) }
            // (a row left with nothing is let go, as before: there is no row to put it back into)
            if (os) f.value.rows.filter(its).forEach { r -> r.items.indexOfFirst { it.id == id }.takeIf { it >= 0 && r.items.size > 1 }?.let { places += Triple(f, r.title, it to r.items[it]) } }
            f.update { feed ->
                if (feed.rows.none(its)) feed
                else feed.copy(rows = feed.rows.map { r -> if (its(r)) r.copy(items = r.items.filter { it.id != id }) else r }.filter { it.items.isNotEmpty() })
            }
        }
        if (places.isNotEmpty()) droppedFrom[id] = places
    }

    /** Neon Tokyo OS: the card the focus was to go back to is gone: the page's first takes it. */
    val focusLost = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The card that had focus before a screen opened on top, to give it back afterwards. */
    var lastFocus: FocusRequester? = null
    /** Neon Tokyo OS: the same, of the tab under the screens: their own cards take [lastFocus]. */
    var tabFocus: FocusRequester? = null

    /** Neon Tokyo OS: YouTube opened again hours later: the page begins from its top ([freshStart]). */
    val toTop = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Neon Tokyo OS: back in YouTube after hours away, nothing playing: Home from its top, as if just
     * opened, not the page a search was left on last night (gap critic, 25 Dec).
     */
    fun freshStart() {
        places.intValue++
        stack.value = emptyList()
        tab.value = YtTab.Home
        pendingAdd.value = null
        partySheet.value = false
        renaming.value = null
        lastFocus = null
        tabFocus = null
        focusedRow = null
        touched = false
        // (nor how long one had then)
        stepTime(YtWhen.Time.Any)
        // (nor last night's search, its words and its filters)
        searchQuery.value = ""
        clearSearch()
        toTop.tryEmit(Unit)
    }

    /**
     * Neon Tokyo OS: the tab in front asked for again once its rows are twenty minutes old, whether
     * someone browses it, comes back to it from a video or back to YouTube: asked only as a tab was
     * chosen, an evening on Home kept the afternoon's rows (gap critic, 25 Dec).
     */
    fun fresher() {
        if (!com.lumera.app.os.NeonOs.active || !ready || stack.value.isNotEmpty()) return
        val f = when (tab.value) { YtTab.Home -> home; YtTab.Music -> music; YtTab.Library -> library; YtTab.Subscriptions -> subscriptions; YtTab.Explore -> explore; else -> return }.value
        // (a mood's shelves are what was chosen: they stay as they are)
        if (tab.value == YtTab.Music && musicMood.value != null) return
        // (a page that says it couldn't load is asked for again once YouTube can be reached: a line
        // down behind a router that stayed up never says that it is back; resilience critic, 25 Dec)
        // (each tab has its own wait: another that failed isn't held back by the first one's)
        if (againTab != tab.value) { againJob?.cancel(); againWait = 30_000L; againTab = tab.value }
        if (f.rows.isEmpty() && f.error != null && !f.loading && againJob?.isActive != true) {
            val t = tab.value
            againJob = scope.launch {
                if (YtPlayback.reaches() && tab.value == t && stack.value.isEmpty() && refreshIfFailed(t)) {
                    Log.i("NeonYouTube", "$t couldn't load: asked for again by itself")
                    // (ever more seldom while YouTube is there and answers with nothing)
                    againWait = (againWait * 2).coerceAtMost(15 * 60_000L)
                }
                delay(againWait)
            }
            return
        }
        if (f.rows.isNotEmpty()) againWait = 30_000L
        if (f.rows.isEmpty() || !f.stale || !YtPlayback.onlineNow()) return
        // (never under a thumb on its way through the rows)
        if (touched && android.os.SystemClock.uptimeMillis() - touchedAt < 4_000L) return
        Log.i("NeonYouTube", "${tab.value} asked for again, ${(System.currentTimeMillis() - f.loadedAt) / 60_000} min old")
        ensure(tab.value)
    }

    private var againJob: Job? = null
    private var againTab: YtTab? = null
    private var againWait = 30_000L

    private val jobs = HashMap<MutableStateFlow<Feed>, Job>()

    fun push(screen: YtScreen) {
        // (a guest's sign-in would become the box's own account)
        if (screen == YtScreen.SignIn && com.lumera.app.os.NeonOs.active && YtGuest.on.value) { toast("Guest mode is on: end it under Account to sign in"); return }
        stack.update { it.filterNot { s -> s == screen } + screen }
    }
    fun pop(): Boolean {
        val s = stack.value
        if (s.isEmpty()) return false
        stack.value = s.dropLast(1)
        return true
    }
    /** Neon Tokyo OS: [now] in the place of [was] (a card's page that turned out to be another kind of page). */
    fun swap(was: YtScreen, now: YtScreen) = stack.update { l -> if (l.none { it === was }) l else l.filterNot { it == now }.map { if (it === was) now else it } }
    fun popTo(predicate: (YtScreen) -> Boolean) = stack.update { list -> list.filterNot(predicate) }

    /** Set once the signed-in account is known; feeds wait for it. */
    var ready = false

    fun ensure(t: YtTab) {
        if (!ready) return
        when (t) {
            // Signed out, YouTube's TV home can come back empty: trending fills it instead
            YtTab.Home -> if (home.value.stale) {
                loadHomeExtras()
                load(home, maxRows = 40, fallback = {
                // Trending first; if YouTube sends nothing signed out, what's popular in search and music
                if (com.lumera.app.os.NeonOs.active) osHomeFallback()
                else flow { for (f in listOf({ YtEngine.trending() }, { YtEngine.search("populärt idag") }, { YtEngine.music() })) emitAll(f().catch { }) }
            }) { YtEngine.home() }
            }
            YtTab.Music -> if (music.value.stale) loadMusic()
            YtTab.Library -> if (library.value.stale) loadLibrary()
            YtTab.Subscriptions -> if (subscriptions.value.stale) loadSubscriptions()
            YtTab.Explore -> if (explore.value.stale) load(explore, maxRows = 24) { exploreRows() }
            else -> Unit
        }
    }

    /** Throws away everything, for a new account. */
    fun resetAll() {
        places.intValue++
        listOf(home, music, library, subscriptions, explore, searchResults).forEach { jobs[it]?.cancel(); it.value = Feed() }
        homeExtras.value = HomeExtras()
        pastJob?.cancel(); past.value = emptyList(); hand.value = null
        stepTime(YtWhen.Time.Any)
        usualAt = 0L
        // (the card the focus was on is gone with them: the first that comes takes it; critic round 76)
        if (com.lumera.app.os.NeonOs.active) { lastFocus = null; tabFocus = null }
        // (what led was the one's before: Play would have started it)
        renaming.value = null
        lead = null
        musicLead = null
        tastesJob?.cancel(); mixAsked = false; YtTastes.over()
        YtPagesKept.clear()
        // (another account's pages are never shown to this one: gone from the disk too)
        // (but only set aside for a guest, and back at once after one)
        val turned = guestTurned()
        val os = com.lumera.app.os.NeonOs.active
        if (os && !turned && !YtGuest.on.value) KeptPages.clear()
        musicMood.value = null
        shownMood = null
        allMusic = null
        moodsKept.clear()
        if (os && turned) {
            Kept.guest = YtGuest.on.value
            Kept.email = YtEngine.account.value?.ident
            Kept.diskWho = null
            touched = false
            if (Kept.guest == false) { scope.launch { readDisk().join(); ensure(tab.value) }; return }
        }
        ensure(tab.value)
    }

    /** Neon Tokyo OS: the network came back (pages that failed, a channel or a music page, load again). */
    val networkBack = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Neon Tokyo OS: a tab whose page failed and shows nothing loads again (true: it does). */
    fun refreshIfFailed(t: YtTab): Boolean {
        val f = when (t) {
            YtTab.Home -> home; YtTab.Music -> music; YtTab.Library -> library; YtTab.Subscriptions -> subscriptions; YtTab.Explore -> explore
            else -> return false
        }
        // (and the last visit's rows, shown while the network was away: read afresh where they stand)
        if (com.lumera.app.os.NeonOs.active) {
            val waiting = f.value.note != null && !f.value.loading
            listOf(home, music, library, subscriptions, explore).forEach { x -> x.update { if (it.note != null && !it.loading) it.copy(loadedAt = 0L) else it } }
            if (waiting) { ensure(t); return true }
        }
        if (f.value.rows.isNotEmpty() || f.value.error == null || f.value.loading) return false
        refresh(t)
        return true
    }

    fun refresh(t: YtTab) {
        val flow = when (t) {
            YtTab.Home -> home; YtTab.Music -> music; YtTab.Library -> library; YtTab.Subscriptions -> subscriptions; YtTab.Explore -> explore
            else -> return
        }
        flow.value = Feed()
        // (Try again goes with its note: what comes takes the focus; critic round 76)
        if (com.lumera.app.os.NeonOs.active && t == tab.value && !railOpen) { lastFocus = null; tabFocus = null }
        ensure(t)
    }

    /** What the results on screen were searched for; the same words again fetch nothing new. */
    var searchedFor = ""
        private set

    /** Neon Tokyo OS: the search's filter (SmartTube's SearchOptions bits; 0: everything). */
    val searchFilter = MutableStateFlow(0)
    private var searchedWith = 0

    /** Neon Tokyo OS: the results of a search in one channel ([YtScreen.ChannelSearch]). */
    val channelResults = MutableStateFlow(Feed())

    /**
     * Neon Tokyo OS: the history looked through by itself ([OwnSearch.IN_HISTORY]): the account's as far as it
     * has been read, some pages more while one looks, with what this TV alone knows put in by its time.
     */
    internal val past = MutableStateFlow<List<YtVideo>>(emptyList())
    /** ... more of it is on its way: nothing in it is said to be missing yet. */
    internal val pastBusy = MutableStateFlow(false)
    private var pastJob: Job? = null
    /** Its pages of YouTube's, of some forty each. */
    private val PAST_PAGES = 6

    internal fun readPast() {
        pastJob?.cancel()
        pastBusy.value = YtEngine.account.value != null
        pastJob = scope.launch {
            // (while more of it is read, what stood there from last time stays until this is as long: cards went away under the focus)
            fun lay(row: YtRow?, done: Boolean) {
                val now = OwnSearch.merged(row?.items.orEmpty().filter { it.playable && !it.isShorts }.distinctBy { it.id }, LocalResume.history(200).filter { !it.isShorts }) { LocalResume.whenSeen(it) }
                if (done || now.size >= past.value.size) past.value = now
            }
            var row = if (YtEngine.account.value == null) null else YtLists.library().firstOrNull { it.list == YtLists.HISTORY }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { lay(row, done = YtEngine.account.value == null) }
            if (YtEngine.account.value == null) return@launch
            if (row == null) row = runCatching { YtEngine.history() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
            for (page in 1..PAST_PAGES) {
                val r = row ?: break
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { lay(r, done = false) }
                if (!r.canGrow) break
                val more = runCatching { YtEngine.more(r) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() ?: break
                row = r.grownBy(more)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { lay(row, done = true) }
            Log.i("NeonYouTube", "history: ${past.value.size} videos to look through")
        }.also { job -> job.invokeOnCompletion { if (pastJob === job) pastBusy.value = false } }
    }

    /** Taken out of the history: gone from the search in it too. */
    internal fun forgotten(id: String) = past.update { l -> if (l.none { it.id == id }) l else l.filterNot { it.id == id } }

    /** What was asked for of the history in words ([YtAsk.past]), until its page has taken it up. */
    internal val pastAsked = MutableStateFlow<YtAsk.Before?>(null)

    /** The history opened on what [b] asks for of it. */
    internal fun askPast(b: YtAsk.Before) {
        Log.i("NeonYouTube", "find: \"${b.words.take(40)}\" in the history (${b.past.word})")
        pastAsked.value = b
        fun its(s: YtScreen?) = (s as? YtScreen.ChannelSearch)?.channelId == OwnSearch.IN_HISTORY
        if (its(stack.value.lastOrNull())) return
        popTo { its(it) }
        push(YtScreen.ChannelSearch(OwnSearch.IN_HISTORY, "History"))
    }

    /** The words looked for in the history, asked of all of YouTube. */
    internal fun searchEverywhere(words: String) {
        popTo { true }
        openSearch(music = false)
        searchFilter.value = 0
        searchQuery.value = words
        search(words)
        landAsked.value = System.nanoTime()
    }
    /** Neon Tokyo OS: the titles each channel's page showed this session, for its own search's suggestions. */
    val channelTitles = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private var channelSearched = ""
    /** Whether [query] was asked for in this channel. */
    fun askedIn(channelId: String, query: String): Boolean = channelSearched == "$channelId/${query.trim()}"

    fun searchChannel(channelId: String, title: String, query: String) {
        val q = query.trim()
        val key = "$channelId/$q"
        if (q.isBlank() || (key == channelSearched && (channelResults.value.loading || channelResults.value.rows.isNotEmpty()))) return
        channelSearched = key
        load(channelResults, maxRows = 4) {
            kotlinx.coroutines.flow.flow {
                val os = com.lumera.app.os.NeonOs.active
                // (Neon Tokyo OS: the channel's own search waits a search's 20 s, not a page's 35, and
                // YouTube's search for the words and the channel's name starts beside it at 6 s, its
                // videos alone: run 517's channel search spun for good, and one after the other the
                // two took up to 50 s; function critic round 12)
                // (the first answer with videos wins, whichever it is, and the fallback starts at
                // once when the channel's own search comes back empty: the own search was waited for
                // first, up to 20 s; function critic round 13)
                kotlinx.coroutines.coroutineScope {
                    val first = kotlinx.coroutines.CompletableDeferred<YtRow?>()
                    val lock = Any()
                    var pending = if (os) 2 else 1
                    fun done(r: YtRow?) { synchronized(lock) { pending--; if (r != null) first.complete(r) else if (pending == 0) first.complete(null); Unit } }
                    val goNow = kotlinx.coroutines.CompletableDeferred<Unit>()
                    val ownJob = launch {
                        val own = (if (os) kotlinx.coroutines.withTimeoutOrNull(20_000) { YtEngine.channelSearch(channelId, q) } else YtEngine.channelSearch(channelId, q))
                            ?.takeIf { it.items.isNotEmpty() }
                        Log.i("NeonYouTube", "channel search $title \"$q\": ${own?.items?.size ?: 0}")
                        if (own == null) goNow.complete(Unit)
                        done(own?.let { if (it.title.isBlank()) it.copy(title = osEn("På $title", "On $title")) else it })
                    }
                    val fallbackJob = if (os) launch {
                        kotlinx.coroutines.withTimeoutOrNull(6_000) { goNow.await() }
                        val hits = kotlinx.coroutines.withTimeoutOrNull(15_000) { YtEngine.search("$title $q").firstOrNull { list -> list.any { r -> r.items.isNotEmpty() } } }.orEmpty()
                            .flatMap { it.items }.filter { it.playable && it.channelId == channelId }.distinctBy { it.id }
                        Log.i("NeonYouTube", "channel search $title \"$q\": ${hits.size} (from YouTube's search)")
                        done(hits.takeIf { it.isNotEmpty() }?.let { YtRow(osEn("På $title", "On $title"), it, null, 0) })
                    } else null
                    val row = first.await()
                    ownJob.cancel(); fallbackJob?.cancel()
                    if (row != null) emit(listOf(row))
                }
            }
        }
    }

    fun clearChannelSearch() {
        jobs[channelResults]?.cancel()
        channelSearched = ""
        channelResults.value = Feed()
    }

    /** Neon Tokyo OS: YouTube Music's songs for a video search that names some, by its words ([search]). */
    val searchSongs = MutableStateFlow<Pair<String, YtRow>?>(null)
    private var songsJob: Job? = null

    /** The songs [q] names, one row among the videos: YouTube's own answer leads with a song's video, live takes and covers. */
    private fun songsFor(q: String) {
        songsJob?.cancel()
        if (searchSongs.value?.first != q) searchSongs.value = null
        if (q.length < 3) return
        songsJob = scope.launch {
            val row = runCatching { YtMusicApi.searchKind(q, -1) }.getOrNull()?.firstOrNull() ?: return@launch
            if (!OwnSearch.musical(q, row.items)) return@launch
            Log.i("NeonYouTube", "search: ${row.items.size} songs beside the videos for \"${q.take(40)}\"")
            searchSongs.value = q to YtRow("Songs", row.items.take(12), null, 0)
        }
    }

    fun search(query: String) {
        val q = query.trim()
        // (Neon Tokyo OS: YouTube Music's chips are below 0, only while the search is the music's)
        val filter = searchFilter.value.let { if (it < 0 && !searchMusic.value) 0 else it }
        if (q.isBlank() || (q == searchedFor && filter == searchedWith && (searchResults.value.loading || searchResults.value.rows.isNotEmpty()))) return
        val filterChanged = filter != searchedWith
        val loadedWas = searchResults.value.loadedAt
        // (one of YouTube Music's kinds after another is one grid after another: it stands back too)
        val withWas = searchedWith
        searchedFor = q
        searchedWith = filter
        // Neon Tokyo OS: searched from the music (its tab, or Now Playing's Search & queue):
        // YouTube Music's own answer first (the top result, songs, albums, artists), YouTube's after
        val forMusic = com.lumera.app.os.NeonOs.active && filter <= 0 && searchMusic.value
        // (a filter starts the answer afresh: the last one's cards would stand under the new chips)
        // (Neon Tokyo OS: there they stand back until the new ones come, not a page gone empty at the
        // press; critic round 72)
        if (filterChanged) searchResults.update { if (com.lumera.app.os.NeonOs.active && (!searchMusic.value || filter < 0 && withWas < 0) && it.rows.isNotEmpty()) it.copy(old = true) else Feed() }
        // (other words: the last ones' hits stand back too while these are waited for, so nobody presses one of
        // them for an answer; a quick answer comes before they do; critic round 74)
        else if (com.lumera.app.os.NeonOs.active && searchResults.value.rows.isNotEmpty()) scope.launch {
            delay(260)
            if (searchedFor == q && searchedWith == filter) searchResults.update { if (it.loading && it.loadedAt == loadedWas) it.copy(old = true) else it }
        }
        musicComing.value = false
        if (com.lumera.app.os.NeonOs.active) { if (!forMusic && filter == 0) songsFor(q) else { songsJob?.cancel(); if (searchMusic.value) searchSongs.value = null } }
        load(searchResults, maxRows = 12) {
            if (!forMusic) YtEngine.search(q, filter)
            else if (filter < 0) kotlinx.coroutines.flow.flow {
                val kind = YtMusicApi.searchKind(q, filter)
                if (kind == null) musicNoAnswerAt = System.currentTimeMillis() else emit(kind)
            }
            else kotlinx.coroutines.flow.flow { kotlinx.coroutines.coroutineScope {
                // (both are asked at once: YouTube's answer waited for the music's whole; critic round 72)
                var lost: Throwable? = null
                val theirs = YtEngine.search(q).catch { lost = it }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED).produceIn(this)
                val ytm = async { runCatching { YtMusicApi.searchOrNull(q) }.getOrNull() }
                // (a slow YouTube Music no longer holds back what YouTube has found: critic round 73)
                kotlinx.coroutines.withTimeoutOrNull(2_500) { ytm.join() }
                // (only the first few of its rows then: the music comes over them, and the room is its own; critic round 74)
                var given = 0
                val after = ArrayList<YtRow>()
                if (!ytm.isCompleted) {
                    musicComing.value = true
                    while (!ytm.isCompleted) {
                        val part = kotlinx.coroutines.selects.select<List<YtRow>?> {
                            ytm.onJoin { null }
                            theirs.onReceiveCatching { it.getOrNull() }
                        } ?: break
                        val now = part.take((5 - given).coerceAtLeast(0))
                        given += now.size
                        after += part.drop(now.size)
                        if (now.isNotEmpty()) emit(now)
                    }
                }
                val asked = try { ytm.await() } finally { musicComing.value = false }
                if (asked == null) musicNoAnswerAt = System.currentTimeMillis()
                // (YouTube's results still come, so the music's silence is said beside them, not
                // hidden under them: function critic round 16)
                if (asked == null) { toast(osEn("YouTube Music svarade inte: bara YouTubes träffar", "YouTube Music didn\u2019t answer: YouTube\u2019s results only")); Log.i("NeonYouTube", "music search: YouTube Music didn't answer \"${q.take(40)}\", YouTube's results only") }
                val music = asked.orEmpty()
                    .filterNot { it.title.equals("Episodes", true) || it.title.equals("Podcasts", true) || it.title.equals("Profiles", true) }
                if (music.isNotEmpty()) emit(music.take(6))
                if (after.isNotEmpty()) emit(after)
                for (part in theirs) emit(part)
                lost?.let { throw it }
            } }
        }
    }

    /** Neon Tokyo OS: YouTube's hits stand there already and YouTube Music's, which go over them, are still on their way. */
    val musicComing = MutableStateFlow(false)

    /** Neon Tokyo OS: when YouTube Music last left a music search unanswered (function critic round 15). */
    @Volatile private var musicNoAnswerAt = 0L

    /** The field emptied: no results either, as on YouTube. */
    fun clearSearch() {
        jobs[searchResults]?.cancel()
        songsJob?.cancel()
        searchSongs.value = null
        searchedFor = ""
        // (Neon Tokyo OS: new words begin with no filter: "Live" from last night's search stood over
        // the next one, scrolled out of sight, and what was looked for wasn't there)
        if (com.lumera.app.os.NeonOs.active) searchFilter.value = 0
        searchResults.value = Feed()
    }

    /** Fetches the next page of [row] in [feed] and puts it in place. */
    fun more(feed: MutableStateFlow<Feed>, row: YtRow) {
        if (!row.canGrow || growing.contains(row.raw?.nextPageKey)) return
        val key = row.raw?.nextPageKey ?: return
        growing += key
        scope.launch {
            val more = runCatching { YtEngine.more(row) }.getOrNull()
            // Neon Tokyo OS: a page that didn't come keeps the row's place in the list, to be asked
            // for again a few seconds on (one failure used to stop that row growing for good)
            if (more == null && com.lumera.app.os.NeonOs.active) {
                Log.i(tag, "next page of ${row.title} didn't come: asked again later")
                // (at once: the row waits by itself before it asks again, and an ask in between was lost; critic round 75)
                growing -= key
                return@launch
            }
            // (Neon Tokyo OS, signed out: the next page without the videos disliked or turned
            // down on this TV, as the first page was: function critic round 21)
            // (only where YouTube recommends: a playlist, a search or a channel keeps them on every
            // page of it, not only on its first; critics, round 47)
            val puts = !com.lumera.app.os.NeonOs.active || ((feed === home || feed === explore || feed === music) && !ownList(feed, row))
            val page = more?.let { m -> YtLocalLists.nope().takeIf { it.isNotEmpty() && puts }?.let { nope -> m.copy(items = m.items.filter { it.id !in nope }) } ?: m }
                ?.let { m -> if (com.lumera.app.os.NeonOs.active && puts && droppedIds.isNotEmpty()) m.copy(items = m.items.filter { it.id !in droppedIds }) else m }
                // (and without the channels turned down here: function critic round 40 found them back
                // on a row's next page; only in the recommending feeds, as the first page: the
                // channel's own page, search and Subscriptions keep it; function critic round 41)
                ?.let { m -> if (com.lumera.app.os.NeonOs.active && (feed === home || feed === explore || feed === music) && m.items.any { YtLocalLists.channelTurnedDown(it) }) m.copy(items = m.items.filterNot { YtLocalLists.channelTurnedDown(it) }) else m }
            // (what the channels put up goes on in rows of six, as the page began: [YtWhen.grown])
            if (com.lumera.app.os.NeonOs.active && feed === subscriptions && page != null && row.items.none { it.kind == YtVideo.Kind.Channel })
                feed.update { f -> f.copy(rows = YtWhen.grown(f.rows, row.raw, page) { v -> (v.watchedPercent > 0 && YtLists.over(v.watchedPercent, v.durationMs)) || LocalResume.done(v.id) }) }
            else feed.update { f -> f.copy(rows = f.rows.map { if (it.raw === row.raw) it.grownBy(page) else it }) }
            // The Shorts fetched beside the home feed grow in their own place
            if (feed === home) homeExtras.update { x -> if (x.shorts?.raw === row.raw) x.copy(shorts = x.shorts!!.grownBy(page)) else x }
            growing -= key
        }
    }

    private val growing = HashSet<String>()

    /**
     * Neon Tokyo OS, signed out with an empty YouTube home: rows with a subject each (music videos,
     * trailers, gaming) instead of one search for "popular today", which brought clips of seconds
     * and tag soup (critic 2026-12-17). Shorts stay in their own row, never among the videos.
     */
    /**
     * Neon Tokyo OS: the Explore tab, YouTube's own browse pages one after another, each one's
     * first rows under its own name (the TV answer often leaves a page's first shelf unnamed or
     * calls it after the page's id), and what streams live now at the end. A page YouTube doesn't
     * answer is left out, not an error.
     */
    private fun exploreRows(): Flow<List<YtRow>> = flow {
        val seen = HashSet<String>()
        // (all asked at once, 12 s each, shown in their order as they come: one after the other
        // a slow page held every later one back 20 s; function critic round 12)
        kotlinx.coroutines.coroutineScope {
            // (Music first; no Trending: YouTube retired that page in 2025 and it gave nothing, while
            // Live now waited on it; Live now is asked with the rest; function critic rounds 13, 14)
            val live = async { runCatching { kotlinx.coroutines.withTimeoutOrNull(12_000) { YtEngine.liveNow() } }.getOrNull() }
            // (two of tonight's subjects first, those this TV watches most among them, then YouTube's own pages and
            // the news of the day last: it opened on politics and live sport; looks critic round 80)
            val tonight = YtShelves.tonight(YtShelves.ALL.filterNot { it.second in setOf("Music videos", "Trailers", "Gaming", "News", "Sports", "Live") }, 2)
            val subjects = tonight.map { it.second }
            fun most(name: String) = if (name == "Music" || name in subjects) 1 else 3
            fun least(name: String) = if (name == "Music" || name in subjects) 1 else 2
            val pages = (tonight.map { (query, name) ->
                name to { YtEngine.search(query).map { rs -> rs.take(1).map { r -> r.copy(items = r.items.filter { v -> !v.isShorts && (v.durationMs == 0L || v.durationMs > 61_000L) }) } } }
            } + listOf<Pair<String, () -> Flow<List<YtRow>>>>(
                // (music in one row: it has a tab of its own, and its three rows stood over all the rest; critic
                // of finding something to watch, 26 Dec)
                "Gaming" to { YtEngine.gaming() }, "Music" to { YtEngine.music() },
                "Sports" to { YtEngine.sports() }, "News" to { YtEngine.news() }
            )).map { (name, page) ->
                name to async {
                    runCatching { kotlinx.coroutines.withTimeoutOrNull(12_000) { page().catch { }.firstOrNull() } }
                        .onFailure { if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it }.getOrNull().orEmpty()
                }
            }
            // (a page YouTube left empty is filled from a search on its subject, so Explore is
            // never one thin row: function critic round 15)
            val stand = mapOf("Music" to "official music video", "Gaming" to "gaming highlights", "News" to "news today", "Sports" to "sports highlights")
            suspend fun filler(q: String) = runCatching { kotlinx.coroutines.withTimeoutOrNull(10_000) { YtEngine.search(q).catch { }.firstOrNull() } }
                .onFailure { if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it }.getOrNull().orEmpty()
            // (asked for as soon as the page is known to be thin, not when its turn comes: critic round 73)
            val fills = pages.associate { (name, job) ->
                name to async { if (job.await().count { r -> r.items.count { it.playable } >= 4 } < least(name)) stand[name]?.let { filler(it) } else null }
            }
            var liveDone = false
            // (what each page itself has, first, and a page that is slow passed by after a moment and laid as it
            // comes; the rows a search fills in with after all of them: one slow page or search held back every
            // page after it; critic round 75)
            val thin = ArrayList<Pair<String, List<YtRow>>>()
            suspend fun lay(name: String, rows: List<YtRow>) {
                // (up to three rows a page, as the pages have them: function critic round 14)
                // (and each video once on the page: a report stood in News and again in National news;
                // critic, 26 Dec, round 2)
                val here = HashSet(seen)
                var kept = emptyList<YtRow>()
                for (r in rows) {
                    if (kept.size >= most(name)) break
                    val left = r.items.filter { v -> v.playable && v.id !in here }.distinctBy { it.id }
                    if (left.size < 4) continue
                    here += left.map { it.id }
                    kept = kept + r.copy(items = left)
                }
                if (kept.size < least(name)) thin += name to kept
                Log.i("NeonYouTube", "explore: $name ${kept.size} rows of ${rows.size}")
                kept.flatMap { it.items }.forEach { seen += it.id }
                // (a page's later rows under their own names, not "Music · ..." again: the dot read
                // as a sort as on a channel's rows, looks critic round 16, m-113)
                if (kept.isNotEmpty()) emit(kept.mapIndexed { i, r -> if (i == 0) r.copy(title = name) else r.copy(title = if (r.title.isBlank() || r.title == "More") "More ${name.lowercase()}" else r.title) })
            }
            // (what streams live now under the pages and over the news, less what a page above already showed)
            suspend fun layLive() {
                if (liveDone) return
                liveDone = true
                live.await()?.let { l -> l.copy(items = l.items.filter { it.id !in seen }) }?.takeIf { it.items.size >= 3 }?.let { l ->
                    seen += l.items.map { it.id }
                    emit(listOf(l))
                }
            }
            val late = ArrayList<Pair<String, kotlinx.coroutines.Deferred<List<YtRow>>>>()
            // (a second and a half for them all together: each had its own, and four slow ones held the
            // first row that had come back for six; speed critic, round 29)
            val until = android.os.SystemClock.elapsedRealtime() + 1_500
            var laid = 0
            for ((name, job) in pages) {
                // (the news waits for the pages still to come over it, unless there is nothing else yet)
                if (name == "News" && laid > 0 && late.isNotEmpty()) { late += name to job; continue }
                if (name == "News" && live.isCompleted) layLive()
                if (!job.isCompleted && kotlinx.coroutines.withTimeoutOrNull((until - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(1)) { job.join(); true } == null) { late += name to job; continue }
                lay(name, job.await())
                laid++
            }
            while (late.isNotEmpty()) {
                val of = late.filter { it.first != "News" }.ifEmpty { late }
                val next = kotlinx.coroutines.selects.select<Pair<String, kotlinx.coroutines.Deferred<List<YtRow>>>> { of.forEach { p -> p.second.onJoin { p } } }
                late.remove(next)
                if (next.first == "News" && live.isCompleted) layLive()
                lay(next.first, next.second.await())
            }
            layLive()
            // (and a page left with one row only gets a second from a search on it: function critic round 16
            // found Gaming kept one row of two)
            for ((name, kept) in thin) stand[name]?.let { q ->
                val found = fills[name]?.await() ?: filler(q)
                val more = found.take(1).map { r -> r.copy(title = if (kept.isEmpty()) name else "More ${name.lowercase()}", items = r.items.filter { v -> v.playable && v.id !in seen && !v.isShorts && (v.durationMs == 0L || v.durationMs > 61_000L) }.distinctBy { it.id }) }
                    .filter { it.items.size >= 4 }
                if (more.isEmpty()) return@let
                Log.i("NeonYouTube", "explore: $name ${if (kept.isEmpty()) "filled" else "given a second row"} from a search")
                more.flatMap { it.items }.forEach { seen += it.id }
                emit(more)
            }
        }
    }

    /** As many that fit on Home and nothing more is asked for ([stepTime]). */
    private val TIME_ENOUGH = 24

    private fun osHomeFallback(): Flow<List<YtRow>> = flow {
        emitAll(YtEngine.trending().catch { })
        // (four of them, others each day: the same four rows met one every evening; gap critic, 25 Dec)
        for ((query, name) in YtShelves.tonight(YtShelves.ALL, 4)) {
            emitAll(
                YtEngine.search(query).take(1).map { rs ->
                    rs.take(1).map { r -> r.copy(title = name, items = r.items.filter { v -> !v.isShorts && (v.durationMs == 0L || v.durationMs > 61_000L) }) }
                        .filter { it.items.size >= 4 }
                }.catch { }
            )
        }
        emitAll(YtEngine.music().catch { })
    }

    private fun load(target: MutableStateFlow<Feed>, maxRows: Int, fallback: (() -> Flow<List<YtRow>>)? = null, source: () -> Flow<List<YtRow>>) {
        jobs[target]?.cancel()
        // An old feed being refreshed stays on screen until the new rows arrive (no skeleton flash)
        // (search results too: they refine live as letters are typed, without a spinner between)
        // (Neon Tokyo OS: a tab's rows stay until most of the fresh answer is there, then change
        // places with it under the focus ([HomeRows.freshen]): its first three rows alone took the
        // place of a whole page; gap critic, 25 Dec)
        val held = com.lumera.app.os.NeonOs.active && target !== searchResults && target !== channelResults && target.value.rows.isNotEmpty()
        target.value = if (target.value.rows.isNotEmpty()) target.value.copy(loading = true, error = null) else Feed(loading = true)
        var rows = emptyList<YtRow>()
        var landed = !held
        var threw = false
        fun show(loading: Boolean) {
            if (!landed && loading && rows.size < 10) return
            landed = true
            val fresh = HomeRows.keepGrown(target.value.rows, rows.take(maxRows))
            target.value = Feed(if (held) freshen(target.value.rows, fresh) else fresh, loading = loading, loadedAt = System.currentTimeMillis())
        }
        // (Neon Tokyo OS: a search or a channel's own search finds what was turned down here too,
        // so it can be found again on purpose; the feeds leave it out: function critic round 22)
        // (nor one's own lists: the Library's rows, and what the followed channels put up)
        // (but a video turned down in Subscriptions itself stays out of it as it is read again)
        val own = com.lumera.app.os.NeonOs.active && (target === library || target === subscriptions)
        val pass: (List<YtRow>) -> List<YtRow> = if (target === subscriptions && own) { rs -> HomeRows.withoutDropped(rs) } else if (target === searchResults || target === channelResults || own) { rs -> rs } else { rs -> HomeRows.withoutDropped(YtLocalLists.without(rs)).let { l -> if (target === home) YtPassed.last(l) else l } }
        jobs[target] = scope.launch {
            val askedAt = System.currentTimeMillis()
            source()
                .catch { e ->
                    Log.w(tag, "Feed failed", e)
                    threw = true
                    if (!held) target.update { it.copy(loading = false, error = if (rows.isEmpty()) osEn("YouTube svarar inte just nu", "YouTube isn't answering right now") else null) }
                }
                .collect { chunk ->
                    rows = (rows + pass(chunk)).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    show(true)
                    if (rows.size >= maxRows) throw StopFeed()
                }
            // (Neon Tokyo OS: a first ask that ran out of time is said at once, not asked a second
            // whole time in silence: function critic round 11 waited 71 s for the error; it is
            // this ask's own time, not another list's that went unanswered meanwhile)
            val ranOut = com.lumera.app.os.NeonOs.active && rows.isEmpty() &&
                System.currentTimeMillis() - askedAt >= (if (target === searchResults || target === channelResults) 19_000L else YtEngine.ROWS_MS - 1_000L)
            if (rows.isEmpty() && !ranOut) {
                // One quiet second try before anything else: a dropped connection is the usual cause
                delay(1_500)
                source().catch { e -> Log.w(tag, "Feed retry failed", e) }.collect { chunk ->
                    rows = (rows + pass(chunk)).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    show(true)
                    if (rows.size >= maxRows) throw StopFeed()
                }
            }
            // (with no network and the last page still up, nothing more is asked for)
            if (rows.isEmpty() && fallback != null && !(held && !YtPlayback.onlineNow())) {
                fallback().catch { e -> Log.w(tag, "Fallback failed", e) }.collect { chunk ->
                    rows = (rows + pass(chunk)).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    show(true)
                    if (rows.size >= 8) throw StopFeed()
                }
            }
            if (held && rows.isEmpty()) { stays(target); return@launch }
            if (held) show(false)
            // Nothing found: the last answer's rows must not stay up as if they were this one's
            // (Neon Tokyo OS: a list that went unanswered says so, not "no results": function
            // critic round 10 met "No results" for a search YouTube never answered)
            val unanswered = ranOut || (com.lumera.app.os.NeonOs.active && YtEngine.noAnswerAt >= askedAt && System.currentTimeMillis() - askedAt >= 19_000L)
            val musicUnanswered = com.lumera.app.os.NeonOs.active && target === searchResults && musicNoAnswerAt >= askedAt
            // (a search with the network gone said that YouTube had nothing)
            val cutOff = com.lumera.app.os.NeonOs.active && rows.isEmpty() && !unanswered && target === searchResults && (threw || !YtPlayback.onlineNow())
            target.update { it.copy(rows = if (rows.isEmpty()) emptyList() else it.rows, old = false, unanswered = rows.isEmpty() && (unanswered || musicUnanswered || cutOff), loading = false, loadedAt = System.currentTimeMillis(), error = if (rows.isEmpty()) (if (musicUnanswered) osEn("YouTube Music svarade inte. Försök igen", "YouTube Music didn\u2019t answer. Try again") else if (unanswered || cutOff) osEn("YouTube svarade inte. Försök igen", "YouTube didn\u2019t answer. Try again") else if (target === searchResults) osEn("Inga träffar på YouTube", "No results on YouTube") else if (target === channelResults) osEn("Inget på kanalen matchar", "Nothing on this channel matches") else osEn("YouTube svarar inte just nu", "YouTube isn't answering right now")) else null) }
            Log.i("NeonYouTube", "feed rows=${target.value.rows.size}")
        }.also { job ->
            job.invokeOnCompletion { e -> if (e is StopFeed) { if (held) show(false) else target.update { it.copy(loading = false) }; Log.i("NeonYouTube", "feed rows=${target.value.rows.size}") } }
        }
    }

    private var extrasJob: Job? = null
    private var resumeJob: Job? = null

    /**
     * Back from a video: "Fortsätt titta" is fetched again so the one just watched is first, with
     * its progress. A moment's wait lets YouTube save where you stopped first.
     */
    fun refreshResume() {
        // (Neon Tokyo OS: signed out, the videos begun on this TV, kept here: function critic
        // round 18 found the places kept and Continue watching never shown)
        if (YtEngine.account.value == null) {
            if (com.lumera.app.os.NeonOs.active) { homeExtras.update { it.copy(resume = localResume()) }; scope.launch { seriesNow() } }
            return
        }
        resumeJob?.cancel()
        resumeJob = scope.launch {
            delay(2_500)
            val askedAt = System.currentTimeMillis()
            val r = HomeRows.withNext(HomeRows.resume(runCatching { YtEngine.history() }.getOrNull()))
            // (Neon Tokyo OS: the last one begun seen to its end: the row goes, it stood there offering
            // what was just watched; only an answer that didn't come leaves it)
            if (r == null && (!com.lumera.app.os.NeonOs.active || YtEngine.failedAt >= askedAt)) return@launch
            // the same videos in the same order: nothing to redraw under the remote
            if (homeExtras.value.resume?.items?.map { it.id to it.watchedPercent } == r?.items?.map { it.id to it.watchedPercent }) return@launch
            homeExtras.update { it.copy(resume = pinned(it.resume, r), ready = true) }
            // (its card shows the episode that goes on in the row above it)
            seriesNow()
        }
    }

    /** Where you left off and the Shorts, beside YouTube's own home feed. */
    /** Home's own ask for its Shorts is on its way. */
    val shortsComing = MutableStateFlow(false)
    @Volatile private var shortsAsk = 0
    private fun loadHomeExtras() {
        extrasJob?.cancel()
        extrasJob = scope.launch {
            val signedIn = YtEngine.account.value != null
            launch {
                seriesNow()
                // (a show seen as far as it went, and its next episode out since: it leads Home again)
                if (com.lumera.app.os.NeonOs.active && runCatching { YtShows.news() }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else false }) {
                    seriesNow()
                    homeExtras.update { it.copy(resume = pinned(it.resume, HomeRows.withNext(it.resume))) }
                }
            }
            becauseNow()
            chosenNow()
            shortsComing.value = true
            shortsAsk++
            val asked = shortsAsk
            val shorts = launch {
                runCatching { YtEngine.shorts() }.getOrNull()?.let { s ->
                    // (nor a channel's turned down here: function critic round 40)
                    val kept = if (com.lumera.app.os.NeonOs.active) HomeRows.recommended(s) else s
                    homeExtras.update { it.copy(shorts = pinned(it.shorts, kept)) }
                }
            }
            shorts.invokeOnCompletion { if (asked == shortsAsk) shortsComing.value = false }
            // Neon Tokyo OS: a row of what streams live now, YouTube's Live page in brief
            if (com.lumera.app.os.NeonOs.active) launch {
                runCatching { YtEngine.liveNow() }.getOrNull()?.let { l -> homeExtras.update { it.copy(live = pinned(it.live, HomeRows.recommended(l))) } }
            }
            if (signedIn) {
                // (whom the account follows, once: a channel's card then says whether it is one of them)
                if (com.lumera.app.os.NeonOs.active && YtEngine.subscribedTo == null) launch { runCatching { YtEngine.subscribedChannels() } }
                val subs = if (com.lumera.app.os.NeonOs.active) async {
                    runCatching { YtEngine.subscriptions() }.getOrNull()
                        ?.let { r -> r.copy(title = osEn("Senaste från dina kanaler", "Latest from your subscriptions"), items = latest(r.items), raw = null) }
                } else null
                val askedAt = System.currentTimeMillis()
                val resume = HomeRows.withNext(HomeRows.resume(runCatching { YtEngine.history() }.getOrNull()))
                // (Neon Tokyo OS: Home's first rows wait for what one was watching, not for the channels'
                // latest as well, more than a moment: critic round 73)
                if (com.lumera.app.os.NeonOs.active && !homeExtras.value.ready && kotlinx.coroutines.withTimeoutOrNull(400) { subs?.await() } == null)
                    homeExtras.update { it.copy(resume = pinned(it.resume, resume) ?: it.resume, ready = true) }
                val latest = subs?.await()
                // (Neon Tokyo OS: an answer that didn't come takes nothing away)
                val lost = com.lumera.app.os.NeonOs.active && YtEngine.failedAt >= askedAt
                homeExtras.update { it.copy(resume = pinned(it.resume, resume) ?: it.resume.takeIf { lost }, subs = pinned(it.subs, latest) ?: it.subs.takeIf { lost }, subsAt = if (latest != null) System.currentTimeMillis() else it.subsAt, ready = true) }
                seriesNow()
            } else {
                homeExtras.update { it.copy(resume = pinned(it.resume, localResume()), subs = it.subs.takeIf { com.lumera.app.os.NeonOs.active && YtFollows.all().isNotEmpty() }, ready = true) }
                seriesNow()
                // (Neon Tokyo OS, signed out: the newest from the channels followed on this TV, as
                // the account's subscriptions are shown signed in: function critic round 18)
                if (com.lumera.app.os.NeonOs.active && YtFollows.all().isNotEmpty()) launch { followedNow() }
            }
            shorts.join()
        }
    }

    /** Neon Tokyo OS: Home's "Your series" as the shows followed here stand now. */
    private suspend fun seriesNow() {
        if (!com.lumera.app.os.NeonOs.active) return
        val going = homeExtras.value.resume?.items.orEmpty()
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { YtShows.row(going) }.getOrNull() }
        if (r?.items?.size != homeExtras.value.series?.items?.size) Log.i("NeonYouTube", "your series: ${r?.items?.size ?: 0} on Home")
        homeExtras.update { it.copy(series = pinned(it.series, r)) }
    }

    /** ... and the show [id] taken out of it, at once (none: made again). */
    fun showsChanged(id: String? = null) {
        if (id != null) homeExtras.update { x -> x.copy(series = x.series?.let { r -> r.copy(items = r.items.filterNot { it.id == id }) }?.takeIf { it.items.size >= YtShows.least }) }
        scope.launch { seriesNow() }
    }

    /** [video] taken out of Continue watching, from its card's menu. */
    fun letGo(video: YtVideo) {
        val card = homeExtras.value.resume?.items?.firstOrNull { it.id == video.id } ?: video
        YtLetGo.let(card)
        homeExtras.update { x -> x.copy(resume = x.resume?.let { r -> r.copy(items = r.items.filterNot { it.id == video.id }) }?.takeIf { it.items.isNotEmpty() }) }
        Log.i("NeonYouTube", "continue watching: ${video.id} let go at ${card.watchedPercent} %")
    }

    /** The tests' box: the rows asked for now. */
    fun becauseAgain() = becauseNow()

    private var becauseJob: Job? = null
    private var becauseAt = 0L

    /** Neon Tokyo OS: Home's "Because you watched ..." rows, made (again) from what was watched here last. */
    private fun becauseNow() {
        if (!com.lumera.app.os.NeonOs.active) return
        becauseJob?.cancel()
        becauseAt = android.os.SystemClock.uptimeMillis()
        becauseJob = scope.launch {
            val signedOut = YtEngine.account.value == null
            val besides = homeExtras.value.resume?.items.orEmpty().mapTo(HashSet()) { it.id }
            val rows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                try { YtBecause.rows(if (signedOut) 2 else 1, besides) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Log.w("NeonYouTube", "because you watched: nothing", e); null }
            } ?: return@launch
            // (what was passed over for three evenings goes last in them too, as in YouTube's own rows)
            homeExtras.update { x -> x.copy(because = if (rows.isEmpty()) rows else freshen(x.because, YtPassed.last(rows)), becauseFirst = signedOut) }
        }
    }

    /** Home's row of the newest from one's channels: what is still to see, two of a channel's before the others have had theirs. */
    private fun latest(items: List<YtVideo>): List<YtVideo> =
        YtWhen.spread(items.filter { !it.isShorts && !LocalResume.done(it.id) && !YtLists.over(it.watchedPercent, it.durationMs) }).take(16)

    private var followedJob: Job? = null

    /** Neon Tokyo OS, signed out: Home's row of the newest from the channels followed on this TV, made (again). */
    private fun followedNow() {
        followedJob?.cancel()
        followedJob = scope.launch {
            if (YtFollows.all().isEmpty()) { homeExtras.update { it.copy(subs = null) }; return@launch }
            val vids = latest(runCatching { YtFollows.rows() }.getOrNull().orEmpty().drop(1).flatMap { it.items })
            if (vids.isEmpty() && !YtPlayback.onlineNow()) return@launch
            homeExtras.update { it.copy(subs = pinned(it.subs, vids.takeIf { v -> v.isNotEmpty() }?.let { v -> YtRow(osEn("Senaste från kanalerna du följer", "Latest from channels you follow"), v, null, 0) }), subsAt = System.currentTimeMillis()) }
        }
    }

    /** Neon Tokyo OS, signed out: "Continue watching" from the videos begun on this TV (null: none, or not the OS). */
    private fun localResume(): YtRow? = if (!com.lumera.app.os.NeonOs.active) null
        else HomeRows.withNext(LocalResume.watching(60).filter { HomeRows.goesOn(it) && !YtLists.over(it.watchedPercent, it.durationMs) && !YtLetGo.gone(it) }.take(20).takeIf { it.isNotEmpty() }?.let { YtRow(osEn("Fortsätt titta", "Continue watching"), it, null, 0) })

    private class StopFeed : kotlinx.coroutines.CancellationException("enough rows")

    /** Neon Tokyo OS: YouTube Music's moods over the music tab, and the one picked (null: all of it). */
    val musicMoods = Kept.musicMoods
    val musicMood = Kept.musicMood
    private var shownMood: YtMusicParse.Mood?
        get() = Kept.shownMood
        set(v) { Kept.shownMood = v }

    /** Neon Tokyo OS: every liked song found among the account's liked videos (the Liked songs row's See all page). */
    private var likedSongs: List<YtVideo>
        get() = HomeRows.likedSongsNow
        set(v) { HomeRows.likedSongsNow = v; likedCount.value = v.size }

    /** Neon Tokyo OS: how many liked songs are known now (the Liked songs page grows with it). */
    val likedCount = MutableStateFlow(0)
    private val LIKED_ROW_MAX = 40
    private val LIKED_SONGS_MAX = 500
    private val LIKED_PAGES_MAX = 40

    /** Neon Tokyo OS: whether more pages of liked videos are still being read for Liked songs. */
    val likedReading = MutableStateFlow(false)

    /** Neon Tokyo OS: how many liked songs there are, "+" while more are read (the row's See all tile). */
    fun likedSongsNote(): String = "${likedSongs.size}${if (likedReading.value) "+" else ""} songs"

    /** Neon Tokyo OS: the Liked songs row's whole page, when it was narrowed from liked videos (null: it pages as it is). */
    fun likedSongsAll(): YtRow? = likedSongs.takeIf { it.size >= 3 }?.let { all ->
        // (as songs, so the page is square and plays them as the music tab's row does)
        YtRow(osEn("Gillade låtar", "Liked songs"), all.map { if (it.kind == YtVideo.Kind.Video) it.copy(kind = YtVideo.Kind.Music) else it }, null, 0, list = YtLists.LIKES)
    }
    /** The mood whose rows are on screen now (null: all of it): a failed mood goes back to it (function critic round 25). */
    private var landedMood: YtMusicParse.Mood? = null
    /** Neon Tokyo OS: the music tab without a mood as it last stood, and the shelves of the moods seen last. */
    private var allMusic: Feed? = null
    private val moodsKept = LinkedHashMap<String, Pair<Long, List<YtRow>>>()

    /**
     * Neon Tokyo OS: the moods in the order first seen, new ones at the end: YouTube Music sends them
     * in another order from one visit to the next, and the chips swapped places under the eye
     * (function critic round 26, m-121 against m-143).
     */
    private fun steadyMoods(found: List<YtMusicParse.Mood>): List<YtMusicParse.Mood> {
        if (!com.lumera.app.os.NeonOs.active) return found
        return synchronized(moodOrder) {
            found.forEach { if (it.name !in moodOrder) moodOrder += it.name }
            found.sortedBy { moodOrder.indexOf(it.name) }
        }
    }
    private val moodOrder get() = Kept.moodOrder

    /** Neon Tokyo OS: a mood picked over the music tab (again, or null: back to all of it). */
    fun pickMood(mood: YtMusicParse.Mood?) {
        val m = if (mood == musicMood.value) null else mood
        musicMood.value = m
        Log.i("NeonYouTube", "music mood: ${m?.name ?: "all"}")
        loadMusic()
    }

    private var tastesJob: Job? = null

    /** Neon Tokyo OS: a face of "Who do you like?" pressed ([YtTastes]); with the third of them, their mix comes to lead the tab. */
    fun likes(face: YtVideo) {
        YtPagesKept.warm(face)
        if (tastesJob?.isActive == true) return
        val asked = YtTastes.toggle(face)?.takeIf { it.making } ?: return
        tastesJob = scope.launch {
            val songs = runCatching { YtTastes.songs(asked) }.getOrDefault(emptyList())
            ensureActive()
            // (a guest came in, or someone signed in: it is not asked any more)
            if (YtTastes.now.value == null) return@launch
            val picks = if (songs.size < 2) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MusicListens.choose(songs); runCatching { MusicListens.picks() }.getOrNull() }
            ensureActive()
            if (YtTastes.now.value == null) return@launch
            if (picks == null || picks.items.size < 6) {
                if (songs.size >= 2) MusicListens.unchoose(songs)
                Log.w("NeonYouTube", "tastes: no mix from ${songs.size} songs")
                YtTastes.again()
                YtPlayback.say("YouTube Music didn\u2019t answer, try again")
                return@launch
            }
            Log.i("NeonYouTube", "tastes: the mix is made, ${picks.items.size} songs from ${songs.size} artists")
            // (a mood picked meanwhile keeps its page: the mix is there when it is left)
            if (musicMood.value != null) { YtTastes.over(); return@launch }
            mixAsked = true
            if (music.value.loading) loadMusic() else music.update { f ->
                val named = if (f.rows.any { it.title.equals(picks.title, true) }) picks.copy(title = osEn("Valt \u00E5t dig", "Picked for you")) else picks
                f.copy(rows = listOf(named.copy(items = listOf(MusicListens.mixCard(named)) + named.items)) + f.rows)
            }
            kotlinx.coroutines.withTimeoutOrNull(40_000) { music.first { f -> f.rows.any { r -> r.items.any { it.id == MusicListens.MIX_ID } } } }
            YtTastes.made()
            // (the row folds itself as the mix takes the focus: [FeedScreen]; with the tab left meanwhile, here)
            delay(4_000)
            mixAsked = false
            YtTastes.over()
        }
    }

    private fun loadMusic() {
        jobs[music]?.cancel()
        // (Neon Tokyo OS: a mood's shelves take the place of the rows on screen once they come,
        // so the chips and the focus on them stay put meanwhile)
        val moodSwitch = com.lumera.app.os.NeonOs.active && music.value.rows.isNotEmpty() && (musicMood.value != null || shownMood != null)
        // (Neon Tokyo OS: all of it kept as it stood, and each mood seen: back to one is there at once; critic round 73)
        if (moodSwitch && landedMood == null && shownMood == null && !music.value.loading) allMusic = music.value
        if (moodSwitch && musicMood.value == null) allMusic?.takeIf { System.currentTimeMillis() - it.loadedAt in 0 until 20 * 60_000L }?.let { was ->
            shownMood = null
            landedMood = null
            music.value = was.copy(loading = false, old = false, error = null)
            Log.i("NeonYouTube", "music: all of it back as it stood")
            return
        }
        shownMood = musicMood.value
        // (Neon Tokyo OS: the last visit's rows stay until the whole fresh tab is there, up to 12 s)
        val held = com.lumera.app.os.NeonOs.active && !moodSwitch && musicMood.value == null && music.value.rows.isNotEmpty()
        var landed = !held
        val startedAt = System.currentTimeMillis()
        music.value = if (moodSwitch || held) music.value.copy(loading = true, old = moodSwitch) else Feed(loading = true)
        jobs[music] = scope.launch {
            val signedIn = YtEngine.account.value != null
            if (!signedIn) { likedSongs = emptyList(); likedReading.value = false; HomeRows.likedOwner = null; HomeRows.likedComplete = false; HomeRows.likedFullAt = 0L }
            // Your own music first: liked music on top, your playlists under it, then YouTube's
            // music feed. All three are fetched at once and each shows the moment it arrives.
            var liked: YtRow? = null
            var playlists: YtRow? = null
            var rows = emptyList<YtRow>()
            // Neon Tokyo OS: YouTube Music's own home (quick picks, albums, mixes, charts) after
            // your own music, and the TV app's music rows (music videos) after that
            var musicHome = emptyList<YtRow>()
            var ytmCame = false
            // (Neon Tokyo OS: Quick picks from this box's own listening, at the top: MusicListens.picks)
            var picks: YtRow? = null
            // (Neon Tokyo OS: the evenings with music here, to play once more: [MusicDiary])
            var evenings: YtRow? = null
            // (Neon Tokyo OS: what their own artists have put out: [YtNewMusic]; up beside Listen again
            // while it is news, among one's own rows after)
            val newest = if (com.lumera.app.os.NeonOs.active && musicMood.value == null) runCatching { YtNewMusic.row() }.getOrNull() else null
            val newsFirst = newest != null && YtNewMusic.news()
            // (a mood picked: its shelves alone, as YouTube Music shows them under its chip)
            val mood = if (com.lumera.app.os.NeonOs.active) musicMood.value else null
            fun publish(loading: Boolean) {
                // (a job replaced by a newer one, a mood picked meanwhile, writes nothing more:
                // function critic round 24 saw a cancelled job's answer put the whole home over a mood)
                if (!isActive) return
                val waited = System.currentTimeMillis() - startedAt
                if (!landed && loading && (waited < 12_000L || (musicHome.isEmpty() && waited < 25_000L))) return
                val firstLiked = liked?.items?.firstOrNull()?.key
                val tvRows = ytmCame || !com.lumera.app.os.NeonOs.active
                // (YouTube Music's own shelves without an artist who rests, or a song disliked here)
                val shelves = if (com.lumera.app.os.NeonOs.active) YtLocalLists.without(musicHome) else musicHome
                val all = if (mood != null) shelves else buildList<YtRow> {
                    // (named apart from a shelf of YouTube Music's own with the same name)
                    val picksRow = picks?.let { p -> if (musicHome.any { it.title.equals(p.title, true) }) p.copy(title = osEn("Valt åt dig", "Picked for you")) else p }
                        // (Neon Tokyo OS: led by "Your mix", the picks and an endless radio after them:
                        // function critic round 39)
                        ?.let { p -> if (com.lumera.app.os.NeonOs.active && p.items.size >= 6 && p.items.none { it.id == MusicListens.MIX_ID }) p.copy(items = listOf(MusicListens.mixCard(p)) + p.items) else p }
                    // (Neon Tokyo OS: this box's own Listen again after YouTube Music's first shelf,
                    // where YouTube Music has its own: see MusicListens; with Quick picks of the
                    // box's own on top, right under them, the two that are the listener's together)
                    // (signed out it leads the tab, so it doesn't wait for YouTube Music: function critic round 23)
                    val again = if (com.lumera.app.os.NeonOs.active && (ytmCame || YtEngine.account.value == null)) YtSession.lead(MusicListens.row()) else null
                    // (Neon Tokyo OS: the albums and playlists saved on this TV, signed out, right
                    // after Listen again: function critic round 17 found them some 13 rows down)
                    val saved = if (com.lumera.app.os.NeonOs.active && YtEngine.account.value == null) MusicListens.savedRow() else null
                    val likedHere = if (com.lumera.app.os.NeonOs.active && YtEngine.account.value == null) MusicListens.likedRow() else null
                    // (and the artists followed here, signed out: function critic round 19)
                    val artistsHere = if (com.lumera.app.os.NeonOs.active && YtEngine.account.value == null) YtFollows.artistsRow() else null
                    // (and the TV's own playlists of songs after them: function critic round 20)
                    val songLists = if (com.lumera.app.os.NeonOs.active && YtEngine.account.value == null) YtLocalLists.songListRows() else emptyList()
                    // (Neon Tokyo OS: one order whenever each comes, Listen again, then Quick picks:
                    // function critic round 25 found the two swapping places between visits; the rows
                    // keep their keys by name, HomeRows.keys, so the one in focus stays in focus)
                    // (and the account's Liked songs and playlists after them, where a row that comes
                    // late lands under the focus, never over it: function critic round 26)
                    // (Neon Tokyo OS: a mix for each artist played most, right after Quick picks:
                    // function critic round 42)
                    val mixed = if (com.lumera.app.os.NeonOs.active && picksRow != null) runCatching { MusicListens.mixedRow() }.getOrNull() else null
                    val mine = listOfNotNull(again, newest.takeIf { newsFirst }, picksRow, mixed, evenings, newest.takeIf { !newsFirst }, liked, playlists, saved, likedHere, artistsHere) + songLists
                    // (signed out, what this TV kept comes first, before YouTube Music's public
                    // shelves: looks critic round 22 found it below a stranger's first shelf)
                    // (Neon Tokyo OS: the listener's own always first, so YouTube Music's first shelf
                    // never moves from over them to under them as picks come: function critic round 26)
                    val ownFirst = com.lumera.app.os.NeonOs.active || picks != null
                    if (mine.isNotEmpty() && ownFirst) { addAll(mine); addAll(shelves) }
                    else if (mine.isNotEmpty() && musicHome.isNotEmpty()) { add(musicHome.first()); addAll(mine); addAll(musicHome.drop(1)) }
                    else { addAll(musicHome); addAll(mine) }
                    // The feed's own liked row would only repeat ours
                    // (and a row of all liked videos from YouTube's own music feed never shows: only music here)
                    // (nor what YouTube Music's own shelves already say: the TV feed's rows came a second
                    // time under them; critic of an evening with music, round 3)
                    val names = if (com.lumera.app.os.NeonOs.active) mapTo(HashSet<String>()) { HomeRows.nameKey(it.title) } else emptySet<String>()
                    if (tvRows) addAll(rows.filterNot { r -> (names.isNotEmpty() && HomeRows.nameKey(r.title) in names) || (liked != null && (HomeRows.likedTitle(r.title) || (firstLiked != null && r.items.firstOrNull()?.key == firstLiked))) || (HomeRows.likedTitle(r.title) && !HomeRows.isMusicTitle(r.title)) })
                }
                // (a card taken out with Not interested stays out as the tab is made again)
                // (one's own playlists and likes keep it)
                val kept = if (droppedIds.isEmpty()) all else all.map { r -> if (!ownList(music, r) && r.items.any { it.id in droppedIds }) r.copy(items = r.items.filter { it.id !in droppedIds }) else r }.filter { it.items.isNotEmpty() }
                val fresh = HomeRows.keepGrown(music.value.rows, kept.take(if (com.lumera.app.os.NeonOs.active) 18 else 24))
                // (nothing to show yet: the rows on screen stay)
                if (!landed && fresh.isEmpty()) return
                landed = true
                music.value = Feed(if (mood == null && landedMood == null) freshen(music.value.rows, fresh) else fresh, loading = loading, loadedAt = System.currentTimeMillis())
                landedMood = mood
            }
            // (Neon Tokyo OS: Quick picks asked for again once the account's liked songs are read;
            // MusicListens.picks makes them anew only when its seeds changed)
            fun picksAgain() = launch {
                val again = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MusicListens.picks() } }.getOrNull() ?: return@launch
                if (!isActive || again == picks) return@launch
                picks = again
                Log.i("NeonYouTube", "quick picks: made again with the account's liked songs")
                publish(music.value.loading)
            }
            if (mood != null) moodsKept[mood.name]?.takeIf { System.currentTimeMillis() - it.first in 0 until 20 * 60_000L }?.let { (_, was) ->
                musicHome = was
                ytmCame = true
                publish(false)
                return@launch
            }
            if (com.lumera.app.os.NeonOs.active && mood == null) evenings = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { MusicDiary.row() }.getOrNull() }
            if (!isActive) return@launch
            if (mood == null && !moodSwitch) publish(true)
            // (Neon Tokyo OS: the TV's music videos wait for YouTube Music's own shelves, up to a few
            // seconds, so the tab opens on music, not on a row of videos that the shelves then push
            // down: looks critic round 6 opened on "Top 20 music videos")
            val holdOff = if (com.lumera.app.os.NeonOs.active && mood == null) launch {
                delay(7_000)
                if (!ytmCame) { ytmCame = true; Log.i("NeonYouTube", "music: YouTube Music slow, the TV's rows go first"); publish(true) }
            } else null
            var moreLiked: (suspend kotlinx.coroutines.CoroutineScope.() -> Unit)? = null
            val own = if (signedIn && mood == null) launch {
                val all = runCatching { YtEngine.playlists() }.getOrNull()
                ensureActive()
                val card = HomeRows.liked(all)
                playlists = all?.let { p -> p.copy(title = osEn("Dina spellistor", "Your playlists"), items = p.items.filterNot { it === card }) }?.takeIf { it.items.isNotEmpty() }
                publish(true)
                if (card != null) {
                    val row = runCatching { YtEngine.open(card) }.getOrNull()
                    ensureActive()
                    if (row != null) {
                        // (only music on the music tab: all liked videos, memes and Shorts too, are
                        // narrowed to the songs among them, and left out when few are; Adrian, 24 Dec)
                        // (a few pages of them read first, up to 20 songs, and the narrowed row never pages on
                        // by itself: its next page, unnarrowed, brought the memes back; function critic round 25)
                        // (and the rest of them read on page by page after the row shows, up to
                        // LIKED_SONGS_MAX songs, all of them on the row's See all page: likedSongsAll)
                        if (HomeRows.isMusicLikes(card)) {
                            likedSongs = emptyList(); liked = row.copy(title = osEn("Gillade låtar", "Liked songs"), list = YtLists.LIKES)
                            // (its first songs seed Quick picks too: function critic round 31)
                            if (com.lumera.app.os.NeonOs.active) HomeRows.accountKey()?.let { k -> MusicListens.keepAccountSeeds(k, row.items) }
                            if (com.lumera.app.os.NeonOs.active && mood == null) picksAgain()
                        }
                        else {
                            // (the songs read before for this account stay, the new ones read in front of
                            // them until a known one comes: every reload began again from page one, and
                            // an open See all page and the phones fell back to some 20 songs; function
                            // critic round 27. Another account's are never kept.)
                            val owner = HomeRows.accountKey()
                            if (HomeRows.likedOwner != owner) { likedSongs = emptyList(); HomeRows.likedComplete = false; HomeRows.likedFullAt = 0L; HomeRows.likedOwner = owner }
                            val known = likedSongs
                            val knownIds = known.mapTo(HashSet()) { it.id }
                            val knownAt = HashMap<String, Int>().apply { known.forEachIndexed { i, v -> putIfAbsent(v.id, i) } }
                            var met = false
                            // (the oldest known song the fresh pages reached: every known one newer than it
                            // that they didn't bring was unliked, and goes; function critic round 28 found
                            // unliked songs kept all session)
                            // (the last one met in reading order, not the furthest back: an old song liked
                            // again comes first, and took hundreds with it; function critic round 29)
                            // (and met only where two known songs are read one after the other in their
                            // old order: a lone old song liked again, the only known one on the pages read,
                            // still cut the list there; function critic round 30. A list of one known
                            // song meets on it.)
                            var metUpTo = -1
                            var prevKnown = -1
                            val songs = LinkedHashMap<String, YtVideo>()
                            fun take(items: List<YtVideo>) = items.filter { HomeRows.looksLikeMusic(it) }.forEach {
                                val at = knownAt[it.id]
                                if (at != null && (known.size == 1 || (prevKnown in 0 until at))) { met = true; metUpTo = at }
                                prevKnown = at ?: -1
                                songs.putIfAbsent(it.id, it)
                            }
                            // (with the whole list read to its end, it alone: known songs it no longer has
                            // were unliked; function critic round 31 found them kept after the last met pair)
                            var readAll = false
                            fun merged() = (if (readAll) songs.values.toList() else songs.values + known.filterIndexed { i, it -> it.id !in songs && i > metUpTo }).take(LIKED_SONGS_MAX)
                            // (once a day it reads on to the end instead: function critic round 32)
                            val fullDue = HomeRows.likedFullDue()
                            fun doneReading() = met && HomeRows.likedComplete && !fullDue
                            // (as songs: square, played as songs, its See all counting songs)
                            fun narrowed() = merged().takeIf { it.size >= 3 }?.let { all ->
                                YtRow(osEn("Gillade låtar", "Liked songs"), all.take(LIKED_ROW_MAX).map { if (it.kind == YtVideo.Kind.Video) it.copy(kind = YtVideo.Kind.Music) else it }, null, row.type, list = YtLists.LIKES)
                            }
                            take(row.items)
                            var seen = row.items.size
                            var page: YtRow = row
                            var pages = 1
                            // (the first pages before the row shows, so it opens with a fair few)
                            while (pages < 3 && songs.size < 20 && page.canGrow && !doneReading()) {
                                page = runCatching { YtEngine.more(page) }.getOrNull()?.takeIf { it.items.isNotEmpty() } ?: break
                                take(page.items); seen += page.items.size; pages++
                            }
                            if (!isActive) return@launch
                            readAll = !page.canGrow
                            likedSongs = merged()
                            liked = narrowed()
                            // (Quick picks made again with them: read at the same time, they were still
                            // empty when the picks were made on a fresh start; function critic round 31)
                            if (com.lumera.app.os.NeonOs.active) HomeRows.accountKey()?.let { k -> MusicListens.keepAccountSeeds(k, likedSongs) }
                            if (com.lumera.app.os.NeonOs.active && mood == null) picksAgain()
                            if (!page.canGrow) { HomeRows.likedComplete = true; HomeRows.likedFullAt = System.currentTimeMillis() }
                            Log.i("NeonYouTube", "music: liked videos narrowed to ${songs.size} songs of $seen in $pages pages" + if (known.isNotEmpty()) " (${likedSongs.size} with the ${known.size} read before${if (doneReading()) ", none new after" else ""})" else "")
                            // (the rest after the tab has its last answer, never holding it back)
                            likedReading.value = page.canGrow && !doneReading()
                            moreLiked = {
                                try { while (pages < LIKED_PAGES_MAX && songs.size < LIKED_SONGS_MAX && page.canGrow && !doneReading()) {
                                    page = runCatching { YtEngine.more(page) }.getOrNull()?.takeIf { it.items.isNotEmpty() } ?: break
                                    take(page.items); seen += page.items.size; pages++
                                    if (!isActive) break
                                    readAll = !page.canGrow
                                    likedSongs = merged()
                                    if (liked == null || (liked?.items?.size ?: 0) < LIKED_ROW_MAX) { liked = narrowed(); publish(music.value.loading) }
                                }
                                    if (isActive && (!page.canGrow || songs.size >= LIKED_SONGS_MAX)) { HomeRows.likedComplete = true; HomeRows.likedFullAt = System.currentTimeMillis() }
                                } finally { likedReading.value = false }
                                Log.i("NeonYouTube", "music: liked songs read on, ${songs.size} songs of $seen in $pages pages, ${likedSongs.size} in all")
                            }
                        }
                    } else {
                        // Couldn't open it: it stays a card among the playlists instead of vanishing
                        playlists = all?.copy(title = osEn("Dina spellistor", "Your playlists"))
                    }
                    publish(true)
                }
            } else null
            if (com.lumera.app.os.NeonOs.active && mood == null) launch {
                // (the picks kept from before show at once, the fresh ones follow: function critic round 14)
                if (picks == null) picks = runCatching { MusicListens.keptPicks() }.getOrNull()
                // (the kept picks show at once, so the fresh ones take their place instead of pushing in)
                if (picks != null) publish(true)
                val fresh = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MusicListens.picks() } }.getOrNull()
                if (!isActive) return@launch
                picks = fresh ?: picks
                // (as loading as the tab is then: coming after the last answer, it must not set it loading again)
                if (picks != null) publish(music.value.loading)
            }
            val ytm = if (com.lumera.app.os.NeonOs.active) launch {
                musicHome = runCatching {
                    YtMusicApi.home(mood, onFirst = { part ->
                        // (a mood's first shelves too: it showed nothing until its last had come; critic round 73)
                        if ((mood == null || com.lumera.app.os.NeonOs.active) && musicHome.isEmpty()) { musicHome = part; ytmCame = true; publish(true) }
                    }) { found ->
                        // (shown at once, before the home's later parts and the TV's music rows)
                        val ordered = steadyMoods(found)
                        if (musicMoods.value != ordered) {
                            musicMoods.value = ordered
                            Log.i("NeonYouTube", "music moods: ${found.size} (${found.joinToString { it.name }})")
                        }
                    }
                }.getOrDefault(emptyList())
                // (a cancelled job's failure is no failure of the mood: function critic round 24 saw
                // a second quick pick reset the chip to All with a false "Couldn't load"; another mood
                // picked meanwhile put the last mood's chip back over the new one: the speed critic, round 16)
                ensureActive()
                ytmCame = true
                if (mood != null && musicHome.isNotEmpty()) { moodsKept.remove(mood.name); moodsKept[mood.name] = System.currentTimeMillis() to musicHome; while (moodsKept.size > 4) moodsKept.remove(moodsKept.keys.first()) }
                if (mood == null && YtMusicApi.moods.isNotEmpty()) musicMoods.value = steadyMoods(YtMusicApi.moods)
                // (a mood that didn't come keeps the shelves on screen and its chip goes back:
                // critic round 4 saw a failed mood wipe the tab)
                if (mood != null && musicHome.isEmpty() && moodSwitch) {
                    Log.w("NeonYouTube", "music mood ${mood.name}: YouTube Music sent nothing, the rows stay")
                    YtPlayback.say("Couldn\u2019t load ${mood.name} right now")
                    // (back to the mood on screen, not the one asked for before: a mood asked for and
                    // replaced before it came never showed; function critic round 25)
                    shownMood = landedMood
                    musicMood.value = landedMood
                    music.update { it.copy(loading = false) }
                    return@launch
                }
                publish(true)
            } else null
            if (mood == null) runCatching {
                YtEngine.music().collect { chunk ->
                    rows = (rows + YtLocalLists.without(chunk)).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    publish(true)
                }
            }.onFailure { ensureActive(); Log.w(tag, "Music failed", it) }
            own?.join()
            ytm?.join()
            // (Quick picks are not waited for: a slow radio held the tab's last answer back 12 s;
            // they come in on their own when ready, function critic round 12)
            holdOff?.cancel()
            if (!isActive) return@launch
            ytmCame = true
            if (mood != null && musicHome.isEmpty() && moodSwitch) return@launch
            if (held && musicHome.isEmpty() && rows.isEmpty()) { landed = true; stays(music); return@launch }
            publish(false)
            Log.i("NeonYouTube", "music rows=${music.value.rows.size} (YouTube Music ${musicHome.size})")
            // (nothing heard here and no one signed in: who they like is asked, under what leads)
            if (com.lumera.app.os.NeonOs.active && mood == null && !signedIn && !YtGuest.has()) scope.launch { runCatching { YtTastes.ask() } }
            if (music.value.rows.isEmpty()) music.update { it.copy(error = osEn("Ingen musik kunde hämtas just nu", "Couldn't load music right now")) }
            moreLiked?.let { more -> launch { more() } }
            if (com.lumera.app.os.NeonOs.active && mood == null) lookForNew()
        }
    }

    private var newJob: Job? = null
    /** Neon Tokyo OS: the day's look for what one's own artists have put out, once the tab stands; the row comes at its next look. */
    private fun lookForNew() {
        if (newJob?.isActive == true) return
        newJob = scope.launch {
            delay(5_000)
            if (runCatching { YtNewMusic.look() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(false))
                music.update { if (it.loading) it else it.copy(loadedAt = 0L, from = if (it.from > 0L) it.from else it.loadedAt) }
        }
    }

    // (Neon Tokyo OS: two of this TV's playlists may share a name, and a library with many lists
    // keeps them all on the page: function critic round 22 found both cut without a word)
    private val LIBRARY_ROWS get() = if (com.lumera.app.os.NeonOs.active) 40 else 16

    private fun loadLibrary() {
        jobs[library]?.cancel()
        // (Neon Tokyo OS: the last look stays until the whole of the fresh one is there)
        val held = com.lumera.app.os.NeonOs.active && library.value.rows.isNotEmpty()
        library.value = if (held) library.value.copy(loading = true) else Feed(loading = true)
        jobs[library] = scope.launch {
            val askedAt = System.currentTimeMillis()
            val rows = mutableListOf<YtRow>()
            val os = com.lumera.app.os.NeonOs.active
            changedMeanwhile -= library
            // (a switch of account cancels this: nothing of the last account's is put on after it)
            // (the playlists asked for beside the history, laid in after it: critic round 73)
            val lists = if (os) async { runCatching { YtEngine.playlists() }.getOrNull() } else null
            // (YouTube says no days in it: those this TV knows are on their cards)
            // (the playlists there first are shown in their place at once, the history over them as it comes; critic round 74)
            val early = if (lists == null || held) null else launch {
                val first = lists.await() ?: return@launch
                if (rows.isEmpty()) library.value = Feed(listOf(first.copy(title = osEn("Spellistor", "Playlists"))), loading = true, loadedAt = System.currentTimeMillis())
            }
            runCatching { YtEngine.history() }.getOrNull()?.let { early?.cancel(); rows += it.copy(title = osEn("Historik", "History"), list = YtLists.HISTORY, items = if (os) OwnSearch.dated(it.items) else it.items) }
            ensureActive()
            if (!held) library.value = Feed(rows.toList(), loading = true, loadedAt = System.currentTimeMillis())
            val cards = if (lists != null) lists.await() else runCatching { YtEngine.playlists() }.getOrNull()
            cards?.let { rows += it.copy(title = osEn("Spellistor", "Playlists")) }
            ensureActive()
            if (!held) library.value = Feed(rows.toList(), loading = true, loadedAt = System.currentTimeMillis())
            val listsCame = runCatching {
                YtEngine.playlistRows().collect { chunk ->
                    rows += if (os) YtLists.named(chunk, cards?.items.orEmpty()) else chunk
                    if (!held) library.value = Feed(rows.distinctBy { if (com.lumera.app.os.NeonOs.active) it.title + "#" + it.type + "#" + it.list.orEmpty() else it.title }.take(LIBRARY_ROWS), loading = true, loadedAt = System.currentTimeMillis())
                }
            }
            // (a list closed half read is no failure of YouTube's)
            if (os && listsCame.exceptionOrNull() is kotlinx.coroutines.CancellationException) return@launch
            // (Neon Tokyo OS: which of the account's playlists are its own, for a list's page to say what can be done with it)
            // (read again each time: one made on a phone since would pass for someone else's)
            if (os && YtEngine.account.value != null) rows.firstNotNullOfOrNull { r -> r.items.firstOrNull { it.playable } }?.let { v -> launch { runCatching { YtEngine.playlistsFor(v.id) } } }
            if (held && rows.isEmpty() && YtEngine.account.value != null && YtEngine.failedAt >= askedAt) { stays(library); return@launch }
            if (os && listsCame.isSuccess && YtEngine.failedAt < askedAt) YtLists.read(askedAt)
            // (what YouTube didn't answer for stays as it was, and is asked for again in a minute)
            val whole = if (os && held && YtEngine.account.value != null && (YtEngine.failedAt >= askedAt || listsCame.isFailure)) HomeRows.filled(library.value.rows, rows) else rows
            val partly = whole.size > rows.size
            if (partly) { rows.clear(); rows += whole }
            // (Neon Tokyo OS: signed in, the playlists made on this TV stay in the library too: they
            // can't go to the account, and function critic round 24 found them gone after signing in)
            // (next to the account's Playlists, never after 40 rows where the cut dropped it: function critic round 25)
            if (com.lumera.app.os.NeonOs.active && YtEngine.account.value != null) YtLocalLists.cardsRow()?.let { cards ->
                val at = rows.indexOfFirst { it.title == osEn("Spellistor", "Playlists") }
                if (at >= 0) rows.add(at + 1, cards) else rows.add(minOf(rows.size, 1), cards)
            }
            // (signed in too, the channels not recommended here: function critic round 40; after the
            // playlists, never last where the 40-row cut dropped it: function critic round 41)
            if (com.lumera.app.os.NeonOs.active && YtEngine.account.value != null) {
                turnedDownChannelsRow()?.let { down -> rows.add(afterPlaylists(rows), down) }
                // (and the videos turned down here, to be let back: critic, 26 Dec, round 2)
                turnedDownRow()?.let { down -> rows.add(afterPlaylists(rows), down) }
                MusicListens.outRow()?.let { out -> rows.add(afterPlaylists(rows), out) }
                MusicListens.artistsRow()?.let { artists -> rows.add(afterPlaylists(rows), artists) }
            }
            // (Neon Tokyo OS: signed out, the library is what this TV kept: the lists saved here and
            // what was heard here; function critic round 17 found the tab only saying "Sign in")
            if (com.lumera.app.os.NeonOs.active && YtEngine.account.value == null) {
                localRows().forEach { rows += it }
                Log.i("NeonYouTube", "library: signed out, ${rows.size} rows of this TV's own: ${rows.joinToString { "${it.title} ${it.items.size}" }}")
            }
            ensureActive()
            val shown = rows.distinctBy { if (com.lumera.app.os.NeonOs.active) it.title + "#" + it.type + "#" + it.list.orEmpty() else it.title }.take(LIBRARY_ROWS)
            library.value = Feed(if (held && YtEngine.account.value != null) freshen(library.value.rows, shown) else shown, loading = false, loadedAt = if (os) readAt(library, partly) else System.currentTimeMillis(),
                error = if (rows.isEmpty()) emptyAccountNote(askedAt, osEn("Logga in för att se ditt bibliotek", "Sign in to see your library"), "Nothing in your library yet") else null)
            if (shown.any { it.type == YtLocalLists.ARTISTS_TYPE }) artistFaces()
        }
    }

    /**
     * Neon Tokyo OS, signed out: the library this TV keeps: the videos begun here, the lists saved
     * here, the songs liked here and what was heard here (function critic rounds 17 and 18).
     */
    private fun localRows(artists: YtRow? = MusicListens.artistsRow()): List<YtRow> = buildList {
        // (all the TV keeps, not its first 40: function critic round 21)
        // (each with the day it was watched; its page falls into those days)
        OwnSearch.dated(LocalResume.history(200)).takeIf { it.isNotEmpty() }?.let { add(YtRow(osEn("Historik på TV:n", "History on this TV"), it, null, 0)) }
        YtLocalLists.row(YtLocalLists.WATCH_LATER)?.let { add(it) }
        YtLocalLists.row(YtLocalLists.LIKED)?.let { add(it) }
        // (the TV's own playlists as one row of a card each, the empty ones too: function critic round 23)
        YtLocalLists.cardsRow()?.let { add(it) }
        MusicListens.savedRow()?.let { add(it) }
        // (whole, not the music tab's newest few: the row's See all shows all of it; function critic round 23)
        MusicListens.likedRow(Int.MAX_VALUE)?.let { add(it) }
        MusicListens.row(Int.MAX_VALUE)?.let { add(it.copy(title = osEn("Spelat på TV:n", "Played on this TV"))) }
        artists?.let { add(it) }
        // (the songs that sit out for having been skipped twice: critic of an evening with music, round 5)
        MusicListens.outRow()?.let { add(it) }
        // (what was turned down or disliked here, last, to be let back from its card's menu:
        // function critic round 22)
        turnedDownRow()?.let { add(it) }
        turnedDownChannelsRow()?.let { add(it) }
    }

    /** Neon Tokyo OS: the videos turned down on this TV (null: none). */
    private fun turnedDownRow(): YtRow? = (YtLocalLists.items(YtLocalLists.NOT_WANTED) + YtLocalLists.items(YtLocalLists.DISLIKED)).distinctBy { it.id }
        .takeIf { it.isNotEmpty() }?.let { YtRow("Turned down on this TV", it, null, YtLocalLists.DOWN_TYPE) }

    /** Where a row of the TV's own goes among the account's: after Playlists (and the TV's own playlists), else second. */
    private fun afterPlaylists(rows: List<YtRow>): Int {
        val p = rows.indexOfFirst { it.title == osEn("Spellistor", "Playlists") }
        if (p < 0) return minOf(rows.size, 1)
        return if (rows.getOrNull(p + 1)?.type == YtLocalLists.CARDS_TYPE) p + 2 else p + 1
    }

    /** Neon Tokyo OS: the channels not recommended on this TV, as channel cards to let back (function critic round 40). */
    private fun turnedDownChannelsRow(): YtRow? {
        val down = YtLocalLists.turnedDownChannels()
        // (and the artists asked for less of, who rest a month: [MusicListens.rest])
        val rest = MusicListens.restingCards()
        return (rest + down).takeIf { it.isNotEmpty() }?.let { YtRow(if (rest.isEmpty()) "Channels not recommended" else if (down.isEmpty()) "Artists resting" else "Resting and not recommended", it, null, YtLocalLists.RESTING_TYPE) }
    }

    /** Neon Tokyo OS: a channel let back: the recommended rows load afresh at their next look, so it comes back. */
    fun channelLetBack() {
        listOf(home, explore, music).forEach { f -> f.update { if (it.loading) it else it.copy(loadedAt = 0L, from = if (it.from > 0L) it.from else it.loadedAt) } }
    }

    /**
     * Neon Tokyo OS: the Library's row [title] of kind [type] as it is now (its See all page reads
     * it again after a card is taken out: function critic round 23); null once it is empty.
     */
    fun libraryRow(title: String, type: Int, list: String? = null): YtRow? =
        // (named by what is in it now, an artist let back leaves channels alone in it)
        if (type == YtLocalLists.RESTING_TYPE) turnedDownChannelsRow()
        else if (type == YtLocalLists.DOWN_TYPE) turnedDownRow()
        else if (type == YtLocalLists.ARTISTS_TYPE) MusicListens.artistsRow()
        else if (type == YtLocalLists.OUT_TYPE) MusicListens.outRow()
        else if (YtEngine.account.value == null) localRows().firstOrNull { it.title == title && it.type == type }
        else YtLocalLists.cardsRow()?.takeIf { it.title == title && it.type == type }
            // (two of the account's lists may share a name: the one asked for)
            ?: library.value.rows.firstOrNull { it.title == title && it.type == type && (list == null || it.list == list) }

    /**
     * [libraryNow] with the artists played most counted off the main thread first: a year's diary of
     * plays (twelve thousand) was gone through there at every song (the speed critic, round 21).
     */
    private suspend fun libraryAnew() {
        if (!com.lumera.app.os.NeonOs.active || library.value.loadedAt == 0L) return
        libraryNow(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { MusicListens.artistsRow() }.getOrNull() })
    }

    private var facesJob: Job? = null
    private val facesAsked = HashSet<String>()

    /** "Artists you play most" by their own pictures, asked for once each: a song's sleeve stood for many of them (looks critic round 48). */
    private fun artistFaces() {
        if (!com.lumera.app.os.NeonOs.active || facesJob?.isActive == true) return
        facesJob = scope.launch {
            // (after what one came for has its pictures)
            delay(2_500)
            val without = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MusicListens.artists(20) }.filter { it.key !in facesAsked && ArtistPictures.known(it.channelId, it.name) == null }
            var found = 0
            for (a in without.take(10)) {
                if (YtPlayback.offline.value) break
                facesAsked += a.key
                if (try { ArtistPictures.of(a.channelId, a.name) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } != null) found++
                delay(250)
            }
            if (found > 0) libraryAnew()
        }
    }

    /** Neon Tokyo OS, signed out: the library's rows of this TV's own made again at once, after a save, a like or a play. */
    private fun libraryNow(artists: YtRow?) {
        if (!com.lumera.app.os.NeonOs.active) return
        val f = library.value
        if (f.loading || f.loadedAt == 0L) return
        // (signed in, only the TV's own rows are the TV's to make again: its playlists, and the
        // channels not recommended here, so one let back leaves the row at once; function critic
        // round 41 found it listed until the next load)
        if (YtEngine.account.value != null) {
            val cards = YtLocalLists.cardsRow()
            val at = f.rows.indexOfFirst { it.type == YtLocalLists.CARDS_TYPE }
            val rows: MutableList<YtRow> = when {
                at >= 0 && cards != null -> f.rows.toMutableList().also { it[at] = cards }
                at >= 0 -> f.rows.filterIndexed { i, _ -> i != at }.toMutableList()
                cards != null -> f.rows.toMutableList().also { r -> r.add(afterPlaylists(r), cards) }
                else -> f.rows.toMutableList()
            }
            val down = turnedDownChannelsRow()
            val d = rows.indexOfFirst { it.type == YtLocalLists.RESTING_TYPE || (it.title == "Channels not recommended" && it.type == 0) }
            when {
                d >= 0 && down != null -> rows[d] = down
                d >= 0 -> rows.removeAt(d)
                down != null -> rows.add(afterPlaylists(rows), down)
            }
            val no = turnedDownRow()
            val n = rows.indexOfFirst { it.type == YtLocalLists.DOWN_TYPE }
            when {
                n >= 0 && no != null -> rows[n] = no
                n >= 0 -> rows.removeAt(n)
                no != null -> rows.add(afterPlaylists(rows), no)
            }
            val out = MusicListens.outRow()
            val o = rows.indexOfFirst { it.type == YtLocalLists.OUT_TYPE }
            when {
                o >= 0 && out != null -> rows[o] = out
                o >= 0 -> rows.removeAt(o)
                out != null -> rows.add(afterPlaylists(rows), out)
            }
            val a = rows.indexOfFirst { it.type == YtLocalLists.ARTISTS_TYPE }
            when {
                a >= 0 && artists != null -> rows[a] = artists
                a >= 0 -> rows.removeAt(a)
                artists != null -> rows.add(afterPlaylists(rows), artists)
            }
            if (rows == f.rows) return
            library.value = f.copy(rows = rows)
            return
        }
        val local = localRows(artists)
        // (what was just watched moves in its rows, Watch later's to the end: the card one comes back
        // to stays where it was till the next look, unless it was taken out)
        val (seat, card) = held()
        val from = seat?.let { s -> f.rows.getOrNull(HomeRows.keys(f.rows).indexOf(s)) }
        val there = from != null && card != null && local.any { r -> r.title == from.title && r.items.any { it.key == card } }
        library.value = f.copy(rows = (if (there) freshen(f.rows, local) else local).take(LIBRARY_ROWS), error = if (local.isEmpty()) f.error else null)
    }

    /** Whose looks at Subscriptions are kept ([YtLooked]). */
    internal fun whoLooks(): String = KeptPages.who(if (YtEngine.account.value == null) null else HomeRows.accountKey())

    /**
     * Neon Tokyo OS: what the followed channels put up, laid out as an evening paper ([YtWhen.paper]):
     * what is on, what came since the last look, the rest, their Shorts. In rows of six, as the page
     * always was; the list goes on ([raw]) from the last of its videos.
     */
    private fun paper(items: List<YtVideo>, raw: com.liskovsoft.mediaserviceinterfaces.data.MediaGroup?, type: Int): List<YtRow> {
        val now = System.currentTimeMillis()
        val who = whoLooks()
        val parts = YtWhen.paper(items, YtLooked.since(who, now), now,
            seen = { v -> v.watchedPercent > 0 && YtLists.over(v.watchedPercent, v.durationMs) || LocalResume.done(v.id) },
            came = { v -> YtEngine.publishedAt[v.id] ?: YtWhen.ago(v)?.let { now - it } },
            earliest = { v -> YtEngine.publishedAt[v.id] ?: YtWhen.atMost(v)?.let { now - it } },
            opened = { v -> YtLooked.openedAt(who, v.channelId) })
            // (a channel's many new ones as one card, opening on all of them)
            .map { (name, list) ->
                if (name == YtWhen.LIVE || name == YtWhen.EARLIER || name == YtWhen.LATEST || name == YtWhen.SHORTS) name to list
                else YtWhen.fold(list).let { (cards, held) ->
                    if (held.isNotEmpty() && held.keys != folds.keys) Log.i("NeonYouTube", "subscriptions: a pile of ${held.values.joinToString { it.size.toString() }}")
                    folds = held; name to cards
                }
            }
        val on = parts.indexOfLast { it.first != YtWhen.SHORTS && it.first != YtWhen.LIVE }.takeIf { it >= 0 } ?: parts.lastIndex
        Log.i("NeonYouTube", "subscriptions: ${parts.joinToString { "${it.first} ${it.second.size}" }}")
        return parts.flatMapIndexed { p, (name, list) ->
            // (their Shorts as one row of tiles, as Home's are)
            val cut = if (name == YtWhen.SHORTS) listOf(list) else list.chunked(6)
            cut.mapIndexed { i, part -> YtRow(if (i == 0) name else "", part, if (p == on && i == cut.lastIndex) raw else null, type) }
        }
    }

    /** What the paper's piles hold, by their cards' ids ([YtWhen.fold]). */
    @Volatile private var folds: Map<String, List<YtVideo>> = emptyMap()

    /** A channel's new videos opened from their one card, the oldest first, with Play all; from then on they are no longer new. */
    internal fun openFold(card: YtVideo) {
        val channel = card.channelId ?: card.id.removePrefix(YtWhen.FOLD)
        // (a paper read from the disk knows only the card: then the channel's own page)
        val items = folds[card.id] ?: run { push(YtScreen.Channel(channel, card.channel)); return }
        Log.i("NeonYouTube", "subscriptions: ${items.size} new from ${card.channel.take(30)} opened")
        // (as of when the paper was fetched: what came since then is still new)
        YtLooked.opened(whoLooks(), channel, subscriptions.value.let { if (it.from > 0L) it.from else it.loadedAt }.takeIf { it > 0L } ?: System.currentTimeMillis())
        push(YtScreen.Grid(card.channel.ifBlank { card.title }, "NEW, THE OLDEST FIRST") { YtRow(card.channel, items, null, 0) })
    }

    private fun loadSubscriptions() {
        jobs[subscriptions]?.cancel()
        val held = com.lumera.app.os.NeonOs.active && subscriptions.value.rows.isNotEmpty()
        subscriptions.value = if (held) subscriptions.value.copy(loading = true) else Feed(loading = true)
        jobs[subscriptions] = scope.launch {
            val askedAt = System.currentTimeMillis()
            // (Neon Tokyo OS: signed out, the channels followed on this TV and their newest videos:
            // function critic round 17 found Subscribe a dead end without an account)
            if (com.lumera.app.os.NeonOs.active && YtEngine.account.value == null) {
                val own = runCatching { YtFollows.rows() }.getOrDefault(emptyList())
                if (held && own.size < 2 && YtFollows.all().isNotEmpty()) { stays(subscriptions); return@launch }
                val laid = own.take(1) + paper(own.drop(1).flatMap { it.items }, null, 0)
                subscriptions.value = Feed(if (held) freshen(subscriptions.value.rows, laid) else laid, loading = false, loadedAt = System.currentTimeMillis(),
                    error = if (own.isNotEmpty()) null else if (YtGuest.on.value) "Channels a guest follows show here until they leave" else "Sign in to see your subscriptions, or follow a channel from its page")
                return@launch
            }
            changedMeanwhile -= subscriptions
            // (both asked at once: critic round 73)
            val newest = if (com.lumera.app.os.NeonOs.active) async { runCatching { YtEngine.subscriptions() }.getOrNull() } else null
            val channels = runCatching { YtEngine.subscribedChannels() }.getOrNull()?.copy(title = osEn("Dina kanaler", "Your channels"))
                // (Neon Tokyo OS: they didn't come: as they were)
                ?: subscriptions.value.rows.firstOrNull { it.title == osEn("Dina kanaler", "Your channels") }?.takeIf { held && YtEngine.failedAt >= askedAt }
            // (the channels first: they stand on top, so what comes under them moves nothing; critic round 74)
            if (newest != null && !held && channels != null && !newest.isCompleted) subscriptions.value = Feed(listOf(channels), loading = true, loadedAt = System.currentTimeMillis())
            val videos = if (newest != null) newest.await() else runCatching { YtEngine.subscriptions() }.getOrNull()
            ensureActive()
            // The newest videos, cut into rows of six so the D-pad can walk them like the home feed
            val chunks = if (com.lumera.app.os.NeonOs.active) videos?.let { paper(it.items, it.raw, it.type) }.orEmpty() else videos?.items.orEmpty().chunked(6).mapIndexed { i, part ->
                YtRow(if (i == 0) osEn("Senaste från dina kanaler", "Latest from your channels") else "", part, if (i == videos!!.items.chunked(6).lastIndex) videos.raw else null, videos.type)
            }
            val rows = listOfNotNull(channels) + chunks
            // (Neon Tokyo OS: the videos didn't come: the last answer stays, never the channels alone)
            if (held && videos == null && YtEngine.failedAt >= askedAt) { stays(subscriptions); return@launch }
            subscriptions.value = Feed(if (held) freshen(subscriptions.value.rows, rows) else rows, loading = false, loadedAt = if (com.lumera.app.os.NeonOs.active) readAt(subscriptions) else System.currentTimeMillis(),
                error = if (rows.isEmpty()) emptyAccountNote(askedAt, osEn("Logga in för att se dina prenumerationer", "Sign in to see your subscriptions"), "No subscriptions yet") else null)
        }
    }

    /** Neon Tokyo OS: every channel followed, A to Z: the page the row of them ends in (critic of the signed-in evening). */
    suspend fun allChannels(): YtRow? =
        if (YtEngine.account.value == null) YtLists.aToZ(YtFollows.cards())
        else {
            // (the row as YouTube sent it holds them all; as it came from the disk only its first cards)
            val row = subscriptions.value.rows.firstOrNull { r -> r.items.isNotEmpty() && r.items.all { it.kind == YtVideo.Kind.Channel } }
            (row?.takeIf { it.raw != null } ?: runCatching { YtEngine.subscribedChannels() }.getOrNull() ?: row)?.let { YtLists.aToZ(it.items) }
        }

    /**
     * What an empty account tab says: signed out, to sign in; Neon Tokyo OS signed in, that YouTube
     * didn't answer (a list asked since [askedAt] went unanswered) or that there is nothing yet,
     * never "Sign in" to someone who is (function critic round 10).
     */
    private fun emptyAccountNote(askedAt: Long, signIn: String, nothingYet: String): String? = when {
        // (a guest's own tab, empty as it should be: no error to try again, the tab's own words say what comes)
        com.lumera.app.os.NeonOs.active && YtGuest.on.value -> null
        !com.lumera.app.os.NeonOs.active || YtEngine.account.value == null -> signIn
        YtEngine.noAnswerAt >= askedAt -> "YouTube didn\u2019t answer. Try again"
        else -> nothingYet
    }
}
