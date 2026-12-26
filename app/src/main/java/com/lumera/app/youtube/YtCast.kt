package com.lumera.app.youtube

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.liskovsoft.mediaserviceinterfaces.RemoteControlService
import com.liskovsoft.mediaserviceinterfaces.data.Command
import com.liskovsoft.youtubeapi.lounge.LoungeService
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.lumera.app.os.NeonOs
import com.lumera.app.os.share.DialServer
import com.lumera.app.os.share.ScreenShare
import io.reactivex.disposables.Disposable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx2.awaitFirstOrNull
import kotlinx.coroutines.withContext
import java.util.UUID
import com.lumera.app.os.prefsOf

/**
 * Neon Tokyo OS: the YouTube app on a phone plays on the box, with nothing to install on either.
 *
 * Two ways in, both YouTube's own. The box shows up under Cast in the YouTube app of any phone on
 * the same Wi-Fi (a DIAL server, as smart TVs have: [DialServer]), and "Link with TV code" in the
 * app's settings pairs a phone for good, also away from home ([pairingCode]). Either way the phone
 * joins the box's lounge, YouTube's remote-control session, and what it asks arrives here: open a
 * video at the phone's place in it, play, pause, seek, next, previous, volume, the arrows. The box
 * tells the phone what plays and where, so the phone's own controls follow the TV.
 */
object YtCast {
    /** Neon Tokyo OS: the id of the video playing when a phone stopped casting. */
    val stopped = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 1)
    private const val TAG = "YtCast"
    private const val PREFS = "neon_yt_cast"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val remote: RemoteControlService get() = YouTubeServiceManager.instance().remoteControlService

    @Volatile private var started = false
    private var app: Context? = null
    private var dial: DialServer? = null
    private var listening: Disposable? = null
    private var watched: ExoPlayer? = null
    private var following: kotlinx.coroutines.Job? = null

    private val _phone = MutableStateFlow<String?>(null)
    /** The phones in the lounge now, by name, the latest last. */
    private val connected = LinkedHashSet<String>()
    /** The phone that drives the box now ("Adrian's iPhone"), or null. */
    val phone: StateFlow<String?> = _phone.asStateFlow()

    fun isOn(context: Context): Boolean = context.prefsOf(PREFS).getBoolean("on", true)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        if (on) start(context) else stop()
    }

    /** Starts both ways in once (Home's first resume); cheap to call again. OS only. */
    fun start(context: Context) {
        // (the SK3 alone: on Google TV the TV's own Chromecast already takes the phone's Cast, and
        // a second receiver would list the TV twice under Cast)
        if (!NeonOs.box || started || !isOn(context)) return
        started = true
        val ctx = context.applicationContext
        app = ctx
        // (not warmed for a phone that may never come: that is a web page of Google's running
        // hidden in memory on every box, from every start; the speed critic, round 21)
        YtEngine.init(ctx, warm = false)
        // Phones list the box by the name the box goes by everywhere ("Neon Tokyo")
        LoungeService.setScreenName(ScreenShare.name(ctx))
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val udn = prefs.getString("udn", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("udn", it).apply() }
        dial = DialServer(ctx, udn, { ScreenShare.name(ctx) }) { code -> paired(code) }.also { it.start() }
        listen(ctx)
        watchPlayback()
        Log.i(TAG, "ready as ${ScreenShare.name(ctx)}")
    }

    /**
     * Listens to the lounge (the phones' commands). Should the listening end (an error, or the
     * engine's loop giving up), it is taken up again after a while for as long as casting is on:
     * the box stays on the phones' Cast list without a restart.
     */
    private fun listen(ctx: Context) {
        listening?.dispose()
        listening = remote.commandObserve.subscribe(
            { command -> runCatching { on(ctx, command) }.onFailure { Log.w(TAG, "Command ${command.type} failed", it) } },
            { error -> Log.w(TAG, "Lounge stopped: ${error.message}"); listenAgain(ctx) },
            { Log.i(TAG, "Lounge closed"); listenAgain(ctx) }
        )
    }

    private fun listenAgain(ctx: Context) {
        scope.launch {
            kotlinx.coroutines.delay(30_000)
            if (started && isOn(ctx)) {
                Log.i(TAG, "listening again")
                listen(ctx)
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        listening?.dispose(); listening = null
        dial?.stop(); dial = null
        following?.cancel(); following = null
        synchronized(connected) { connected.clear() }
        _phone.value = null
        Log.i(TAG, "stopped")
    }

    /**
     * The code for "Link with TV code" in the phone's YouTube app (Settings › Watch on TV), as
     * "123 456 789 012", or null when YouTube didn't answer. Each ask makes a fresh code.
     */
    suspend fun pairingCode(context: Context): String? = withContext(Dispatchers.IO) {
        YtEngine.init(context)
        LoungeService.setScreenName(ScreenShare.name(context))
        runCatching { remote.pairingCodeObserve.awaitFirstOrNull() }
            .onFailure { Log.w(TAG, "No pairing code: ${it.message}") }
            .getOrNull()
            ?.let(::spaced)
            ?.also { Log.i(TAG, "pairing code shown") }
    }

    /** "123-456-789-012" or "123456789012" -> "123 456 789 012". */
    internal fun spaced(code: String): String = code.filter { it.isLetterOrDigit() }.chunked(3).joinToString(" ")

    /** A phone's YouTube app chose the box under Cast: its code joins it to our lounge. */
    private fun paired(code: String) {
        app?.let { YtEngine.init(it) }
        Thread({
            val ok = runCatching { remote.registerPairingCode(code) }.getOrDefault(false)
            Log.i(TAG, if (ok) "phone joined from Cast" else "pairing code refused")
        }, "YtCastPair").apply { isDaemon = true }.start()
    }

    private fun on(context: Context, command: Command) {
        if (command.type != Command.TYPE_IDLE) Log.i(TAG, "command ${name(command.type)}")
        when (command.type) {
            Command.TYPE_CONNECTED -> {
                YtEngine.init(context)
                val who = command.deviceName?.takeIf { it.isNotBlank() } ?: "A phone"
                if (_phone.value != who) com.lumera.app.overlay.NeonOverlayService.phoneYouTube("$who is connected")
                synchronized(connected) { connected.remove(who); connected.add(who) }
                _phone.value = who
                postNow()
            }
            Command.TYPE_DISCONNECTED -> {
                // (one phone leaving leaves the others connected: they kept the lounge, and with the
                // one name cleared they stopped hearing what plays, function critic)
                val who = command.deviceName?.takeIf { it.isNotBlank() }
                val left = synchronized(connected) {
                    if (who != null) connected.remove(who) else connected.clear()
                    connected.lastOrNull()
                }
                _phone.value = left
                if (left == null) dial?.appStopped()
            }
            Command.TYPE_OPEN_VIDEO, Command.TYPE_SUBTITLES -> open(context, command)
            Command.TYPE_PLAY -> {
                val player = YtPlayback.playerOrNull
                if (player != null && YtPlayback.state.value.video != null) { if (com.lumera.app.os.NeonOs.active) YtPlayback.resume("phone") else if (!player.isPlaying) YtPlayback.togglePause() } else reopen(context)
            }
            Command.TYPE_PAUSE -> YtPlayback.playerOrNull?.let { if (it.isPlaying || it.playWhenReady) it.pause() }
            Command.TYPE_SEEK -> YtPlayback.playerOrNull?.let { it.seekTo(command.currentTimeMs.coerceAtLeast(0)); post(it) }
            Command.TYPE_NEXT -> YtPlayback.next(context)
            Command.TYPE_PREVIOUS -> YtPlayback.previous(context)
            Command.TYPE_STOP -> {
                YtPlayback.playerOrNull?.pause()
                post(null)
                // (Neon Tokyo OS: the phone's stop closes the video it cast, as a Chromecast or a
                // Google TV does; YouTubeActivity closes it only if the phone opened it)
                if (com.lumera.app.os.NeonOs.active) YtPlayback.state.value.video?.id?.let { stopped.tryEmit(it) }
            }
            Command.TYPE_GET_STATE -> postNow()
            Command.TYPE_VOLUME -> volume(context, command)
            Command.TYPE_DPAD -> key(context, command.key)
            // The phone's "Play next" / "Add to queue": up next is read again from its queue
            Command.TYPE_UPDATE_PLAYLIST -> YtPlayback.refreshQueue(command.playlistId)
        }
    }

    /** Plays the phone's video in Neon YouTube, from the phone's place in it and with its queue. */
    private fun open(context: Context, command: Command) {
        val id = command.videoId?.takeIf { it.isNotBlank() } ?: return
        val player = YtPlayback.playerOrNull
        val at = command.currentTimeMs.coerceAtLeast(0)
        if (YtPlayback.state.value.video?.id == id && player != null) {
            // (Neon Tokyo OS: captions turned on or off on the phone leave a paused video paused, and one
            // still filling its buffer isn't paused by the same video sent once more)
            if (com.lumera.app.os.NeonOs.active) {
                if (command.type == Command.TYPE_SUBTITLES) return
                if (at > 0 && kotlin.math.abs(player.currentPosition - at) > 3_000) player.seekTo(at)
                front(context, null)
                YtPlayback.resume("phone")
                return
            }
            // The same video again (the phone moved on in it): only the place changes
            if (at > 0 && kotlin.math.abs(player.currentPosition - at) > 3_000) player.seekTo(at)
            if (!player.isPlaying) YtPlayback.togglePause()
            front(context, null)
            return
        }
        if (at > 0) YtPlayback.startAt(id, at)
        front(context, Intent().putExtra(YouTubeActivity.EXTRA_VIDEO, id).apply {
            command.playlistId?.takeIf { it.isNotBlank() }?.let { putExtra("list", it); putExtra("index", command.playlistIndex) }
        })
    }

    /** Play from a phone with nothing open: what played last carries on. */
    private fun reopen(context: Context) {
        val last = YtPlayback.state.value.history.firstOrNull() ?: return
        front(context, Intent().putExtra(YouTubeActivity.EXTRA_VIDEO, last.id))
    }

    private fun front(context: Context, extras: Intent?) {
        val intent = Intent(context, YouTubeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        extras?.extras?.let { intent.putExtras(it) }
        intent.putExtra("fromPhone", true)
        context.startActivity(intent)
    }

    private fun volume(context: Context, command: Command) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
        // The phone's volume buttons send a step, its slider a level (0-100)
        val want = (if (command.delta != -1) now + command.delta else command.volume).coerceIn(0, 100)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (want * max + 50) / 100, AudioManager.FLAG_SHOW_UI)
        remote.postVolumeChangeObserve(want).subscribe({}, {})
    }

    private fun key(context: Context, key: Int) {
        val name = when (key) {
            Command.KEY_UP -> "up"
            Command.KEY_DOWN -> "down"
            Command.KEY_LEFT -> "left"
            Command.KEY_RIGHT -> "right"
            Command.KEY_ENTER -> "ok"
            Command.KEY_BACK -> "back"
            else -> return
        }
        Thread({ runCatching { com.lumera.app.remote_input.phone.RemoteActions.key(context, name) } }, "YtCastKey").apply { isDaemon = true }.start()
    }

    // Telling the phone what plays

    /** Follows the player: a new video, play and pause, a jump, so the phone's controls match. */
    private fun watchPlayback() {
        // (one at a time: each Cast turned off and on left another telling the phone the same)
        following?.cancel()
        following = scope.launch {
            YtPlayback.state.map { it.video?.id to it.loading }.distinctUntilChanged().collect { (id, loading) ->
                val player = YtPlayback.playerOrNull
                if (player != null && player !== watched) {
                    watched = player
                    player.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) { post(player) }
                        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                            if (reason == Player.DISCONTINUITY_REASON_SEEK) post(player)
                        }
                    })
                }
                when {
                    id == null -> post(null)
                    !loading && player != null -> startedPlaying(id, player)
                }
            }
        }
    }

    private fun startedPlaying(id: String, player: ExoPlayer) {
        if (_phone.value == null) return
        remote.postStartPlayingObserve(id, player.currentPosition, duration(player), stateOf(player)).subscribe({}, {})
    }

    private fun post(player: ExoPlayer?) {
        if (_phone.value == null) return
        if (player == null || YtPlayback.state.value.video == null) {
            // Idle leaves the phone's spinner turning: paused reads as "stopped here"
            remote.postStateChangeObserve(-1, -1, RemoteControlService.STATE_PAUSED).subscribe({}, {})
            return
        }
        remote.postStateChangeObserve(player.currentPosition, duration(player), stateOf(player)).subscribe({}, {})
    }

    private fun postNow() {
        val player = YtPlayback.playerOrNull
        val id = YtPlayback.state.value.video?.id
        if (player != null && id != null) startedPlaying(id, player) else post(null)
    }

    private fun duration(player: ExoPlayer): Long = player.duration.takeIf { it > 0 } ?: YtPlayback.state.value.video?.durationMs ?: 0L

    private fun stateOf(player: ExoPlayer): Int =
        if (player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)) RemoteControlService.STATE_PLAYING
        else RemoteControlService.STATE_PAUSED

    private fun name(type: Int) = when (type) {
        Command.TYPE_OPEN_VIDEO -> "open"
        Command.TYPE_SEEK -> "seek"
        Command.TYPE_PLAY -> "play"
        Command.TYPE_PAUSE -> "pause"
        Command.TYPE_GET_STATE -> "state"
        Command.TYPE_CONNECTED -> "connected"
        Command.TYPE_DISCONNECTED -> "disconnected"
        Command.TYPE_UPDATE_PLAYLIST -> "queue"
        Command.TYPE_NEXT -> "next"
        Command.TYPE_PREVIOUS -> "previous"
        Command.TYPE_VOLUME -> "volume"
        Command.TYPE_IDLE -> "idle"
        Command.TYPE_STOP -> "stop"
        Command.TYPE_DPAD -> "arrow"
        Command.TYPE_VOICE -> "voice"
        Command.TYPE_SUBTITLES -> "captions"
        else -> "other"
    }
}
