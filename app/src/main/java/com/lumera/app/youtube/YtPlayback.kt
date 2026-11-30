package com.lumera.app.youtube

import android.content.Context
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.DefaultDashChunkSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** What the YouTube player shows. */
data class YtNowPlaying(
    val video: YtVideo? = null,
    val music: Boolean = false,
    val loading: Boolean = false,
    val problem: String? = null,
    val title: String = "",
    val channel: String = "",
    val channelId: String? = null,
    val channelAvatar: String? = null,
    val views: String = "",
    val published: String = "",
    val description: String = "",
    val liked: Boolean = false,
    val subscribed: Boolean = false,
    val upNext: List<YtVideo> = emptyList(),
    val chapters: List<YtChapter> = emptyList(),
    val segments: List<YtSegment> = emptyList(),
    /** The last skipped segment's kind and when, for the skip toast. */
    val skipped: Pair<String, Long>? = null,
    val showVideo: Boolean = true,
    val history: List<YtVideo> = emptyList(),
    /** Party mode: who put which song in the queue, by video id. */
    val addedBy: Map<String, String> = emptyMap(),
    /** How many songs at the front of [upNext] the listener chose (a playlist, songs added); YouTube's radio follows. */
    val queued: Int = 0
) {
    val ownQueue: Boolean get() = queued > 0
}

data class YtChapter(val title: String, val startMs: Long)

/**
 * The one YouTube player, shared by the video screen, the music screen and the media session that
 * keeps music going on Neon Home. Lives on the main thread; loading runs on IO.
 */
@OptIn(UnstableApi::class)
object YtPlayback {
    private const val TAG = "YtPlayback"
    private const val SAVE_EVERY_MS = 30_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var app: Context? = null

    private val _state = MutableStateFlow(YtNowPlaying())
    val state: StateFlow<YtNowPlaying> = _state.asStateFlow()

    private var exo: ExoPlayer? = null
    private val skippedOnce = HashSet<Long>()
    private var lastSaveAt = 0L

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val playerOrNull: ExoPlayer? get() = exo

    /** The player, made on first use. Main thread only. */
    fun player(context: Context): ExoPlayer {
        exo?.let { return it }
        val ctx = context.applicationContext
        app = ctx
        // MediaCodec decoders only: YouTube's AV1 through the software extension would choke the TV
        val renderers = DefaultRenderersFactory(ctx)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setEnableDecoderFallback(true)
        val selector = DefaultTrackSelector(ctx).apply { setParameters(trackParams(ctx)) }
        val load = DefaultLoadControl.Builder()
            // Starts fast (1 s buffered), then keeps up to 50 s ahead, as YouTube's own TV app does
            .setBufferDurationsMs(15_000, 50_000, 1_000, 2_500)
            // At most 48 MB of video held ahead (a 4K stream otherwise fills ~130 MB of the
            // TV's 2.4 GB), so the rest of the TV keeps room to breathe
            .setTargetBufferBytes(48 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val player = ExoPlayer.Builder(ctx, renderers)
            .setTrackSelector(selector)
            .setLoadControl(load)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        // The TV-wide equalizer shapes this player too
        com.lumera.app.control.NeonEq.ownPlayer(ctx, player.audioSessionId)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) = com.lumera.app.control.NeonEq.ownPlayer(ctx, audioSessionId)

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onEnded()
                if (playbackState == Player.STATE_READY) {
                    if (_state.value.loading) Log.i("NeonYouTube", "playing ${_state.value.video?.id} video=${exo?.videoFormat?.let { f -> "${f.sampleMimeType} ${f.height}p" }} audio=${exo?.audioFormat?.sampleMimeType}")
                    _state.update { it.copy(loading = false) }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) startTicking() else saveNow()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("NeonYouTube", "problem ${_state.value.video?.id}: player ${error.errorCodeName}", error)
                _state.update { it.copy(loading = false, problem = "Videon gick inte att spela (${error.errorCodeName})") }
            }
        })
        exo = player
        return player
    }

    private fun trackParams(ctx: Context): DefaultTrackSelector.Parameters {
        val maxHeight = YtSettings.get(ctx).maxHeight
        val builder = DefaultTrackSelector.Parameters.Builder(ctx)
            .setPreferredVideoMimeTypes(*preferredVideoTypes())
            .setPreferredAudioLanguages("sv", "en")
            .setViewportSizeToPhysicalDisplaySize(ctx, true)
        if (maxHeight > 0) builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
        return builder.build()
    }

    /** AV1 only when the TV has a hardware decoder for it; otherwise VP9, then H.264. */
    private fun preferredVideoTypes(): Array<String> = videoTypes

    /**
     * Asking the TV for its decoders takes a good while (it lists every codec), which once froze
     * the first video's opening on the main thread. Asked once, early, off the main thread ([warm]).
     */
    private val videoTypes: Array<String> by lazy {
        val hardwareAv1 = Build.VERSION.SDK_INT >= 29 && runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                !info.isEncoder && info.isHardwareAccelerated && info.supportedTypes.any { it.equals(MimeTypes.VIDEO_AV1, true) }
            }
        }.getOrDefault(false)
        if (hardwareAv1) arrayOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
        else arrayOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
    }

    /** Does the slow, one-time parts of starting a video ahead, off the main thread. */
    fun warm() {
        scope.launch(Dispatchers.Default) { videoTypes }
    }

    /** Re-reads the quality setting. */
    fun applySettings(context: Context) {
        val player = exo ?: return
        (player.trackSelector as? DefaultTrackSelector)?.setParameters(trackParams(context))
    }

    /**
     * Plays [video]. [queue] is what follows it (a playlist, the rest of a row); without one the
     * player follows YouTube's own "up next". [music] opens the music screen and plays sound only.
     */
    fun play(context: Context, video: YtVideo, queue: List<YtVideo> = emptyList(), music: Boolean = video.kind == YtVideo.Kind.Music) {
        val player = player(context)
        YtEngine.init(context)
        saveNow()
        loadJob?.cancel()
        skippedOnce.clear()
        val previous = _state.value.video
        val history = (listOfNotNull(previous) + _state.value.history).distinctBy { it.id }.take(30)
        val keep = _state.value.addedBy
        _state.value = YtNowPlaying(
            video = video, music = music, loading = true,
            title = video.title, channel = video.channel, channelId = video.channelId,
            upNext = queue, showVideo = !music, history = history,
            addedBy = keep.filterKeys { id -> id == video.id || queue.any { it.id == id } },
            queued = queue.size
        )
        setVideoShown(!music)
        player.stop()
        val settings = YtSettings.get(context)
        loadJob = scope.launch {
            val meta = async { YtEngine.metadata(video) }
            val segments = async {
                if (settings.sponsorBlock && !video.isLive) YtEngine.sponsorSegments(video.id, settings.skipCategories) else emptyList()
            }
            val formats = runCatching { YtEngine.formats(video.id) }
                .onFailure { Log.w(TAG, "No formats for ${video.id}", it) }
                .getOrNull()
            if (formats == null || formats.isUnplayable || !formats.containsMedia()) {
                val why = formats?.playabilityReason?.takeIf { it.isNotBlank() } ?: "YouTube svarade inte"
                Log.w("NeonYouTube", "problem ${video.id}: $why")
                _state.update { it.copy(loading = false, problem = why) }
                applyMetadata(meta.await())
                return@launch
            }
            val source = runCatching { withContext(Dispatchers.IO) { sourceFor(formats, video) } }
                .onFailure { Log.w(TAG, "No source for ${video.id}", it) }
                .getOrNull()
            if (source == null) {
                _state.update { it.copy(loading = false, problem = "Den här videon går inte att spela här än") }
                applyMetadata(meta.await())
                return@launch
            }
            val lengthMs = (formats.lengthSeconds?.toLongOrNull() ?: 0L) * 1000
            val startMs = resumeAt(video, lengthMs)
            player.setMediaSource(source, startMs)
            if (inBackground) {
                // Home was pressed while it opened: it waits, without the decoder, for the return
                suspended = true
                player.playWhenReady = false
            } else {
                player.prepare()
                player.playWhenReady = true
            }
            _state.update {
                it.copy(
                    title = formats.title?.takeIf { t -> t.isNotBlank() } ?: it.title,
                    channel = formats.author?.takeIf { a -> a.isNotBlank() } ?: it.channel,
                    channelId = formats.channelId ?: it.channelId
                )
            }
            applyMetadata(meta.await())
            _state.update { it.copy(segments = segments.await()) }
        }
    }

    /** Where to start: the account's own resume point when YouTube has one, from the start when nearly done. */
    private fun resumeAt(video: YtVideo, lengthMs: Long): Long {
        if (video.isLive) return C.TIME_UNSET
        val startSec = video.raw?.startTimeSeconds ?: 0
        if (startSec > 0) return startSec * 1000L
        val pct = video.watchedPercent
        if (pct in 3..94 && lengthMs > 0) return lengthMs * pct / 100
        return 0
    }

    private fun sourceFor(formats: MediaItemFormatInfo, video: YtVideo): MediaSource {
        val agent = formats.clientInfo?.userAgent?.takeIf { it.isNotBlank() }
            ?: "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"
        val data = OkHttpDataSource.Factory(http).setUserAgent(agent)
        val item = MediaItem.Builder()
            .setMediaId(video.id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(formats.title ?: video.title)
                    .setArtist(formats.author ?: video.channel)
                    .setArtworkUri(Uri.parse("https://i.ytimg.com/vi/${video.id}/hqdefault.jpg"))
                    .build()
            )
        return when {
            formats.isLive && formats.containsHlsUrl() ->
                HlsMediaSource.Factory(data).createMediaSource(item.setUri(formats.hlsManifestUrl).build())
            formats.containsDashFormats() -> {
                val manifest = formats.createMpdStream().use { DashManifestParser().parse(Uri.parse("https://www.youtube.com/"), it) }
                DashMediaSource.Factory(DefaultDashChunkSource.Factory(data), data)
                    .createMediaSource(manifest, item.setUri(Uri.parse("https://www.youtube.com/watch?v=${video.id}")).build())
            }
            formats.containsDashUrl() ->
                DashMediaSource.Factory(DefaultDashChunkSource.Factory(data), data).createMediaSource(item.setUri(formats.dashManifestUrl).build())
            formats.containsHlsUrl() ->
                HlsMediaSource.Factory(data).createMediaSource(item.setUri(formats.hlsManifestUrl).build())
            formats.containsUrlFormats() -> {
                val url = formats.createUrlList().firstOrNull() ?: error("No url formats")
                ProgressiveMediaSource.Factory(data).createMediaSource(item.setUri(url).build())
            }
            else -> error("Only SABR formats")
        }
    }

    private fun applyMetadata(meta: MediaItemMetadata?) {
        meta ?: return
        val suggestions = meta.suggestions.orEmpty()
            .flatMap { g -> g.mediaItems.orEmpty().mapNotNull { YtVideo.from(it) } }
            .filter { it.playable && it.id != _state.value.video?.id }
        val next = meta.nextVideo?.let { YtVideo.from(it) }
        _state.update { s ->
            // A queue of one's own stays as it is, with YouTube's "up next" after it as a radio
            val radio = (listOfNotNull(next) + suggestions).distinctBy { it.id }.take(40)
            val upNext = if (s.ownQueue) (s.upNext.take(s.queued) + radio.filterNot { r -> s.upNext.take(s.queued).any { it.id == r.id } }).take(200)
            else radio
            s.copy(
                title = meta.title?.takeIf { it.isNotBlank() } ?: s.title,
                channel = meta.author?.takeIf { it.isNotBlank() } ?: s.channel,
                channelId = meta.channelId ?: s.channelId,
                channelAvatar = meta.authorImageUrl,
                views = meta.viewCount.orEmpty(),
                published = meta.publishedDate.orEmpty(),
                description = meta.description.orEmpty(),
                liked = meta.likeStatus == MediaItemMetadata.LIKE_STATUS_LIKE,
                subscribed = meta.isSubscribed,
                chapters = meta.chapters.orEmpty().map { YtChapter(it.title.orEmpty(), it.startTimeMs) },
                upNext = upNext
            )
        }
    }

    /** Next in the queue; with [auto], only when autoplay is on. */
    fun next(context: Context, auto: Boolean = false) {
        if (auto && !YtSettings.get(context).autoplay) return
        val s = _state.value
        val nextVideo = s.upNext.firstOrNull() ?: return
        val by = s.addedBy
        val left = (s.queued - 1).coerceAtLeast(0)
        play(context, nextVideo, s.upNext.drop(1).take(left), s.music)
        _state.update { it.copy(addedBy = by.filterKeys { id -> id == nextVideo.id || it.upNext.any { v -> v.id == id } }) }
    }

    /**
     * Puts [video] in the queue: right after the current song with [next], else after the songs
     * already queued by hand (before YouTube's own suggestions). [by] names a party guest.
     */
    fun enqueue(context: Context, video: YtVideo, next: Boolean, by: String? = null) {
        val s = _state.value
        if (s.video == null) {
            play(context, video, emptyList(), music = true)
            if (by != null) _state.update { it.copy(addedBy = it.addedBy + (video.id to by)) }
            return
        }
        val idx = s.upNext.indexOfFirst { it.id == video.id }
        val rest = s.upNext.filterIndexed { i, _ -> i != idx }
        val queued = (if (idx in 0 until s.queued) s.queued - 1 else s.queued).coerceAtMost(rest.size)
        val at = if (next) 0 else queued
        val queue = rest.toMutableList().apply { add(at, video) }
        _state.update { it.copy(upNext = queue, queued = queued + 1, addedBy = if (by != null) it.addedBy + (video.id to by) else it.addedBy) }
    }

    /** Mixes up what is queued, keeping the current song playing. */
    fun shuffle() = _state.update { s ->
        if (s.queued > 1) s.copy(upNext = s.upNext.take(s.queued).shuffled() + s.upNext.drop(s.queued)) else s.copy(upNext = s.upNext.shuffled())
    }

    fun removeFromQueue(videoId: String) = _state.update { s ->
        val idx = s.upNext.indexOfFirst { it.id == videoId }
        if (idx < 0) s else s.copy(upNext = s.upNext.filterIndexed { i, _ -> i != idx }, queued = if (idx < s.queued) s.queued - 1 else s.queued)
    }

    fun previous(context: Context) {
        val player = exo ?: return
        if (player.currentPosition > 5_000) { player.seekTo(0); return }
        val s = _state.value
        val back = s.history.firstOrNull() ?: run { player.seekTo(0); return }
        val queue = listOfNotNull(s.video) + s.upNext.take(s.queued)
        play(context, back, queue, s.music)
        _state.update { it.copy(history = s.history.drop(1)) }
    }

    private fun onEnded() {
        saveNow()
        app?.let { next(it, auto = true) }
    }

    /** Shows or hides the picture; with it off only the sound streams (the music screen, and Neon Home). */
    fun setVideoShown(shown: Boolean) {
        _state.update { it.copy(showVideo = shown) }
        val player = exo ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !shown)
            .build()
    }

    fun toggleLike() {
        val s = _state.value
        val video = s.video ?: return
        _state.update { it.copy(liked = !s.liked) }
        scope.launch { YtEngine.like(video, !s.liked) }
    }

    fun toggleSubscribe() {
        val s = _state.value
        val channelId = s.channelId ?: return
        _state.update { it.copy(subscribed = !s.subscribed) }
        scope.launch { YtEngine.subscribe(channelId, !s.subscribed) }
    }

    /** Stops and forgets what was playing (leaving the player screen with a video). */
    fun stop() {
        saveNow()
        loadJob?.cancel()
        tickJob?.cancel()
        exo?.stop()
        exo?.clearMediaItems()
        _state.value = YtNowPlaying(history = _state.value.history)
    }

    private fun startTicking() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                val player = exo ?: break
                if (!player.isPlaying) break
                skipSegments(player)
                val now = System.currentTimeMillis()
                if (now - lastSaveAt > SAVE_EVERY_MS) saveNow()
                delay(250)
            }
        }
    }

    /** SponsorBlock: jumps over a segment the moment playback enters it, once per segment. */
    private fun skipSegments(player: ExoPlayer) {
        val s = _state.value
        if (s.segments.isEmpty()) return
        val pos = player.currentPosition
        val hit = s.segments.firstOrNull { pos >= it.startMs && pos < it.endMs - 400 && it.startMs !in skippedOnce } ?: return
        skippedOnce += hit.startMs
        val target = if (player.duration != C.TIME_UNSET) hit.endMs.coerceAtMost(player.duration - 500) else hit.endMs
        player.seekTo(target)
        _state.update { it.copy(skipped = hit.category to System.currentTimeMillis()) }
    }

    private fun saveNow() {
        val player = exo ?: return
        val video = _state.value.video ?: return
        if (video.isLive) return
        val pos = player.currentPosition
        if (pos < 5_000) return
        lastSaveAt = System.currentTimeMillis()
        val id = video.id
        scope.launch { YtEngine.saveProgress(id, pos / 1000f) }
    }

    private var suspended = false
    /** True from Home pressed until back: a video still opening must not start behind the home screen. */
    @Volatile private var inBackground = false

    /**
     * YouTube went behind another app (Home pressed): pause, and give the TV back the video
     * decoder and the buffered video, keeping the place. Holding them while paused left the home
     * screen without a decoder for its own film and short of memory: black, then frozen.
     */
    fun suspendForBackground() {
        val player = exo ?: return
        // Ended (autoplay off): stopping and preparing again would end once more and play the next
        if (player.playbackState == Player.STATE_ENDED) return
        inBackground = true
        saveNow()
        player.pause()
        if (player.playbackState != Player.STATE_IDLE) player.stop()
        suspended = true
    }

    /** Back in YouTube: picks up at the same place, paused, ready to play. */
    fun resumeFromBackground() {
        inBackground = false
        if (!suspended) return
        suspended = false
        val player = exo ?: return
        if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
            // A live stream carries on from now, not from where it stood (that part is gone)
            if (_state.value.video?.isLive == true) player.seekToDefaultPosition()
            player.prepare()
        }
    }

    /** Lets go of the player when nothing is playing and no screen needs it. */
    /**
     * Another player in the app (a film, a trailer) is about to start: the music stops so the two
     * never play over each other. Audio focus does the same for other apps; this covers the film
     * player even on TVs whose audio focus is slow to hand over.
     */
    fun pauseForOther() {
        val p = exo ?: return
        if (p.isPlaying || p.playWhenReady) {
            Log.i("NeonYouTube", "paused for another player")
            p.pause()
        }
    }

    fun releaseIfIdle() {
        val player = exo ?: return
        if (player.isPlaying) return
        saveNow()
        loadJob?.cancel()
        tickJob?.cancel()
        player.release()
        exo = null
        _state.value = YtNowPlaying(history = _state.value.history)
    }
}
