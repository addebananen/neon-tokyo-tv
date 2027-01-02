package com.lumera.app.launcher

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.graphics.Bitmap
import android.os.Handler
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A song or show playing in some app on the TV. [position] was at [positionAt] (uptime) and runs
 * on at [speed] while it plays; [duration] is 0 when the app does not say.
 */
data class Track(
    val title: String,
    val artist: String?,
    val packageName: String,
    val playing: Boolean,
    val album: String? = null,
    val art: android.graphics.Bitmap? = null,
    val artUri: String? = null,
    val duration: Long = 0L,
    val position: Long = -1L,
    val positionAt: Long = 0L,
    val speed: Float = 1f,
    /** What the app lets others do with it ([PlaybackState]'s ACTION_ flags; 0 when it says nothing). */
    val actions: Long = 0L,
    /** The media session's own tag: tells the box's own players apart, which share one package. */
    val tag: String? = null,
    /** The title after this one in the app's queue, where it shares its queue (a song's playlist). */
    val upNext: String? = null,
    /** Neon Tokyo OS: the app's own buttons (like, shuffle, repeat), its session's custom actions, two at most. */
    val extras: List<TrackExtra> = emptyList(),
    /** Neon Tokyo OS: what comes after it in the app's queue, in order (twelve at most), to pick one from. */
    val queue: List<QueueEntry> = emptyList(),
    /** It was asked to play and waits for its picture: not [playing] yet, and not paused either. */
    val loading: Boolean = false
) {
    /** Where it is now, worked out from the last position the app gave. */
    fun positionNow(uptime: Long = android.os.SystemClock.elapsedRealtime()): Long {
        if (position < 0) return -1L
        val run = if (playing) ((uptime - positionAt) * speed).toLong() else 0L
        return (position + run).let { if (duration > 0) it.coerceIn(0L, duration) else it }
    }
}

/**
 * One of the app's own buttons for what plays ([PlaybackState.CustomAction]): its [action] to send
 * back, its [name] ("Thumbs up", "Shuffle"), its own [icon] where it could be read, and whether it
 * is [on]: Android has no word for it, so it is told from the name ([says]).
 */
data class TrackExtra(val action: String, val name: String, val icon: android.graphics.Bitmap? = null, val on: Boolean = false) {
    companion object {
        /** Whether a button of this name is one that turns on and off (a like, shuffle, repeat). */
        fun turns(name: String): Boolean = name.lowercase().let { n ->
            listOf("like", "thumb", "favo", "love", "heart", "library", "shuffle", "repeat").any { it in n }
        }

        /** Whether the name says it is on already: what the button offers is to undo it ("Unlike", "Remove from library"). */
        fun says(name: String): Boolean = name.lowercase().let { n ->
            n == "liked" || listOf("unlike", "unlove", "unfavo", "unheart", "remove", "undo", "turn off", "disable", "stop shuffl").any { it in n }
        }
    }
}

/** A title further on in the app's queue: its [id] to skip to, its [title] and who made it. */
data class QueueEntry(val id: Long, val title: String, val artist: String? = null, val art: Bitmap? = null)

/**
 * Android only tells an app what other apps play once it is a notification listener, the
 * switch Google TV keeps for the system. It is flipped over ADB (or by Neon Tokyo itself
 * after WRITE_SECURE_SETTINGS was granted); on a TV this service then does nothing but exist.
 * Neon Tokyo OS also gives other apps' notifications to [com.lumera.app.os.OsAppNotices]: the
 * box's banners and the Control Center's list.
 */
class NowPlayingListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification?, rankingMap: android.service.notification.NotificationListenerService.RankingMap?) {
        if (sbn == null || !com.lumera.app.os.NeonOs.active) return
        com.lumera.app.os.OsAppNotices.posted(this, sbn, rankingMap)
    }

    override fun onNotificationRemoved(sbn: android.service.notification.StatusBarNotification?) {
        if (sbn == null || !com.lumera.app.os.NeonOs.active) return
        com.lumera.app.os.OsAppNotices.removed(sbn)
    }
}

/**
 * What plays now, for the music widget: the first app playing, or else the last one paused.
 * It only listens while [start]ed, which the home screen does while it shows.
 *
 * Every widget and card that shows the music holds one of these, and they all share one
 * [NowPlayingHub]: one set of media callbacks on a thread of its own, so a music app telling the
 * TV about its playback many times a second never reaches the main thread, the home screen.
 */
class NowPlaying(context: Context) {
    private val hub = NowPlayingHub.get(context)
    private var holding = false
    val track: StateFlow<Track?> get() = hub.track

    /** Starts listening, or looks again whether the switch was flipped since. */
    fun start() {
        if (!holding) {
            holding = true
            hub.acquire()
        } else {
            hub.retry()
        }
    }

    fun stop() {
        if (!holding) return
        holding = false
        hub.release()
    }

    /** Plays or pauses what is shown, as its own app's play button would. */
    fun toggle() {
        hub.toggle()
    }

    /** Plays or pauses, whatever it does now: two quick presses are then a pause and a play again. */
    fun play(on: Boolean) {
        hub.play(on)
    }

    fun next() {
        hub.next()
    }

    fun previous() {
        hub.previous()
    }

    /** Moves [ms] on (or back, when negative) from where it is now, as far as the app lets it. */
    fun seekBy(ms: Long) {
        hub.seekBy(ms)
    }

    /** Moves it to [ms] into it (Neon Tokyo OS: the Control Center's time line). */
    fun seekTo(ms: Long) {
        hub.seekTo(ms)
    }

    /** One of the app's own buttons ([TrackExtra.action]), as its own remote would press it. */
    fun custom(action: String) {
        hub.custom(action)
    }

    /** Plays the title of the app's queue that has [id] ([QueueEntry.id]). */
    fun skipTo(id: Long) {
        hub.skipTo(id)
    }

    /** Brings the app that plays it to the front, where it shows what plays; false where it can't. */
    fun open(): Boolean = hub.open()

    companion object {
        /** Opens the TV's page for this switch, where the TV has one; false where it has none. */
        fun openSettings(context: Context): Boolean {
            val me = ComponentName(context, NowPlayingListener::class.java)
            val tries = listOfNotNull(
                if (android.os.Build.VERSION.SDK_INT >= 30) android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, me.flattenToString()) else null,
                android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            )
            for (intent in tries) {
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(context.packageManager) == null) continue
                if (runCatching { context.startActivity(intent) }.isSuccess) return true
            }
            return false
        }

        fun allowed(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        /** Turns the listener on without ADB, once WRITE_SECURE_SETTINGS was granted. */
        fun allow(context: Context): Boolean = runCatching {
            val me = ComponentName(context, NowPlayingListener::class.java).flattenToString()
            val resolver = context.contentResolver
            val list = Settings.Secure.getString(resolver, "enabled_notification_listeners").orEmpty()
                .split(':').filter { it.isNotBlank() && !it.equals(me, ignoreCase = true) }
            Settings.Secure.putString(resolver, "enabled_notification_listeners", (list + me).joinToString(":"))
        }.isSuccess
    }
}

/**
 * The one listener behind every [NowPlaying]. Music apps like Spotify report their playback state
 * often and send their cover with every metadata change, a bitmap of a megabyte or more. So the
 * callbacks run on their own thread, what each app last said is kept from the callback itself
 * (asking a controller again is a call across processes that copies the cover every time), the
 * cover is shrunk once per track to the size it is shown at, and a new [Track] goes out only when
 * something you can see changed. A position that only moves on as expected changes nothing.
 */
internal class NowPlayingHub private constructor(private val context: Context) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, NowPlayingListener::class.java)
    private val thread = com.lumera.app.os.OsLane("NowPlaying", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val handler = Handler(thread.looper)
    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track.asStateFlow()

    private var users = 0
    private var listening = false

    /** One app's session and what it last said. */
    private inner class Watched(val controller: MediaController) : MediaController.Callback() {
        var meta: MediaMetadata? = runCatching { controller.metadata }.getOrNull()
        var state: PlaybackState? = runCatching { controller.playbackState }.getOrNull()
        // (asked once and then told: a queue is copied across processes, so never on each report)
        var queue: List<android.media.session.MediaSession.QueueItem>? = runCatching { controller.queue }.getOrNull()

        override fun onQueueChanged(queue: MutableList<android.media.session.MediaSession.QueueItem>?) {
            this.queue = queue
            refresh()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            meta = metadata
            refresh()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            this.state = state
            refresh()
        }

        override fun onSessionDestroyed() {
            meta = null
            state = null
            refresh()
        }
    }

    private var watched: List<Watched> = emptyList()
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { list -> watch(list.orEmpty()) }

    /** The cover last shrunk, and what it was shrunk for. */
    private var artKey: String? = null
    private var artSmall: Bitmap? = null

    /** The controller whose track shows, for the buttons. */
    @Volatile private var current: MediaController? = null

    fun acquire() {
        handler.post {
            users++
            listen()
        }
    }

    fun retry() {
        handler.post { if (users > 0) listen() }
    }

    fun release() {
        handler.post {
            users = (users - 1).coerceAtLeast(0)
            if (users > 0) return@post
            if (listening) runCatching { sessions?.removeOnActiveSessionsChangedListener(changed) }
            listening = false
            watch(emptyList())
            // Nothing shows the music any more: let go of the cover too
            artKey = null
            artSmall = null
            _track.value = null
        }
    }

    private fun listen() {
        if (listening || !NowPlaying.allowed(context)) return
        runCatching {
            sessions?.addOnActiveSessionsChangedListener(changed, component, handler)
            listening = true
            watch(sessions?.getActiveSessions(component).orEmpty())
        }.onFailure { Log.w(TAG, "No media sessions", it) }
    }

    private fun watch(list: List<MediaController>) {
        val old = watched
        // A session still there keeps its callback; only new ones are asked what they play
        val next = list.map { controller ->
            old.firstOrNull { it.controller.sessionToken == controller.sessionToken } ?: Watched(controller).also {
                runCatching { controller.registerCallback(it, handler) }
            }
        }
        old.filter { o -> next.none { it === o } }.forEach { runCatching { it.controller.unregisterCallback(it) } }
        watched = next
        refresh()
    }

    private fun refresh() {
        var pick: Pair<Watched, MediaMetadata>? = null
        var pickPlaying = false
        for (w in watched) {
            val meta = w.meta ?: continue
            if (title(w, meta).isNullOrEmpty()) continue
            val playing = w.state?.state == PlaybackState.STATE_PLAYING
            if (pick == null || (playing && !pickPlaying)) {
                pick = w to meta
                pickPlaying = playing
            }
            if (pickPlaying) break
        }
        if (pick == null) {
            current = null
            guess = null
            told = null
            if (_track.value != null) _track.value = null
            return
        }
        val (w, meta) = pick
        current = w.controller
        val state = w.state
        val title = title(w, meta) ?: return
        val artist = (meta.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))
            ?.trim()?.takeIf { it.isNotEmpty() } ?: if (title(meta).isNullOrEmpty()) ownVideo(w)?.channel?.takeIf { it.isNotBlank() } else null
        val album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim()?.takeIf { it.isNotEmpty() }
        val artUri = (meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI))?.takeIf { it.startsWith("http") }
        val told = Track(
            title, artist, w.controller.packageName, state?.state == PlaybackState.STATE_PLAYING,
            album = album,
            art = art(meta, "${w.controller.packageName}|$title|$artist|$album"),
            artUri = artUri,
            duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L),
            position = state?.position ?: -1L,
            positionAt = state?.lastPositionUpdateTime ?: 0L,
            speed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            actions = state?.actions ?: 0L,
            tag = runCatching { w.controller.tag }.getOrNull(),
            loading = com.lumera.app.os.NeonOs.active && state?.state == PlaybackState.STATE_BUFFERING,
            upNext = w.queue?.let { q ->
                val at = q.indexOfFirst { it.queueId == state?.activeQueueItemId }
                if (at >= 0) q.getOrNull(at + 1)?.description?.title?.toString()?.trim()?.takeIf { it.isNotEmpty() } else null
            },
            extras = if (com.lumera.app.os.NeonOs.active) extrasOf(w.controller.packageName, state) else emptyList(),
            queue = if (!com.lumera.app.os.NeonOs.active) emptyList() else w.queue?.let { q ->
                val at = q.indexOfFirst { it.queueId == state?.activeQueueItemId }
                if (at < 0) emptyList() else q.drop(at + 1).take(12).mapNotNull { item ->
                    val t = item.description?.title?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    QueueEntry(item.queueId, t, item.description?.subtitle?.toString()?.trim()?.takeIf { it.isNotEmpty() }, queueArt(item, t))
                }
            }.orEmpty()
        )
        this.told = told
        // (Neon Tokyo OS: a press just made shows what it will come to until the app says so itself)
        val next = guess?.let { g -> if (g.over(told)) told.also { guess = null } else g.show(told) } ?: told
        val before = _track.value
        if (before != null && same(before, next)) return
        _track.value = next
    }

    /** Neon Tokyo OS: what the last press will come to, while its app is still answering. */
    private var guess: NowGuess? = null
    /** What the app itself last told, whatever shows. */
    private var told: Track? = null
    private val guessOver = Runnable {
        if (guess == null) return@Runnable
        guess = null
        Log.i(TAG, "no answer from the app: as it was")
        refresh()
    }

    /** Shows what a press will come to at once ([make] from what shows now), before the app is asked. */
    private fun expect(make: (Track, Long) -> NowGuess?) {
        if (!com.lumera.app.os.NeonOs.active) return
        val shown = _track.value ?: return
        // (laid over what the app last told: a press on a guess builds on what the first one showed)
        guess = make(shown, android.os.SystemClock.elapsedRealtime())?.after(guess, told ?: shown) ?: return
        handler.removeCallbacks(guessOver)
        handler.postDelayed(guessOver, NowGuess.HOLD_MS)
        refresh()
    }

    /** Whether [next] shows just as [before] does: the same song, playing or not, where it was bound to be. */
    private fun same(before: Track, next: Track): Boolean {
        if (before.copy(position = next.position, positionAt = next.positionAt) != next) return false
        if ((before.position < 0) != (next.position < 0)) return false
        if (next.position < 0) return true
        return kotlin.math.abs(before.positionNow(next.positionAt) - next.position) < POSITION_SLACK_MS
    }

    /** The track's cover at the size it is shown, shrunk once per track rather than on every report. */
    private fun art(meta: MediaMetadata, key: String): Bitmap? {
        val raw = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: return null
        val full = "$key|${raw.width}x${raw.height}"
        if (full == artKey) return artSmall
        val small = runCatching { shrink(raw) }.getOrNull()
        artKey = full
        artSmall = small
        return small
    }

    /** The queue's covers, shrunk once per item: its id to its title and size, and the small picture. */
    private val queueArts = HashMap<Long, Pair<String, Bitmap?>>()

    /** A queue item's own cover as the app hands it, small, the same picture on every report. */
    private fun queueArt(item: android.media.session.MediaSession.QueueItem, title: String): Bitmap? {
        val raw = runCatching { item.description?.iconBitmap }.getOrNull() ?: return null
        val key = "$title|${raw.width}x${raw.height}"
        queueArts[item.queueId]?.let { if (it.first == key) return it.second }
        val side = maxOf(raw.width, raw.height)
        val small = runCatching {
            if (side <= QUEUE_ART_PX) raw else {
                val scale = QUEUE_ART_PX.toFloat() / side
                Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
            }
        }.getOrNull()
        if (queueArts.size > 48) queueArts.clear()
        queueArts[item.queueId] = key to small
        return small
    }

    private fun shrink(raw: Bitmap): Bitmap {
        val side = maxOf(raw.width, raw.height)
        val bitmap = if (side <= ART_PX) raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw else {
            val scale = ART_PX.toFloat() / side
            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
        }
        bitmap.prepareToDraw()
        return bitmap
    }

    /** What the app calls it; the OS's own YouTube also by the name that came after a video a phone sent by its link alone had begun. */
    private fun title(w: Watched, meta: MediaMetadata): String? =
        title(meta)?.takeIf { it.isNotEmpty() } ?: ownVideo(w)?.let { v -> v.title.ifBlank { v.video?.title.orEmpty() } }?.trim()?.takeIf { it.isNotEmpty() }

    private fun ownVideo(w: Watched) =
        if (com.lumera.app.os.NeonOs.active && w.controller.packageName == context.packageName && android.os.Build.VERSION.SDK_INT >= 29 && w.controller.tag.contains("neon-youtube"))
            com.lumera.app.youtube.YtPlayback.state.value else null

    /** The OS's own YouTube learned the name of what it plays. */
    fun named() {
        handler.post { if (listening) refresh() }
    }

    private fun title(meta: MediaMetadata): String? =
        (meta.getString(MediaMetadata.METADATA_KEY_TITLE) ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))?.trim()

    fun toggle() {
        handler.post {
            val controller = current ?: return@post
            // (what shows, where a press is still being answered: two quick presses pause and play again)
            val playing = if (guess != null) _track.value?.playing == true
            else watched.firstOrNull { it.controller === controller }?.state?.state == PlaybackState.STATE_PLAYING
            expect { t, now -> NowGuess.play(t, !playing, now) }
            runCatching {
                if (playing) controller.transportControls.pause() else controller.transportControls.play()
            }
        }
    }

    fun play(on: Boolean) {
        handler.post { runCatching { current?.transportControls?.run { if (on) play() else pause() } } }
    }

    fun next() {
        handler.post {
            expect { t, now -> NowGuess.skip(t, null, now) }
            runCatching { current?.transportControls?.skipToNext() }
        }
    }

    fun custom(action: String) {
        handler.post {
            expect { t, _ -> NowGuess.turn(t, action) }
            runCatching { current?.transportControls?.sendCustomAction(action, null) }
        }
    }

    fun skipTo(id: Long) {
        handler.post {
            expect { t, now -> NowGuess.skip(t, id, now) }
            runCatching { current?.transportControls?.skipToQueueItem(id) }
        }
    }

    /** The icons of the apps' own buttons, read once each (the same picture, so a report that changes nothing changes no track). */
    private val extraIcons = HashMap<String, Bitmap?>()

    /** The app's own buttons, two at most, with their icons from the app's own resources. */
    private fun extrasOf(pkg: String, state: PlaybackState?): List<TrackExtra> =
        state?.customActions.orEmpty().filter { it.action.isNotBlank() && !it.name.isNullOrBlank() }.take(2).map { a ->
            val key = "$pkg:${a.icon}"
            val icon = extraIcons.getOrPut(key) {
                runCatching {
                    val res = context.packageManager.getResourcesForApplication(pkg)
                    androidx.core.content.res.ResourcesCompat.getDrawable(res, a.icon, null)?.let { d ->
                        val px = 72
                        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                        val c = android.graphics.Canvas(b)
                        d.setBounds(0, 0, px, px)
                        d.draw(c)
                        b
                    }
                }.getOrNull()
            }
            val name = a.name.toString().trim()
            TrackExtra(a.action, name, icon, on = TrackExtra.turns(name) && TrackExtra.says(name))
        }

    fun previous() {
        handler.post {
            // (well into a song it starts over; at its start the one before is the app's to tell)
            expect { t, now -> if (t.positionNow(now) > NowGuess.RESTART_MS) NowGuess.seek(t, 0L, now) else null }
            runCatching { current?.transportControls?.skipToPrevious() }
        }
    }

    fun seekBy(ms: Long) {
        handler.post {
            val controller = current ?: return@post
            val state = watched.firstOrNull { it.controller === controller }?.state ?: return@post
            val actions = state.actions
            runCatching {
                if (actions and PlaybackState.ACTION_SEEK_TO != 0L || actions == 0L) {
                    val track = _track.value
                    val now = track?.positionNow() ?: state.position
                    if (now < 0) return@runCatching
                    val end = track?.duration?.takeIf { it > 0 } ?: Long.MAX_VALUE
                    val to = (now + ms).coerceIn(0L, end)
                    expect { t, at -> NowGuess.seek(t, to, at) }
                    controller.transportControls.seekTo(to)
                } else if (ms < 0 && actions and PlaybackState.ACTION_REWIND != 0L) controller.transportControls.rewind()
                else if (ms > 0 && actions and PlaybackState.ACTION_FAST_FORWARD != 0L) controller.transportControls.fastForward()
            }
        }
    }

    fun seekTo(ms: Long) {
        handler.post {
            expect { t, now -> NowGuess.seek(t, ms, now) }
            runCatching { current?.transportControls?.seekTo(ms) }
        }
    }

    /** The app's own way back to what plays (its session's activity), else its launch page. */
    fun open(): Boolean {
        val controller = current ?: return false
        val sent = runCatching { controller.sessionActivity?.send() != null }.getOrDefault(false)
        if (sent) return true
        val pm = context.packageManager
        val launch = pm.getLeanbackLaunchIntentForPackage(controller.packageName) ?: pm.getLaunchIntentForPackage(controller.packageName) ?: return false
        return runCatching { context.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    companion object {
        private const val TAG = "NowPlaying"

        /** The cover's longest side: the panel shows it at 150 dp, 300 pixels on the TV. */
        private const val ART_PX = 320
        private const val QUEUE_ART_PX = 96

        /** How far a reported position may differ from where it was bound to be and change nothing. */
        private const val POSITION_SLACK_MS = 1_500L

        @Volatile private var instance: NowPlayingHub? = null

        fun get(context: Context): NowPlayingHub =
            instance ?: synchronized(this) { instance ?: NowPlayingHub(context.applicationContext).also { instance = it } }
    }
}
