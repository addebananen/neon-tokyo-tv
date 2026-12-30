package com.lumera.app.youtube

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Keeps YouTube music playing while Neon Home or another app is on screen, and tells the TV what
 * is playing (Neon Home's now-playing card reads it like Spotify's).
 */
@OptIn(UnstableApi::class)
class YtPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, YouTubeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, QueuePlayer(YtPlayback.player(this)))
            .setId("neon-youtube")
            .setSessionActivity(open)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val s = session ?: return null
        // The player is made again after it was let go: the session follows the live one
        val live = YtPlayback.player(this)
        if ((s.player as? QueuePlayer)?.wrappedPlayer !== live) s.player = QueuePlayer(live)
        return s
    }

    // A media key with nothing playing goes to whoever played last: the TV starts this service in the
    // foreground for it, and one that doesn't come to the foreground within ten seconds takes the
    // whole app down with it, Neon Home too (CI run 927: Next after a video that never started).
    // So the start is answered at once, and let go again if the key played nothing.
    private val hands = android.os.Handler(android.os.Looper.getMainLooper())
    private val letGo = Runnable {
        val player = session?.player
        val plays = player != null && player.playWhenReady && player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_IDLE && player.playbackState != Player.STATE_ENDED
        if (plays) return@Runnable
        android.util.Log.i("NeonYouTube", "a media key with nothing to play: let go")
        androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != Intent.ACTION_MEDIA_BUTTON) return super.onStartCommand(intent, flags, startId)
        answerStart()
        super.onStartCommand(intent, flags, startId)
        hands.removeCallbacks(letGo)
        hands.postDelayed(letGo, 4_000)
        // (never started again by itself with no key to answer)
        return START_NOT_STICKY
    }

    private fun answerStart() {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        if (nm.getNotificationChannel(KEY_CHANNEL) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(KEY_CHANNEL, "YouTube playback", android.app.NotificationManager.IMPORTANCE_LOW))
        }
        val note = android.app.Notification.Builder(this, KEY_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("YouTube")
            .setOngoing(true)
            .build()
        runCatching {
            androidx.core.app.ServiceCompat.startForeground(this, KEY_ID, note, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        }.onFailure { android.util.Log.w("NeonYouTube", "a media key's start was not answered", it) }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        hands.removeCallbacks(letGo)
        session?.release()
        session = null
        super.onDestroy()
    }

    /**
     * The player as the TV sees it, with Neon Tokyo's queue behind next and previous: the remote's
     * media keys, Bluetooth headphones and Neon Home's now-playing card skip songs in the queue
     * (ExoPlayer itself only ever holds the one song playing).
     */
    private inner class QueuePlayer(player: ExoPlayer) : ForwardingPlayer(player) {
        private val queueCommands = intArrayOf(
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
        )

        override fun getAvailableCommands(): Player.Commands =
            super.getAvailableCommands().buildUpon().addAll(*queueCommands).build()

        override fun isCommandAvailable(command: Int): Boolean = command in queueCommands || super.isCommandAvailable(command)

        override fun hasNextMediaItem(): Boolean = YtPlayback.state.value.upNext.isNotEmpty()
        override fun hasPreviousMediaItem(): Boolean = YtPlayback.state.value.history.isNotEmpty()

        override fun seekToNext() = YtPlayback.nextOnScreen(applicationContext)
        override fun seekToNextMediaItem() = YtPlayback.nextOnScreen(applicationContext)
        override fun seekToPrevious() = YtPlayback.previousOnScreen(applicationContext)
        override fun seekToPreviousMediaItem() = YtPlayback.previousOnScreen(applicationContext)

        // Neon Tokyo OS: Play from a headset, Bluetooth or the TV's media controls at a video's end
        // does what the remote's Play does there (the countdown's video, the replay, what is next),
        // never the dead stream prepared again or a video started over under its countdown. The
        // session asks prepare or a seek to the start before play at an end, so all three ask
        // first (function critic round 34).
        private var endTakenAt = 0L
        private fun tookEnd(): Boolean {
            if (android.os.SystemClock.uptimeMillis() - endTakenAt < 600) return true
            if (!com.lumera.app.os.NeonOs.active || !YtPlayback.hasEnded()) return false
            if (YtPlayback.playAtEnd(applicationContext)) endTakenAt = android.os.SystemClock.uptimeMillis()
            else if (YtPlayback.state.value.video?.isLive == true) { YtPlayback.say("The stream is over"); endTakenAt = android.os.SystemClock.uptimeMillis() }
            else return false
            return true
        }
        // (Neon Tokyo OS: the session's prepare before play over a failed video is the retry too,
        // never the dead item loaded again first; one retry for the pair: function critic round 38)
        private var retriedAt = 0L
        private fun triedAgain(): Boolean {
            if (android.os.SystemClock.uptimeMillis() - retriedAt < 600) return true
            val s = YtPlayback.state.value
            if (!com.lumera.app.os.NeonOs.active || s.problem == null || s.loading || isPlaying) return false
            android.util.Log.i("NeonYouTube", "session play: tries ${s.video?.id} again")
            retriedAt = android.os.SystemClock.uptimeMillis()
            YtPlayback.retry(applicationContext)
            return true
        }
        // (nor the last song's item under one whose streams are on their way: Play in a headset
        // sounded it a moment; code critic, 25 Dec)
        // (nor a video that stands behind Home: play, which comes with it, brings YouTube forward)
        override fun prepare() { if (!YtPlayback.opening() && !behindHome() && !tookEnd() && !triedAgain()) super.prepare() }
        private fun behindHome() = com.lumera.app.os.NeonOs.active && YtPlayback.behindHome()
        override fun seekToDefaultPosition() { if (!tookEnd()) super.seekToDefaultPosition() }
        // (and Play over a video that failed tries it again, as the remote's Play does: a headset's
        // or Neon Home's Play did nothing there; function critic round 37)
        override fun play() {
            if (YtPlayback.playInFront("session") || tookEnd() || triedAgain()) return
            if (com.lumera.app.os.NeonOs.active) android.util.Log.i("NeonYouTube", "session play: ${if (isPlaying) "kept playing" else "plays"}")
            super.play()
        }
        override fun pause() {
            if (com.lumera.app.os.NeonOs.active) android.util.Log.i("NeonYouTube", "session pause: ${if (isPlaying || playWhenReady) "paused" else "kept paused"}")
            super.pause()
        }
    }

    private companion object {
        const val KEY_CHANNEL = "neon_youtube_key"
        /** (not Media3's own, 1001: its notification takes this one's place once something plays) */
        const val KEY_ID = 0x5954
    }
}
