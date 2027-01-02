package com.lumera.app.ui.player.base

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.datasource.cache.CacheDataSource
import com.lumera.app.data.player.PlaybackWarmup
import com.lumera.app.overlay.PlaybackSignal
import com.lumera.app.overlay.withAudio
import com.lumera.app.overlay.withVideo
import io.github.assrender.AssExtractorsFactory
import io.github.assrender.AssHandler
import io.github.assrender.SubtitleOverlayView
import java.util.Locale
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield


private const val SUBTITLE_OFF_ID = "#none"
private const val AUDIO_DELAY_LIMIT_MS = 2_000L

/** What the picture's view needs to know; the rest of the state changes too often. */
private data class SurfaceLook(val playing: Boolean, val subtitleOffset: Int, val subtitleSize: Int, val resizeMode: Int)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun resizeModeFor(mode: Int): Int = when (mode) {
    ResizeModes.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    ResizeModes.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
}
private val BRACKET_CONTENT_REGEX = Regex("\\[[^\\]]*]")
private val NON_LETTER_DIGIT_REGEX = Regex("[^\\p{L}\\p{N}]")
private val WHITESPACE_REGEX = Regex("\\s+")
private const val AUDIO_SWITCH_RECOVERY_DELAY_MS = 1_500L
private const val AUDIO_SWITCH_RECOVERY_SEEK_BACK_MS = 500L
private const val IO_AUTO_RETRY_DELAY_MS = 450L
private const val AUDIO_AUTO_RETRY_DELAY_MS = 1_200L
private const val MAX_IO_AUTO_RETRIES_PER_SOURCE = 1
private const val MAX_AUDIO_AUTO_RETRIES_PER_SOURCE = 3

class ExoPlayerBackend(
    private val appContext: Context,
    private val playbackSettings: PlaybackSettings = PlaybackSettings(),
    activity: Activity? = null
) : PlayerPlaybackController, PlayerRenderSurface {

    private val frameRateManager: FrameRateManager? =
        if (playbackSettings.frameRateMatching && activity != null) FrameRateManager(activity) else null

    /**
     * Called when the user selects a magnet source in the player.
     * The lambda receives (magnetUrl, fileIdx, fileName, onReady) where onReady should be
     * called with the localhost proxy URL once the torrent stream is ready.
     */
    var onMagnetSourceSelected: ((magnetUrl: String, fileIdx: Int, fileName: String, onReady: (localUrl: String) -> Unit) -> Unit)? = null

    override val backendType: PlayerBackendType = PlayerBackendType.EXOPLAYER

    private val scopeJob = SupervisorJob()
    private val scope = CoroutineScope(scopeJob + Dispatchers.Main)

    private val _uiState = MutableStateFlow(PlayerUiState())
    override val uiState: StateFlow<PlayerUiState> = _uiState

    private val _sourceOptions = MutableStateFlow<List<PlayerSourceOption>>(emptyList())
    override val sourceOptions: StateFlow<List<PlayerSourceOption>> = _sourceOptions

    private val _audioTracks = MutableStateFlow<List<PlayerTrackOption>>(emptyList())
    override val audioTracks: StateFlow<List<PlayerTrackOption>> = _audioTracks

    private val _subtitleTracks = MutableStateFlow<List<PlayerTrackOption>>(emptyList())
    override val subtitleTracks: StateFlow<List<PlayerTrackOption>> = _subtitleTracks

    private val _playerReady = MutableStateFlow<ExoPlayer?>(null)

    private var released = false
    private var loadToken = 0L
    private var exoPlayer: ExoPlayer? = null
    private var progressJob: Job? = null
    private var audioSwitchRecoveryJob: Job? = null
    private var assHandler: AssHandler? = null

    private fun getOrCreateAssHandler(): AssHandler {
        assHandler?.let { return it }
        val overlay = SubtitleOverlayView(appContext)
        val handler = AssHandler(appContext, overlay)
        handler.onAssTrackDetected = {
            // Hide ExoPlayer's subtitle view when ASS track is detected
            scope.launch(Dispatchers.Main) {
                playerView?.subtitleView?.visibility = android.view.View.GONE
            }
        }
        assHandler = handler
        return handler
    }

    private fun syncAssTrackWithExoPlayer(tracks: Tracks) {
        val handler = assHandler ?: return
        // Count ALL text tracks (not just ASS) to match AssTrackOutput numbering
        var textTrackIndex = 0
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_TEXT) continue
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val mime = format.sampleMimeType ?: ""
                val isAss = mime == "text/x-ssa" || mime == "text/x-ass" || mime == androidx.media3.common.MimeTypes.TEXT_SSA
                if (group.isTrackSelected(i)) {
                    if (isAss) {
                        handler.selectTrack(textTrackIndex)
                        playerView?.subtitleView?.visibility = android.view.View.GONE
                    } else {
                        handler.clearOverlay()
                        playerView?.subtitleView?.visibility = android.view.View.VISIBLE
                    }
                    return
                }
                textTrackIndex++
            }
        }
    }

    /** Find the text track index for a given TrackLocator by counting ALL text tracks */
    private fun findAssTrackIndex(tracks: Tracks, locator: TrackLocator): Int {
        var textIndex = 0
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_TEXT) continue
            for (i in 0 until group.length) {
                if (group.mediaTrackGroup == locator.trackGroup && i == locator.trackIndex) {
                    val mime = group.getTrackFormat(i).sampleMimeType ?: ""
                    val isAss = mime == "text/x-ssa" || mime == "text/x-ass" || mime == MimeTypes.TEXT_SSA
                    return if (isAss) textIndex else -1
                }
                textIndex++
            }
        }
        return -1
    }

    private var loadRequest: PlayerLoadRequest? = null
    private var currentSourceId: String? = null
    private var pendingAudioTrackId: String? = null
    private var pendingSubtitleTrackId: String? = null
    private var hasAppliedAudioLanguagePref = false
    private var hasAppliedSubtitleLanguagePref = false

    private var externalSubtitleSources: Map<String, PlayerSubtitleSource> = emptyMap()
    private var externalSubtitleLabelKeys: Map<String, String?> = emptyMap()
    private var okHttpClient: OkHttpClient? = null
    private var forcedSubtitleTrackId: String? = null
    private var bufferingAnchorPositionMs: Long = C.TIME_UNSET
    private var bufferingAnchorElapsedMs: Long = 0L
    private var lastBufferingRecoveryAttemptMs: Long = 0L
    private var sourcePreparedElapsedMs: Long = 0L
    private var ioAutoRetrySourceId: String? = null
    private var ioAutoRetryCountForCurrentSource: Int = 0
    private var hasRetriedCurrentSourceAfter416: Boolean = false
    private var pendingHintTrackRefresh: Boolean = false
    private var hintTrackRefreshJob: Job? = null
    private var pendingStartPositionMs: Long = 0L
    private val networkCut = NetworkCut(appContext, scope)
    /** The [loadToken] of the source that has played: only that one waits for the network. */
    private var playedToken = -1L
    private var isTorrentStream: Boolean = false
    private var cachedIsTvDevice: Boolean? = null
    private val sharedExtractorsFactory by lazy { createExtractorsFactory() }
    private val subtitleFormatHintsByTrackId = mutableMapOf<String, String>()
    private val subtitleFormatHintsByLabelLanguage = mutableMapOf<String, String>()
    private val subtitleFormatHintsByLabel = mutableMapOf<String, String>()
    private var playerView: PlayerView? = null
    private var subtitleVerticalOffsetPercent: Int = 0
    private var subtitleSizePercent: Int = 100
    private val subtitleDelayUs = AtomicLong(0L)
    private var subtitleTextColor: Int = 0xFFFFFFFF.toInt()
    private var subtitleBackgroundColor: Int = 0x00000000
    private var lastCueGroup: androidx.media3.common.text.CueGroup? = null
    /** Neon Tokyo OS: subtitle files that came while the film plays, shown without opening it again. */
    private val beside = com.lumera.app.ui.player.os.SideSubtitles(
        scope, at = { exoPlayer?.takeIf { it.playbackState != Player.STATE_IDLE }?.let { it.currentPosition - subtitleDelayUs.get() / 1000L } }
    ) { cues ->
        val group = androidx.media3.common.text.CueGroup(cues, 0L)
        lastCueGroup = group
        playerView?.subtitleView?.setCues(group.cues)
        applyTransformedCues()
    }
    private val audioDelayUs = AtomicLong(0L)
    private val nightAudio = NightAudio()
    private var audioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var thumbnailer: SeekThumbnailer? = null
    private var thumbnailerUrl: String? = null
    private var playingUrl: String? = null
    private var bandwidthBps: Long = 0L
    private companion object {
        private const val DEFAULT_SUBTITLE_BOTTOM_PADDING_FRACTION = 0.08f
        private const val MIN_SUBTITLE_OFFSET_PERCENT = -20
        private const val MAX_SUBTITLE_OFFSET_PERCENT = 20
        private const val DEFAULT_SUBTITLE_BASE_FONT_SIZE_SP = 24f
        private const val MIN_SUBTITLE_SIZE_PERCENT = 50
        private const val MAX_SUBTITLE_SIZE_PERCENT = 200
        private const val MIN_SUBTITLE_DELAY_MS = -10_000L
        private const val MAX_SUBTITLE_DELAY_MS = 10_000L
        /** A begun film waits this long at most for the surface of its screen. */
        private const val SURFACE_MS = 800L
    }

    private data class TrackLocator(
        val trackGroup: TrackGroup,
        val trackIndex: Int
    )

    private val audioTrackLocators = mutableMapOf<String, TrackLocator>()
    private val subtitleTrackLocators = mutableMapOf<String, TrackLocator>()

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING || held,
                    isReady = playbackState == Player.STATE_READY && !held,
                    isEnded = playbackState == Player.STATE_ENDED
                )
            }
            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                _uiState.update { state -> state.copy(errorMessage = null) }
                ioAutoRetrySourceId = currentSourceId
                ioAutoRetryCountForCurrentSource = 0
            }
            if (playbackState == Player.STATE_READY) {
                networkCut.back()
                playedToken = loadToken
                val pendingSeekMs = pendingStartPositionMs
                if (pendingSeekMs > 0L) {
                    pendingStartPositionMs = 0L
                    exoPlayer?.let { p ->
                        p.setSeekParameters(
                            if (isTorrentStream) SeekParameters.NEXT_SYNC
                            else SeekParameters.CLOSEST_SYNC
                        )
                        p.seekTo(pendingSeekMs)
                    }
                }
                if (pendingHintTrackRefresh) {
                    pendingHintTrackRefresh = false
                    scheduleHintTrackRefresh()
                }
            }
            updateProgressLoopState()
            updateProgressState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            PlaybackSignal.update { it.copy(playing = isPlaying) }
            _uiState.update { it.copy(isPlaying = isPlaying) }
            updateProgressLoopState()
            updateProgressState()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _uiState.update { it.copy(playWhenReady = playWhenReady || held) }
            updateProgressLoopState()
            updateProgressState()
        }

        override fun onRenderedFirstFrame() {
            _uiState.update { it.copy(hasRenderedFirstFrame = true) }
            if (com.lumera.app.os.NeonOs.box) playerView?.setKeepContentOnPlayerReset(false)
            if (pressedAt > 0L) {
                android.util.Log.i("NeonMotion", "film: its first picture ${SystemClock.elapsedRealtime() - pressedAt} ms after Play")
                pressedAt = 0L
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTrackOptions(tracks)
            applyPendingTrackSelections()
            if (playbackSettings.assRendererEnabled) syncAssTrackWithExoPlayer(tracks)
        }

        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
            // (a file beside the film is written by its own clock: what the player clears comes back)
            if (beside.on != null) { playerView?.post { beside.again() }; return }
            lastCueGroup = cueGroup
            applyTransformedCues()
        }

        override fun onPlayerError(error: PlaybackException) {
            android.util.Log.w("ExoPlayerBackend", "Playback error ${error.errorCodeName}", error)
            // A quick-start address that went stale: the retries go to the original one
            _sourceOptions.value.firstOrNull { it.id == currentSourceId }?.let { PlaybackWarmup.forget(it.url) }
            if (retryFromStartAfter416(error)) return
            if (attemptAutoRetryFromIoError(error)) return
            if (waitOutNetworkCut(error)) return
            if (recoverFromCodecHiccup(error)) return
            // Parsing errors near the end of a stream are common with some sources.
            // Treat them as playback completion instead of showing an error.
            if (isParsingErrorNearEnd(error)) {
                _uiState.update { it.copy(isEnded = true, isBuffering = false) }
                return
            }
            _uiState.update {
                it.copy(
                    errorMessage = describePlaybackError(error),
                    isBuffering = false
                )
            }
        }
    }

    /** What went wrong, in words for the sofa instead of ExoPlayer's code name. */
    private fun describePlaybackError(error: PlaybackException): String {
        val httpCode = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> when {
                httpCode == 401 || httpCode == 403 -> "This source turned the player away. Its link may have expired, try another source."
                httpCode == 404 || httpCode == 410 -> "This source\u2019s file is gone. Try another source."
                httpCode != null && httpCode >= 500 -> "This source\u2019s server is having trouble. Try another source."
                else -> "This source answered with an error${httpCode?.let { " ($it)" }.orEmpty()}. Try another source."
            }
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "This source can\u2019t be reached. Check the TV\u2019s connection or try another source."
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ->
                "This source sent something that isn\u2019t a video. Try another source."
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                "The video file wasn\u2019t found. Try another source."
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> {
                // (Neon Tokyo OS: says which format, "This box can't decode HEVC 10-bit 4K HDR10",
                // not only that it couldn't, critic film round 36)
                val named = (error as? androidx.media3.exoplayer.ExoPlaybackException)
                    ?.takeIf { com.lumera.app.os.NeonOs.active && it.type == androidx.media3.exoplayer.ExoPlaybackException.TYPE_RENDERER }
                    ?.rendererFormat?.let(::osFormatName)
                if (named != null && named.second) "This ${if (com.lumera.app.os.NeonOs.box) "box" else "TV"} can\u2019t decode its ${named.first} sound. Another audio track or source usually works."
                else if (named != null) "This ${if (com.lumera.app.os.NeonOs.box) "box" else "TV"} can\u2019t decode ${named.first}. A 1080p source without HDR usually works."
                else "The TV can\u2019t play this video\u2019s format. A 1080p source without HDR or Dolby Vision usually works."
            }
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                "This file is damaged or packed in a way the player can\u2019t read. Try another source."
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                "The sound wouldn\u2019t start. Try another audio track or source."
            in 6000..6999 -> "This video is copy protected and can\u2019t be played here."
            // (a decoder that fell over partway, said as that: "Playback stopped (failed runtime
            // check)" gave no cause, critic film round 39)
            PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK ->
                if (codecFault(error)) "The decoder stopped partway through. Trying again usually works."
                else "Playback stopped (" + error.errorCodeName.removePrefix("ERROR_CODE_").lowercase(Locale.US).replace('_', ' ') + "). Try another source."
            else -> "Playback stopped (" +
                error.errorCodeName.removePrefix("ERROR_CODE_").lowercase(Locale.US).replace('_', ' ') +
                "). Try another source."
        }
    }

    private var appliedVideoFrameRate: Float = 0f

    /** A format by the names on a box or a file list, "HEVC 10-bit 4K HDR10" (and whether it is sound). */
    private fun osFormatName(f: Format): Pair<String, Boolean>? {
        val mime = f.sampleMimeType ?: return null
        val audio = MimeTypes.isAudio(mime)
        val codec = when (mime) {
            MimeTypes.VIDEO_H265 -> "HEVC"
            MimeTypes.VIDEO_H264 -> "H.264"
            MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_VP9 -> "VP9"
            MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
            MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            MimeTypes.VIDEO_VC1 -> "VC-1"
            MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus"
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
            MimeTypes.AUDIO_AC4 -> "Dolby AC-4"
            MimeTypes.AUDIO_DTS -> "DTS"
            MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS-HD"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            else -> return null
        }
        if (audio) return Pair(if (f.channelCount >= 6) "$codec ${f.channelCount - 1}.1" else codec, true)
        val deep = mime == MimeTypes.VIDEO_H265 && (f.codecs?.contains("hvc1.2") == true || f.codecs?.contains("hev1.2") == true)
        val size = when {
            f.height >= 1600 || f.width >= 3000 -> "4K"
            f.height >= 1000 || f.width >= 1800 -> "1080p"
            else -> null
        }
        val light = when (f.colorInfo?.colorTransfer) {
            C.COLOR_TRANSFER_ST2084 -> "HDR10"
            C.COLOR_TRANSFER_HLG -> "HLG"
            else -> null
        }
        return Pair(listOfNotNull(codec, "10-bit".takeIf { deep || light != null }, size, light).joinToString(" "), false)
    }

    private val analyticsListener = object : AnalyticsListener {
        // What reaches the decoders, for picture diagnostics
        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            PlaybackSignal.update { it.withVideo(format) }
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            PlaybackSignal.update { it.copy(videoDecoder = decoderName) }
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            PlaybackSignal.update { it.withAudio(format) }
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig
        ) {
            val packed = audioTrackConfig.encoding != C.ENCODING_PCM_16BIT &&
                audioTrackConfig.encoding != C.ENCODING_PCM_FLOAT &&
                audioTrackConfig.encoding != C.ENCODING_PCM_24BIT &&
                audioTrackConfig.encoding != C.ENCODING_PCM_32BIT
            PlaybackSignal.update { it.copy(audioPassthrough = packed, tunneled = audioTrackConfig.tunneling) }
        }

        override fun onBandwidthEstimate(
            eventTime: AnalyticsListener.EventTime,
            totalLoadTimeMs: Int,
            totalBytesLoaded: Long,
            bitrateEstimate: Long
        ) {
            bandwidthBps = bitrateEstimate
        }

        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            PlaybackSignal.update { it.copy(droppedFrames = it.droppedFrames + droppedFrames) }
        }

        override fun onDownstreamFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            mediaLoadData: MediaLoadData
        ) {
            // Frame rate matching: detect video track format changes
            if (mediaLoadData.trackType == C.TRACK_TYPE_VIDEO && frameRateManager != null) {
                val rawRate = mediaLoadData.trackFormat?.frameRate ?: Format.NO_VALUE.toFloat()
                if (rawRate > 0f) {
                    val snapped = frameRateManager.snapToStandardRate(rawRate)
                    if (snapped != appliedVideoFrameRate) {
                        appliedVideoFrameRate = snapped
                        val format = mediaLoadData.trackFormat
                        val dolbyVision = format?.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION ||
                            format?.codecs?.let { it.startsWith("dvhe") || it.startsWith("dvh1") || it.startsWith("dav1") } == true
                        val w = format?.width?.takeIf { it > 0 } ?: 0
                        val h = format?.height?.takeIf { it > 0 } ?: 0
                        scope.launch(Dispatchers.Main) {
                            frameRateManager.matchDisplayToFrameRate(snapped, dolbyVision, w, h)
                        }
                    }
                }
            }
            if (mediaLoadData.trackType != C.TRACK_TYPE_TEXT) return
            val trackFormat = mediaLoadData.trackFormat ?: return
            val formatTag = inferSubtitleFormatTag(format = trackFormat, externalUrl = null) ?: return

            var didUpdateHint = false
            val explicitId = trackFormat.id?.trim()?.takeIf { it.isNotEmpty() }
            if (explicitId != null) {
                val stableId = externalSubtitleTrackId(explicitId)
                if (subtitleFormatHintsByTrackId[stableId] != formatTag) {
                    subtitleFormatHintsByTrackId[stableId] = formatTag
                    didUpdateHint = true
                }
            }
            subtitleLabelLanguageKey(trackFormat.label, trackFormat.language)?.let { key ->
                if (subtitleFormatHintsByLabelLanguage[key] != formatTag) {
                    subtitleFormatHintsByLabelLanguage[key] = formatTag
                    didUpdateHint = true
                }
            }
            normalizedSubtitleLabelKey(trackFormat.label)?.let { key ->
                if (subtitleFormatHintsByLabel[key] != formatTag) {
                    subtitleFormatHintsByLabel[key] = formatTag
                    didUpdateHint = true
                }
            }
            if (!didUpdateHint) return
            val livePlayer = exoPlayer ?: return
            if (livePlayer.playbackState != Player.STATE_READY) {
                pendingHintTrackRefresh = true
                return
            }
            scheduleHintTrackRefresh()
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val player by _playerReady.collectAsState()
        // Only what the view below uses: the position ticks twice a second while playing, and each
        // tick would lay the subtitles out anew
        val view by remember {
            _uiState.map { SurfaceLook(it.isPlaying, it.subtitleVerticalOffsetPercent, it.subtitleSizePercent, it.resizeMode) }.distinctUntilChanged()
        }.collectAsState(_uiState.value.let { SurfaceLook(it.isPlaying, it.subtitleVerticalOffsetPercent, it.subtitleSizePercent, it.resizeMode) })
        if (player != null) {
            AndroidView(
                modifier = modifier.fillMaxSize(),
                factory = { context ->
                    android.widget.FrameLayout(context).apply {
                        // PlayerView
                        val pv = PlayerView(context).apply {
                            this.player = player
                            useController = false
                            keepScreenOn = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            resizeMode = resizeModeFor(_uiState.value.resizeMode)
                            applySubtitleOffset(this, subtitleVerticalOffsetPercent)
                            applySubtitleSize(this, subtitleSizePercent)
                            applySubtitleCaptionStyle(this)
                            playerView = this
                            if (com.lumera.app.os.NeonOs.osPlayer) com.lumera.app.ui.player.os.OsFilmWords.under(subtitleView)
                        }
                        addView(pv, android.widget.FrameLayout.LayoutParams(
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                        ))

                        // ASS subtitle overlay as sibling ON TOP of PlayerView
                        if (playbackSettings.assRendererEnabled) {
                            val overlay = assHandler?.overlayView ?: SubtitleOverlayView(context)
                            addView(overlay, android.widget.FrameLayout.LayoutParams(
                                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                            ))
                        }
                    }
                },
                update = { frame ->
                    val pv = frame.getChildAt(0) as? PlayerView
                    if (pv != null) {
                        val (playing, offset, size, resize) = view
                        pv.keepScreenOn = playing
                        val wantedResize = resizeModeFor(resize)
                        if (pv.resizeMode != wantedResize) pv.resizeMode = wantedResize
                        applySubtitleOffset(pv, offset)
                        applySubtitleSize(pv, size)
                        applySubtitleCaptionStyle(pv)
                    }
                }
            )
        } else {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color.Black)
            )
        }
    }

    /** Asked for before its screen was there ([begin]), and what that screen has asked since ([join]). */
    private var begun: PlayerLoadRequest? = null
    private var joined: PlayerLoadRequest? = null
    /** The [loadToken] whose source the player has been given. */
    private var givenToken = -1L
    /** Begun and not yet let play: to its screen it is a film still loading, never a paused one. */
    private var held = false
    /** When Play was pressed, for the log's one line on how long the film took. */
    private var pressedAt = 0L

    /**
     * Neon Tokyo OS, at the press on Play: the player is made and the source opened with no picture
     * and no sound, for the screen that [load]s the same film a moment later (FilmAhead).
     */
    fun begin(request: PlayerLoadRequest, at: Long) {
        pressedAt = at
        held = true
        // (a torrent as ever: from its front, and where it was left once its screen has come)
        val here = Uri.parse(request.mediaUrl).host.let { it == "127.0.0.1" || it == "localhost" } && request.mediaUrl != com.lumera.app.os.OsPlayerPreview.testFile
        load(request.copy(autoPlay = false, startPositionMs = if (here) 0L else request.startPositionMs))
        begun = request
    }

    /**
     * Neon Tokyo OS: a film picked up again is opened at its minute. It was read from its start, and
     * from the minute only once that was in: two waits for one film (speed critic, round 30). A
     * torrent's pieces come in from the front, so that one still starts there.
     */
    private fun startsInPlace(url: String?): Boolean = com.lumera.app.os.NeonOs.box &&
        (!isTorrentStream || url == com.lumera.app.os.OsPlayerPreview.testFile)

    /** The screen of a film that was begun: only where it starts, and its sound and picture, are left to say. */
    private fun join(request: PlayerLoadRequest): Boolean {
        val first = begun ?: return false
        begun = null
        fun letGo() {
            held = false
            updateProgressState()
        }
        val same = first.mediaUrl == request.mediaUrl && first.separateAudioUrl == request.separateAudioUrl &&
            first.subtitles == request.subtitles && first.preferredAudioTrackId == request.preferredAudioTrackId &&
            first.preferredSubtitleTrackId == request.preferredSubtitleTrackId
        if (!same || _uiState.value.errorMessage != null) { held = false; return false }
        val player = exoPlayer
        if (player == null || givenToken != loadToken) {
            held = false
            // (still on its way: it is given with these when it is)
            joined = request
            return true
        }
        if (startsInPlace(first.mediaUrl)) {
            // (read from there already, unless its screen knows better: a print's minute, a share watched)
            if (request.startPositionMs != first.startPositionMs) {
                player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                player.seekTo(request.startPositionMs)
            }
        } else if (request.startPositionMs > 0L) {
            if (player.playbackState == Player.STATE_READY) {
                player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                player.seekTo(request.startPositionMs)
            } else {
                pendingStartPositionMs = request.startPositionMs
            }
        }
        if (!request.autoPlay) { letGo(); return true }
        val token = loadToken
        // Its picture first: a film already read would run on in sound alone while its surface is made
        scope.launch {
            withTimeoutOrNull(SURFACE_MS) {
                while (player.surfaceSize.width <= 0) delay(8)
            }
            if (released || loadToken != token) return@launch
            held = false
            player.playWhenReady = true
            updateProgressState()
        }
        return true
    }

    override fun load(request: PlayerLoadRequest) {
        if (released) return
        if (join(request)) return
        joined = null
        loadToken++
        networkCut.back()

        // Emit loading state immediately so Compose can render the spinner
        _uiState.update {
            it.copy(
                isBuffering = true,
                hasRenderedFirstFrame = false,
                isEnded = false,
                errorMessage = null
            )
        }

        // Run all normalization and preparation in a coroutine to avoid blocking the main thread
        scope.launch {
            yield() // Let Compose render loading state before any heavy work

            if (released) return@launch

            subtitleFormatHintsByTrackId.clear()
            subtitleFormatHintsByLabelLanguage.clear()
            subtitleFormatHintsByLabel.clear()

            val normalizedSubtitles = request.subtitles.mapIndexed { index, subtitle ->
                val normalizedId = subtitle.id.trim().ifBlank { "ext_$index" }
                val normalizedLabel = subtitle.label.ifBlank { "Subtitle ${index + 1}" }
                subtitle.copy(id = normalizedId, label = normalizedLabel)
            }
            val normalizedRequest = request.copy(subtitles = normalizedSubtitles)

            loadRequest = normalizedRequest
            beside.forget()
            externalSubtitleSources = normalizedSubtitles.associateBy { subtitle ->
                externalSubtitleTrackId(subtitle.id)
            }
            externalSubtitleLabelKeys = externalSubtitleSources.mapValues { (_, source) ->
                normalizedSubtitleLabelKey(source.label)
            }
            pendingAudioTrackId = normalizedRequest.preferredAudioTrackId
            pendingSubtitleTrackId = normalizeSubtitleSelectionId(normalizedRequest.preferredSubtitleTrackId)
            forcedSubtitleTrackId = pendingSubtitleTrackId?.takeIf { it in externalSubtitleSources.keys }
            hasAppliedAudioLanguagePref = false
            hasAppliedSubtitleLanguagePref = false

            val defaultSource = PlayerSourceOption(
                id = "default",
                url = normalizedRequest.mediaUrl,
                label = normalizedRequest.title.ifBlank { "Source" },
                title = normalizedRequest.title.ifBlank { "Source" }
            )
            val normalizedSources = normalizedRequest.sources
                .mapIndexed { index, source ->
                    val id = source.id.ifBlank { "source_$index" }
                    val label = source.label.ifBlank { "Source ${index + 1}" }
                    source.copy(id = id, label = label)
                }
                .distinctBy { it.id }
                .ifEmpty { listOf(defaultSource) }

            _sourceOptions.value = normalizedSources
            // Match by URL first; if no match (e.g. torrent magnet resolved to localhost),
            // use defaultSource for playback but track the first source as current
            val initialSource = normalizedSources.firstOrNull { it.url == normalizedRequest.mediaUrl }
            if (initialSource != null) {
                currentSourceId = initialSource.id
                prepareSource(
                    source = initialSource,
                    startPositionMs = request.startPositionMs,
                    autoPlay = request.autoPlay
                )
            } else {
                // mediaUrl doesn't match any source (e.g. resolved torrent localhost URL)
                // Play the mediaUrl directly, mark first source as current
                currentSourceId = normalizedSources.firstOrNull()?.id
                prepareSource(
                    source = defaultSource,
                    startPositionMs = request.startPositionMs,
                    autoPlay = request.autoPlay
                )
            }
        }
    }

    override fun play() {
        if (released) return
        val player = exoPlayer ?: return
        val wasPaused = !player.playWhenReady
        player.play()
        if (wasPaused && player.playbackState == Player.STATE_READY) {
            // Force a codec flush on resume to prevent indefinite buffering on
            // certain MKV files. Seeking to current position + 1ms ensures
            // ExoPlayer doesn't optimise the seek away, while CLOSEST_SYNC
            // snaps to the nearest keyframe (no visible skip).
            val pos = player.currentPosition.coerceAtLeast(0L)
            player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            player.seekTo(pos + 1L)
        }
    }

    override fun pause() {
        if (released) return
        exoPlayer?.pause()
    }

    private var suspendedInBackground = false

    override fun suspendForBackground() {
        if (released) return
        val player = exoPlayer ?: return
        if (networkCut.waiting) {
            networkCut.back()
            player.pause()
            suspendedInBackground = true
            com.lumera.app.ui.player.os.FilmSession.left(player)
            return
        }
        // Idle holds nothing; ended would end again on return and play the next episode
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) return
        player.pause()
        // stop() lets go of the decoders and the buffer but keeps the film and the position
        player.stop()
        suspendedInBackground = true
        com.lumera.app.ui.player.os.FilmSession.left(player)
    }

    override fun resumeFromBackground() {
        if (released || !suspendedInBackground) return
        suspendedInBackground = false
        exoPlayer?.prepare()
        // (Play pressed in the Control Center or on a phone brought it back: it plays on)
        if (com.lumera.app.ui.player.os.FilmSession.back(exoPlayer)) exoPlayer?.play()
    }

    override fun setLoudness(part: Float) {
        if (released) return
        exoPlayer?.volume = part.coerceIn(0f, 1f)
    }

    override fun seekTo(positionMs: Long) {
        if (released) return
        pendingStartPositionMs = 0L
        val player = exoPlayer ?: return
        player.setSeekParameters(
            if (isTorrentStream) SeekParameters.NEXT_SYNC
            else SeekParameters.CLOSEST_SYNC
        )
        player.seekTo(positionMs.coerceAtLeast(0L))
        updateProgressState()
    }

    override fun seekBy(deltaMs: Long) {
        if (released) return
        pendingStartPositionMs = 0L
        val player = exoPlayer ?: return
        player.setSeekParameters(
            if (deltaMs >= 0L) SeekParameters.NEXT_SYNC else SeekParameters.PREVIOUS_SYNC
        )
        val duration = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, duration)
        player.seekTo(target)
        updateProgressState()
    }

    override fun setPlaybackSpeed(speed: Float) {
        if (released) return
        val safeSpeed = speed.coerceIn(0.25f, 2.0f)
        exoPlayer?.setPlaybackSpeed(safeSpeed)
        _uiState.update { it.copy(playbackSpeed = safeSpeed) }
    }

    override val canRetry: Boolean
        get() = !released && _sourceOptions.value.any { it.id == currentSourceId && !it.url.startsWith("magnet:") }

    override fun retry() {
        if (released) return
        val id = currentSourceId ?: return
        val source = _sourceOptions.value.firstOrNull { it.id == id && !it.url.startsWith("magnet:") } ?: return
        _uiState.update { it.copy(errorMessage = null, isBuffering = true) }
        val played = playedToken == loadToken
        switchToSource(id, source)
        // (it did play: with the network still gone it goes on waiting for it)
        if (played) playedToken = loadToken
    }

    override fun addSubtitle(subtitle: PlayerSubtitleSource): Boolean {
        if (released) return false
        val id = currentSourceId ?: return false
        val source = _sourceOptions.value.firstOrNull { it.id == id && !it.url.startsWith("magnet:") } ?: return false
        val request = loadRequest ?: return false
        val trackId = externalSubtitleTrackId(subtitle.id)
        loadRequest = request.copy(subtitles = request.subtitles + subtitle)
        externalSubtitleSources = externalSubtitleSources + (trackId to subtitle)
        externalSubtitleLabelKeys = externalSubtitleLabelKeys + (trackId to normalizedSubtitleLabelKey(subtitle.label))
        // (Neon Tokyo OS: words with times in a file of the box's own are read and shown beside the film,
        // which plays on; anything else, or a file that can't be read so, opens it again as before)
        val mime = inferSubtitleMimeType(subtitle.url)
        val path = subtitle.url.takeIf { it.startsWith("file:") }?.let { Uri.parse(it).path }
        if (com.lumera.app.os.NeonOs.box && path != null && mime != MimeTypes.TEXT_SSA && mime != null && _uiState.value.hasRenderedFirstFrame) {
            val token = loadToken
            scope.launch(Dispatchers.Main) {
                val lines = beside.read(trackId, path, mime)
                if (released || token != loadToken) return@launch
                android.util.Log.i("NeonSubs", if (lines > 0) "beside the film: $lines lines, it plays on" else "not read beside the film: opened again")
                if (lines > 0) selectSubtitleTrack(trackId) else openedWith(trackId, id, source)
            }
            return true
        }
        return openedWith(trackId, id, source)
    }

    /** The film opened again where it is, with every subtitle file it has, [trackId] on. */
    private fun openedWith(trackId: String, id: String, source: PlayerSourceOption): Boolean {
        val audio = _uiState.value.selectedAudioTrackId
        // the same source again, from where it is, now with the file beside it (Neon Tokyo OS: the
        // picture it stopped on stays until the next one, not black and a film's first wait)
        val stays = com.lumera.app.os.NeonOs.box && _uiState.value.hasRenderedFirstFrame
        if (stays) playerView?.setKeepContentOnPlayerReset(true)
        switchToSource(id, source, pictureStays = stays)
        pendingAudioTrackId = audio
        pendingSubtitleTrackId = trackId
        forcedSubtitleTrackId = trackId
        hasAppliedSubtitleLanguagePref = true
        _uiState.update { it.copy(selectedSubtitleTrackId = trackId) }
        return true
    }

    override fun setAudioDelay(delayMs: Long) {
        if (released) return
        val safe = delayMs.coerceIn(-AUDIO_DELAY_LIMIT_MS, AUDIO_DELAY_LIMIT_MS)
        audioDelayUs.set(safe * 1000L)
        _uiState.update { it.copy(audioDelayMs = safe) }
    }

    override fun setAudioOutput(device: android.media.AudioDeviceInfo?): Boolean {
        if (released) return false
        val player = exoPlayer ?: return false
        return runCatching { player.setPreferredAudioDevice(device) }.isSuccess
    }

    override fun setNightMode(on: Boolean): Boolean {
        if (released) return false
        _uiState.update { it.copy(nightMode = on) }
        // Before the player exists it is switched on as the player is made
        if (audioSessionId <= 0) return true
        val ok = nightAudio.apply(audioSessionId, on)
        if (!ok && on) _uiState.update { it.copy(nightMode = false) }
        return ok
    }

    override fun setClearVoices(on: Boolean): Boolean {
        if (released) return false
        _uiState.update { it.copy(clearVoices = on) }
        if (audioSessionId <= 0) return true
        val ok = nightAudio.voices(audioSessionId, on)
        if (!ok && on) _uiState.update { it.copy(clearVoices = false) }
        return ok
    }

    override fun setResizeMode(mode: Int) {
        if (released) return
        _uiState.update { it.copy(resizeMode = mode.coerceIn(ResizeModes.FIT, ResizeModes.STRETCH)) }
    }

    override fun seekThumbnailer(): SeekThumbnailer? {
        if (released) return null
        val url = playingUrl ?: return null
        // (the OS's test file is served from localhost too, which counts as a torrent's one
        // connection below: round 45's scrub never had a picture over it)
        val testFile = com.lumera.app.os.NeonOs.active && url == com.lumera.app.os.OsPlayerPreview.testFile
        if (isTorrentStream && !testFile) return null
        val source = _sourceOptions.value.firstOrNull { it.id == currentSourceId }
        if (source?.singleConnection == true) return null
        if (!PlaybackWarmup.eligible(url) && !testFile) return null
        thumbnailer?.let { existing ->
            if (thumbnailerUrl == url) return existing.takeUnless { it.broken }
            existing.close()
        }
        val hdr = PlaybackSignal.current?.hdr != null
        if (testFile) android.util.Log.i("SeekThumbnailer", "on for the test file")
        return SeekThumbnailer(url, mapOf("User-Agent" to PlaybackWarmup.USER_AGENT), hdr).also {
            thumbnailer = it
            thumbnailerUrl = url
        }
    }

    override fun playbackStats(): PlaybackStats? {
        val player = exoPlayer ?: return null
        return PlaybackStats(
            bandwidthBps = bandwidthBps,
            bufferAheadMs = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L),
            host = playingUrl?.let { runCatching { Uri.parse(it).host }.getOrNull() }
        )
    }

    override fun selectSource(sourceId: String) {
        if (released) return
        if (sourceId == currentSourceId) return
        val source = _sourceOptions.value.firstOrNull { it.id == sourceId } ?: return

        // Magnet URLs need TorrentService — delegate to the callback
        if (source.url.startsWith("magnet:")) {
            val handler = onMagnetSourceSelected
            if (handler != null) {
                _uiState.update { it.copy(isBuffering = true) }
                handler(source.url, source.fileIdx, source.fileName) { localUrl ->
                    if (released) return@handler
                    val resolvedSource = source.copy(url = localUrl)
                    switchToSource(sourceId, resolvedSource)
                }
                return
            }
        }

        switchToSource(sourceId, source)
    }

    private fun switchToSource(sourceId: String, source: PlayerSourceOption, pictureStays: Boolean = false) {
        val player = exoPlayer
        val lastPosition = player?.let { placeIn(it) } ?: _uiState.value.positionMs
        val wasPlaying = player?.playWhenReady ?: _uiState.value.playWhenReady
        val currentSpeed = player?.playbackParameters?.speed ?: _uiState.value.playbackSpeed

        loadToken++
        networkCut.back()
        // (another source is opened with the file in it: the same words go on there)
        val words = beside.on
        beside.forget()
        pendingAudioTrackId = null
        pendingSubtitleTrackId = null
        hasAppliedAudioLanguagePref = false
        hasAppliedSubtitleLanguagePref = false
        currentSourceId = sourceId

        subtitleVerticalOffsetPercent = 0
        lastCueGroup = null
        com.lumera.app.ui.player.os.OsFilmWords.clear(this)
        _uiState.update { it.copy(subtitleVerticalOffsetPercent = 0) }
        playerView?.let { applySubtitleOffset(it, 0) }

        prepareSource(
            source = source,
            startPositionMs = lastPosition,
            autoPlay = wasPlaying,
            pictureStays = pictureStays
        )
        if (words != null) {
            pendingSubtitleTrackId = words
            forcedSubtitleTrackId = words
            hasAppliedSubtitleLanguagePref = true
        }
        setPlaybackSpeed(currentSpeed)
    }

    override fun selectAudioTrack(trackId: String?) {
        if (released) return
        val id = trackId?.takeIf { it.isNotBlank() } ?: return
        val player = exoPlayer ?: return
        val shouldResumeAfterSwitch = player.playWhenReady
        val locator = audioTrackLocators[id]
        if (locator == null) {
            pendingAudioTrackId = id
            return
        }

        val builder = player.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
        builder.setOverrideForType(
            TrackSelectionOverride(locator.trackGroup, listOf(locator.trackIndex))
        )
        player.trackSelectionParameters = builder.build()
        if (shouldResumeAfterSwitch) {
            player.playWhenReady = true
            scheduleAudioSwitchRecovery(player)
        }
        pendingAudioTrackId = null
        _uiState.update { it.copy(selectedAudioTrackId = id) }
        refreshTrackOptions(player.currentTracks)
    }

    override fun selectSubtitleTrack(trackId: String?) {
        if (released) return
        val player = exoPlayer ?: return
        val id = normalizeSubtitleSelectionId(trackId) ?: SUBTITLE_OFF_ID
        val builder = player.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)

        if (beside.has(id)) {
            // (the film's own words off, the file's on, at the film's own place)
            forcedSubtitleTrackId = null
            pendingSubtitleTrackId = null
            hasAppliedSubtitleLanguagePref = true
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            player.trackSelectionParameters = builder.build()
            _uiState.update { it.copy(selectedSubtitleTrackId = id) }
            refreshTrackOptions(player.currentTracks)
            if (playbackSettings.assRendererEnabled) { assHandler?.clearOverlay(); playerView?.subtitleView?.visibility = android.view.View.VISIBLE }
            beside.turnOn(id)
            return
        }
        beside.turnOff()

        if (id == SUBTITLE_OFF_ID) {
            forcedSubtitleTrackId = null
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            player.trackSelectionParameters = builder.build()
            pendingSubtitleTrackId = null
            _uiState.update { it.copy(selectedSubtitleTrackId = SUBTITLE_OFF_ID) }
            refreshTrackOptions(player.currentTracks)
            // Stop ASS rendering when subtitles are turned off
            if (playbackSettings.assRendererEnabled) assHandler?.clearOverlay()
            return
        }

        val locator = subtitleTrackLocators[id]
        if (locator != null) {
            forcedSubtitleTrackId = null
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(
                TrackSelectionOverride(locator.trackGroup, listOf(locator.trackIndex))
            )
            player.trackSelectionParameters = builder.build()
            pendingSubtitleTrackId = null
            _uiState.update { it.copy(selectedSubtitleTrackId = id) }
            refreshTrackOptions(player.currentTracks)

            // Switch ASS renderer to matching track, or clear if non-ASS
            if (playbackSettings.assRendererEnabled) {
                val format = locator.trackGroup.getFormat(locator.trackIndex)
                val mime = format.sampleMimeType ?: ""
                val isAss = mime == "text/x-ssa" || mime == "text/x-ass" || mime == androidx.media3.common.MimeTypes.TEXT_SSA
                if (isAss) {
                    val assIndex = findAssTrackIndex(player.currentTracks, locator)
                    if (assIndex >= 0) assHandler?.selectTrack(assIndex)
                    playerView?.subtitleView?.visibility = android.view.View.GONE
                } else {
                    assHandler?.clearOverlay()
                    playerView?.subtitleView?.visibility = android.view.View.VISIBLE
                }
            }
            return
        }

        // External or not-yet-available track — mark as pending so it gets
        // applied once onTracksChanged fires with the locator available.
        forcedSubtitleTrackId = if (id in externalSubtitleSources.keys) id else null
        pendingSubtitleTrackId = id
        _uiState.update { it.copy(selectedSubtitleTrackId = id) }
        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        player.trackSelectionParameters = builder.build()
    }

    override fun setSubtitleVerticalOffset(percent: Int) {
        if (released) return
        val clamped = percent.coerceIn(MIN_SUBTITLE_OFFSET_PERCENT, MAX_SUBTITLE_OFFSET_PERCENT)
        subtitleVerticalOffsetPercent = clamped
        _uiState.update { it.copy(subtitleVerticalOffsetPercent = clamped) }
        playerView?.let { applySubtitleOffset(it, clamped) }
        applyTransformedCues()
    }

    override fun setSubtitleSize(percent: Int) {
        if (released) return
        val clamped = percent.coerceIn(MIN_SUBTITLE_SIZE_PERCENT, MAX_SUBTITLE_SIZE_PERCENT)
        subtitleSizePercent = clamped
        _uiState.update { it.copy(subtitleSizePercent = clamped) }
        playerView?.let { applySubtitleSize(it, clamped) }
        applyTransformedCues()
    }

    override fun setSubtitleDelay(delayMs: Long) {
        if (released) return
        val clamped = delayMs.coerceIn(MIN_SUBTITLE_DELAY_MS, MAX_SUBTITLE_DELAY_MS)
        subtitleDelayUs.set(clamped * 1000L)
        _uiState.update { it.copy(subtitleDelayMs = clamped) }
    }

    override fun setSubtitleTextColor(color: Int) {
        if (released) return
        subtitleTextColor = color
        _uiState.update { it.copy(subtitleTextColor = color) }
        playerView?.let { applySubtitleCaptionStyle(it) }
    }

    override fun setSubtitleBackgroundColor(color: Int) {
        if (released) return
        subtitleBackgroundColor = color
        _uiState.update { it.copy(subtitleBackgroundColor = color) }
        playerView?.let { applySubtitleCaptionStyle(it) }
    }

    private fun applySubtitleCaptionStyle(pv: PlayerView) {
        pv.subtitleView?.setStyle(
            CaptionStyleCompat(
                subtitleTextColor,
                subtitleBackgroundColor,
                android.graphics.Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                android.graphics.Color.BLACK,
                android.graphics.Typeface.DEFAULT
            )
        )
    }

    private fun applySubtitleSize(pv: PlayerView, percent: Int) {
        pv.subtitleView?.apply {
            val scaledSize = DEFAULT_SUBTITLE_BASE_FONT_SIZE_SP * (percent / 100f)
            setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, scaledSize)
            setApplyEmbeddedFontSizes(false)
        }
    }

    private fun applySubtitleOffset(pv: PlayerView, percent: Int) {
        pv.subtitleView?.apply {
            val fraction = (DEFAULT_SUBTITLE_BOTTOM_PADDING_FRACTION + percent / 100f)
                .coerceIn(0f, 0.5f)
            setBottomPaddingFraction(fraction)
            // Apply explicit bottom padding for stronger offset into letterbox areas
            post {
                val extraPadding = (height * (percent / 400f)).toInt().coerceAtLeast(0)
                setPadding(paddingLeft, paddingTop, paddingRight, extraPadding)
            }
        }
    }

    private fun applyTransformedCues() {
        val cueGroup = lastCueGroup ?: return
        frontWords(cueGroup.cues)
        val offset = subtitleVerticalOffsetPercent
        val sizeScale = subtitleSizePercent
        val needsOffset = offset != 0
        val needsSize = sizeScale != 100
        if (!needsOffset && !needsSize) return
        val sv = playerView?.subtitleView ?: return
        val hasBitmapOrPositionedCues = cueGroup.cues.any { cue ->
            cue.line != androidx.media3.common.text.Cue.DIMEN_UNSET ||
                cue.bitmap != null
        }
        if (!hasBitmapOrPositionedCues) return
        val scaleFactor = sizeScale / 100f
        val transformed = cueGroup.cues.map { cue ->
            var builder: androidx.media3.common.text.Cue.Builder? = null
            // Offset: shift line position for positioned cues
            if (needsOffset &&
                cue.line != androidx.media3.common.text.Cue.DIMEN_UNSET &&
                cue.lineType == androidx.media3.common.text.Cue.LINE_TYPE_FRACTION
            ) {
                val newLine = (cue.line - offset / 100f).coerceIn(0f, 1f)
                builder = (builder ?: cue.buildUpon())
                    .setLine(newLine, androidx.media3.common.text.Cue.LINE_TYPE_FRACTION)
            }
            // Size: scale bitmap cues and re-center horizontally
            if (needsSize && cue.bitmap != null) {
                val b = builder ?: cue.buildUpon()
                if (cue.size != androidx.media3.common.text.Cue.DIMEN_UNSET) {
                    val oldSize = cue.size
                    val newSize = oldSize * scaleFactor
                    b.setSize(newSize)
                    // Adjust horizontal position to keep the bitmap centered
                    if (cue.position != androidx.media3.common.text.Cue.DIMEN_UNSET) {
                        val newPosition = when (cue.positionAnchor) {
                            androidx.media3.common.text.Cue.ANCHOR_TYPE_START ->
                                (cue.position + (oldSize - newSize) / 2f).coerceIn(0f, 1f)
                            androidx.media3.common.text.Cue.ANCHOR_TYPE_END ->
                                (cue.position - (oldSize - newSize) / 2f).coerceIn(0f, 1f)
                            else -> cue.position // ANCHOR_TYPE_MIDDLE: already centered
                        }
                        b.setPosition(newPosition)
                    }
                }
                if (cue.bitmapHeight != androidx.media3.common.text.Cue.DIMEN_UNSET) {
                    b.setBitmapHeight(cue.bitmapHeight * scaleFactor)
                }
                builder = b
            }
            builder?.build() ?: cue
        }
        // Use post to apply after PlayerView's internal cue handling
        sv.post { sv.setCues(transformed) }
        frontWords(transformed)
    }

    /** Neon Tokyo OS: the same words, in front of the controls and in the box's letters. */
    private fun frontWords(cues: List<androidx.media3.common.text.Cue>) {
        if (com.lumera.app.os.NeonOs.osPlayer) com.lumera.app.ui.player.os.OsFilmWords.put(this, playerView?.subtitleView, cues)
    }

    private var unpackJob: Job? = null
    private var unpacked = false

    /**
     * Neon Tokyo OS: a phone takes the sound along ([PhoneSound]), and what went packed to the soundbar
     * is decoded here meanwhile; a while after the last one hung up it goes straight there again. The
     * sound's track is put away and taken up again, so its way out is chosen anew; the picture goes on.
     */
    private val unpack: (Boolean) -> Unit = { on ->
        scope.launch {
            unpackJob?.cancel()
            unpackJob = launch {
                // (a browser asks for its stream twice, and a phone may be back at once)
                if (!on) delay(5_000)
                if (released || com.lumera.app.remote_input.phone.PhoneSound.wanted != on) return@launch
                val player = exoPlayer ?: return@launch
                if (on) { if (PlaybackSignal.current?.audioPassthrough != true) return@launch } else if (!unpacked) return@launch
                unpacked = on
                fun sound(off: Boolean) { player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, off).build() }
                sound(off = true)
                try { delay(150) } finally { if (!released && exoPlayer === player) sound(off = false) }
                android.util.Log.i("NeonFilm", if (on) "sound unpacked for a phone" else "sound packed to the soundbar again")
            }
        }
    }

    override fun release() {
        released = true
        if (com.lumera.app.remote_input.phone.PhoneSound.opener === unpack) com.lumera.app.remote_input.phone.PhoneSound.opener = null
        PlaybackSignal.stop(this)
        thumbnailer?.close()
        thumbnailer = null
        thumbnailerUrl = null
        nightAudio.release()
        frameRateManager?.restoreOriginalMode()
        // (after the player: its own thread may be drawing with it until then)
        val ass = assHandler
        assHandler = null

        scopeJob.cancel()
        stopProgressLoop()
        audioSwitchRecoveryJob = null

        exoPlayer?.let { player ->
            com.lumera.app.ui.player.os.FilmSession.close(player)
            player.removeListener(playerListener)
            player.removeAnalyticsListener(analyticsListener)
            player.letGo { ass?.release() }
        } ?: ass?.release()
        exoPlayer = null
        _playerReady.value = null
        beside.forget()
        playerView = null
        lastCueGroup = null
        com.lumera.app.ui.player.os.OsFilmWords.clear(this)
        subtitleDelayUs.set(0L)

        // The streaming client shares quick start's pool and threads, which outlive the player
        torrentOkHttpClient?.let { client ->
            Thread {
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }.start()
        }
        okHttpClient = null
        torrentOkHttpClient = null

        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()
        externalSubtitleSources = emptyMap()
        externalSubtitleLabelKeys = emptyMap()
        forcedSubtitleTrackId = null
        subtitleFormatHintsByTrackId.clear()
        subtitleFormatHintsByLabelLanguage.clear()
        subtitleFormatHintsByLabel.clear()
        bufferingAnchorPositionMs = C.TIME_UNSET
        bufferingAnchorElapsedMs = 0L
        lastBufferingRecoveryAttemptMs = 0L
        sourcePreparedElapsedMs = 0L
        ioAutoRetrySourceId = null
        ioAutoRetryCountForCurrentSource = 0
        pendingStartPositionMs = 0L
        pendingHintTrackRefresh = false
        hintTrackRefreshJob?.cancel()
        hintTrackRefreshJob = null
    }

    /**
     * Pre-create ExoPlayer and localhost OkHttpClient so they're ready when
     * the torrent stream URL arrives. Called while pieces are still downloading.
     */
    fun warmup() {
        if (released) return
        isTorrentStream = true
        scope.launch {
            withContext(Dispatchers.IO) { getOrCreateOkHttpClient(isLocalhost = true) }
            ensurePlayer()
        }
    }

    private fun prepareSource(
        source: PlayerSourceOption,
        startPositionMs: Long,
        autoPlay: Boolean,
        resetSourceRetryBudget: Boolean = true,
        pictureStays: Boolean = false
    ) {
        val request = loadRequest ?: return

        if (resetSourceRetryBudget) {
            ioAutoRetrySourceId = source.id
            ioAutoRetryCountForCurrentSource = 0
            hasRetriedCurrentSourceAfter416 = false
        }

        audioSwitchRecoveryJob?.cancel()
        audioSwitchRecoveryJob = null
        bufferingAnchorPositionMs = C.TIME_UNSET
        bufferingAnchorElapsedMs = SystemClock.elapsedRealtime()
        sourcePreparedElapsedMs = bufferingAnchorElapsedMs

        _uiState.update {
            it.copy(
                currentSourceId = source.id,
                isBuffering = true,
                hasRenderedFirstFrame = pictureStays,
                errorMessage = null
            )
        }

        val token = loadToken

        scope.launch {
            val playerPreWarmed = exoPlayer != null

            // Yield so Compose can render the loading/buffering state before heavy work.
            // Skip when player is pre-warmed (torrent) since there's no heavy work.
            if (!playerPreWarmed) yield()

            // Initialize OkHttpClient off the main thread to avoid blocking UI
            withContext(Dispatchers.IO) { getOrCreateOkHttpClient() }

            // Include ALL external subtitles upfront as sidecar sources.
            // SingleSampleMediaSource is lazy — it won't download until the
            // renderer actually selects the track, so this is cheap.
            // Ensure AssHandler exists before media source creation
            if (playbackSettings.assRendererEnabled) getOrCreateAssHandler()

            val mediaSource = withContext(Dispatchers.Default) {
                val subtitleConfigs = externalSubtitleSources.map { (_, subtitle) ->
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                        .setId(externalSubtitleTrackId(subtitle.id))
                        .setLabel(subtitle.label)
                        .setLanguage(subtitle.language)
                        .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
                        .also { builder ->
                            inferSubtitleMimeType(subtitle.url)?.let { builder.setMimeType(it) }
                        }
                        .build()
                }
                val mediaItem = MediaItem.Builder()
                    .setUri(source.url)
                    .setMediaMetadata(
                        // Neon Tokyo OS: the show and a picture too, for the box's Now Playing
                        if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.player.os.FilmSession.metadata(request.title)
                        else MediaMetadata.Builder()
                            .setTitle(request.title)
                            .setDisplayTitle(request.title)
                            .build()
                    )
                    .setSubtitleConfigurations(subtitleConfigs)
                    .build()
                createMediaSource(source.url, mediaItem)
            }

            if (loadToken != token || released) return@launch

            // Create ExoPlayer inside coroutine so UI can render between yields.
            // Skip yield when pre-warmed — player already exists, nothing heavy.
            if (!playerPreWarmed) yield()
            val player = ensurePlayer()
            if (released) return@launch

            // Let Compose process _playerReady and create the PlayerView/surface
            // before prepare() starts. Without this, audio auto-starts with no surface.
            // When pre-warmed, surface is already created — skip the yield.
            if (!playerPreWarmed) yield()

            // If a separate audio URL is provided (YouTube adaptive streams),
            // merge video + audio sources for high-quality playback.
            // For YouTube adaptive streams, use chunked data source for both
            // video and audio to prevent YouTube's download throttling.
            val finalMediaSource = if (!request.separateAudioUrl.isNullOrBlank()) {
                val ytSourceFactory = DefaultMediaSourceFactory(
                    com.lumera.app.data.trailer.YoutubeChunkedDataSourceFactory()
                )
                val videoSource = ytSourceFactory.createMediaSource(MediaItem.fromUri(source.url))
                val audioSource = ytSourceFactory.createMediaSource(MediaItem.fromUri(request.separateAudioUrl))
                MergingMediaSource(videoSource, audioSource)
            } else {
                mediaSource
            }

            val screen = joined
            joined = null
            val startAt = (screen?.startPositionMs ?: startPositionMs).coerceAtLeast(0L)
            val inPlace = startAt > 0L && startsInPlace(source.url)
            if (inPlace) {
                player.setMediaSource(finalMediaSource, startAt)
                android.util.Log.i("NeonMotion", "film: opened at ${startAt / 1000} s")
            } else player.setMediaSource(finalMediaSource)

            // Defer the seek to STATE_READY instead of seeking before prepare().
            // Seeking before prepare() on large MKV forces Cues parsing before any
            // data can flow. Preparing from position 0 is fast; the seek on READY
            // is near-instant because metadata is already parsed.
            pendingStartPositionMs = if (inPlace) 0L else startAt
            givenToken = token

            player.playWhenReady = autoPlay || screen?.autoPlay == true
            player.prepare()
            updateProgressLoopState()
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        val trackSelector = DefaultTrackSelector(appContext).apply {
            setParameters(
                buildUponParameters()
                    .setAllowInvalidateSelectionsOnRendererCapabilitiesChange(true)
                    .setTunnelingEnabled(playbackSettings.tunnelingEnabled)
            )
        }

        val loadControl = if (isTorrentStream) {
            // Torrent: start playback with minimal buffered data (500ms vs default 2500ms).
            // Data arrives piece-by-piece so waiting for 2.5s of buffer wastes time.
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 5_000,
                    /* maxBufferMs = */ 30_000,
                    /* bufferForPlaybackMs = */ 500,
                    /* bufferForPlaybackAfterRebufferMs = */ 1_500
                )
                .build()
        } else {
            // A 4K remux fills the default ~130 MB of buffer; 100 MB still holds ~8 s of a
            // 100 Mbps remux (far more of anything lighter) and leaves the 2.4 GB TV more room
            DefaultLoadControl.Builder()
                .setTargetBufferBytes(100 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        }

        val renderersFactory = NeonRenderersFactory(
            appContext,
            subtitleDelayUsProvider = subtitleDelayUs::get,
            audioDelayUsProvider = audioDelayUs::get,
            assHandler = if (playbackSettings.assRendererEnabled) getOrCreateAssHandler() else null
        )
            .setExtensionRendererMode(playbackSettings.decoderPriority)
            .setMapDV7ToHevc(playbackSettings.mapDV7ToHevc)

        val mediaSourceFactory = if (playbackSettings.assRendererEnabled) {
            val handler = getOrCreateAssHandler()
            DefaultMediaSourceFactory(appContext, AssExtractorsFactory(handler))
        } else {
            DefaultMediaSourceFactory(appContext, sharedExtractorsFactory)
        }

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        player.setAudioAttributes(audioAttributes, true)
        if (com.lumera.app.os.NeonOs.box) com.lumera.app.remote_input.phone.PhoneSound.opener = unpack
        player.setHandleAudioBecomingNoisy(true)
        com.lumera.app.os.ModeSwitchSound.playOn(player)
        // Our own sound session, so night mode can sit on it
        runCatching {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            audioSessionId = audioManager.generateAudioSessionId()
            player.setAudioSessionId(audioSessionId)
        }
        if (_uiState.value.nightMode && audioSessionId > 0) nightAudio.apply(audioSessionId, true)
        if (_uiState.value.clearVoices && audioSessionId > 0) nightAudio.voices(audioSessionId, true)
        if (frameRateManager != null) {
            player.videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        }
        assHandler?.player = player
        player.addListener(playerListener)
        player.addAnalyticsListener(analyticsListener)
        PlaybackSignal.start(this) { player.videoDecoderCounters?.renderedOutputBufferCount }
        exoPlayer = player
        _playerReady.value = player
        // Neon Tokyo OS: the box's Now Playing and media keys reach the film through its session
        com.lumera.app.ui.player.os.FilmSession.open(appContext, player)
        updateProgressLoopState()
        return player
    }

    private fun isTvDevice(): Boolean {
        cachedIsTvDevice?.let { return it }
        val pm = appContext.packageManager

        val result = when {
            (appContext.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)
                ?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION -> true
            pm.hasSystemFeature("amazon.hardware.fire_tv") -> true
            !hasSafChooser(pm) -> true
            Build.VERSION.SDK_INT < 30 && (
                (!pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) &&
                    !pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) ||
                pm.hasSystemFeature("android.hardware.hdmi.cec") ||
                Build.MANUFACTURER.equals("zidoo", ignoreCase = true)
            ) -> true
            else -> false
        }
        cachedIsTvDevice = result
        return result
    }

    private fun hasSafChooser(pm: PackageManager): Boolean {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        return intent.resolveActivity(pm) != null
    }

    private fun createExtractorsFactory(): DefaultExtractorsFactory {
        return DefaultExtractorsFactory()
            .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
            .setTsExtractorTimestampSearchBytes(1_500 * TsExtractor.TS_PACKET_SIZE)
    }

    private fun createMediaSource(originalUrl: String, originalItem: MediaItem): MediaSource {
        // Quick start may already know the file a resolve link leads to
        val sourceUrl = PlaybackWarmup.playableUrl(originalUrl)
        val mediaItem = if (sourceUrl != originalUrl) originalItem.buildUpon().setUri(sourceUrl).build() else originalItem
        playingUrl = sourceUrl
        val sourceUri = Uri.parse(sourceUrl)
        val isHttp = sourceUri.scheme?.lowercase(Locale.US)?.startsWith("http") == true

        if (!isHttp) {
            return DefaultMediaSourceFactory(appContext, sharedExtractorsFactory)
                .createMediaSource(mediaItem)
        }

        val userInfo = sourceUri.userInfo
        val isLocalhost = sourceUri.host == "127.0.0.1" || sourceUri.host == "localhost"
        isTorrentStream = isLocalhost
        val okHttpFactory = OkHttpDataSource.Factory(getOrCreateOkHttpClient(isLocalhost))
            .setUserAgent(PlaybackWarmup.USER_AGENT)

        if (!userInfo.isNullOrEmpty() && userInfo.contains(':')) {
            val authorization = "Basic " + Base64.getEncoder()
                .encodeToString(userInfo.toByteArray(Charsets.UTF_8))
            okHttpFactory.setDefaultRequestProperties(mapOf("Authorization" to authorization))
        }

        val urlLower = sourceUrl.lowercase(Locale.US)
        val isHls = urlLower.contains(".m3u8") || urlLower.contains("/hls") ||
            urlLower.contains("/playlist")
        val isDash = urlLower.contains(".mpd") || urlLower.contains("/dash")

        // DefaultMediaSourceFactory handles SubtitleConfigurations natively,
        // so for non-HLS/non-DASH (e.g. MKV) pass the full mediaItem directly.
        if (!isHls && !isDash) {
            val handler = assHandler
            // The file's first megabytes may be waiting from quick start; read them from there
            // and never write: a film streamed through would wear the TV's storage for nothing
            val headerCache = if (!isLocalhost && userInfo.isNullOrEmpty()) PlaybackWarmup.cache(appContext) else null
            val upstream: androidx.media3.datasource.DataSource.Factory = if (headerCache != null) {
                CacheDataSource.Factory()
                    .setCache(headerCache)
                    .setUpstreamDataSourceFactory(okHttpFactory)
                    .setCacheWriteDataSinkFactory(null)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            } else okHttpFactory
            val factory = if (playbackSettings.assRendererEnabled && handler != null) {
                DefaultMediaSourceFactory(upstream, AssExtractorsFactory(handler))
            } else {
                DefaultMediaSourceFactory(upstream)
            }
            return withLocalSubtitles(mediaItem) { factory.createMediaSource(it) }
        }

        // HLS/DASH factories don't support SubtitleConfigurations on the MediaItem,
        // so we strip them and merge sidecar sources manually.
        val subtitleConfigs = mediaItem.localConfiguration
            ?.subtitleConfigurations.orEmpty()

        val mainMediaItem = if (subtitleConfigs.isNotEmpty()) {
            mediaItem.buildUpon().setSubtitleConfigurations(emptyList()).build()
        } else {
            mediaItem
        }

        val mainSource = if (isHls) {
            HlsMediaSource.Factory(okHttpFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mainMediaItem)
        } else {
            DashMediaSource.Factory(okHttpFactory)
                .createMediaSource(mainMediaItem)
        }

        if (subtitleConfigs.isEmpty()) return mainSource

        val subtitleSources = subtitleConfigs.map { config ->
            // (a file on the TV, sent from a phone, is read from the disk)
            SingleSampleMediaSource.Factory(if (config.uri.scheme == "file") DefaultDataSource.Factory(appContext) else okHttpFactory)
                .createMediaSource(config, C.TIME_UNSET)
        }
        return MergingMediaSource(mainSource, *subtitleSources.toTypedArray())
    }

    /**
     * Neon Tokyo OS: subtitle files on the TV itself (sent from a phone) beside a film streamed
     * over the network: read from the disk as their own source, the film's own data path left
     * as it was (its factory reads only http).
     */
    private fun withLocalSubtitles(mediaItem: MediaItem, build: (MediaItem) -> MediaSource): MediaSource {
        val configs = mediaItem.localConfiguration?.subtitleConfigurations.orEmpty()
        val local = configs.filter { it.uri.scheme == "file" }
        if (local.isEmpty()) return build(mediaItem)
        val main = build(mediaItem.buildUpon().setSubtitleConfigurations(configs.filterNot { it.uri.scheme == "file" }).build())
        val files = local.map { config ->
            SingleSampleMediaSource.Factory(DefaultDataSource.Factory(appContext)).createMediaSource(config, C.TIME_UNSET)
        }
        return MergingMediaSource(main, *files.toTypedArray())
    }

    private var torrentOkHttpClient: OkHttpClient? = null

    private fun getOrCreateOkHttpClient(isLocalhost: Boolean = false): OkHttpClient {
        if (isLocalhost) {
            return torrentOkHttpClient ?: OkHttpClient.Builder()
                .connectTimeout(8000, TimeUnit.MILLISECONDS)
                .readTimeout(120_000, TimeUnit.MILLISECONDS)
                .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
                .retryOnConnectionFailure(true)
                .build()
                .also { torrentOkHttpClient = it }
        }
        return okHttpClient ?: PlaybackWarmup.client.newBuilder()
            .connectTimeout(8000, TimeUnit.MILLISECONDS)
            .readTimeout(8000, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
            .also { okHttpClient = it }
    }

    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                updateProgressState()
                delay(500L)
            }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun updateProgressLoopState() {
        val player = exoPlayer
        val shouldRun = player?.isPlaying == true
        if (shouldRun) startProgressLoop() else stopProgressLoop()
    }


    private fun updateProgressState() {
        val player = exoPlayer ?: return
        val duration = player.duration.takeIf { it > 0L } ?: 0L
        val position = player.currentPosition.coerceAtLeast(0L)
        val buffered = player.bufferedPosition.coerceAtLeast(0L)
        val speed = player.playbackParameters.speed

        _uiState.update {
            it.copy(
                durationMs = duration,
                positionMs = position,
                bufferedPositionMs = if (player.isPlaying) buffered else it.bufferedPositionMs,
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady || held,
                isBuffering = player.playbackState == Player.STATE_BUFFERING || held,
                isReady = player.playbackState == Player.STATE_READY && !held,
                playbackSpeed = speed,
                currentSourceId = currentSourceId ?: it.currentSourceId
            )
        }
    }

    private fun attemptAutoRetryFromIoError(error: PlaybackException): Boolean {
        if (!isRecoverableError(error)) return false

        val player = exoPlayer ?: return false
        val sourceId = currentSourceId ?: return false
        if (ioAutoRetrySourceId != sourceId) {
            ioAutoRetrySourceId = sourceId
            ioAutoRetryCountForCurrentSource = 0
        }

        val isAudioError = isAudioTrackError(error)
        val maxRetries = if (isAudioError) MAX_AUDIO_AUTO_RETRIES_PER_SOURCE else MAX_IO_AUTO_RETRIES_PER_SOURCE
        if (ioAutoRetryCountForCurrentSource >= maxRetries) {
            return false
        }

        val source = _sourceOptions.value.firstOrNull { option -> option.id == sourceId } ?: return false
        val resumePosition = placeIn(player)
        // (one its screen has asked to play waits a moment for its picture: it is to play all the same)
        val shouldAutoPlay = player.playWhenReady || (held && begun == null)

        ioAutoRetryCountForCurrentSource += 1
        val tokenAtRetry = loadToken
        val retryDelay = if (isAudioError) AUDIO_AUTO_RETRY_DELAY_MS else IO_AUTO_RETRY_DELAY_MS
        _uiState.update {
            it.copy(
                errorMessage = "Reconnecting...",
                isBuffering = true
            )
        }

        scope.launch {
            delay(retryDelay)
            if (released || loadToken != tokenAtRetry) return@launch
            prepareSource(
                source = source,
                startPositionMs = resumePosition,
                autoPlay = shouldAutoPlay,
                resetSourceRetryBudget = false
            )
        }
        return true
    }

    /**
     * Where the film is. While it is being prepared again the player itself says 0 until it is
     * ready: a second error then, or Try again, took a film an hour in back to its beginning.
     */
    private fun placeIn(player: ExoPlayer): Long =
        if (pendingStartPositionMs > 0L) pendingStartPositionMs else player.currentPosition.coerceAtLeast(0L)

    /** The network went in the middle of the film: it plays on by itself where it was once it is back. */
    private fun waitOutNetworkCut(error: PlaybackException): Boolean {
        val player = exoPlayer ?: return false
        // (a source that never started says so at once; one on this box has no network to wait for)
        if (isTorrentStream || playedToken != loadToken) return false
        val token = loadToken
        val waits = networkCut.lost(error) {
            if (released || loadToken != token || exoPlayer !== player) return@lost
            player.prepare()
        }
        if (waits) _uiState.update { it.copy(errorMessage = "The connection was lost. The film goes on by itself when it is back.", isBuffering = false) }
        return waits
    }

    private fun isParsingErrorNearEnd(error: PlaybackException): Boolean {
        val codeName = error.errorCodeName.uppercase(Locale.US)
        if (!codeName.contains("PARSING")) return false
        val player = exoPlayer ?: return false
        val duration = player.duration.takeIf { it > 0 } ?: _uiState.value.durationMs
        val position = player.currentPosition.takeIf { it > 0 } ?: _uiState.value.positionMs
        if (duration <= 0) return false
        val ratio = position.toDouble() / duration.toDouble()
        return ratio >= 0.80
    }

    private fun isAudioTrackError(error: PlaybackException): Boolean {
        val codeName = error.errorCodeName.uppercase(Locale.US)
        return codeName == "ERROR_CODE_AUDIO_TRACK_INIT_FAILED" ||
            codeName == "ERROR_CODE_AUDIO_TRACK_WRITE_FAILED"
    }

    private fun isRecoverableError(error: PlaybackException): Boolean {
        val codeName = error.errorCodeName.uppercase(Locale.US)

        if (codeName == "ERROR_CODE_AUDIO_TRACK_INIT_FAILED" ||
            codeName == "ERROR_CODE_AUDIO_TRACK_WRITE_FAILED"
        ) {
            return true
        }

        if (!codeName.startsWith("ERROR_CODE_IO_")) return false
        if (codeName == "ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED") return false
        if (codeName == "ERROR_CODE_IO_NO_PERMISSION") return false
        if (codeName == "ERROR_CODE_IO_FILE_NOT_FOUND") return false
        return true
    }

    private var codecRecoveredAt = 0L

    /** Whether MediaCodec itself fell over (a CodecException, or its IllegalStateException on a flush or stop). */
    private fun codecFault(error: PlaybackException): Boolean {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is android.media.MediaCodec.CodecException ||
                (cause is IllegalStateException && cause.stackTrace.any { it.className.startsWith("android.media.MediaCodec") })
            ) return true
            cause = cause.cause
        }
        return false
    }

    /**
     * A decoder that fell over in the middle (MediaCodec's IllegalStateException on a flush or
     * stop, as after the app went to the background and came back): the film prepared once more
     * where it was, with fresh decoders, before any error is shown. Once a minute at most, so a
     * decoder that keeps failing still says so (the emulator's AAC decoder did this in run 652).
     */
    private fun recoverFromCodecHiccup(error: PlaybackException): Boolean {
        if (error.errorCode != PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK &&
            error.errorCode != PlaybackException.ERROR_CODE_DECODING_FAILED
        ) return false
        if (!codecFault(error)) return false
        val now = android.os.SystemClock.elapsedRealtime()
        if (codecRecoveredAt != 0L && now - codecRecoveredAt < 60_000L) return false
        codecRecoveredAt = now
        val player = exoPlayer ?: return false
        android.util.Log.i("ExoPlayerBackend", "decoder hiccup: preparing again at ${player.currentPosition} ms")
        _uiState.update { it.copy(errorMessage = null, isBuffering = true) }
        return runCatching { player.prepare() }.isSuccess
    }

    private fun retryFromStartAfter416(error: PlaybackException): Boolean {
        if (hasRetriedCurrentSourceAfter416) return false
        val httpCause = error.cause as? HttpDataSource.InvalidResponseCodeException ?: return false
        if (httpCause.responseCode != 416) return false

        hasRetriedCurrentSourceAfter416 = true
        val player = exoPlayer ?: return false
        val source = _sourceOptions.value.firstOrNull { it.id == currentSourceId } ?: return false

        _uiState.update { it.copy(errorMessage = null, isBuffering = true) }

        runCatching {
            val mediaItem = MediaItem.Builder()
                .setUri(source.url)
                .build()
            val mediaSource = createMediaSource(source.url, mediaItem)
            player.stop()
            player.clearMediaItems()
            player.setMediaSource(mediaSource)
            pendingStartPositionMs = 0L
            player.seekTo(0L)
            player.prepare()
            player.playWhenReady = true
        }.onFailure { e ->
            _uiState.update {
                it.copy(
                    errorMessage = e.message ?: "Playback error",
                    isBuffering = false
                )
            }
        }
        return true
    }

    private fun scheduleAudioSwitchRecovery(player: ExoPlayer) {
        audioSwitchRecoveryJob?.cancel()
        val tokenAtSwitch = loadToken
        audioSwitchRecoveryJob = scope.launch {
            delay(AUDIO_SWITCH_RECOVERY_DELAY_MS)
            if (released || loadToken != tokenAtSwitch) return@launch
            val livePlayer = exoPlayer ?: return@launch
            if (livePlayer !== player) return@launch
            if (!livePlayer.playWhenReady) return@launch

            val stalledAfterSwitch = livePlayer.playbackState == Player.STATE_BUFFERING
            if (!stalledAfterSwitch) return@launch

            val position = livePlayer.currentPosition.coerceAtLeast(0L)
            val duration = livePlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            val target = if (position > AUDIO_SWITCH_RECOVERY_SEEK_BACK_MS) {
                position - AUDIO_SWITCH_RECOVERY_SEEK_BACK_MS
            } else {
                (position + AUDIO_SWITCH_RECOVERY_SEEK_BACK_MS).coerceAtMost(duration)
            }

            livePlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            livePlayer.seekTo(target)
        }
    }

    private fun refreshTrackOptions(tracks: Tracks) {
        audioTrackLocators.clear()
        subtitleTrackLocators.clear()

        val audioOptions = mutableListOf<PlayerTrackOption>()
        var selectedAudioId: String? = null
        val subtitleOptionsRaw = mutableListOf<PlayerTrackOption>()
        var selectedSubtitleId: String? = null
        val claimedExternalSubtitleIds = mutableSetOf<String>()

        tracks.groups.forEachIndexed { groupIndex, group ->
            val trackType = group.type
            val mediaTrackGroup = group.mediaTrackGroup
            for (trackIndex in 0 until mediaTrackGroup.length) {
                val format = mediaTrackGroup.getFormat(trackIndex)
                val isSupported = group.isTrackSupported(trackIndex)
                when (trackType) {
                    C.TRACK_TYPE_AUDIO -> {
                        if (!isSupported) continue
                        // (a stream may give two tracks one id; the menu's list is keyed by it, and the same
                        // key twice ends the app)
                        val id = stableTrackId("a", groupIndex, trackIndex, format.id)
                            .let { if (it in audioTrackLocators) "$it:g$groupIndex:t$trackIndex" else it }
                        val selected = group.isTrackSelected(trackIndex)
                        audioTrackLocators[id] = TrackLocator(mediaTrackGroup, trackIndex)
                        if (selected) selectedAudioId = id
                        audioOptions += PlayerTrackOption(
                            id = id,
                            label = buildAudioTrackLabel(format, audioOptions.size + 1),
                            language = format.language,
                            selected = selected,
                            // (so the OS's audio list can say which track describes the picture)
                            roleFlags = format.roleFlags,
                            audioFormat = inferAudioFormatTag(format)
                        )
                    }

                    C.TRACK_TYPE_TEXT -> {
                        val rawId = stableTrackId("s", groupIndex, trackIndex, format.id)
                        val matchedExternalId = if (rawId in externalSubtitleSources.keys) {
                            rawId
                        } else {
                            matchExternalSubtitleId(
                                format = format,
                                claimedExternalIds = claimedExternalSubtitleIds
                            )
                        }
                        val id = (matchedExternalId ?: rawId)
                            .let { if (it in subtitleTrackLocators) "$it:g$groupIndex:t$trackIndex" else it }
                        val selected = group.isTrackSelected(trackIndex)
                        val externalSubtitle = externalSubtitleSources[id]
                        if (externalSubtitle != null) {
                            claimedExternalSubtitleIds += id
                        }
                        subtitleTrackLocators[id] = TrackLocator(mediaTrackGroup, trackIndex)
                        if (selected) selectedSubtitleId = id
                        subtitleOptionsRaw += PlayerTrackOption(
                            id = id,
                            label = externalSubtitle?.label?.takeIf { it.isNotBlank() } ?: buildSubtitleTrackLabel(
                                format = format,
                                fallbackIndex = subtitleOptionsRaw.size + 1
                            ),
                            language = externalSubtitle?.language ?: format.language,
                            selected = selected,
                            supported = isSupported,
                            isExternal = externalSubtitle != null,
                            roleFlags = format.roleFlags or (externalSubtitle?.let(::inferExternalSubtitleRoleFlags)
                                ?: 0),
                            selectionFlags = format.selectionFlags or (externalSubtitle
                                ?.let(::inferExternalSubtitleSelectionFlags) ?: 0),
                            subtitleFormat = resolveSubtitleFormatTag(
                                optionId = id,
                                format = format,
                                externalUrl = externalSubtitle?.url
                            )
                        )
                    }
                }
            }
        }

        val mergedSubtitleOptions = subtitleOptionsRaw.toMutableList()
        externalSubtitleSources.forEach { (stableId, subtitleSource) ->
            if (mergedSubtitleOptions.none { option -> option.id == stableId }) {
                mergedSubtitleOptions += PlayerTrackOption(
                    id = stableId,
                    label = buildExternalSubtitleLabel(subtitleSource, mergedSubtitleOptions.size + 1),
                    language = subtitleSource.language,
                    supported = true,
                    isExternal = true,
                    roleFlags = inferExternalSubtitleRoleFlags(subtitleSource),
                    selectionFlags = inferExternalSubtitleSelectionFlags(subtitleSource),
                    subtitleFormat = inferSubtitleFormatTagFromUrl(subtitleSource.url)
                )
            }
        }

        val optionById = mergedSubtitleOptions.associateBy { option -> option.id }
        val availableSubtitleIds = optionById.keys
        val selectableSubtitleIds = optionById
            .asSequence()
            .filter { (_, option) -> option.supported }
            .map { (id, _) -> id }
            .toSet()
        val previousSelectedSubtitleId = _uiState.value.selectedSubtitleTrackId
        val resolvedSelectedSubtitleId = when {
            previousSelectedSubtitleId == SUBTITLE_OFF_ID -> SUBTITLE_OFF_ID
            selectedSubtitleId != null && selectedSubtitleId in selectableSubtitleIds -> selectedSubtitleId
            previousSelectedSubtitleId != null && previousSelectedSubtitleId in selectableSubtitleIds -> {
                previousSelectedSubtitleId
            }
            forcedSubtitleTrackId != null && forcedSubtitleTrackId in selectableSubtitleIds -> {
                forcedSubtitleTrackId
            }
            else -> SUBTITLE_OFF_ID
        }

        _audioTracks.value = audioOptions
        _subtitleTracks.value = buildList {
            add(
                PlayerTrackOption(
                    id = SUBTITLE_OFF_ID,
                    label = "Off",
                    selected = resolvedSelectedSubtitleId == SUBTITLE_OFF_ID
                )
            )
            mergedSubtitleOptions.forEach { option ->
                add(option.copy(selected = option.id == resolvedSelectedSubtitleId))
            }
        }

        _uiState.update {
            it.copy(
                selectedAudioTrackId = selectedAudioId ?: it.selectedAudioTrackId,
                selectedSubtitleTrackId = resolvedSelectedSubtitleId
            )
        }
    }

    private fun matchExternalSubtitleId(
        format: Format,
        claimedExternalIds: Set<String>
    ): String? {
        val formatLabelKey = normalizedSubtitleLabelKey(format.label) ?: return null
        val formatLanguageKey = normalizedSubtitleLanguageKey(format.language)

        val exactMatches = externalSubtitleSources
            .asSequence()
            .filter { (id, _) ->
                id !in claimedExternalIds &&
                    externalSubtitleLabelKeys[id] == formatLabelKey
            }
            .toList()

        val candidateMatches = if (exactMatches.isNotEmpty()) {
            exactMatches
        } else {
            // Fallback for addons that mutate labels between source declaration and loaded text track.
            externalSubtitleSources
                .asSequence()
                .filter { (id, _) ->
                    if (id in claimedExternalIds) return@filter false
                    val sourceLabelKey = externalSubtitleLabelKeys[id] ?: return@filter false
                    sourceLabelKey.contains(formatLabelKey) || formatLabelKey.contains(sourceLabelKey)
                }
                .toList()
        }

        if (candidateMatches.isEmpty()) return null

        return candidateMatches
            .firstOrNull { (_, source) ->
                val sourceLanguageKey = normalizedSubtitleLanguageKey(source.language)
                sourceLanguageKey == null ||
                    formatLanguageKey == null ||
                    subtitleLanguagesRoughlyMatch(sourceLanguageKey, formatLanguageKey)
            }
            ?.key
            ?: candidateMatches.first().key
    }

    private fun applyPendingTrackSelections() {
        val audioId = pendingAudioTrackId
        if (!audioId.isNullOrBlank()) {
            selectAudioTrack(audioId)
        } else if (!hasAppliedAudioLanguagePref) {
            val preferredId = resolvePreferredAudioTrack()
            if (preferredId != null) {
                selectAudioTrack(preferredId)
                hasAppliedAudioLanguagePref = true
            }
        }

        val subtitleId = pendingSubtitleTrackId
        if (!subtitleId.isNullOrBlank()) {
            selectSubtitleTrack(subtitleId)
        } else if (!hasAppliedSubtitleLanguagePref) {
            val preferredId = resolvePreferredSubtitleTrack()
            if (preferredId != null) {
                selectSubtitleTrack(preferredId)
                hasAppliedSubtitleLanguagePref = true
            }
        }
    }

    private fun resolvePreferredAudioTrack(): String? {
        val primary = playbackSettings.preferredAudioLanguage.trim()
        val secondary = playbackSettings.preferredAudioLanguageSecondary.trim()
        if (primary.isEmpty() && secondary.isEmpty()) return null

        val options = _audioTracks.value
        if (options.isEmpty()) return null

        if (primary.isNotEmpty()) {
            val match = findTrackByLanguage(options, primary)
            if (match != null) return match.id
        }
        if (secondary.isNotEmpty()) {
            val match = findTrackByLanguage(options, secondary)
            if (match != null) return match.id
        }
        return null
    }

    private fun resolvePreferredSubtitleTrack(): String? {
        val primary = playbackSettings.preferredSubtitleLanguage.trim()
        val secondary = playbackSettings.preferredSubtitleLanguageSecondary.trim()
        if (primary.isEmpty() && secondary.isEmpty()) return null

        if (primary == "#off") return SUBTITLE_OFF_ID
        if (primary.isEmpty() && secondary == "#off") return SUBTITLE_OFF_ID

        val options = _subtitleTracks.value.filter { it.id != SUBTITLE_OFF_ID }

        if (primary.isNotEmpty()) {
            val match = findSubtitleTrackByLanguage(options, primary)
            if (match != null) return match.id
        }
        if (secondary.isNotEmpty()) {
            if (secondary == "#off") return SUBTITLE_OFF_ID
            val match = findSubtitleTrackByLanguage(options, secondary)
            if (match != null) return match.id
        }
        return null
    }

    private fun findTrackByLanguage(
        tracks: List<PlayerTrackOption>,
        preferredLanguage: String
    ): PlayerTrackOption? {
        val prefKey = normalizeLanguageToIso2(preferredLanguage)
        if (prefKey == "und") return null
        return tracks.firstOrNull { track ->
            normalizeLanguageToIso2(track.language) == prefKey
        }
    }

    private fun findSubtitleTrackByLanguage(
        tracks: List<PlayerTrackOption>,
        preferredLanguage: String
    ): PlayerTrackOption? {
        val prefKey = normalizeLanguageToIso2(preferredLanguage)
        if (prefKey == "und") return null
        // Prefer non-forced, non-SDH tracks
        val normalMatch = tracks.firstOrNull { track ->
            normalizeLanguageToIso2(track.language) == prefKey &&
                (track.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) == 0 &&
                (track.selectionFlags and C.SELECTION_FLAG_FORCED) == 0
        }
        if (normalMatch != null) return normalMatch
        return tracks.firstOrNull { track ->
            normalizeLanguageToIso2(track.language) == prefKey
        }
    }

    private fun scheduleHintTrackRefresh() {
        hintTrackRefreshJob?.cancel()
        hintTrackRefreshJob = scope.launch {
            delay(120L)
            val livePlayer = exoPlayer ?: return@launch
            if (released) return@launch
            refreshTrackOptions(livePlayer.currentTracks)
        }
    }

    private fun stableTrackId(
        prefix: String,
        groupIndex: Int,
        trackIndex: Int,
        explicitId: String?
    ): String {
        val cleanExplicit = explicitId?.trim()?.takeIf { it.isNotEmpty() }
        return if (cleanExplicit != null) {
            if (cleanExplicit.startsWith("$prefix:")) cleanExplicit else "$prefix:$cleanExplicit"
        } else {
            "$prefix:g$groupIndex:t$trackIndex"
        }
    }

    private fun buildAudioTrackLabel(format: Format, fallbackIndex: Int): String {
        val label = format.label?.trim()?.takeIf { it.isNotEmpty() }
        if (label != null) return label

        val language = format.language?.trim()?.takeIf { it.isNotEmpty() }
        if (language != null) {
            val displayLanguage = Locale.forLanguageTag(language).displayLanguage
            if (displayLanguage.isNotBlank()) return displayLanguage
            return language.uppercase(Locale.US)
        }

        return "Audio $fallbackIndex"
    }

    private fun inferAudioFormatTag(format: Format): String? {
        val sampleMime = format.sampleMimeType?.lowercase(Locale.US)
        val codecs = format.codecs?.lowercase(Locale.US)
        val label = format.label?.lowercase(Locale.US)
        val channelCount = format.channelCount

        // Determine base codec name
        val codecTag = when {
            // Dolby Digital Plus / E-AC-3 (check before AC-3)
            sampleMime == MimeTypes.AUDIO_E_AC3 ||
                sampleMime == MimeTypes.AUDIO_E_AC3_JOC ||
                codecs?.contains("ec-3") == true ||
                codecs?.contains("eac3") == true ||
                codecs?.contains("ec3") == true ||
                label?.contains("e-ac-3") == true ||
                label?.contains("eac3") == true ||
                label?.contains("dolby digital plus") == true -> "EAC3"

            // Dolby AC-3
            sampleMime == MimeTypes.AUDIO_AC3 ||
                codecs?.contains("ac-3") == true ||
                codecs?.contains("ac3") == true ||
                label?.contains("ac-3") == true ||
                label?.contains("dolby digital") == true -> "AC3"

            // Dolby AC-4
            sampleMime == MimeTypes.AUDIO_AC4 ||
                codecs?.contains("ac-4") == true ||
                codecs?.contains("ac4") == true -> "AC4"

            // Dolby TrueHD / Atmos
            sampleMime == "audio/true-hd" ||
                sampleMime == "audio/truehd" ||
                sampleMime == MimeTypes.AUDIO_TRUEHD ||
                codecs?.contains("truehd") == true ||
                codecs?.contains("mlp") == true ||
                label?.contains("truehd") == true ||
                label?.contains("atmos") == true -> "TrueHD"

            // DTS-HD Master Audio
            sampleMime == "audio/vnd.dts.hd" ||
                sampleMime == MimeTypes.AUDIO_DTS_HD ||
                codecs?.contains("dtshd") == true ||
                codecs?.contains("dts-hd") == true ||
                label?.contains("dts-hd") == true ||
                label?.contains("dts hd") == true -> "DTS-HD"

            // DTS:X
            sampleMime == "audio/vnd.dts.uhd;profile=p2" ||
                codecs?.contains("dtsx") == true ||
                codecs?.contains("dts:x") == true ||
                label?.contains("dts:x") == true ||
                label?.contains("dtsx") == true -> "DTS:X"

            // DTS (base)
            sampleMime == MimeTypes.AUDIO_DTS ||
                sampleMime == MimeTypes.AUDIO_DTS_EXPRESS ||
                codecs?.contains("dts") == true ||
                label?.contains("dts") == true -> "DTS"

            // Opus
            sampleMime == MimeTypes.AUDIO_OPUS ||
                codecs?.contains("opus") == true -> "Opus"

            // Vorbis
            sampleMime == MimeTypes.AUDIO_VORBIS ||
                codecs?.contains("vorbis") == true -> "Vorbis"

            // FLAC
            sampleMime == MimeTypes.AUDIO_FLAC ||
                sampleMime == "audio/x-flac" ||
                codecs?.contains("flac") == true ||
                codecs?.contains("fLaC") == true -> "FLAC"

            // ALAC
            sampleMime == MimeTypes.AUDIO_ALAC ||
                codecs?.contains("alac") == true -> "ALAC"

            // PCM variants
            sampleMime?.startsWith("audio/raw") == true ||
                sampleMime?.contains("pcm") == true -> "PCM"

            // AAC-HE / HE-AAC v2 (check before AAC)
            codecs?.contains("mp4a.40.5") == true ||
                codecs?.contains("mp4a.40.29") == true ||
                label?.contains("he-aac") == true -> "HE-AAC"

            // AAC
            sampleMime == MimeTypes.AUDIO_AAC ||
                codecs?.contains("mp4a") == true ||
                codecs?.contains("aac") == true -> "AAC"

            // MP3
            sampleMime == MimeTypes.AUDIO_MPEG ||
                codecs?.contains("mp3") == true ||
                codecs?.contains("mp4a.6b") == true -> "MP3"

            // WMA
            sampleMime?.contains("wma") == true ||
                sampleMime?.contains("x-ms-wma") == true -> "WMA"

            else -> null
        } ?: return null

        // Append channel layout suffix
        val channelSuffix = when {
            channelCount <= 0 || channelCount == Format.NO_VALUE -> null
            channelCount == 1 -> "Mono"
            channelCount == 2 -> "Stereo"
            channelCount in 5..6 -> "5.1"
            channelCount in 7..8 -> "7.1"
            else -> "${channelCount}ch"
        }

        return if (channelSuffix != null) "$codecTag $channelSuffix" else codecTag
    }

    private fun buildSubtitleTrackLabel(format: Format, fallbackIndex: Int): String {
        val label = format.label?.trim()?.takeIf { it.isNotEmpty() }
        if (label != null) return label

        val language = format.language?.trim()?.takeIf { it.isNotEmpty() }
        if (language != null) {
            val displayLanguage = Locale.forLanguageTag(language).displayLanguage
            return if (displayLanguage.isNotBlank()) displayLanguage else language.uppercase(Locale.US)
        }

        return "Subtitle $fallbackIndex"
    }

    private fun inferSubtitleMimeType(url: String): String? {
        val normalized = url
            .substringBefore('?')
            .substringBefore('#')
            .lowercase(Locale.US)

        return when {
            normalized.endsWith(".vtt") || normalized.endsWith(".webvtt") -> MimeTypes.TEXT_VTT
            normalized.endsWith(".ass") || normalized.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            normalized.endsWith(".ttml") || normalized.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
            normalized.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun resolveSubtitleFormatTag(
        optionId: String,
        format: Format,
        externalUrl: String?
    ): String? {
        subtitleFormatHintsByTrackId[optionId]?.let { return it }
        subtitleLabelLanguageKey(format.label, format.language)?.let { key ->
            subtitleFormatHintsByLabelLanguage[key]?.let { return it }
        }
        normalizedSubtitleLabelKey(format.label)?.let { key ->
            subtitleFormatHintsByLabel[key]?.let { return it }
        }
        return inferSubtitleFormatTag(
            format = format,
            externalUrl = externalUrl
        )
    }

    private fun inferSubtitleFormatTag(
        format: Format,
        externalUrl: String?
    ): String? {
        inferSubtitleFormatTagFromUrl(externalUrl)?.let { return it }

        val sampleMime = format.sampleMimeType?.lowercase(Locale.US)
        val containerMime = format.containerMimeType?.lowercase(Locale.US)
        val codecs = format.codecs?.lowercase(Locale.US)
        val label = format.label?.lowercase(Locale.US)
        val id = format.id?.lowercase(Locale.US)

        formatTagFromMime(sampleMime)?.let { return it }
        formatTagFromMime(containerMime)?.let { return it }
        formatTagFromText(codecs)?.let { return it }
        formatTagFromText(label)?.let { return it }
        formatTagFromText(id)?.let { return it }

        // If this is an external subtitle and URL doesn't reveal extension,
        // fallback to the same mime heuristic used when we build SubtitleConfiguration.
        if (!externalUrl.isNullOrBlank()) {
            formatTagFromMime(inferSubtitleMimeType(externalUrl))?.let { return it }
        }

        // Embedded tracks often expose vendor-specific mime/codec values.
        // Show a compact generic subtype tag instead of dropping the format badge.
        genericFormatTag(sampleMime)?.let { return it }
        genericFormatTag(containerMime)?.let { return it }
        genericFormatTag(codecs)?.let { return it }
        return null
    }

    private fun inferSubtitleFormatTagFromUrl(url: String?): String? {
        val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalizedRaw = raw.lowercase(Locale.US)

        val uri = runCatching { Uri.parse(raw) }.getOrNull()
        val path = uri?.path.orEmpty().lowercase(Locale.US)
        val query = uri?.query.orEmpty().lowercase(Locale.US)
        val joined = "$path?$query"

        return formatTagFromText(normalizedRaw)
            ?: formatTagFromText(joined)
    }

    private fun formatTagFromMime(mimeType: String?): String? {
        val mime = mimeType?.lowercase(Locale.US)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            mime == MimeTypes.APPLICATION_SUBRIP || mime.contains("subrip") -> "SRT"
            mime == MimeTypes.TEXT_VTT || mime == "application/x-mp4-vtt" || mime == "application/mp4vtt" || mime.contains("webvtt") || mime.contains("wvtt") || mime.endsWith("/vtt") -> "VTT"
            mime == MimeTypes.TEXT_SSA || mime == "text/x-ssa" || mime == "text/x-ass" || mime.contains("ssa") || mime.contains("ass") -> "ASS"
            mime == MimeTypes.APPLICATION_TTML || mime.contains("ttml") || mime.contains("dfxp") -> "TTML"
            mime == "application/pgs" || mime.contains("pgs") || mime.contains("sup") || mime.contains("hdmv") -> "PGS"
            mime == "application/dvbsubs" || mime.contains("dvbsub") -> "DVB"
            mime.contains("dvd_subtitle") || mime.contains("vobsub") -> "VOBSUB"
            mime == "application/x-quicktime-tx3g" || mime.contains("tx3g") -> "TX3G"
            mime == "application/cea-608" || mime.contains("cea-608") || mime.contains("cea608") -> "CEA-608"
            mime == "application/cea-708" || mime.contains("cea-708") || mime.contains("cea708") -> "CEA-708"
            mime.contains("sub") -> "SUB"
            else -> null
        }
    }

    private fun formatTagFromText(text: String?): String? {
        val value = text?.lowercase(Locale.US)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (value.contains("media3_cues")) return null
        return when {
            value.contains(".srt") || value.contains("subrip") || value.contains("format=srt") -> "SRT"
            value.contains(".vtt") || value.contains(".webvtt") || value.contains("webvtt") || value.contains("wvtt") || value.contains("format=vtt") -> "VTT"
            value.contains(".ass") || value.contains(".ssa") || value.contains("s_text/ass") || value.contains("s_text/ssa") || value.contains("format=ass") || value.contains("format=ssa") -> "ASS"
            value.contains("s_text/utf8") || value.contains("srt") -> "SRT"
            value.contains(".ttml") || value.contains(".dfxp") || value.contains("stpp") || value.contains("format=ttml") -> "TTML"
            value.contains(".pgs") || value.contains(".sup") || value.contains("pgs") || value.contains("hdmv") || value.contains("format=pgs") -> "PGS"
            value.contains("dvbsub") || value.contains("dvbsubs") -> "DVB"
            value.contains("dvd_subtitle") || value.contains("vobsub") -> "VOBSUB"
            value.contains("tx3g") -> "TX3G"
            value.contains("cea-608") || value.contains("cea608") -> "CEA-608"
            value.contains("cea-708") || value.contains("cea708") -> "CEA-708"
            value.contains(".sub") || value.contains(" format=sub") || value.contains("format=sub") -> "SUB"
            else -> null
        }
    }

    private fun genericFormatTag(rawValue: String?): String? {
        val value = rawValue?.lowercase(Locale.US)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Reject container MIME types – they describe the file wrapper, not the subtitle codec.
        if (
            value.startsWith("video/") ||
            value.startsWith("audio/") ||
            value.startsWith("application/x-matroska") ||
            value.contains("matroska") ||
            value.contains("webm") ||
            value.contains("mp4")
        ) {
            return null
        }
        val tail = value.substringAfterLast('/').substringBefore(';').substringBefore('+').trim()
        if (tail.isBlank()) return null
        val normalized = tail
            .removePrefix("x-")
            .replace('-', '_')
            .uppercase(Locale.US)
        if (
            normalized == "MEDIA3_CUES" ||
            normalized == "CUES" ||
            normalized == "TEXT" ||
            normalized == "UNKNOWN"
        ) {
            return null
        }
        return normalized.takeIf { it.length in 2..14 }
    }

    private fun normalizeSubtitleSelectionId(rawId: String?): String? {
        val cleanId = rawId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (cleanId == SUBTITLE_OFF_ID) return SUBTITLE_OFF_ID
        if (cleanId in externalSubtitleSources.keys) return cleanId

        val stableId = externalSubtitleTrackId(cleanId)
        return if (stableId in externalSubtitleSources.keys) stableId else cleanId
    }

    private fun externalSubtitleTrackId(subtitleId: String): String {
        val cleanId = subtitleId.trim().ifBlank { "ext_unknown" }
        return if (cleanId.startsWith("s:")) cleanId else "s:$cleanId"
    }

    private fun buildExternalSubtitleLabel(
        subtitleSource: PlayerSubtitleSource,
        fallbackIndex: Int
    ): String {
        val cleanLabel = subtitleSource.label.trim().takeIf { it.isNotEmpty() }
        if (cleanLabel != null) return cleanLabel

        val language = subtitleSource.language?.trim()?.takeIf { it.isNotEmpty() }
        if (language != null) {
            val displayLanguage = Locale.forLanguageTag(language).displayLanguage
            if (displayLanguage.isNotBlank()) return displayLanguage
            return language.uppercase(Locale.US)
        }

        return "Subtitle $fallbackIndex"
    }

    private fun inferExternalSubtitleRoleFlags(subtitleSource: PlayerSubtitleSource): Int {
        val label = subtitleSource.label.lowercase(Locale.ROOT)
        var flags = 0
        if (
            label.contains("sdh") ||
            label.contains("cc") ||
            label.contains("hearing impaired")
        ) {
            flags = flags or C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND or C.ROLE_FLAG_CAPTION
        }
        return flags
    }

    private fun inferExternalSubtitleSelectionFlags(subtitleSource: PlayerSubtitleSource): Int {
        val label = subtitleSource.label.lowercase(Locale.ROOT)
        return if (label.contains("forced")) C.SELECTION_FLAG_FORCED else 0
    }

    private fun normalizedSubtitleLabelKey(rawLabel: String?): String? {
        return rawLabel
            ?.lowercase(Locale.ROOT)
            ?.replace(BRACKET_CONTENT_REGEX, " ")
            ?.replace(NON_LETTER_DIGIT_REGEX, " ")
            ?.replace(WHITESPACE_REGEX, " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    private fun normalizedSubtitleLanguageKey(rawLanguage: String?): String? {
        return rawLanguage
            ?.trim()
            ?.replace('_', '-')
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
            ?.substringBefore('-')
    }

    private fun subtitleLanguagesRoughlyMatch(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.startsWith(b) || b.startsWith(a)) return true
        val aLocale = Locale.forLanguageTag(a).language
        val bLocale = Locale.forLanguageTag(b).language
        return aLocale.isNotBlank() && bLocale.isNotBlank() && aLocale == bLocale
    }

    private fun subtitleLabelLanguageKey(label: String?, language: String?): String? {
        val labelKey = normalizedSubtitleLabelKey(label) ?: return null
        val languageKey = normalizedSubtitleLanguageKey(language) ?: "und"
        return "$labelKey|$languageKey"
    }
}
