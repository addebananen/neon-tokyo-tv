package com.lumera.app.youtube

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.flow.update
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
 * the oldest let go first. What is whole on it is written down, so the music goes on from it after a
 * restart with no network too (function critic round 44).
 */
@OptIn(UnstableApi::class)
internal object YtAhead {
    private const val TAG = "NeonYouTube"
    private val BYTES = (if (com.lumera.app.os.NeonOs.box) 192L else 64L) * 1024 * 1024
    /** How many songs after the one playing are read ahead. */
    val SONGS = if (com.lumera.app.os.NeonOs.box) 8 else 2
    /** YouTube sends a whole file asked for at once slowly, and a megabyte at a time as fast as it can. */
    private const val PART = 1024L * 1024
    /** Songs only: an hour's mix is streamed as it plays. */
    private const val LONGEST_MS = 15 * 60_000L

    /** A song's sound whole on the disk: all it takes to play it with nobody to ask. */
    class Song(val id: String, val uri: Uri, val agent: String, val lengthMs: Long, val loudness: Float, val title: String?, val artist: String?, val at: Long = System.currentTimeMillis())

    /** A song's sound at YouTube: where, and how much of it. */
    class Sound(val url: String, val itag: String, val bytes: Long)

    private val songs = ConcurrentHashMap<String, Song>()
    private const val INDEX = "yt_ahead"
    private const val KNOWN = 60
    @Volatile private var indexed = false

    /** The songs whole on the disk from before the app was last closed, read once. */
    private fun index(context: Context) {
        if (indexed) return
        synchronized(songs) {
            if (indexed) return
            indexed = true
            runCatching {
                val a = org.json.JSONArray(context.applicationContext.getSharedPreferences(INDEX, Context.MODE_PRIVATE).getString("s", "[]") ?: "[]")
                for (i in 0 until a.length()) a.getJSONObject(i).let { o ->
                    val id = o.getString("i")
                    songs.putIfAbsent(id, Song(id, Uri.parse(o.getString("u")), o.optString("a"), o.optLong("l"), o.optDouble("v", 0.5).toFloat(), o.optString("t").ifEmpty { null }, o.optString("c").ifEmpty { null }, o.optLong("at")))
                }
            }.onFailure { Log.w(TAG, "ahead: what was on the disk could not be read", it) }
        }
    }

    private fun write(context: Context) = synchronized(songs) {
        val a = org.json.JSONArray()
        songs.values.sortedByDescending { it.at }.take(KNOWN).forEach { s ->
            a.put(org.json.JSONObject().put("i", s.id).put("u", s.uri.toString()).put("a", s.agent).put("l", s.lengthMs).put("v", s.loudness.toDouble()).put("t", s.title.orEmpty()).put("c", s.artist.orEmpty()).put("at", s.at))
        }
        context.applicationContext.getSharedPreferences(INDEX, Context.MODE_PRIVATE).edit().putString("s", a.toString()).apply()
    }
    @Volatile private var cache: SimpleCache? = null
    /** When the buffer last couldn't be opened (elapsed time, 0: it never failed). */
    @Volatile private var refusedAt = 0L

    /** Counts up as what [ready] knows changes: the buffer opened, a song read whole. */
    val news = kotlinx.coroutines.flow.MutableStateFlow(0)

    private fun cache(context: Context): SimpleCache? = cache ?: synchronized(this) {
        // (a disk full for a moment is asked again in ten minutes, not given up until the next start)
        cache ?: if (refusedAt != 0L && android.os.SystemClock.elapsedRealtime() - refusedAt < 10 * 60_000L) null else runCatching {
            // (made, it only keeps what went wrong to itself: asked, and let go of so that the next
            // try finds the folder free)
            SimpleCache(File(context.applicationContext.cacheDir, "yt_ahead"), LeastRecentlyUsedCacheEvictor(BYTES), StandaloneDatabaseProvider(context.applicationContext))
                .also { c -> try { c.checkInitialization() } catch (e: Exception) { runCatching { c.release() }; throw e } }
        }.onFailure { refusedAt = android.os.SystemClock.elapsedRealtime(); Log.w(TAG, "ahead: no buffer on the disk", it) }.getOrNull().also { cache = it; if (it != null) news.update { n -> n + 1 } }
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
        index(context)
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
        (whole(context, id) != null).also { if (it) { write(context); news.update { n -> n + 1 } } }
    }

    /** How loud song [id] is, as the engine told it when it was read (null: not read here, or not told). */
    fun levelOf(id: String): Float? = songs[id]?.loudness?.takeIf { it != 0.5f }

    /** As [whole], asked on the main thread: only what is known already, never the disk opened for it. */
    fun ready(id: String): Boolean {
        val c = cache ?: return false
        val s = songs[id] ?: return false
        val key = keyOf(id) { param(s.uri, it) }
        val length = ContentMetadata.getContentLength(c.getContentMetadata(key))
        return length > 0 && c.isCached(key, 0, length)
    }

    /** The songs a guest found here, the owner's own (null: no guest; or the app was started again since, see [ownersOf]). */
    @Volatile private var owners: Set<String>? = null
    @Volatile private var guests = false

    /** The owner's songs as the guest found them, kept through a restart of the app too (null: not known). */
    private fun ownersOf(context: Context): Set<String>? =
        owners ?: context.applicationContext.getSharedPreferences(INDEX, Context.MODE_PRIVATE).getStringSet("owners", null)?.toSet()?.also { owners = it }

    /**
     * A guest comes ([to]) or goes ([YtGuest]): the owner's songs stay for the owner, unseen by the
     * guest, and what the guest heard is no longer known once they have gone (function critic round
     * 45: the owner's own were let go as a guest came).
     */
    fun turned(context: Context, to: Boolean) {
        index(context)
        synchronized(songs) {
            val kept = context.applicationContext.getSharedPreferences(INDEX, Context.MODE_PRIVATE)
            if (to) {
                owners = songs.keys.toSet()
                kept.edit().putStringSet("owners", owners).apply()
            } else {
                // (not known whose they are: none let go)
                ownersOf(context)?.let { mine -> songs.keys.filter { it !in mine }.forEach { songs.remove(it) } }
                owners = null
                kept.edit().remove("owners").apply()
            }
            guests = to
        }
        write(context)
    }

    /** The songs whole on the disk, the latest first: what the music tab leads with while there is no network. */
    fun songs(context: Context): List<YtVideo> {
        index(context)
        val hidden = if (guests || YtGuest.has()) ownersOf(context) ?: return emptyList() else emptySet()
        return songs.values.filter { it.id !in hidden && !it.title.isNullOrBlank() }.sortedByDescending { it.at }.filter { whole(context, it.id) != null }.map { s ->
            YtVideo(
                id = s.id, title = s.title.orEmpty(), subtitle = s.artist.orEmpty(), channel = s.artist.orEmpty(), channelId = null,
                thumb = "https://i.ytimg.com/vi/${s.id}/hqdefault.jpg", durationMs = s.lengthMs, badge = null, watchedPercent = 0,
                isLive = false, isUpcoming = false, isShorts = false, kind = YtVideo.Kind.Music, playlistId = null, playlistIndex = 0, raw = null
            )
        }
    }

    /** The row of them. */
    const val ROW = "On this TV"
    /** The card that plays them all, and mixed ([HomeLead.onDisk]). */
    const val CARD = "neon-on-this-tv"
    const val CARD_SHUFFLED = "neon-on-this-tv-mixed"

    fun megabytes(context: Context): Long = (cache(context)?.cacheSpace ?: 0L) / (1024 * 1024)
}
