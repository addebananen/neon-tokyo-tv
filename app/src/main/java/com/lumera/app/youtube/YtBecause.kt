package com.lumera.app.youtube

import android.util.Log

/**
 * Neon Tokyo OS: Home's "Because you watched ...": what YouTube itself puts beside the last long
 * videos watched on this TV (gap critic, 25 Dec: signed out, Home stood on four shelves that were
 * the same for everyone).
 */
internal object YtBecause {
    /** How every row here begins. */
    const val WORDS = "Because you watched"
    /** The tests' box plays minutes, not evenings: a short look at a short video is enough there. */
    @Volatile var easy = false
    /** The videos the rows on Home go from, for them to be made again once one leaves the history. */
    @Volatile var from: List<String> = emptyList()
        private set
    private const val KEEP_MS = 6 * 3_600_000L
    private const val BACK_MS = 21L * 24 * 3_600_000

    private class Kept(val at: Long, val items: List<YtVideo>)
    private val kept = LinkedHashMap<String, Kept>()

    /**
     * The videos to go from, the newest first, at most [max]: watched for real ([share] of a hundred
     * or to the end), six minutes or longer, no music, one from a channel, within three weeks of [now].
     */
    fun seeds(history: List<YtVideo>, seenAt: (String) -> Long, now: Long, max: Int, share: Int = 30): List<YtVideo> =
        history.filter { v ->
            v.playable && v.kind == YtVideo.Kind.Video && !v.isShorts && !v.isLive && v.badge != "WAS LIVE" && v.watchedPercent >= share &&
                (v.durationMs == 0L || v.durationMs >= if (easy) 60_000L else 6 * 60_000L) && HomeRows.goesOn(v) && !HomeRows.looksLikeMusic(v) && !HomeRows.isMix(v) && now - seenAt(v.id) < BACK_MS
        }.distinctBy { v -> (v.channelId ?: v.channel).ifBlank { v.id } }.take(max)

    /** Words that say nothing of what a video is about. */
    private val PLAIN = setOf("this", "that", "with", "from", "your", "what", "when", "where", "which", "have", "were", "will", "they", "them", "then", "than", "into", "over", "about", "after", "before", "every", "most", "more", "best", "full", "video", "videos", "official", "part",
        "episode", "season", "series", "chapter", "lesson", "watch", "world", "first", "last", "ever", "make", "made", "here", "there", "just", "like", "only", "really", "never", "always", "2023", "2024", "2025", "2026", "2027", "inte", "eller", "efter", "avsnitt", "hela", "bara", "alla", "detta")
    private val WORDS_IN = Regex("[^\\p{L}\\p{N}]+")

    /** What [v] is about, by the words of its name and its channel's ("computer" for "computers" too). */
    internal fun words(v: YtVideo): Set<String> = (v.title + " " + v.channel).lowercase().split(WORDS_IN)
        .filter { it.length >= 4 && it !in PLAIN }.map { if (it.length > 4) (if (it.endsWith("ies")) it.dropLast(3) + "y" else it.removeSuffix("s")) else it }.toSet()

    /**
     * What of [among] to show for [seed]: videos to watch, none of it seen, turned down or there
     * already ([not]). Those of its channel or about the same come first, and what YouTube only put
     * there for everyone fills up no more than as many again: a computer course brought cartoons
     * and space (both critics, round 46). None when hardly any fits.
     */
    fun picks(seed: YtVideo, among: List<YtVideo>, not: (YtVideo) -> Boolean): List<YtVideo> {
        val by = HashMap<String, Int>()
        val about = words(seed)
        val all = among.filter { v -> v.playable && v.kind == YtVideo.Kind.Video && v.id != seed.id && !v.isShorts && !v.isUpcoming && !not(v) && !HomeRows.looksLikeMusic(v) && !HomeRows.isMix(v) }
            .distinctBy { it.id }
            // (never a row of one channel's alone: its own page has them)
            .filter { v -> by.merge(v.channelId ?: v.channel, 1, Int::plus)!! <= 4 }
        fun near(v: YtVideo) = (if (v.channelId != null && v.channelId == seed.channelId) 2 else 0) + words(v).count { it in about }
        val (fits, other) = all.partition { near(it) > 0 }
        if (fits.size < 3) return emptyList()
        return (fits.sortedByDescending { near(it).coerceAtMost(4) } + other.take(fits.size)).take(16)
    }

    /**
     * "More like this", from any card's menu: what YouTube puts beside [seed], those of its channel or
     * about the same first, what has been seen last of all (null: YouTube didn't answer).
     */
    suspend fun alike(seed: YtVideo): YtRow? {
        val meta = YtEngine.metadata(seed.copy(playlistId = null)) ?: return null
        val nope = YtLocalLists.nope()
        val full = seed.copy(channelId = seed.channelId ?: meta.channelId, channel = seed.channel.ifBlank { meta.author.orEmpty() })
        val all = meta.suggestions.orEmpty().flatMap { g -> g.mediaItems.orEmpty().mapNotNull { YtVideo.from(it) } }
        return alike(full, all) { v -> v.id in nope || v.id in HomeRows.dropped || YtLocalLists.channelTurnedDown(v) }.takeIf { it.isNotEmpty() }?.let { YtRow(name(full), it, null, 0) }
    }

    internal fun alike(seed: YtVideo, among: List<YtVideo>, seen: (YtVideo) -> Boolean = { LocalResume.done(it.id) || YtLists.over(it.watchedPercent, it.durationMs) }, not: (YtVideo) -> Boolean): List<YtVideo> {
        val about = words(seed)
        fun near(v: YtVideo) = (if (v.channelId != null && v.channelId == seed.channelId) 1 else 0) + words(v).count { it in about }.coerceAtMost(3)
        val all = among.filter { v -> v.playable && v.kind == YtVideo.Kind.Video && v.id != seed.id && !v.isShorts && !v.isUpcoming && !not(v) }.distinctBy { it.id }
        val (old, fresh) = all.partition(seen)
        return fresh.sortedByDescending { near(it) } + old
    }

    /** "Because you watched Harbour Days": the show's name, or the title's own first part, cut at a word. */
    fun title(v: YtVideo): String = "$WORDS ${name(v)}"

    /** What [v] is called for short. */
    fun name(v: YtVideo): String {
        val show = if (YtSeries.of(v.title) != null) YtSeries.name(listOf(v.title)).takeIf { it.length >= 5 }.orEmpty() else ""
        val whole = show.ifEmpty { v.title.trim() }
        val first = whole.split(Regex("""\s*[|\u2502\uFF5C]\s*|\s[-\u2013\u2014]\s""")).firstOrNull { it.isNotBlank() }?.trim() ?: whole
        // ("MICHAEL JACKSON'S | ..." is somebody's something, the something cut away: just them; and a
        // name shouted whole is said as a name; run 774)
        val said = calm((if (first.length >= 8) first else whole).replace(OWNERS, ""))
        val cut = if (said.length <= MOST) said else said.take(MOST + 1).substringBeforeLast(' ', said.take(MOST)).trimEnd(' ', ',', ':', ';', '-', '\u2013', '(', '&').replace(DANGLING, "")
        return cut
    }

    /** A name shouted all in capitals, written as a name is (an abbreviation of up to three letters left alone). */
    private fun calm(s: String): String {
        val words = s.split(' ').filter { it.isNotEmpty() }
        if (s.any { it.isLowerCase() } || (words.count { w -> w.count { it.isLetter() } > 3 } < 2 && words.none { w -> w.count { it.isLetter() } > 4 })) return s
        return words.joinToString(" ") { w -> if (w.count { it.isLetter() } <= 3) w else w.lowercase().replaceFirstChar { it.uppercase() } }
    }
    private val OWNERS = Regex("['\u2019][sS]$")

    /** Whether two rows would go from the same thing: every telling word of the one's name is in the other's. */
    internal fun same(a: YtVideo, b: YtVideo): Boolean {
        val x = telling(a)
        val y = telling(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return if (x.size <= y.size) y.containsAll(x) else x.containsAll(y)
    }
    private fun telling(v: YtVideo): Set<String> = title(v).removePrefix(WORDS).lowercase().split(WORDS_IN).filter { it.length >= 4 && it !in PLAIN }.map { it.removeSuffix("s") }.toSet()

    private const val MOST = 46
    /** Small words a cut name never ends on. */
    private val DANGLING = Regex("""(\s+(and|or|the|of|for|a|an|in|on|to|with|from|och|i|p\u00E5|av|med|en|ett|f\u00F6r|till|der|die|das|und|de|la|el|et|y))+$""", RegexOption.IGNORE_CASE)

    /**
     * The rows as they are now, at most [max] ([besides]: what stands on the page already). Null:
     * YouTube didn't answer, so what is there stays.
     */
    suspend fun rows(max: Int, besides: Set<String>): List<YtRow>? {
        val now = System.currentTimeMillis()
        val seeds = seeds(LocalResume.history(80), { LocalResume.whenSeen(it) }, now, max + 3, if (easy) 5 else 30)
        if (seeds.isEmpty()) { from = emptyList(); return emptyList() }
        val nope = YtLocalLists.nope()
        val shown = HashSet(besides)
        val out = ArrayList<YtRow>()
        val used = ArrayList<String>()
        val went = ArrayList<YtVideo>()
        var lost = false
        val thin = ArrayList<String>()
        for (seed in seeds) {
            if (out.size >= max) break
            // (two rows from two videos of the same show or person said the same twice; run 774)
            if (went.any { same(it, seed) }) continue
            val had = synchronized(kept) { kept[seed.id]?.takeIf { now - it.at < KEEP_MS } }
            val all = had?.items ?: run {
                val meta = YtEngine.metadata(seed)
                if (meta == null) lost = true
                meta?.suggestions.orEmpty().flatMap { g -> g.mediaItems.orEmpty().mapNotNull { YtVideo.from(it) } }.map { it.copy(raw = null) }
                    .also { l -> if (l.isNotEmpty()) synchronized(kept) { kept[seed.id] = Kept(now, l); while (kept.size > 12) kept.remove(kept.keys.first()) } }
            }
            val picks = picks(seed, all) { v -> v.id in shown || v.id in nope || v.id in HomeRows.dropped || LocalResume.seen(v.id) || YtLocalLists.channelTurnedDown(v) }
            if (picks.size < 5) { thin += "${seed.id} ${picks.size} of ${all.size}"; continue }
            shown += picks.map { it.id }
            used += seed.id
            went += seed
            out += YtRow(title(seed), picks, null, 0)
        }
        Log.i("NeonYouTube", "because you watched: ${out.size} rows from ${seeds.size} videos${if (lost) ", some didn't answer" else ""}${if (thin.isEmpty()) "" else ", too few fit: " + thin.joinToString()}")
        if (out.isEmpty() && lost) return null
        from = used
        return out
    }
}
