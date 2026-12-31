package com.lumera.app.data.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Quick start: while the details page shows the source Play will start, that source is made
 * ready in the background, so pressing Play starts the film in about a second instead of three
 * to six.
 *
 *  - Its address is followed to the end once. Debrid "resolve" links (Torrentio, Comet, ...)
 *    spend seconds asking the debrid service for the real file; that answer is kept for a while
 *    and the player goes straight to the file.
 *  - The TLS connection to the file's server is left open in a pool the player shares.
 *  - The file's first couple of megabytes (its header, which the player always reads first,
 *    also when resuming in the middle) are kept in a small disk cache the player reads from.
 *
 * Never for torrents (they have their own engine) or the household IPTV service, which allows
 * one connection at a time.
 */
@OptIn(UnstableApi::class)
object PlaybackWarmup {
    private const val TAG = "PlaybackWarmup"
    private const val RESOLVED_TTL_MS = 20 * 60_000L
    private const val HEADER_BYTES = 2L * 1024 * 1024
    private const val CACHE_BYTES = 48L * 1024 * 1024
    private const val DWELL_MS = 1_100L
    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private data class Resolved(val url: String, val at: Long)

    private val resolved = ConcurrentHashMap<String, Resolved>()

    /** The pool the player's own client shares, so a connection opened here is reused. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Volatile private var cache: SimpleCache? = null

    /** The header cache, made on first use; null when the disk refuses. */
    fun cache(context: Context): SimpleCache? = cache ?: synchronized(this) {
        cache ?: runCatching {
            val dir = File(context.applicationContext.cacheDir, "quickstart")
            SimpleCache(dir, LeastRecentlyUsedCacheEvictor(CACHE_BYTES), StandaloneDatabaseProvider(context.applicationContext))
        }.onFailure { Log.w(TAG, "No quick-start cache", it) }.getOrNull().also { cache = it }
    }

    /** Whether [url] is a source quick start may touch. */
    fun eligible(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host ?: return false
        if (host == "127.0.0.1" || host == "localhost") return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        val lower = url.lowercase()
        // Streams cut in pieces are fetched piece by piece; their address is all there is
        return !(lower.contains(".m3u8") || lower.contains(".mpd") || lower.contains("/hls") || lower.contains("/dash"))
    }

    /** The address the player should open for [url]: the file it leads to when that is known and fresh. */
    fun playableUrl(url: String): String {
        val r = resolved[url] ?: return url
        if (SystemClock.elapsedRealtime() - r.at > RESOLVED_TTL_MS) {
            resolved.remove(url)
            return url
        }
        return r.url
    }

    /** The player had trouble with [url]: its next try goes to the original address. */
    fun forget(url: String) {
        resolved.remove(url)
        resolved.entries.removeAll { it.value.url == url }
    }

    /**
     * Neon Tokyo OS, at the press on Play: the way to [url]'s server is opened under the dark, so
     * the player that comes after it finds the line up. Only the server's own front door is asked,
     * never the file: a source is asked for once, by the player (speed critic, round 27).
     */
    fun knock(url: String) {
        if (!com.lumera.app.os.NeonOs.box || !eligible(url)) return
        val door = playableUrl(url).toHttpUrlOrNull()?.newBuilder()?.encodedPath("/")?.query(null)?.fragment(null)?.build() ?: return
        client.newCall(Request.Builder().url(door).head().header("User-Agent", USER_AGENT).build()).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {}
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) { response.close() }
        })
    }

    /**
     * Makes [url] ready to play; quietly does nothing when it can't. Runs on the IO dispatcher
     * and can be cancelled at any point (the user left the page).
     */
    suspend fun warm(context: Context, url: String) = withContext(Dispatchers.IO) {
        if (!eligible(url)) return@withContext
        // Only for a page that is really being read (about two seconds with the caller's own
        // wait): paging through titles never asks a debrid service to fetch anything
        kotlinx.coroutines.delay(DWELL_MS)
        val started = SystemClock.elapsedRealtime()
        try {
            val known = resolved[url]
            val target = if (known != null && SystemClock.elapsedRealtime() - known.at < RESOLVED_TTL_MS) {
                known.url
            } else {
                val request = Request.Builder().url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Range", "bytes=0-0")
                    .build()
                val call = client.newCall(request)
                val finalUrl = call.execute().use { response ->
                    if (response.code != 200 && response.code != 206) return@withContext
                    response.request.url.toString()
                }
                resolved[url] = Resolved(finalUrl, SystemClock.elapsedRealtime())
                finalUrl
            }
            val diskCache = cache(context) ?: return@withContext
            val upstream: DataSource.Factory = OkHttpDataSource.Factory(client).setUserAgent(USER_AGENT)
            val source = CacheDataSource.Factory()
                .setCache(diskCache)
                .setUpstreamDataSourceFactory(upstream)
                .createDataSource()
            val writer = CacheWriter(source, DataSpec(Uri.parse(target), 0, HEADER_BYTES), null, null)
            val job = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            job?.invokeOnCompletion { if (it != null) writer.cancel() }
            writer.cache()
            Log.i(TAG, "Ready to play in ${SystemClock.elapsedRealtime() - started} ms")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "Quick start skipped: ${e.javaClass.simpleName}")
        }
    }
}
