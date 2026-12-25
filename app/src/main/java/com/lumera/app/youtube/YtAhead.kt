package com.lumera.app.youtube

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Neon Tokyo OS: the music's buffer on the disk. While a song plays, the rest of it and the next few
 * songs' sound are read ahead whole, so a network that drops, or a router started again, is never
 * heard at a dinner: the music plays on from the box and asks YouTube again when it can (gap critic,
 * 25 Dec: "the net away" stopped the music within a minute). A buffer, not a library: a fixed size,
 * the oldest let go first, and known only until the app ends.
 */
@OptIn(UnstableApi::class)
internal object YtAhead {
    private const val TAG = "NeonYouTube"
    private const val BYTES = 192L * 1024 * 1024
    /** How many songs after the one playing are read ahead. */
    const val SONGS = 3
    /** YouTube sends a whole file asked for at once slowly, and a megabyte at a time as fast as it can. */
    private const val PART = 1024L * 1024
    /** Songs only: an hour's mix is streamed as it plays. */
    private const val LONGEST_MS = 15 * 60_000L

    /** A song's sound whole on the disk: all it takes to play it with nobody to ask. */
    class Song(val id: String, val uri: Uri, val agent: String, val lengthMs: Long, val loudness: Float, val title: String?, val artist: String?)

    /** A song's sound at YouTube: where, and how much of it. */
    class Sound(val url: String, val itag: String, val bytes: Long)

    private val songs = ConcurrentHashMap<String, Song>()
    @Volatile private var cache: SimpleCache? = null
    @Volatile private var refused = false

    private fun cache(context: Context): SimpleCache? = cache ?: synchronized(this) {
        cache ?: if (refused) null else runCatching {
            SimpleCache(File(context.applicationContext.cacheDir, "yt_ahead"), LeastRecentlyUsedCacheEvictor(BYTES), StandaloneDatabaseProvider(context.applicationContext))
        }.onFailure { refused = true; Log.w(TAG, "ahead: no buffer on the disk", it) }.getOrNull().also { cache = it }
    }

    /**
     * The same sound under the same name whichever address YouTube gives it: the song, its format,
     * when it was made and which of its tracks ([param] reads the address).
     */
    internal fun keyOf(id: String, param: (String) -> String?): String =
        listOf(id, param("itag"), param("lmt"), param("xtags")).joinToString("|") { it ?: "-" }

    private fun keys(id: String) = CacheKeyFactory { spec -> keyOf(id) { name -> param(spec.uri, name) } }
    private fun param(uri: Uri, name: String): String? = runCatching { uri.getQueryParameter(name) }.getOrNull()

    /** [upstream] for song [id], its sound kept on the disk as it is read and read from there when it is there. */
    fun over(context: Context, id: String, upstream: DataSource.Factory): DataSource.Factory {
        val c = cache(context) ?: return upstream
        val kept = kept(c, id, upstream)
        return DataSource.Factory { SoundApart(kept.createDataSource(), upstream.createDataSource()) }
    }

    private fun kept(c: SimpleCache, id: String, upstream: DataSource.Factory?): CacheDataSource.Factory =
        CacheDataSource.Factory().setCache(c).setCacheKeyFactory(keys(id)).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR).setUpstreamDataSourceFactory(upstream)

    /** The sound through the buffer, the picture (when a song shows its video) straight from YouTube. */
    private class SoundApart(private val sound: DataSource, private val other: DataSource) : DataSource {
        private var now: DataSource? = null
        override fun addTransferListener(transferListener: TransferListener) { sound.addTransferListener(transferListener); other.addTransferListener(transferListener) }
        override fun open(dataSpec: DataSpec): Long {
            val s = if (param(dataSpec.uri, "mime")?.startsWith("audio") == true) sound else other
            now = s
            return s.open(dataSpec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = now!!.read(buffer, offset, length)
        override fun getUri(): Uri? = now?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = now?.responseHeaders ?: emptyMap()
        override fun close() { try { now?.close() } finally { now = null } }
    }

    /** Song [id] whole on the disk (null: it isn't, or no longer). */
    fun whole(context: Context, id: String): Song? {
        val s = songs[id] ?: return null
        val c = cache(context) ?: return null
        val key = keyOf(id) { param(s.uri, it) }
        val length = ContentMetadata.getContentLength(c.getContentMetadata(key))
        if (length > 0 && c.isCached(key, 0, length)) return s
        songs.remove(id)
        return null
    }

    /** [song] played from the disk; what the buffer let go meanwhile is asked for from [upstream] (null: nobody to ask). */
    fun source(context: Context, song: Song, upstream: DataSource.Factory?): DataSource.Factory? = cache(context)?.let { kept(it, song.id, upstream) }

    /**
     * Which of [formats]' sounds to read ahead: the one the player picks, told by what it plays now
     * ([itag]), else the fullest of them; never a dub, a voice boost or a levelled copy.
     */
    fun soundOf(formats: MediaItemFormatInfo, itag: String?): Sound? {
        val all = formats.adaptiveFormats.orEmpty().filter { it.mimeType?.startsWith("audio") == true && !it.url.isNullOrBlank() && !it.isDrc && !it.isVb }
        val langs = all.mapNotNull { it.language?.takeIf { l -> l.isNotBlank() } }.distinct()
        val original = if (langs.size > 1) YtAv.originalOf(langs) else null
        val mine = if (original == null) all else all.filter { it.language == original }
        val f = mine.firstOrNull { it.iTag == itag } ?: mine.maxByOrNull { it.bitrate?.toLongOrNull() ?: 0L } ?: return null
        return Sound(f.url, f.iTag.orEmpty(), f.clen?.toLongOrNull() ?: 0L)
    }

    /** Whether a song of [ms] is one to read ahead (0: its length isn't known). */
    fun fits(ms: Long): Boolean = ms in 0..LONGEST_MS

    /** Reads [sound] of song [id] whole to the disk; false: it couldn't be, or not all of it. */
    suspend fun read(context: Context, id: String, sound: Sound, agent: String, upstream: DataSource.Factory, formats: MediaItemFormatInfo?, title: String?, artist: String?): Boolean = withContext(Dispatchers.IO) {
        val c = cache(context) ?: return@withContext false
        val uri = Uri.parse(sound.url)
        val key = keyOf(id) { param(uri, it) }
        val source = kept(c, id, upstream).createDataSourceForDownloading()
        val done = runCatching {
            if (sound.bytes > 0) {
                var at = 0L
                while (at < sound.bytes) {
                    ensureActive()
                    val n = minOf(PART, sound.bytes - at)
                    if (!c.isCached(key, at, n)) CacheWriter(source, DataSpec(uri, at, n), null, null).cache()
                    at += n
                }
                val m = androidx.media3.datasource.cache.ContentMetadataMutations()
                androidx.media3.datasource.cache.ContentMetadataMutations.setContentLength(m, sound.bytes)
                c.applyContentMetadataMutations(key, m)
            } else CacheWriter(source, DataSpec(uri, 0, C.LENGTH_UNSET.toLong()), null, null).cache()
        }.onFailure { if (it is kotlin.coroutines.cancellation.CancellationException) throw it; Log.i(TAG, "ahead: $id not whole (${it.javaClass.simpleName})") }.isSuccess
        if (!done) return@withContext false
        songs[id] = Song(id, uri, agent, (formats?.lengthSeconds?.toLongOrNull() ?: 0L) * 1000, runCatching { formats?.volumeLevel }.getOrNull() ?: 0.5f, title, artist)
        whole(context, id) != null
    }

    /** Who listened leaves nothing behind: the songs read ahead are no longer known ([YtGuest]). */
    fun forget() { songs.clear() }

    fun count(context: Context, ids: List<String>): Int = ids.takeWhile { whole(context, it) != null }.size
    fun megabytes(context: Context): Long = (cache(context)?.cacheSpace ?: 0L) / (1024 * 1024)
}
