package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: how one has arranged YouTube for oneself (critic round 75: it knew who watched, and
 * yet nothing on its pages could be moved): the rows of Home, the music tab and the Library in one's
 * own order and without those one never looks at; three things kept by the door, in the head of every
 * tab; the records hung on one's own wall; and which picture stands for a list of one's own.
 */
internal object YtMine {
    const val PREFS = "yt_mine"
    /** So many things stand by the door: more of them is a row, and rows there are. */
    const val DOOR = 3
    private const val WALL = 40

    @Volatile private var app: Context? = null
    /** Counts up with each change, for what is drawn from here. */
    val news = kotlinx.coroutines.flow.MutableStateFlow(0)
    private val pages = HashMap<String, Page>()
    @Volatile private var atDoor: List<YtVideo>? = null
    @Volatile private var hung: List<Hung>? = null
    private var covers: Map<String, String>? = null
    private var names: Map<String, String>? = null
    @Volatile private var ownRow: List<YtVideo>? = null
    @Volatile private var leads: List<YtVideo>? = null
    private var tints: Map<String, Int>? = null

    fun init(context: Context) { if (app == null) app = context.applicationContext }

    @Synchronized fun turned() { pages.clear(); atDoor = null; hung = null; covers = null; names = null; ownRow = null; leads = null; tints = null; largeNow = null; news.value++ }

    // ── The rows ──────────────────────────────────────────────────────────────────────

    /** One page's rows as arranged: which place from the top a row was carried to, and which are left out ([name]s, with the words they had). */
    data class Page(val places: Map<String, Int> = emptyMap(), val out: Map<String, String> = emptyMap())

    /** What a row is called here, whatever stands in it tonight; "" for one without a name, which stays where YouTube puts it. */
    fun name(row: YtRow): String = when {
        row.title.isBlank() -> ""
        // (a new video is watched every evening: the row is the same one)
        row.title.startsWith(YtBecause.WORDS) -> YtBecause.WORDS.lowercase()
        else -> row.title.trim().lowercase()
    }

    /** [rows] (each with its key) as [p] has them: without those left out, the carried ones at their places, the rest in between as they came. */
    fun arranged(rows: List<Pair<String, YtRow>>, p: Page): List<Pair<String, YtRow>> {
        if (p.places.isEmpty() && p.out.isEmpty()) return rows
        val left = if (p.out.isEmpty()) rows else rows.filterNot { name(it.second) in p.out }
        if (p.places.isEmpty()) return left
        // (of two rows by one name the first is the one carried)
        val took = HashSet<String>()
        val (placed, others) = left.partition { (_, r) -> name(r).let { it in p.places && took.add(it) } }
        val now = others.toMutableList()
        placed.sortedBy { p.places.getValue(name(it.second)) }.forEach { r -> now.add(p.places.getValue(name(r.second)).coerceAtMost(now.size), r) }
        return now
    }

    /** [p] once the row called [moved] has been put down among [order], the names from the top: it, and whichever had a place of its own before, keep the ones they now have. */
    fun placed(p: Page, moved: String, order: List<String>): Page {
        val at = LinkedHashMap<String, Int>()
        order.forEachIndexed { i, n -> if (n.isNotEmpty() && (n == moved || n in p.places) && n !in at) at[n] = i }
        // (one that isn't on the page tonight keeps its place for when it is)
        p.places.forEach { (n, i) -> if (n !in at) at[n] = i }
        return p.copy(places = at)
    }

    @Synchronized fun page(key: String): Page = pages.getOrPut(key) {
        runCatching {
            val o = JSONObject(prefs()?.getString("rows_$key", "{}") ?: "{}")
            fun part(n: String) = o.optJSONObject(n) ?: JSONObject()
            Page(part("at").let { a -> a.keys().asSequence().associateWith { a.optInt(it) } }, part("out").let { a -> a.keys().asSequence().associateWith { a.optString(it) } })
        }.getOrDefault(Page())
    }

    @Synchronized private fun keep(key: String, p: Page) {
        pages[key] = p
        val o = JSONObject().put("at", JSONObject().apply { p.places.forEach { (n, i) -> put(n, i) } }).put("out", JSONObject().apply { p.out.forEach { (n, t) -> put(n, t) } })
        runCatching { prefs()?.edit()?.putString("rows_$key", o.toString())?.apply() }
        news.value++
    }

    fun putDown(key: String, moved: String, order: List<String>) {
        keep(key, placed(page(key), moved, order))
        Log.i("NeonYouTube", "mine: $key, \"$moved\" put down as row ${order.indexOf(moved) + 1}")
    }

    fun leaveOut(key: String, row: YtRow) {
        val n = name(row)
        if (n.isEmpty()) return
        keep(key, page(key).let { it.copy(out = it.out + (n to (if (row.title.startsWith(YtBecause.WORDS)) YtBecause.WORDS else row.title.trim()))) })
        Log.i("NeonYouTube", "mine: $key, \"$n\" left out")
    }

    /** The row called [name] back on the page; null: all of them. */
    fun bringBack(key: String, name: String? = null) {
        keep(key, page(key).let { it.copy(out = if (name == null) emptyMap() else it.out - name) })
        Log.i("NeonYouTube", "mine: $key, ${name ?: "every row"} back")
    }

    // ── By the door ───────────────────────────────────────────────────────────────────

    /** What stands in the head of the tabs, in the order it was put there. */
    @Synchronized fun door(): List<YtVideo> = atDoor ?: read("door").also { if (app != null) atDoor = it }

    /** Whether [v] is something one goes back to and can be opened from its name alone: a channel, a show, a record, a list. */
    fun doorFits(v: YtVideo): Boolean = !v.playable && !v.id.startsWith(YtFrames.CARD) && !v.id.startsWith(YtWhen.FOLD) && v.id != YtSession.CARD && !v.id.startsWith(MusicDiary.CARD) &&
        (v.id.startsWith(YtShows.CARD) || KeptPages.opens(v))

    fun byDoor(id: String): Boolean = door().any { it.id == id }

    /** The one that gives up its place when a fourth is put there: the one put there first. */
    fun doorGives(): YtVideo? = door().takeIf { it.size >= DOOR }?.firstOrNull()

    @Synchronized fun toDoor(v: YtVideo) {
        atDoor = (door().filterNot { it.id == v.id } + v.copy(raw = null)).takeLast(DOOR)
        write("door", door())
        Log.i("NeonYouTube", "mine: ${v.id} by the door, ${door().size} there")
    }

    @Synchronized fun fromDoor(id: String) {
        atDoor = door().filterNot { it.id == id }
        write("door", door())
        Log.i("NeonYouTube", "mine: $id away from the door")
    }

    /** What going in there now is about: the episode a show is at, the song a record was left at; "" when nothing is known. */
    fun doorSays(v: YtVideo): String {
        if (v.id.startsWith(YtShows.CARD)) return YtShows.now().firstOrNull { it.id == v.id }?.on?.let { on -> YtSeries.label(on.title) }.orEmpty()
        YtMarks.of(v.id)?.let { return "Go on, song ${it.at} of ${it.of}" }
        return ""
    }

    // ── The wall ──────────────────────────────────────────────────────────────────────

    class Hung(val id: String, val cover: String)

    @Synchronized fun wall(): List<Hung> = hung ?: runCatching {
        val a = JSONArray(prefs()?.getString("wall", "[]") ?: "[]")
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Hung(it.optString("i"), it.optString("u")) }?.takeIf { it.id.isNotEmpty() && it.cover.isNotEmpty() } }
    }.getOrDefault(emptyList()).also { if (app != null) hung = it }

    /** The picture [v] would hang as: a record's or a song's own square sleeve; null: it has none. */
    fun sleeve(v: YtVideo): String? {
        if (v.kind != YtVideo.Kind.Playlist && v.kind != YtVideo.Kind.Music) return null
        val url = (if (v.playable) CoverArt.known(v) else null) ?: v.thumb ?: return null
        return url.takeIf { "googleusercontent" in it || "ggpht" in it }
    }

    fun hangs(id: String): Boolean = wall().any { it.id == id }

    /** [v]'s sleeve on the wall for good, or down from it; how many hang there after. */
    @Synchronized fun hang(v: YtVideo, on: Boolean): Int {
        val cover = sleeve(v)
        val now = (if (on && cover != null) listOf(Hung(v.id, cover)) else emptyList()) + wall().filterNot { it.id == v.id }
        hung = now.take(WALL)
        runCatching { prefs()?.edit()?.putString("wall", JSONArray().apply { wall().forEach { put(JSONObject().put("i", it.id).put("u", it.cover)) } }.toString())?.apply() }
        news.value++
        Log.i("NeonYouTube", "mine: ${v.id} ${if (on) "on" else "off"} the wall, ${wall().size} hang there")
        return wall().size
    }

    // ── A list's own cover ────────────────────────────────────────────────────────────

    /** Which of the things in this TV's own list [list] stands for it (null: its first). */
    @Synchronized fun coverOf(list: String): String? = (covers ?: runCatching {
        val o = JSONObject(prefs()?.getString("covers", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optString(it) }
    }.getOrDefault(emptyMap()).also { if (app != null) covers = it })[list]

    @Synchronized fun setCover(list: String, id: String?) {
        coverOf(list)
        val now = covers.orEmpty().let { if (id == null) it - list else it + (list to id) }
        covers = now
        runCatching { prefs()?.edit()?.putString("covers", JSONObject().apply { now.forEach { (k, v) -> put(k, v) } }.toString())?.apply() }
        news.value++
        Log.i("NeonYouTube", "mine: list $list wears ${id ?: "its first"}")
    }

    // ── What one calls things oneself ─────────────────────────────────────────────────

    /** What a channel, a record or a list is known by here. */
    fun idOf(v: YtVideo): String = if (v.kind == YtVideo.Kind.Channel) v.channelId ?: v.id else v.id

    /** One's own name for it; null: it goes by its own. */
    @Synchronized fun calls(id: String): String? = (names ?: runCatching {
        val o = JSONObject(prefs()?.getString("names", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optString(it) }
    }.getOrDefault(emptyMap()).also { if (app != null) names = it })[id]

    @Synchronized fun call(id: String, name: String?) {
        calls(id)
        val now = names.orEmpty().let { if (name.isNullOrBlank()) it - id else it + (id to name.trim()) }
        names = now
        runCatching { prefs()?.edit()?.putString("names", JSONObject().apply { now.forEach { (k, v) -> put(k, v) } }.toString())?.apply() }
        news.value++
        Log.i("NeonYouTube", "mine: $id ${if (name.isNullOrBlank()) "goes by its own name again" else "has a name of one's own"}")
    }

    // ── A row of one's own ────────────────────────────────────────────────────────────

    /** What it is called on Home. */
    const val ROW = "Your row"
    private const val ROW_MOST = 24

    /** What was put in it, the newest first, each with how far it was seen here. */
    fun row(): List<YtVideo> = kept().map { v ->
        val at = if (v.playable) LocalResume.get(v.id) else null
        if (at == null || v.durationMs <= 0) v else v.copy(watchedPercent = (at * 100 / v.durationMs).toInt().coerceIn(1, 99))
    }

    @Synchronized private fun kept(): List<YtVideo> = ownRow ?: read("row").also { if (app != null) ownRow = it }

    /** A video, a show or a list of videos; a song and a record have the music tab. */
    fun rowFits(v: YtVideo): Boolean = v.id.startsWith(YtShows.CARD) ||
        (if (v.playable) v.kind == YtVideo.Kind.Video && v.id.length == 11 && !v.isShorts && !v.isUpcoming && !v.isLive else v.kind == YtVideo.Kind.Playlist && sleeve(v) == null && doorFits(v))

    fun inRow(id: String): Boolean = kept().any { it.id == id }

    /** What its own name is kept under ([call]). */
    const val ROW_ID = "own-row"
    fun rowName(): String = calls(ROW_ID) ?: ROW

    private var largeNow: Boolean? = null
    /** Its cards larger than the other rows', by one's own choice. */
    @Synchronized fun large(): Boolean = largeNow ?: (prefs()?.getBoolean("row_large", false) == true).also { if (app != null) largeNow = it }
    @Synchronized fun setLarge(on: Boolean) {
        largeNow = on
        runCatching { prefs()?.edit()?.putBoolean("row_large", on)?.apply() }
        news.value++
        Log.i("NeonYouTube", "mine: your row in ${if (on) "larger" else "the other rows'"} cards")
    }

    /** [ids] with [id] carried [by] places along; null: it stands at the end already, or isn't there. */
    fun stepped(ids: List<String>, id: String, by: Int, /** those of them the row shows: what leads Home stands in it unseen, and a step past it moved nothing (critic round 79) */ shown: List<String> = ids): List<String>? {
        val at = ids.indexOf(id)
        val to = shown.getOrNull(shown.indexOf(id) + by)?.let { ids.indexOf(it) } ?: -1
        if (at < 0 || id !in shown || to < 0) return null
        return ids.toMutableList().apply { add(to, removeAt(at)) }
    }

    fun rowIds(): List<String> = kept().map { it.id }

    /** The row in the order [ids]: written only when [down], as the card is put down. */
    @Synchronized fun rowOrder(ids: List<String>, down: Boolean) {
        val at = ids.withIndex().associate { (i, id) -> id to i }
        ownRow = kept().sortedBy { at[it.id] ?: ids.size }
        if (down) { write("row", kept()); Log.i("NeonYouTube", "mine: your row in its own order, ${ids.size} there") } else news.value++
    }

    @Synchronized fun toRow(v: YtVideo, on: Boolean) {
        ownRow = ((if (on) listOf(v.copy(raw = null)) else emptyList()) + kept().filterNot { it.id == v.id }).take(ROW_MOST)
        write("row", kept())
        Log.i("NeonYouTube", "mine: ${v.id} ${if (on) "in" else "out of"} your row, ${kept().size} there")
    }

    // ── What leads Home ───────────────────────────────────────────────────────────────

    /** The channel, show or list one let lead Home; null: Home chooses. */
    @Synchronized fun leadsHome(): YtVideo? = (leads ?: read("leads").also { if (app != null) leads = it }).firstOrNull()

    fun leadFits(v: YtVideo): Boolean = v.id.startsWith(YtFrames.CARD) || v.id.startsWith(YtShows.CARD) || (v.kind == YtVideo.Kind.Channel && (v.channelId ?: v.id).startsWith("UC")) || YtLocalLists.keyOfCard(v.id) != null

    @Synchronized fun letLead(v: YtVideo?) {
        leads = listOfNotNull(v?.copy(raw = null))
        write("leads", leads.orEmpty())
        Log.i("NeonYouTube", "mine: ${v?.id ?: "Home itself"} chooses what leads Home")
    }

    // ── A colour of one's own ─────────────────────────────────────────────────────────

    /** The colour one gave a channel, a record or a list (ARGB); null: YouTube's own red. */
    @Synchronized fun tint(id: String): Int? = (tints ?: runCatching {
        val o = JSONObject(prefs()?.getString("tints", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optInt(it) }
    }.getOrDefault(emptyMap()).also { if (app != null) tints = it })[id]

    /** ... and what a card wears: its own, or for a video its channel's. */
    fun tintOf(v: YtVideo): Int? = if (v.playable) v.channelId?.let { tint(it) } else tint(idOf(v))

    @Synchronized fun setTint(id: String, argb: Int?) {
        tint(id)
        val now = tints.orEmpty().let { if (argb == null) it - id else it + (id to argb) }
        tints = now
        runCatching { prefs()?.edit()?.putString("tints", JSONObject().apply { now.forEach { (k, v) -> put(k, v) } }.toString())?.apply() }
        news.value++
        Log.i("NeonYouTube", "mine: $id ${if (argb == null) "in its own colour again" else "has a colour of one's own"}")
    }

    // ── Kept ──────────────────────────────────────────────────────────────────────────

    private fun read(key: String): List<YtVideo> = runCatching {
        val a = JSONArray(prefs()?.getString(key, "[]") ?: "[]")
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(KeptPages::fromJson) }
    }.getOrDefault(emptyList())

    private fun write(key: String, l: List<YtVideo>) {
        runCatching { prefs()?.edit()?.putString(key, JSONArray().apply { l.forEach { put(KeptPages.toJson(it)) } }.toString())?.apply() }
        news.value++
    }

    private fun prefs() = app?.let { YtGuest.prefs(it, PREFS) }
}
