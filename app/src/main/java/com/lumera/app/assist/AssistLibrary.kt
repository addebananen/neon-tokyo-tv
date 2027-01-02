package com.lumera.app.assist

import android.content.Context
import android.util.Log
import com.lumera.app.data.repository.CatalogUrls
import com.lumera.app.launcher.HomeApps
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.launcher.HomeWatchingEntryPoint
import com.lumera.app.launcher.HomeWatchingSource
import com.lumera.app.remote_input.phone.PhoneFind
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * What this box knows by name: the films and series of the one who watches, the ones most people
 * ask for (Cinemeta's own lists, read once a week), the games on the PC and on the box, the apps.
 * All off the main thread.
 */
internal object AssistLibrary {
    private const val TAG = "NeonAssist"
    private const val CINEMETA = "https://v3-cinemeta.strem.io"
    @Volatile private var kept: Pair<String, Library>? = null
    @Volatile private var keptAt = 0L

    /** Places of the box's own one may ask for by name, and how they open. */
    val OWN = mapOf("inställningar" to "settings", "settings" to "settings", "kontrollcentret" to "control", "control center" to "control", "hem" to "home", "home" to "home", "hemskärmen" to "home", "live tv" to "live", "tv-kanaler" to "live", "spel" to "games", "games" to "games")

    fun dao(c: Context) = EntryPointAccessors.fromApplication(c.applicationContext, HomeWatchingEntryPoint::class.java).dao()

    /** The film app's profile that goes with the one on Home. */
    fun watcher(c: Context): Int? = runBlocking {
        val all = dao(c).getProfiles().first()
        HomeWatchingSource.match(HomeProfiles.get(c).active().name, all)?.id ?: dao(c).getActiveProfileId()?.takeIf { a -> all.any { it.id == a } } ?: all.firstOrNull()?.id
    }

    fun load(c: Context): Library {
        val who = HomeProfiles.get(c).active().id
        val now = System.currentTimeMillis()
        kept?.let { (k, l) -> if (k == who && now - keptAt < 10 * 60_000L) return l }
        val films = LinkedHashMap<String, Title>()
        runCatching {
            val id = watcher(c)
            if (id != null) {
                val dao = dao(c)
                val (saved, seen) = runBlocking { dao.getWatchlistOf(id) to dao.getHistoryOf(id) }
                saved.sortedByDescending { it.addedAt }.forEach { w -> films.putIfAbsent(w.id, Title(w.id, w.type, w.title, w.poster.orEmpty(), worth = 1f)) }
                seen.sortedByDescending { it.lastWatched }.forEach { h ->
                    // (an episode is its series: "tt…:2:5", "Severance - S2:E5 …")
                    val s = h.type == "series"
                    val t = h.id.substringBefore(':').takeIf { s && it.startsWith("tt") } ?: h.id
                    val name = if (s) SERIES.replace(h.title, "").trim().ifEmpty { h.title } else h.title
                    films.putIfAbsent(t, Title(t, if (s) "series" else "movie", name, h.poster.orEmpty(), h.background.orEmpty(), 1f))
                }
            }
        }.onFailure { Log.w(TAG, "the film app's own list: $it") }
        popular(c).forEach { t -> films.putIfAbsent(t.id, t) }
        val here = runCatching { PhoneFind.allGames(c).map { Thing(it.key, it.title, if (it.pc != null) 1f else 0.6f) } }.getOrDefault(emptyList())
        // (the ones its own program told of, where the PC's list for the TV has them not)
        val games = here + PcLink.games.filter { (_, g) -> here.none { it.name.equals(g.title, true) } }.map { (p, g) -> Thing(PcLink.key(p, g), g.title, 1f) }
        val apps = HomeApps.load(c).map { Thing(it.packageName, it.label, 1f) } + OWN.keys.map { Thing("own:" + OWN[it], it, 0.5f) }
        val l = Library(films.values.toList(), games, apps, HomeProfiles.get(c).profiles.value.map { it.name })
        kept = who to l
        keptAt = now
        Log.i(TAG, "knows ${l.films.size} films and series, ${l.games.size} games, ${l.apps.size} apps")
        return l
    }

    fun forget() { kept = null }

    /** What the ears are told to listen for. */
    fun names(c: Context, l: Library): Map<String, List<String>> = mapOf(
        "film" to (l.films.map { it.name } .let { n -> Understand.swedish(n) + n }).distinct().take(2500), "game" to l.games.map { it.name }.distinct().take(600), "app" to l.apps.map { it.name }.distinct(), "who" to l.people,
        // (what stands in the calendar is asked about by its own words)
        "event" to Calendars.events.map { it.title.take(40) }.distinct().take(80),
        "room" to runCatching { runBlocking { kotlinx.coroutines.withTimeoutOrNull(4_000) { com.lumera.app.launcher.HomeLights.all(c) } } }.getOrNull().orEmpty().map { it.name }.distinct().take(40)
    )

    private val SERIES = Regex("\\s*[-–:]?\\s*S\\d+\\s*[:·]?\\s*E\\d+.*$|^S\\d+:E\\d+\\s*[-–]\\s*")

    /** The best known of all, a thousand or so, kept a week. */
    private fun popular(c: Context): List<Title> {
        val f = File(c.noBackupFilesDir, "assist-titles.json")
        fun kept() = runCatching { val a = JSONArray(f.readText()); (0 until a.length()).map { a.getJSONArray(it).let { o -> Title(o.getString(0), o.getString(1), o.getString(2), worth = 0.5f * (1f - it.toFloat() / a.length())) } } }.getOrDefault(emptyList())
        // (what it has is given at once; a newer list is read behind it, and nobody waits for the network to be understood)
        if ((!f.exists() || System.currentTimeMillis() - f.lastModified() >= 7 * 86_400_000L) && System.currentTimeMillis() - askedAt > 10 * 60_000L) {
            askedAt = System.currentTimeMillis()
            kotlin.concurrent.thread(name = "assist-titles") { if (read(f)) { forget(); Assist.learnSoon() } }
        }
        return if (f.exists()) kept() else emptyList()
    }
    @Volatile private var askedAt = 0L

    private fun read(f: File): Boolean {
        val out = ArrayList<List<String>>()
        for (page in 0 until 6) for (type in listOf("movie", "series")) runCatching {
            val m = JSONObject(get(CatalogUrls.catalog(CINEMETA, type, "top", if (page == 0) "" else "skip=${page * 50}"))).getJSONArray("metas")
            for (i in 0 until m.length()) m.getJSONObject(i).let { o -> out += listOf(o.optString("imdb_id").ifBlank { o.optString("id") }, type, o.optString("name")) }
        }
        val good = out.filter { it[0].startsWith("tt") && it[2].isNotBlank() }.distinctBy { it[0] }
        if (good.size < 40) return false
        return runCatching { val n = File(f.path + ".new"); n.writeText(JSONArray().apply { good.forEach { put(JSONArray(it)) } }.toString()); n.renameTo(f) }.getOrDefault(false)
    }

    /** A title nobody here has heard of: looked up, and the one that sounds like what was said. */
    /** [least]: how like the name it has to sound; 0: as like as any name has to. */
    suspend fun find(name: String, least: Float = 0f): Title? {
        // (both at once, and given up before whoever asked has stopped waiting)
        val all = coroutineScope { listOf("movie", "series").map { type -> async(Dispatchers.IO) {
            runCatching {
                val m = JSONObject(get(CatalogUrls.catalog(CINEMETA, type, "top", "search=" + URLEncoder.encode(name, "UTF-8").replace("+", "%20")), 2_500, 3_000)).getJSONArray("metas")
                (0 until minOf(8, m.length())).map { i -> m.getJSONObject(i).let { o -> val id = o.optString("imdb_id").ifBlank { o.optString("id") }; Title(id, type, o.optString("name"), o.optString("poster"), o.optString("background"), 1f - i / 10f) } }.filter { it.id.startsWith("tt") }
            }.getOrDefault(emptyList())
        } }.awaitAll().flatten() }
        return SoundAlike.best(all, name, { it.worth }) { it.name }?.takeIf { it.score >= least }?.item
    }

    private fun get(url: String, join: Int = 6_000, read: Int = 8_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = join
        c.readTimeout = read
        return try { c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8) } finally { c.disconnect() }
    }
}
