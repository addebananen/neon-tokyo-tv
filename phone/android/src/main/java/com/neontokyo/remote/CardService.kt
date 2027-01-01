package com.neontokyo.remote

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.net.HttpURLConnection
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.json.JSONObject

/**
 * What the TV plays, on this phone's lock screen and among its notifications: the film's picture or
 * the video's thumbnail behind it all, the title, the time line, ten seconds back and on, play and
 * pause, and the remote. The phone's own volume keys turn the TV up and down while it stands there.
 *
 * It comes by itself: the service waits for the home Wi-Fi, finds the TV there ([Box.find]) and
 * holds one thin line to it. To spare the battery the line is let go of when the screen has been
 * dark for a while and nothing plays, and is back before the lock screen has lit up.
 */
class CardService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val presses = Executors.newSingleThreadExecutor()
    private lateinit var box: Box
    private lateinit var session: MediaSession
    private var sessionUp = false

    private var playing: Playing? = null
    private var art: Pair<String, Bitmap>? = null
    private var artAsked: String? = null
    private var level = 0
    private var loudest = 0
    /** Put away by hand: this title doesn't come back by itself. */
    private var putAway: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        box = Box(this)
        if (!stand()) { gone = true; again(); stopSelf(); return }
        session = MediaSession(this, "NeonRemote").apply {
            setSessionActivity(Notes.open(this@CardService, "remote", 2))
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = press("play")
                override fun onPause() = press("pause")
                override fun onSkipToNext() = press("next")
                override fun onRewind() = press("back10")
                override fun onFastForward() = press("fwd10")
                override fun onSeekTo(pos: Long) = seek(pos)
                override fun onCustomAction(action: String, extras: Bundle?) = press(action)
            }, main)
        }
        getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), wifi)
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
        // (the slider in Android's own list of devices: as many presses as it was moved)
        TvRoutes.set = { to -> main.post { val from = level; level = to; repeat(kotlin.math.abs(to - from).coerceAtMost(40)) { presses.execute { box.press(if (to > from) "volup" else "voldown") } } } }
        lit = getSystemService(PowerManager::class.java).isInteractive
        liner.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!stand()) return START_NOT_STICKY
        when (val what = intent?.action) {
            null, FOLLOW -> if (!box.paired || !box.card) { stopSelf(); return START_NOT_STICKY } else poke()
            AWAY -> { putAway = playing?.let(::word); show() }
            else -> press(what)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        gone = true
        if (!::session.isInitialized) { super.onDestroy(); return }
        poke(); drop()
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifi) }
        runCatching { unregisterReceiver(screen) }
        main.removeCallbacksAndMessages(null)
        TvRoutes.leave(); TvRoutes.set = null
        session.release()
        presses.shutdown()
        super.onDestroy()
    }

    // ── The line to the TV ──

    private val lock = ReentrantLock()
    private val woken = lock.newCondition()
    @Volatile private var gone = false
    @Volatile private var onWifi = false
    @Volatile private var lit = true
    @Volatile private var darkSince = 0L
    @Volatile private var poked = false
    @Volatile private var line: HttpURLConnection? = null
    @Volatile private var home = false

    private fun poke() = lock.withLock { poked = true; woken.signalAll() }
    /** The line let go of (a close on its own thread: it may wait on the network). */
    private fun drop() { val l = line ?: return; line = null; Thread { runCatching { l.disconnect() } }.start() }

    private val wifi = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { Box.over = network; onWifi = true; poke() }
        override fun onLost(network: Network) { if (Box.over == network) Box.over = null; onWifi = false; drop(); away(); poke() }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lit = intent.action == Intent.ACTION_SCREEN_ON
            main.removeCallbacks(sleep)
            if (lit) poke() else { darkSince = System.currentTimeMillis(); main.postDelayed(sleep, DARK_MS) }
        }
    }
    private val sleep = Runnable { if (!lit && playing?.on != true) drop() }

    /** Whether the line is worth its battery now. */
    private fun wanted() = onWifi && (lit || playing?.on == true || System.currentTimeMillis() - darkSince < DARK_MS)

    private val liner = Thread({
        var wait = 2_000L
        while (!gone) {
            if (!wanted()) { rest(if (onWifi) 15 * 60_000L else 60 * 60_000L); wait = 2_000L; continue }
            val host = box.find()
            if (host == null) {
                away(); rest(wait); wait = (wait * 2).coerceAtMost(60_000L); continue
            }
            try {
                val l = box.line(host); line = l
                home = true; wait = 2_000L
                main.post { if (playing == null) show() }
                l.inputStream.bufferedReader().use { r ->
                    while (!gone) {
                        val s = r.readLine() ?: break
                        if (s.startsWith("data: ")) runCatching { JSONObject(s.substring(6)) }.onSuccess { c -> main.post { heard(c) } }
                    }
                }
            } catch (e: Exception) {
                if (!gone) Log.i(TAG, "the line: ${e.message}")
            } finally { line?.let { runCatching { it.disconnect() } }; line = null }
            if (!gone) rest(600)
        }
    }, "tv-line")

    private fun rest(ms: Long) = lock.withLock { if (!poked) woken.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS); poked = false }

    /** Not on this network, or switched off: the card goes, after a moment for a Wi-Fi that only blinked. */
    private fun away() {
        home = false
        main.removeCallbacks(leave)
        main.postDelayed(leave, 4_000)
    }
    // (in the dark the phone's own sleep cuts the line: the card stays as it was until someone looks)
    private val leave = Runnable { if (!home && lit) { playing = null; show() } }

    // ── What it says ──

    private fun heard(card: JSONObject) {
        main.removeCallbacks(leave)
        card.optJSONObject("volume")?.let { v ->
            val max = v.optInt("max"); val now = v.optInt("level")
            if (max != loudest) { loudest = max; level = now; loud(); if (sessionUp) volume?.let(session::setPlaybackToRemote) } else if (now != level) { level = now; volume?.currentVolume = now }
        }
        val next = Playing.of(card)
        told++; main.removeCallbacks(regret); regretTo = null
        if (next == null || putAway != word(next)) putAway = null
        // (paused for an hour: nobody is watching any more)
        main.removeCallbacks(stale)
        if (next?.on == false) main.postDelayed(stale, STALE_MS)
        playing = next
        show()
        next?.art?.let(::fetch)
    }

    private val stale = Runnable { if (playing?.on == false) { playing = null; show() } }

    private fun word(p: Playing) = "${p.title}|${p.artist}"

    private fun fetch(id: String) {
        if (art?.first == id || artAsked == id) return
        artAsked = id
        presses.execute {
            val bytes = box.art(id)
            val picture = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
            main.post {
                if (artAsked == id) artAsked = null
                if (picture != null && playing?.art == id) { art = id to picture; show() }
            }
        }
    }

    private var volume: VolumeProvider? = null
    private fun volumeOf(max: Int, now: Int): VolumeProvider {
        fun turn(direction: Int, v: VolumeProvider) {
            if (direction == 0) return
            level = (level + direction).coerceIn(0, v.maxVolume)
            v.currentVolume = level
            presses.execute { box.press(if (direction > 0) "volup" else "voldown") }
        }
        // (it belongs to the TV as a place to play to, once there is one: TvRoute)
        val id = TvRoutes.id
        return if (Build.VERSION.SDK_INT >= 30 && id != null) object : VolumeProvider(VOLUME_CONTROL_RELATIVE, max, now, id) { override fun onAdjustVolume(direction: Int) = turn(direction, this) }
        else object : VolumeProvider(VOLUME_CONTROL_RELATIVE, max, now) { override fun onAdjustVolume(direction: Int) = turn(direction, this) }
    }
    private fun loud() { if (loudest > 0) volume = volumeOf(loudest, level) }

    private var stood = false
    private fun stand(): Boolean {
        if (stood) return true
        // (Android 12 and on: when the phone ran out of memory, let the service go and starts it again
        // by itself, it may not come forward; asked for anew by an alarm, it may)
        stood = runCatching { startForeground(Notes.ID, Notes.quiet(this, box.name, home)) }.onFailure { Log.w(TAG, "not now: ${it.message}") }.isSuccess
        return stood
    }

    private fun again() {
        val alarms = getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms()) return
        val last = lastRefused; lastRefused = SystemClock.elapsedRealtime()
        val wait = if (last == 0L || lastRefused - last > 10 * 60_000L) 3_000L else 15 * 60_000L
        runCatching {
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + wait,
                PendingIntent.getForegroundService(this, 20, Intent(this, CardService::class.java).setAction(FOLLOW), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }.onFailure { Log.w(TAG, "no alarm: ${it.message}") }
    }

    private val settle = Runnable { if (sessionUp) show() }

    private fun show() {
        val p = playing?.takeIf { putAway != word(it) }
        if (p == null) {
            if (sessionUp) { sessionUp = false; session.isActive = false; TvRoutes.leave() }
            startForeground(Notes.ID, Notes.quiet(this, box.name, home))
            return
        }
        // (the picture of the one before never stands behind the next: none until its own has come)
        val picture = art?.takeIf { it.first == p.art }?.second
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, p.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, p.artist.ifEmpty { p.app })
            .putString(MediaMetadata.METADATA_KEY_ALBUM, box.name)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, if (p.duration > 0) p.duration else -1L)
            .apply { if (picture != null) { putBitmap(MediaMetadata.METADATA_KEY_ART, picture); putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, picture) } }
            .build())
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD or
                (if (p.seek) PlaybackState.ACTION_SEEK_TO else 0L) or (if (p.next) PlaybackState.ACTION_SKIP_TO_NEXT else 0L))
            .setState(if (p.on) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, p.now(), if (p.on) p.speed else 0f)
            .build())
        if (!sessionUp) {
            sessionUp = true
            volume?.let(session::setPlaybackToRemote)
            session.isActive = true
            // (started again right after it was let go of, Android may still hold the old card's session for this
            // app's and lay the new one aside; it looks again only when the card is posted again)
            main.removeCallbacks(settle); main.postDelayed(settle, 2_500); main.postDelayed(settle, 9_000)
        }
        TvRoutes.join(this, box.name, loudest, level) { loud(); if (sessionUp) { volume?.let(session::setPlaybackToRemote); show() } }
        startForeground(Notes.ID, Notes.card(this, session, p, box.name, picture))
    }

    // ── What is pressed ──

    private fun press(what: String) {
        if (what !in KEYS) return
        // (seen on the card at once; what the TV says next is the truth, and if it says nothing it is as it was)
        val before = playing
        before?.after(what)?.takeIf { it != before }?.let { playing = it; show(); regretTo = before; main.removeCallbacks(regret) }
        sent { box.press(what) }
    }

    private fun seek(to: Long) {
        val before = playing ?: return
        playing = before.copy(position = to, at = SystemClock.elapsedRealtime()); show()
        regretTo = before; main.removeCallbacks(regret)
        sent { box.seek(to) }
    }

    /** The wait for the TV's word begins once the press is with it: on a slow line the card went back and then there again. */
    private fun sent(ask: () -> Boolean) {
        val was = told
        presses.execute {
            val ok = ask()
            main.post { if (told == was) { main.removeCallbacks(regret); if (ok) main.postDelayed(regret, 6_000) else regret.run() }; if (!ok) poke() }
        }
    }

    /** How many times the TV has said what it plays. */
    private var told = 0

    private var regretTo: Playing? = null
    private val regret = Runnable { regretTo?.let { playing = it; show() }; regretTo = null }

    companion object {
        private const val TAG = "NeonRemote"
        const val FOLLOW = "follow"
        const val AWAY = "put-away"
        @Volatile private var lastRefused = 0L
        private const val DARK_MS = 120_000L
        private const val STALE_MS = 60 * 60_000L
        private val KEYS = setOf("play", "pause", "next", "back10", "fwd10", "volup", "voldown")

        /** Starts following the TV, or stops when the phone isn't paired or the card is off. */
        fun follow(context: Context) {
            val box = Box(context)
            val i = Intent(context, CardService::class.java).setAction(FOLLOW)
            if (!box.paired || !box.card) { context.stopService(i); return }
            runCatching { context.startForegroundService(i) }.onFailure { Log.w(TAG, "could not start: ${it.message}") }
        }
    }
}
