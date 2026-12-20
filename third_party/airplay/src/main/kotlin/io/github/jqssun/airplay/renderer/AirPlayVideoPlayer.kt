package io.github.jqssun.airplay.renderer

import android.view.Surface

// rate is 0 while buffering; speed is the configured rate regardless of pause state
// native reads the effective rate, overlay reads playWhenReady + speed + skipSilence
data class PlaybackSnapshot(
    val position: Float,
    val duration: Float,
    val rate: Float,
    val ready: Boolean,
    val playWhenReady: Boolean,
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val buffering: Boolean = false,
)

/**
 * AirPlay Video (a link the sender hands over, usually HLS). Neon Tokyo: an interface, so the
 * app plays it with its own ExoPlayer (the upstream class lives on in the app as
 * NeonAirPlayVideoPlayer); without one, [AirPlayService] doesn't offer video at all.
 */
interface AirPlayVideoPlayer {
    var onPlaybackInfo: ((PlaybackSnapshot) -> Unit)?
    var onVideoSize: ((width: Int, height: Int, aspect: Float) -> Unit)?
    var onTitle: ((String?) -> Unit)?
    var onEnded: (() -> Unit)?

    fun play(location: String, startPositionSeconds: Float)
    fun scrub(positionSeconds: Float)
    fun setScrubbing(enabled: Boolean)
    fun setRate(rate: Float)
    fun setPlaying(playing: Boolean)
    fun setSpeed(speed: Float)
    fun setClientGain(gain: Float)
    fun setSkipSilence(enabled: Boolean)
    fun seekBy(deltaMs: Long)
    fun setSurface(surface: Surface)
    fun clearSurface(surface: Surface)
    fun stop()
}

/** No video player: a link that comes anyway ends at once. */
class NoVideoPlayer : AirPlayVideoPlayer {
    override var onPlaybackInfo: ((PlaybackSnapshot) -> Unit)? = null
    override var onVideoSize: ((width: Int, height: Int, aspect: Float) -> Unit)? = null
    override var onTitle: ((String?) -> Unit)? = null
    override var onEnded: (() -> Unit)? = null

    override fun play(location: String, startPositionSeconds: Float) { onEnded?.invoke() }
    override fun scrub(positionSeconds: Float) = Unit
    override fun setScrubbing(enabled: Boolean) = Unit
    override fun setRate(rate: Float) = Unit
    override fun setPlaying(playing: Boolean) = Unit
    override fun setSpeed(speed: Float) = Unit
    override fun setClientGain(gain: Float) = Unit
    override fun setSkipSilence(enabled: Boolean) = Unit
    override fun seekBy(deltaMs: Long) = Unit
    override fun setSurface(surface: Surface) = Unit
    override fun clearSurface(surface: Surface) = Unit
    override fun stop() { onPlaybackInfo?.invoke(PlaybackSnapshot(0f, -1f, 0f, false, false)) }
}
