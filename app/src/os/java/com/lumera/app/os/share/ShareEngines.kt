package com.lumera.app.os.share

import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.Surface
import io.github.jqssun.airplay.service.AirPlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Neon Tokyo OS: the receivers built into the box. */
internal object ShareEngines {
    val airplay: ScreenShare.Engine by lazy { AirPlayEngine }
}

/**
 * AirPlay (third_party/airplay, UxPlay underneath): the box is on an iPhone's or iPad's Screen
 * Mirroring list and takes its music and videos. A phone that picks it opens the screen-sharing
 * screen over whatever was showing.
 */
private object AirPlayEngine : ScreenShare.Engine {
    private const val TAG = "ScreenShare"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<ScreenShare.State>(ScreenShare.State.Off)
    override val state: StateFlow<ScreenShare.State> = _state.asStateFlow()
    @Volatile private var name = "Neon Tokyo"
    private var mirrorSurface: Surface? = null
    private var videoSurface: Surface? = null

    // The service as it comes and goes (it lives as long as the box is on offer); told by the
    // service itself (a look every 400 ms on the main thread before, all day)
    private val service: Flow<AirPlayService?> = AirPlayService.running

    // (after every field above: watching starts at once on the main thread)
    init {
        AirPlayService.videoPlayerFactory = { NeonAirPlayVideoPlayer(it) }
        AirPlayService.launchIntent = { c ->
            Intent().setClassName(c, "com.lumera.app.launcher.ScreenShareActivity")
        }
        watch()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watch() = scope.launch {
        var last: String? = null
        service.flatMapLatest { s ->
            if (s == null) flowOf(ScreenShare.State.Off) else combine(
                listOf<Flow<Any?>>(
                    s.serverState, s.connectionCount, s.mirroringActive, s.audioOnly, s.videoPlaybackActive,
                    s.trackInfo, s.positionMs, s.durationMs, s.playing, s.videoPlaybackInfo, s.videoAspect,
                    s.videoPlaybackAspect, s.videoTitle
                )
            ) { stateOf(s) }
        }.collect { st ->
            _state.value = st
            // (one line per change of kind, for the CI and for anyone reading the box's log)
            val kind = st::class.simpleName
            if (kind != last) {
                last = kind
                Log.i(TAG, when (st) {
                    is ScreenShare.State.Ready -> "ready as ${st.name}"
                    is ScreenShare.State.Mirroring -> "mirroring ${"%.2f".format(st.aspect)}"
                    else -> kind?.lowercase() ?: "?"
                })
            }
        }
    }

    private fun stateOf(s: AirPlayService): ScreenShare.State {
        if (s.serverState.value != AirPlayService.ServerState.RUNNING) return ScreenShare.State.Off
        val video = s.videoPlaybackInfo.value
        return when {
            s.videoPlaybackActive.value -> ScreenShare.State.Video(
                aspect = s.videoPlaybackAspect.value,
                title = s.videoTitle.value,
                positionMs = video.positionMs,
                durationMs = video.durationMs,
                playing = video.playing,
                buffering = video.buffering
            )
            s.mirroringActive.value -> ScreenShare.State.Mirroring(s.videoAspect.value)
            s.audioOnly.value && s.connectionCount.value > 0 -> s.trackInfo.value.let { t ->
                ScreenShare.State.Music(
                    title = t.title, artist = t.artist, album = t.album, cover = t.coverArt,
                    positionMs = s.currentPositionMs(), durationMs = s.durationMs.value, playing = s.playing.value
                )
            }
            s.connectionCount.value > 0 -> ScreenShare.State.Connecting(name)
            else -> ScreenShare.State.Ready(name)
        }
    }

    override fun start(context: Context, name: String) {
        this.name = name
        io.github.jqssun.airplay.audio.DacpController.unanswered = { ScreenShare.missed.value = android.os.SystemClock.elapsedRealtime() }
        AirPlayService.start(context, name)
    }

    override fun stop(context: Context) = AirPlayService.stop(context)

    override fun showMirror(surface: Surface?) {
        val s = AirPlayService.current ?: return
        val old = mirrorSurface
        mirrorSurface = surface
        if (surface != null) s.setVideoSurface(surface) else if (old != null) s.clearVideoSurface(old)
    }

    override fun showVideo(surface: Surface?) {
        val s = AirPlayService.current ?: return
        val old = videoSurface
        videoSurface = surface
        if (surface != null) s.setVideoPlaybackSurface(surface) else if (old != null) s.clearVideoPlaybackSurface(old)
    }

    override fun letGo() {
        val s = AirPlayService.current ?: return
        if (s.videoPlaybackActive.value) s.stopVideoPlayback()
        s.dropSenders()
    }

    override fun playPause() {
        val s = AirPlayService.current ?: return
        if (s.videoPlaybackActive.value) s.setVideoPlaying(!s.videoPlaybackInfo.value.playing) else s.togglePlayPause()
    }

    override fun seekBy(ms: Long) {
        val s = AirPlayService.current ?: return
        if (s.videoPlaybackActive.value) s.seekVideoBy(ms)
    }

    override fun next() { AirPlayService.current?.skip(true) }

    override fun previous() { AirPlayService.current?.skip(false) }
}
