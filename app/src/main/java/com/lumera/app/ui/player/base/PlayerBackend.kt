package com.lumera.app.ui.player.base

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.StateFlow

interface PlayerPlaybackController {
    val backendType: PlayerBackendType
    val uiState: StateFlow<PlayerUiState>
    val sourceOptions: StateFlow<List<PlayerSourceOption>>
    val audioTracks: StateFlow<List<PlayerTrackOption>>
    val subtitleTracks: StateFlow<List<PlayerTrackOption>>

    fun load(request: PlayerLoadRequest)

    fun play()
    fun pause()
    fun togglePlayPause() {
        if (uiState.value.playWhenReady) pause() else play()
    }

    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun setPlaybackSpeed(speed: Float)
    /** How loud the film is under the TV's own volume, 0 to 1 (Neon Tokyo OS's run-up); nothing where the sound goes out undecoded. */
    fun setLoudness(part: Float) {}

    fun selectSource(sourceId: String)
    fun selectAudioTrack(trackId: String?)
    fun selectSubtitleTrack(trackId: String?)

    fun setSubtitleVerticalOffset(percent: Int)
    fun setSubtitleSize(percent: Int)
    fun setSubtitleDelay(delayMs: Long)
    fun setSubtitleTextColor(color: Int)
    fun setSubtitleBackgroundColor(color: Int)

    /** Whether [retry] can load the source again (after an error); false where the player can't. */
    val canRetry: Boolean get() = false
    /** Load the source that failed again, from where it stopped. */
    fun retry() {}

    /**
     * Adds a subtitle file (one sent from a phone) to the source playing and turns it on, from
     * where the film is; false where the player can't (a torrent's stream, another player).
     */
    fun addSubtitle(subtitle: PlayerSubtitleSource): Boolean = false

    /** Sound sync in milliseconds; positive plays the sound later. */
    fun setAudioDelay(delayMs: Long) {}
    /** Night mode on or off; false when the TV couldn't do it. */
    fun setNightMode(on: Boolean): Boolean = false
    /** Where the film's sound goes ([device]; null: wherever the TV sends it); false when it can't choose. */
    fun setAudioOutput(device: android.media.AudioDeviceInfo?): Boolean = false
    /** Clear voices (Neon Tokyo OS) on or off; false when the TV couldn't do it. */
    fun setClearVoices(on: Boolean): Boolean = false
    /** [ResizeModes]: fit, fill or stretch. */
    fun setResizeMode(mode: Int) {}
    /** Pictures for seeking in the current source, or null when it can't have them. */
    fun seekThumbnailer(): SeekThumbnailer? = null
    fun playbackStats(): PlaybackStats? = null

    /**
     * The app went behind another (Home pressed): give the TV back its video decoder and the
     * buffered film, keeping the place. A paused player that held on to them left Neon Home and
     * Google's home without a decoder for their own film and short of memory: a black screen and
     * a frozen TV. [resumeFromBackground] picks up at the same spot, paused.
     */
    fun suspendForBackground() {}
    fun resumeFromBackground() {}

    fun release()
}

interface PlayerRenderSurface {
    val backendType: PlayerBackendType

    @Composable
    fun Content(modifier: Modifier)
}

data class PlayerRuntime(
    val playbackController: PlayerPlaybackController,
    val renderSurface: PlayerRenderSurface
)
