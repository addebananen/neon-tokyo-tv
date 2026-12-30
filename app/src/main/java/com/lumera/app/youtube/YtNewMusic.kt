package com.lumera.app.youtube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Neon Tokyo OS: "New from your artists": once a day the pages of the artists followed here and of
 * those played most are looked at, and what wasn't on them the last time stands in a row on the
 * music tab (critic of an evening with music, 26 Dec: following an artist brought videos to
 * Subscriptions and never a song, and a new album by the one played most was found by chance).
 */
internal object YtNewMusic {
    const val PREFS = "yt_new_music"
    private const val LOOKED = "looked"
    private const val FOUND = "found"
    /** An artist's page is looked at this seldom, so many of them a day, and so far apart. */
    private const val LOOK_MS = 20L * 3_600_000
    private const val AT_ONCE = 60
    private const val APART_MS = 1_500L
    /** What was found stands this long; so long it is news, and the row goes up. */
    private const val STAYS_MS = 45L * 24 * 3_600_000
    private const val NEWS_MS = 4L * 24 * 3_600_000

    /** An artist's page as it was at the last look: the records on it. */
    internal class Look(val at: Long, val ids: Set<String>)
    /** A record by an artist of one's own ([artist], their page); [fresh]: it came since the last look, not there at the first. */
    internal class Found(val card: YtVideo, val at: Long, val fresh: Boolean, val artist: String = "")

    @Volatile private var app: Context? = null
    @Volatile private var looked: Map<String, Look>? = null
    @Volatile private var found: List<Found>? = null

    fun init(context: Context) { if (app == null) app = context.applicationContext }
    @Synchronized fun turned() { looked = null; found = null; mineKept = null }

    /** Artists followed on the account from here, their pages and names: the account knows only their channels. */
    @Volatile private var mineKept: Map<String, String>? = null
    private const val MINE = "mine"

    @Synchronized private fun mine(): Map<String, String> = mineKept ?: runCatching {
        val o = JSONObject(prefs()?.getString(MINE, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optString(it) }
    }.getOrDefault(emptyMap()).also { mineKept = it }

    /** [artist] is one's own now ([on]), or no longer. */
    @Synchronized fun mine(artist: String, name: String, on: Boolean) {
        if (!artist.startsWith("UC")) return
        val now = if (on) mine() + (artist to name) else mine() - artist
        mineKept = now
        runCatching { prefs()?.edit()?.putString(MINE, JSONObject(now as Map<*, *>).toString())?.apply() }
    }

    private val YEAR = Regex("\\b(?:19|20)\\d{2}\\b")

    /**
     * What of [records] (each with its shelf's word, "Album" or "Single") is new since [was]: all that
     * wasn't there, and not an old record that came up on the page now (its year, where it says one,
     * this or the last); at the first look (null, or one that found no records) the newest of each
     * kind, when it is from [year] ([turn]: or from the one before, the first two months of a year, when
     * December's records are still the new ones).
     */
    internal fun fresh(records: List<Pair<String, YtVideo>>, was: Look?, year: Int, turn: Boolean = false): List<Pair<String, YtVideo>> =
        if (was != null && was.ids.isNotEmpty()) records.filter { it.second.id !in was.ids && (yearOf(it.second) ?: year) >= year - 1 }.take(3)
        else records.groupBy { it.first }.values.mapNotNull { l -> l.firstOrNull() }.filter { r -> yearOf(r.second).let { it == year || turn && it == year - 1 } }

    private fun yearOf(v: YtVideo): Int? = YEAR.find(v.subtitle)?.value?.toIntOrNull()

    /** Whose pages are looked at: those followed as artists, then those played most, none who rests. */
    private fun who(most: Int = 6): List<Pair<String, String>> =
        (YtFollows.all().mapNotNull { f -> f.music?.let { it to f.name } } + mine().toList() + MusicListens.artists(most).mapNotNull { a -> a.channelId?.let { it to a.name } })
            .distinctBy { it.first }.filterNot { MusicListens.rests(YtVideo.bare(it.first).copy(channel = it.second)) }

    /** The day's look, when it is due; true: something was found. Called from the music tab, after its own rows. */
    suspend fun look(): Boolean {
        if (!com.lumera.app.os.NeonOs.active || YtGuest.has() || app == null) return false
        val now = System.currentTimeMillis()
        val had = looks()
        val due = who().filter { (id, _) -> now - (had[id]?.at ?: 0L) > LOOK_MS }.sortedBy { had[it.first]?.at ?: 0L }.take(AT_ONCE)
        if (due.isEmpty()) return false
        val year = Calendar.getInstance().get(Calendar.YEAR)
        val turn = Calendar.getInstance().get(Calendar.MONTH) < Calendar.MARCH
        var some = 0
        var pages = 0
        for ((id, name) in due) {
            if (!YtPlayback.onlineNow()) break
            val page = try { YtMusicApi.page(id) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            // (a guest came meanwhile: nothing of the owner's goes into theirs)
            if (YtGuest.has()) break
            if (page != null) {
                pages++
                val records = page.shelves.mapNotNull { r -> (if (r.title.contains("album", true)) "Album" else if (r.title.contains("single", true)) "Single" else null)?.let { w -> r.items.filter { it.id.startsWith("MPRE") }.map { w to it } } }.flatten().distinctBy { it.second.id }
                val was = looks()[id]
                val new = fresh(records, was, year, turn)
                if (new.isNotEmpty()) some += new.size
                keep(id, Look(System.currentTimeMillis(), was?.ids.orEmpty() + records.map { it.second.id }), new.map { (w, v) -> card(w, v, name, was?.ids?.isNotEmpty() == true, id) })
            }
            delay(APART_MS)
        }
        Log.i("NeonYouTube", "new music: $some records by ${due.size} artists, $pages pages read")
        return some > 0
    }

    private fun card(word: String, v: YtVideo, name: String, fresh: Boolean, artist: String = ""): Found {
        val year = YEAR.find(v.subtitle)?.value
        val said = if (fresh) "New ${word.lowercase()} \u00B7 $name" else listOfNotNull(word, year, name).joinToString(" \u00B7 ")
        return Found(v.copy(subtitle = said, channel = name, badge = null, raw = null), System.currentTimeMillis(), fresh, artist)
    }

    /** The CI's: [records] as if they had come out today, by an artist of one's own. */
    internal fun test(records: List<YtVideo>) {
        if (app == null) return
        val now = System.currentTimeMillis()
        records.forEach { v -> keep("test", Look(now, setOf(v.id)), listOf(card("Album", v, v.channel.ifBlank { v.subtitle.substringAfterLast(" \u2022 ") }, true))) }
        Log.i("NeonYouTube", "new music: tested with ${records.size} records")
    }

    /** The row, the newest found first (null: nothing to say). */
    fun row(): YtRow? {
        val l = standing()
        if (l.isEmpty() || (l.size < 2 && l.none { it.fresh })) return null
        return YtRow("New from your artists", l.map { it.card }, null, 0)
    }

    /** Whether something came these last days: the row goes up then. */
    fun news(): Boolean = standing().any { it.fresh && System.currentTimeMillis() - it.at < NEWS_MS }

    private fun standing(): List<Found> {
        val now = System.currentTimeMillis()
        // (whoever is no longer followed, nor among those played most, takes their records with them)
        val own = who(20).mapTo(HashSet()) { it.first }
        return finds().filter { now - it.at < STAYS_MS && (it.artist.isEmpty() || it.artist in own) && !MusicListens.rests(it.card) }.sortedWith(compareByDescending<Found> { it.fresh }.thenByDescending { it.at }).distinctBy { it.card.id }.take(20)
    }

    // ---- Kept on the box ----

    private fun prefs() = app?.let { YtGuest.prefs(it, PREFS) }

    @Synchronized private fun looks(): Map<String, Look> = looked ?: runCatching {
        val o = JSONObject(prefs()?.getString(LOOKED, "{}") ?: "{}")
        o.keys().asSequence().mapNotNull { k -> o.optJSONObject(k)?.let { l -> k to Look(l.optLong("at"), l.optJSONArray("ids").let { a -> (0 until (a?.length() ?: 0)).mapTo(HashSet()) { a!!.optString(it) } }) } }.toMap()
    }.getOrDefault(emptyMap()).also { looked = it }

    @Synchronized private fun finds(): List<Found> = found ?: runCatching {
        val a = JSONArray(prefs()?.getString(FOUND, "[]") ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.startsWith("MPRE") } ?: return@mapNotNull null
            YtMusicApi.notePage(id, YtMusicParse.Type.Album)
            Found(
                YtVideo.bare(id, o.optString("t")).copy(
                    subtitle = o.optString("st"), channel = o.optString("c"), channelId = o.optString("ci").ifBlank { null }, thumb = o.optString("th").ifBlank { null }, kind = YtVideo.Kind.Playlist
                ), o.optLong("at"), o.optBoolean("n"), o.optString("a")
            )
        }
    }.getOrDefault(emptyList()).also { found = it }

    @Synchronized private fun keep(artist: String, look: Look, new: List<Found>) {
        val now = System.currentTimeMillis()
        // (an artist not looked at for two months is no longer one's own)
        val l = (looks() + (artist to look)).filterValues { now - it.at < 60L * 24 * 3_600_000 }
        val f = (new + finds().filter { o -> now - o.at < STAYS_MS && new.none { it.card.id == o.card.id } }).take(60)
        looked = l
        found = f
        val lo = JSONObject().apply { l.forEach { (k, v) -> put(k, JSONObject().put("at", v.at).put("ids", JSONArray(v.ids.toList()))) } }
        val fo = JSONArray().apply {
            f.forEach { x -> put(JSONObject().put("id", x.card.id).put("t", x.card.title).put("st", x.card.subtitle).put("c", x.card.channel).put("ci", x.card.channelId.orEmpty()).put("th", x.card.thumb.orEmpty()).put("at", x.at).put("n", x.fresh).put("a", x.artist)) }
        }
        runCatching { prefs()?.edit()?.putString(LOOKED, lo.toString())?.putString(FOUND, fo.toString())?.apply() }
    }
}
