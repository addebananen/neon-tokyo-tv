package com.lumera.app.livetv

import android.content.Context
import android.util.Log
import com.lumera.app.data.model.stremio.Stream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.lang.ref.SoftReference
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * The films and series of the household's own IPTV service, offered as sources on a title's
 * details page next to the addons'. The service's lists are kept on the TV for a day; the
 * episodes of a series are asked for when that series is opened.
 *
 * Addresses carry the login, so they are never logged.
 */
object VodLibrary {

    /** Marks the sources that come from the service, so they can be told from the addons'. */
    const val TRANSPORT = "neon-tokyo://iptv"
    const val LABEL = "[IPTV]"

    private const val TAG = "VodLibrary"
    private const val FRESH_MS = 24 * 60 * 60_000L
    /** After an empty or a failed answer the last list stands this long before the service is asked again. */
    private const val AGAIN_MS = 60 * 60_000L

    /** [until]: how long it stands before the service is asked again (a box is on for weeks). */
    private class Library(val signature: String, val index: VodCatalog.Index, val until: Long)

    private val lock = Mutex()
    // Soft, so a big library gives its memory back when the TV needs it; the lists stay on disk
    private var movies: SoftReference<Library>? = null
    private var series: SoftReference<Library>? = null
    // (two hours at the longest: a series still running gets new ones)
    private val episodes = com.lumera.app.data.RecentCache<String, List<VodEpisode>>(most = 40, forMs = 2 * com.lumera.app.data.RecentCache.HOUR_MS)

    private val http by lazy {
        com.lumera.app.os.OsNet.builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * The service's copies of one title: the film itself, or for an episode id ("tt0944947:1:2")
     * that episode of the series. Empty when there is no service, it has no such title, or it
     * does not answer.
     */
    suspend fun streams(
        context: Context,
        type: String,
        videoId: String,
        title: String,
        year: Int?,
        tmdb: String?,
        seasonEpisode: Pair<Int, Int>? = null
    ): List<Stream> = withContext(Dispatchers.IO) {
        val source = LiveTv.source(context) as? IptvSource.Xtream ?: return@withContext emptyList()
        if (title.isBlank()) return@withContext emptyList()
        try {
            when (type) {
                "movie" -> {
                    val index = library(context, source, movie = true) ?: return@withContext emptyList()
                    val found = index.find(title, year, tmdb)
                    Log.i(TAG, "${found.size} films on the service for \"$title\" ($year)")
                    found.map { item ->
                        val ext = item.ext.ifBlank { "mp4" }
                        stream(item.name, ext, XtreamApi.vodUrl(source, "movie", item.id, ext))
                    }
                }
                "series" -> {
                    val (season, episode) = seasonEpisode ?: episodeOf(videoId) ?: run {
                        Log.i(TAG, "No season and episode in the episode id")
                        return@withContext emptyList()
                    }
                    val index = library(context, source, movie = false) ?: return@withContext emptyList()
                    val shows = index.find(title, year, tmdb)
                    Log.i(TAG, "${shows.size} series on the service for \"$title\" ($year), looking for S${season}E$episode")
                    shows.flatMap { show ->
                        val all = episodesOf(source, show.id)
                        if (all.none { it.season == season && it.episode == episode }) {
                            Log.i(TAG, "\"${show.name}\" has ${all.size} episodes on the service, not S${season}E$episode")
                        }
                        all.filter { it.season == season && it.episode == episode }
                            .map { ep ->
                                val ext = ep.ext.ifBlank { "mp4" }
                                val name = "${show.name} " + String.format(Locale.US, "S%02dE%02d", season, episode) +
                                    ep.title.takeIf { it.isNotBlank() && it != show.name }?.let { " · $it" }.orEmpty()
                                stream(name, ext, XtreamApi.vodUrl(source, "series", ep.id, ext))
                            }
                    }
                }
                else -> emptyList()
            }
        } catch (e: Exception) {
            Log.w(TAG, "The service's library did not answer: ${e.javaClass.simpleName}")
            emptyList()
        }
    }

    /** Season and episode from "tt0944947:1:2" or "tmdb:1399:1:2". */
    fun episodeOf(videoId: String): Pair<Int, Int>? {
        val parts = videoId.split(':')
        if (parts.size < 3) return null
        val season = parts[parts.size - 2].toIntOrNull() ?: return null
        val episode = parts.last().toIntOrNull() ?: return null
        return season to episode
    }

    private fun stream(name: String, ext: String, url: String) = Stream(
        name = listOfNotNull(LABEL, VodCatalog.quality(name)).joinToString(" "),
        // No file type in the text: the sources filter reads "TS" as a camera copy
        title = "$name\nfrom your TV service",
        url = url,
        addonTransportUrl = TRANSPORT
    )

    private suspend fun library(context: Context, source: IptvSource.Xtream, movie: Boolean): VodCatalog.Index? = lock.withLock {
        val signature = "${source.base}|${source.username}"
        val kept = (if (movie) movies else series)?.get()
        if (kept != null && kept.signature == signature && System.currentTimeMillis() < kept.until) return@withLock kept.index

        val dir = File(context.applicationContext.filesDir, "livetv").apply { mkdirs() }
        val file = File(dir, if (movie) "vod-movies.json" else "vod-series.json")
        // (each list says whose it is: with one mark for both, the new service's films vouched for the
        // old one's series, and the episodes came from there for a day; the speed critic, round 20)
        File(dir, "vod.signature").delete()
        val signatureFile = File(dir, if (movie) "vod-movies.signature" else "vod-series.signature")
        val sameService = file.exists() && signatureFile.takeIf { it.exists() }?.readText() == signature.hashCode().toString()
        val age = System.currentTimeMillis() - file.lastModified()
        val fresh = sameService && age in 0 until FRESH_MS
        var until = System.currentTimeMillis() + (if (fresh) FRESH_MS - age else FRESH_MS)
        fun read(from: File) = from.bufferedReader().use { if (movie) VodCatalog.readMovies(it) else VodCatalog.readSeries(it) }
        var items: List<VodItem>? = null
        if (!fresh) {
            try {
                // (read before it takes the good list's place: one empty or broken answer hid the
                // service's films for a day)
                val part = download(XtreamApi.apiUrl(source, if (movie) "get_vod_streams" else "get_series"), file)
                val got = read(part)
                if (got.isEmpty()) until = System.currentTimeMillis() + AGAIN_MS
                if (got.isEmpty() && sameService) {
                    Log.w(TAG, "The service's list of ${if (movie) "films" else "series"} came empty: the last one stays")
                    part.delete()
                } else {
                    items = got
                    if (!part.renameTo(file)) { file.delete(); part.renameTo(file) }
                    signatureFile.writeText(signature.hashCode().toString())
                }
                if (got.isEmpty()) file.setLastModified(System.currentTimeMillis() - FRESH_MS + AGAIN_MS)
            } catch (e: Exception) {
                // An old list still finds most titles
                Log.w(TAG, "Could not fetch the service's ${if (movie) "films" else "series"}: ${e.javaClass.simpleName}")
                if (!sameService) return@withLock null
                until = System.currentTimeMillis() + AGAIN_MS
                file.setLastModified(System.currentTimeMillis() - FRESH_MS + AGAIN_MS)
            }
        }
        val list = items ?: read(file)
        val index = VodCatalog.Index(list)
        Log.i(TAG, "${list.size} ${if (movie) "films" else "series"} from the service")
        val library = Library(signature, index, until)
        if (movie) movies = SoftReference(library) else { series = SoftReference(library); synchronized(episodes) { episodes.clear() } }
        index
    }

    private fun episodesOf(source: IptvSource.Xtream, seriesId: String): List<VodEpisode> {
        synchronized(episodes) { episodes[seriesId]?.let { return it } }
        val request = Request.Builder().url(XtreamApi.apiUrl(source, "get_series_info") + "&series_id=$seriesId")
            .header("User-Agent", "NeonTokyoTV").build()
        val list = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.charStream()?.use { VodCatalog.readEpisodes(it) }.orEmpty()
        }
        synchronized(episodes) { episodes[seriesId] = list }
        return list
    }

    /** Fetches [url] beside [into], and answers with that file: whoever asked reads it before it is kept. */
    private fun download(url: String, into: File): File {
        val request = Request.Builder().url(url).header("User-Agent", "NeonTokyoTV").build()
        val part = File(into.parentFile, into.name + ".part")
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("empty")
            part.outputStream().use { out -> body.byteStream().use { it.copyTo(out, 64 * 1024) } }
        }
        return part
    }

    /** Forgets what was fetched, for a service that was changed or removed. */
    fun forget() {
        movies = null
        series = null
        synchronized(episodes) { episodes.clear() }
    }
}
