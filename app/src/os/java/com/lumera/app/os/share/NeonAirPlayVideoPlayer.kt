package com.lumera.app.os.share

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import io.github.jqssun.airplay.renderer.AirPlayVideoPlayer
import io.github.jqssun.airplay.renderer.PlaybackSnapshot

/**
 * A video an iPhone hands the box over AirPlay (its link, usually HLS from the receiver's own
 * server), played by the box's own ExoPlayer. From jqssun/android-airplay-server's
 * AirPlayVideoPlayer (GPL-3.0); ExoPlayer calls stay on the main thread.
 */
internal class NeonAirPlayVideoPlayer(private val context: Context) : AirPlayVideoPlayer {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var pendingSurface: Surface? = null
    private var clientGain = 1f

    override var onPlaybackInfo: ((PlaybackSnapshot) -> Unit)? = null
    override var onVideoSize: ((width: Int, height: Int, aspect: Float) -> Unit)? = null
    override var onTitle: ((String?) -> Unit)? = null
    override var onEnded: (() -> Unit)? = null

    private val reportTick = object : Runnable {
        override fun run() {
            report()
            mainHandler.postDelayed(this, REPORT_INTERVAL_MS)
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            Log.w(TAG, "playback error", error)
            onEnded?.invoke()
        }
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) onEnded?.invoke()
        }
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // the duration is known here (HLS above all): said at once, so the sender's held /play goes on
            report()
        }
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            onTitle?.invoke(mediaMetadata.title?.toString())
        }
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.height == 0) return
            val width = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
            onVideoSize?.invoke(width, videoSize.height, width.toFloat() / videoSize.height)
        }
    }

    override fun play(location: String, startPositionSeconds: Float) {
        mainHandler.post {
            // (a new link replacing the last must not say "stopped": senders ask right after /play)
            stopNow(reportStopped = false)
            val p = ExoPlayer.Builder(context).build().also {
                it.addListener(listener)
                // (the box's sound is taken by AirPlayService, for the video and the phone's own sound
                // session together: asked for here as well, each paused the other)
                pendingSurface?.let { s -> it.setVideoSurface(s) }
                it.volume = clientGain
            }
            player = p
            val item = MediaItem.Builder().setUri(location).apply {
                if (location.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8)
            }.build()
            p.setMediaItem(item, (startPositionSeconds * 1000).toLong())
            p.playWhenReady = true
            p.prepare()
            onPlaybackInfo?.invoke(PlaybackSnapshot(startPositionSeconds, 0f, 0f, false, true))
            mainHandler.postDelayed(reportTick, REPORT_INTERVAL_MS)
        }
    }

    override fun scrub(positionSeconds: Float) { mainHandler.post { player?.seekTo((positionSeconds * 1000).toLong()) } }

    override fun setScrubbing(enabled: Boolean) = Unit

    override fun setRate(rate: Float) {
        mainHandler.post {
            val p = player ?: return@post
            if (rate <= 0f) p.playWhenReady = false
            else {
                p.playbackParameters = PlaybackParameters(rate.coerceAtLeast(0.1f))
                p.playWhenReady = true
            }
        }
    }

    override fun setPlaying(playing: Boolean) { mainHandler.post { player?.playWhenReady = playing } }

    override fun setSpeed(speed: Float) { mainHandler.post { player?.playbackParameters = PlaybackParameters(speed.coerceAtLeast(0.1f)) } }

    override fun setClientGain(gain: Float) {
        mainHandler.post {
            clientGain = gain
            player?.volume = gain
        }
    }

    override fun setSkipSilence(enabled: Boolean) { mainHandler.post { player?.skipSilenceEnabled = enabled } }

    override fun seekBy(deltaMs: Long) {
        mainHandler.post {
            val p = player ?: return@post
            var target = (p.currentPosition + deltaMs).coerceAtLeast(0)
            if (p.duration != C.TIME_UNSET) target = target.coerceAtMost(p.duration)
            p.seekTo(target)
        }
    }

    override fun setSurface(surface: Surface) {
        mainHandler.post {
            pendingSurface = surface
            player?.setVideoSurface(surface)
        }
    }

    override fun clearSurface(surface: Surface) {
        mainHandler.post {
            if (pendingSurface !== surface) return@post
            pendingSurface = null
            player?.setVideoSurface(null)
        }
    }

    override fun stop() { mainHandler.post { stopNow(reportStopped = true) } }

    private fun stopNow(reportStopped: Boolean) {
        mainHandler.removeCallbacks(reportTick)
        player?.let {
            it.removeListener(listener)
            it.release()
        }
        player = null
        // (duration -1 tells the receiver the video has finished)
        if (reportStopped) onPlaybackInfo?.invoke(PlaybackSnapshot(0f, -1f, 0f, false, false))
    }

    private fun report() {
        val p = player ?: return
        val durationMs = p.duration
        val duration = if (durationMs == C.TIME_UNSET) 0f else durationMs / 1000f
        val rate = if (p.playWhenReady && p.playbackState == Player.STATE_READY) p.playbackParameters.speed else 0f
        // ready = the timeline is known (a film's length; a live stream once playable): the sender
        // holds its /play until then, so never early
        val ready = if (p.isCurrentMediaItemLive) p.playbackState == Player.STATE_READY else durationMs != C.TIME_UNSET
        onPlaybackInfo?.invoke(
            PlaybackSnapshot(
                position = p.currentPosition / 1000f,
                duration = duration,
                rate = rate,
                ready = ready,
                playWhenReady = p.playWhenReady,
                speed = p.playbackParameters.speed,
                skipSilence = p.skipSilenceEnabled,
                buffering = p.playbackState == Player.STATE_BUFFERING,
            )
        )
    }

    private companion object {
        const val TAG = "AirPlayVideo"
        const val REPORT_INTERVAL_MS = 250L
    }
}
