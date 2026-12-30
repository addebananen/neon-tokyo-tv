package com.lumera.app.overlay

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import com.lumera.app.os.prefsOf

/**
 * Neon Tokyo OS: instant replay, as a console keeps what just happened. While a game is in front
 * the screen (and the game's sound, where Android lets it be heard) is encoded all the time into
 * memory, only the last half minute kept; holding Create in the game bar writes that half minute
 * out as a clip, with the box's other videos under Movies/Neon Tokyo, and the Games tab shows it
 * beside the screenshots. Nothing is written unless asked, and nothing at all is recorded outside
 * a game: Home, films and YouTube are never in a clip.
 *
 * Android asks once whether the screen may be recorded (its own dialog, "Start now"), when replay
 * is turned on in the Games tab; the right lasts until the box restarts. Where the box has said
 * yes for good (Android's own app-op for screen recording), it comes back by itself as Home starts.
 */
internal object GameClips {
    private const val TAG = "GameClips"

    /** Where the clips go, with the box's other videos. */
    const val FOLDER = "Movies/Neon Tokyo"

    private const val PREFS = "neon_os_games"
    private const val KEY_SECONDS = "replay_seconds"
    private const val KEY_AUDIO_ASKED = "replay_audio_asked"

    /** How much is kept, unless chosen otherwise. */
    const val DEFAULT_SECONDS = 30

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "game-clips").apply { isDaemon = true } }

    /** Seconds of play kept, 0 with replay off. */
    fun seconds(context: Context): Int = context.prefsOf(PREFS).getInt(KEY_SECONDS, 0)

    fun setSeconds(context: Context, seconds: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_SECONDS, seconds).apply()
        if (seconds <= 0) main.post { letGo(context.applicationContext) }
        touch()
    }

    /** Counts every change of the right or the setting, for the Games tab to read again. */
    private val version = androidx.compose.runtime.mutableIntStateOf(0)
    val changed: Int get() = version.intValue
    private fun touch() { version.intValue++ }

    /** The screen's recording right, held from Android's yes until the box restarts or replay is turned off. */
    @Volatile private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    @Volatile private var replay: Replay? = null
    /** The CI's test: recorded at once, small, whatever is in front. */
    @Volatile private var test = false

    /** Android has said yes: replay can run. */
    val allowed: Boolean get() = projection != null

    /** Recording now (a game in front, replay on). */
    val recording: Boolean get() = replay != null

    /** Asks Android for the screen (its own dialog, once), then keeps the last [seconds] of every game. */
    fun turnOn(context: Context, quiet: Boolean = false, test: Boolean = false) {
        if (!com.lumera.app.os.NeonOs.active || Build.VERSION.SDK_INT < 29) return
        if (seconds(context) <= 0) setSeconds(context, DEFAULT_SECONDS)
        if (projection != null) { if (test) { this.test = true; main.post { start(context) } }; return }
        val ask = Intent(context, ReplayConsentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra(ReplayConsentActivity.QUIET, quiet)
            .putExtra(ReplayConsentActivity.TEST, test)
        runCatching { context.startActivity(ask) }.onFailure { Log.w(TAG, "couldn't ask: ${it.message}") }
    }

    /**
     * As Home comes up: replay on, the right lost to a restart, and Android set to say yes without
     * asking (its app-op, set by the box's owner): taken again quietly, no dialog.
     */
    fun resume(context: Context) {
        if (!com.lumera.app.os.NeonOs.active || Build.VERSION.SDK_INT < 29 || projection != null || asking) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (resumedAt != 0L && now - resumedAt < RESUME_AGAIN_MS) return
        if (seconds(context) <= 0 || !saysYes(context)) return
        resumedAt = now
        Log.i(TAG, "taking the screen again (allowed for good)")
        turnOn(context, quiet = true)
    }

    @Volatile internal var asking = false
    /** When it was last taken again: not twice in ten minutes (a failure never loops Home into the asking activity). */
    @Volatile private var resumedAt = 0L
    private const val RESUME_AGAIN_MS = 10 * 60_000L

    /** Android's own app-op for screen recording is "allow": no dialog will be shown. */
    @androidx.annotation.RequiresApi(29)
    private fun saysYes(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(android.app.AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow("android:project_media", android.os.Process.myUid(), context.packageName) == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    internal fun audioAsked(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUDIO_ASKED, false)
    internal fun setAudioAsked(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUDIO_ASKED, true).apply()

    /** Android said yes ([ReplayService] holds it): record now if a game is in front. */
    internal fun took(context: Context, mp: MediaProjection, test: Boolean) {
        main.post {
            projection?.let { old -> if (old !== mp) runCatching { old.stop() } }
            projection = mp
            this.test = test
            touch()
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { main.post { if (projection === mp) lost(context) } }
            }, main)
            Log.i(TAG, "allowed${if (test) " (test)" else ""}")
            val front = com.lumera.app.os.OsGames.inFront
            // (as light as the game in front needs, as when it came to the front; function critic 14)
            if (test || front != null) start(context, heavy = front != null && heavyGame(context, front))
        }
    }

    /** What is in front changed (a game, or null): replay follows it. */
    fun gameChanged(context: Context, game: String?) {
        main.post {
            // (a heavy game, GameCube/Wii in Dolphin or a 3D console in RetroArch, is kept at 720p
            // 30 so the mirroring never takes the GPU the game needs; a change of weight starts
            // the recording again; function critic 7)
            val heavy = game != null && heavyGame(context, game)
            if (game != null && replay != null && heavy != replayHeavy) stop()
            if (game != null && seconds(context) > 0 && projection != null) start(context, heavy)
            else if (game == null && !test) stop()
        }
    }

    /** Whether [pkg]'s game asks the box's GPU for much: Dolphin's, or a classic one off RetroArch's light consoles. */
    private fun heavyGame(context: Context, pkg: String): Boolean {
        if (pkg == com.lumera.app.os.RetroLibrary.DOLPHIN) return true
        // (the game kept in the box's settings too, so after the OS has started again an N64 game
        // still records light; function critic 8)
        val console = com.lumera.app.os.RetroLibrary.playing(context, pkg)?.console?.short ?: return false
        return !com.lumera.app.os.RetroCommand.rewinds(console)
    }

    /** Whether the recording now is a heavy game's (720p 30). */
    private var replayHeavy = false

    private fun start(context: Context, heavy: Boolean = false) {
        val mp = projection ?: return
        if (replay != null) return
        val metrics = context.resources.displayMetrics
        val screenW = maxOf(metrics.widthPixels, metrics.heightPixels)
        val screenH = minOf(metrics.widthPixels, metrics.heightPixels)
        // A game's clip at 1080p60 (a 4K screen scaled to it); the CI's emulator a small one, its
        // encoder being software
        val (w, h) = if (test) 960 to 540 else if (heavy) 1280 to 720 else if (screenH >= 1080) 1920 to 1080 else (screenW and 1.inv()) to (screenH and 1.inv())
        val fps = if (test || heavy) 30 else 60
        val rate = if (test) 3_000_000 else if (heavy) 6_000_000 else 14_000_000
        replayHeavy = heavy
        val keep = (seconds(context).takeIf { it > 0 } ?: DEFAULT_SECONDS) * 1_000_000L
        // (the screen kept from before at the size this recording takes: a heavy game's is smaller)
        val vd = display?.also { d -> runCatching { d.resize(w, h, metrics.densityDpi) } } ?: runCatching {
            mp.createVirtualDisplay("NeonReplay", w, h, metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, main)
        }.onFailure { Log.w(TAG, "no screen to record: ${it.message}") }.getOrNull() ?: return
        display = vd
        val audio = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        replay = runCatching { Replay(mp, vd, w, h, fps, rate, keep, audio, metrics.densityDpi) }
            .onSuccess { Log.i(TAG, "recording ${w}x$h at $fps${if (it.hasAudio) " with sound" else " without sound"}") }
            .onFailure { Log.w(TAG, "couldn't record: ${it.message}") }
            .getOrNull()
        touch()
    }

    private fun stop() {
        val r = replay ?: return
        replay = null
        r.stop()
        touch()
        Log.i(TAG, "stopped")
    }

    /** The right is gone (Android took it back, the box slept, or replay was turned off). */
    private fun lost(context: Context) {
        stop()
        display?.let { runCatching { it.release() } }
        display = null
        projection = null
        test = false
        touch()
        runCatching { context.stopService(Intent(context, ReplayService::class.java)) }
        Log.i(TAG, "right gone")
    }

    /** Replay turned off: the recording, Android's right and the service holding it all let go. */
    private fun letGo(context: Context) {
        val mp = projection ?: return
        lost(context)
        runCatching { mp.stop() }
    }

    /** Why there's no clip to keep, in words for the banner, or null when one can be. */
    fun whyNot(context: Context): String? = when {
        seconds(context) <= 0 -> "Turn on Instant replay in Games"
        projection == null -> "Instant replay is paused · Games to resume"
        replay == null -> "Nothing recorded yet"
        else -> null
    }

    /**
     * Keeps the last half minute of [game] before [endUs] as a clip; [done] on the main thread with
     * it and its length in seconds.
     */
    fun save(context: Context, game: String, endUs: Long, done: (Uri?, Float) -> Unit) {
        val r = replay ?: return done(null, 0f)
        val video = r.ring.videoFormat
        val sound = r.ring.audioFormat
        val keep = r.keepUs
        worker.execute {
            // (the clip's bytes copied out of the ring at once, into memory of their own outside the
            // Java heap, so the recording goes on while they are written and nothing waits on it)
            val copy = r.ring.copyOut({ it.ptsUs <= endUs }) { n -> offHeapStore(n) }
            val (uri, secs) = try {
                if (copy == null) null to 0f
                else runCatching { write(context, game, copy.first, copy.second.bytes, video, sound, keep) }
                    .onFailure { Log.w(TAG, "clip failed: ${it.javaClass.simpleName} ${it.message}") }
                    .getOrDefault(null to 0f)
            } finally {
                copy?.second?.close()
            }
            Log.i(TAG, if (uri != null) "kept $game ${"%.1f".format(Locale.ROOT, secs)} s" else "nothing kept of $game")
            main.post { done(uri, secs) }
        }
    }

    private fun write(context: Context, game: String, all: List<Sample>, bytes: ByteBuffer, video: MediaFormat?, sound: MediaFormat?, keepUs: Long): Pair<Uri?, Float> {
        if (video == null || Build.VERSION.SDK_INT < 29) return null to 0f
        val newest = all.lastOrNull { it.track == Sample.VIDEO }?.ptsUs ?: return null to 0f
        val from = newest - keepUs
        // From the whole picture nearest the half minute's start: the last one at or before it,
        // unless that lies more than 3 s earlier (an encoder that sends whole pictures seldom made
        // round 51's "30 seconds" clip 64 s long), then the first one after it
        var before = -1
        var after = -1
        for ((i, s) in all.withIndex()) {
            if (s.track != Sample.VIDEO || !s.key) continue
            if (s.ptsUs <= from) before = i else { after = i; break }
        }
        val first = when {
            before >= 0 && (from - all[before].ptsUs <= 3_000_000L || after < 0) -> before
            after >= 0 -> after
            else -> -1
        }
        if (first < 0) return null to 0f
        val clip = all.subList(first, all.size)
        val t0 = clip[0].ptsUs
        val secs = (newest - t0) / 1_000_000f
        if (secs < 1f) return null to 0f
        val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())
        val clean = game.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifBlank { "Game" }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$clean $stamp.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, FOLDER)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null to 0f
        // The clip's length as the file will tell it (its sound can run a little past the last
        // picture, and the last picture lasts a frame): round 35 saw "16 seconds" on the banner over
        // a clip the viewer called 0:17
        var endUs = 0L
        return try {
            resolver.openFileDescriptor(uri, "rw")!!.use { fd ->
                val muxer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val vt = muxer.addTrack(video)
                val withSound = sound != null && clip.any { it.track == Sample.AUDIO && it.ptsUs >= t0 }
                val at = if (withSound) muxer.addTrack(sound!!) else -1
                muxer.start()
                val info = MediaCodec.BufferInfo()
                var lastAudio = -1L
                for (s in clip) {
                    val track = if (s.track == Sample.VIDEO) vt else at
                    if (track < 0 || s.ptsUs < t0) continue
                    if (s.track == Sample.AUDIO) { if (s.ptsUs <= lastAudio) continue; lastAudio = s.ptsUs }
                    // (the muxer reads the buffer from its start, at the offset given, whatever its position)
                    info.set(s.at, s.size, s.ptsUs - t0, if (s.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(track, bytes, info)
                    endUs = maxOf(endUs, s.ptsUs - t0)
                }
                muxer.stop()
                muxer.release()
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            uri to maxOf(secs, (endUs + 33_333L) / 1_000_000f)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    /** The newest clips kept here, newest first, as captures (with their length). */
    fun list(context: Context, max: Int = 12): List<GameCapture.Capture> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching {
            val out = ArrayList<GameCapture.Capture>()
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DURATION),
                "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?",
                arrayOf("$FOLDER%"),
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < max) {
                    val id = c.getLong(0)
                    val name = c.getString(1).orEmpty().substringBeforeLast('.')
                    val game = name.replace(Regex("\\s\\d{4}-\\d{2}-\\d{2} \\d{2}\\.\\d{2}\\.\\d{2}$"), "").ifBlank { "Game" }
                    out += GameCapture.Capture(
                        ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id), game, c.getLong(2) * 1000L,
                        videoMs = c.getLong(3).coerceAtLeast(1L)
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }
}

/** One encoded piece of the replay, a picture or a slice of sound: where its [size] bytes lie in its ring's (or copy's) store. */
internal class Sample(val track: Int, val ptsUs: Long, val key: Boolean, val at: Int, val size: Int) {
    companion object {
        const val VIDEO = 0
        const val AUDIO = 1
    }
}

/** Where a ring keeps its bytes: [close] lets them go (no use of [bytes] after it). */
internal interface RingStore {
    val bytes: ByteBuffer
    fun close()
}

/** In the Java heap: the tests', and a box too old for shared memory. */
internal class HeapStore(size: Int) : RingStore {
    override val bytes: ByteBuffer = ByteBuffer.allocate(size)
    override fun close() = Unit
}

/** Outside the Java heap (shared memory, Android 8.1 on). */
@androidx.annotation.RequiresApi(27)
private class SharedStore(size: Int) : RingStore {
    private val memory = android.os.SharedMemory.create("neon-replay", size)
    override val bytes: ByteBuffer = memory.mapReadWrite()
    override fun close() {
        runCatching { android.os.SharedMemory.unmap(bytes) }
        runCatching { memory.close() }
    }
}

internal fun offHeapStore(size: Int): RingStore =
    if (Build.VERSION.SDK_INT >= 27) runCatching<RingStore> { SharedStore(size) }.getOrElse { HeapStore(size) } else HeapStore(size)

/**
 * The last [keepUs] of encoded play (and a whole picture before it), oldest first, in one store of
 * bytes written round and round: a picture that needs room lets the oldest ones go.
 *
 * (Not a new ByteArray for every picture: a half minute at 14 Mbit/s stood about 55 MB in the
 * Java heap of the process Home, the Control Center and the players share, and 60 new arrays a
 * second for the collector while a game was played, the speed critic, round 9.)
 */
internal class ReplayRing(private val keepUs: Long, private val store: RingStore = HeapStore(4 shl 20)) {
    private val samples = ArrayDeque<Sample>()
    private val cap = store.bytes.capacity()
    // (where the next sample goes)
    private var head = 0
    private var closed = false
    @Volatile var videoFormat: MediaFormat? = null
    @Volatile var audioFormat: MediaFormat? = null
    /** Samples too big for the whole store (none at the sizes chosen). */
    @Volatile var tooBig = 0
        private set

    /** Keeps [src]'s remaining bytes (they are copied; [src] is read to its limit). */
    @Synchronized fun add(track: Int, src: ByteBuffer, ptsUs: Long, key: Boolean) {
        if (closed) return
        val n = src.remaining()
        if (n <= 0) return
        if (n > cap) { tooBig++; return }
        var at = head
        if (at + n > cap) {
            // (the end's room is skipped: what still lies there is the oldest of all, let go first)
            while (samples.isNotEmpty() && samples.first().at >= head) samples.removeFirst()
            at = 0
        }
        while (samples.isNotEmpty() && samples.first().let { it.at < at + n && it.at + it.size > at }) samples.removeFirst()
        val dst = store.bytes.duplicate()
        dst.clear()
        dst.position(at)
        dst.put(src)
        head = at + n
        samples.addLast(Sample(track, ptsUs, key, at, n))
        if (track == Sample.VIDEO && key) trim(ptsUs)
    }

    /** All before the last whole picture at or before the window's start goes (sound with it). */
    private fun trim(newest: Long) {
        val cutoff = newest - keepUs - 1_000_000L
        var keepFrom = 0
        for ((i, x) in samples.withIndex()) {
            if (x.ptsUs > cutoff) break
            if (x.track == Sample.VIDEO && x.key) keepFrom = i
        }
        repeat(keepFrom) { samples.removeFirst() }
    }

    /** What is kept now (where each lies in this ring's store: for looking at, not reading). */
    @Synchronized fun snapshot(): List<Sample> = samples.toList()

    /**
     * The samples [keep] chooses, their bytes copied one after another into a store of their own
     * from [make], and where each lies in it; null when there is none. The caller closes the store.
     */
    @Synchronized fun copyOut(keep: (Sample) -> Boolean, make: (Int) -> RingStore): Pair<List<Sample>, RingStore>? {
        if (closed) return null
        val chosen = samples.filter(keep)
        val total = chosen.sumOf { it.size.toLong() }
        if (total <= 0L || total > Int.MAX_VALUE) return null
        val out = make(total.toInt())
        val dst = out.bytes.duplicate().apply { clear() }
        val src = store.bytes.duplicate()
        val moved = chosen.map { x ->
            val at = dst.position()
            src.clear()
            src.position(x.at)
            src.limit(x.at + x.size)
            dst.put(src)
            Sample(x.track, x.ptsUs, x.key, at, x.size)
        }
        return moved to out
    }

    /** Reads one kept sample's bytes (the tests'). */
    @Synchronized fun bytesOf(x: Sample): ByteArray {
        val src = store.bytes.duplicate()
        src.clear()
        src.position(x.at)
        src.limit(x.at + x.size)
        return ByteArray(x.size).also { src.get(it) }
    }

    @Synchronized fun clear() {
        samples.clear()
        head = 0
    }

    /** Lets the store go; nothing is kept or read after. */
    @Synchronized fun release() {
        samples.clear()
        closed = true
        store.close()
    }
}

/**
 * The recording itself: the screen mirrored into a hardware H.264 encoder, the game's sound into
 * AAC, both into a [ReplayRing]. Stopped, the mirror's surface is let go so nothing is drawn for it.
 */
private class Replay(
    projection: MediaProjection,
    private val display: VirtualDisplay,
    width: Int,
    height: Int,
    fps: Int,
    bitRate: Int,
    val keepUs: Long,
    audio: Boolean,
    dpi: Int
) {
    // (room for the window and 4 s more at the bit rate, sound included, and some for pictures
    // that come out bigger than the rate: only what is written is ever in memory)
    val ring = ReplayRing(
        keepUs,
        offHeapStore(((bitRate / 8L + 20_000L) * (keepUs / 1_000_000L + 4L) * 115L / 100L).coerceIn(4L shl 20, 512L shl 20).toInt())
    )
    private val thread = com.lumera.app.os.OsLane("replay-video").apply { start() }
    private val handler = Handler(thread.looper)
    private val video: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    @Volatile private var running = true
    @Volatile private var lastKeyAt = android.os.SystemClock.elapsedRealtime()
    private var sound: Thread? = null
    var hasAudio = false
        private set

    init {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            // A still screen (a pause menu) still sends its picture now and then, so the clip's
            // time runs on and a whole picture comes every second
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
        }
        video.setCallback(object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = Unit
            override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                runCatching {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val buf = codec.getOutputBuffer(index) ?: return@runCatching
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        if (key) lastKeyAt = android.os.SystemClock.elapsedRealtime()
                        ring.add(Sample.VIDEO, buf, info.presentationTimeUs, key)
                    }
                }
                runCatching { codec.releaseOutputBuffer(index, false) }
            }
            override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) { ring.videoFormat = format }
            override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) { Log.w("GameClips", "video encoder: ${e.diagnosticInfo}") }
        }, handler)
        video.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = video.createInputSurface()
        video.start()
        // Some encoders send whole pictures far less often than asked (round 51: a "30 seconds"
        // clip came out 64 s long, cut from the last one before the half minute): one is asked
        // for whenever the last is more than 1.5 s old
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (!running) return
                if (android.os.SystemClock.elapsedRealtime() - lastKeyAt > 1_500L) runCatching {
                    video.setParameters(android.os.Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
                }
                handler.postDelayed(this, 1_000L)
            }
        }, 1_000L)
        runCatching { display.resize(width, height, dpi) }
        display.surface = surface
        if (audio && Build.VERSION.SDK_INT >= 29) runCatching { startSound(projection) }
            .onFailure { Log.i("GameClips", "no sound: ${it.message}") }
    }

    @android.annotation.SuppressLint("MissingPermission")
    @androidx.annotation.RequiresApi(29)
    private fun startSound(projection: MediaProjection) {
        val rate = 48_000
        val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord.Builder()
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build())
            .setBufferSizeInBytes(maxOf(min * 2, 16_384))
            .setAudioPlaybackCaptureConfig(capture)
            .build()
        if (record.state != AudioRecord.STATE_INITIALIZED) { record.release(); error("sound not available") }
        val aac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        aac.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        aac.start()
        record.startRecording()
        hasAudio = true
        sound = Thread({
            val pcm = ByteArray(4_096)
            val info = MediaCodec.BufferInfo()
            var startUs = System.nanoTime() / 1_000L
            var frames = 0L
            var last = -1L
            try {
                while (running) {
                    val n = record.read(pcm, 0, pcm.size)
                    // (a dead recorder says so at once, every time: the thread went round and round
                    // on a core for the rest of the game: the speed critic, round 15)
                    if (n < 0) error("the recorder answered $n")
                    if (n == 0) { Thread.sleep(5); continue }
                    val count = n / 4
                    // Timed as the pictures are (the same clock), set right again if the sound
                    // drifted or paused by more than a tenth of a second
                    val nowUs = System.nanoTime() / 1_000L - count * 1_000_000L / rate
                    var pts = startUs + frames * 1_000_000L / rate
                    if (kotlin.math.abs(nowUs - pts) > 100_000L) { startUs = nowUs - frames * 1_000_000L / rate; pts = nowUs }
                    if (pts <= last) pts = last + 1
                    last = pts
                    frames += count
                    val i = aac.dequeueInputBuffer(10_000L)
                    if (i >= 0) {
                        val b = aac.getInputBuffer(i)!!
                        b.clear()
                        val len = minOf(n, b.remaining())
                        b.put(pcm, 0, len)
                        aac.queueInputBuffer(i, 0, len, pts, 0)
                    }
                    while (true) {
                        val o = aac.dequeueOutputBuffer(info, 0L)
                        if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { ring.audioFormat = aac.outputFormat; continue }
                        if (o < 0) break
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val buf = aac.getOutputBuffer(o)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            ring.add(Sample.AUDIO, buf, info.presentationTimeUs, true)
                        }
                        aac.releaseOutputBuffer(o, false)
                    }
                }
            } catch (e: Throwable) {
                Log.w("GameClips", "sound stopped: ${e.message}")
            } finally {
                runCatching { record.stop() }
                runCatching { record.release() }
                runCatching { aac.stop() }
                runCatching { aac.release() }
            }
        }, "replay-sound").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        runCatching { display.surface = null }
        handler.post {
            runCatching { video.stop() }
            runCatching { video.release() }
            thread.quitSafely()
            // (after the encoder's last picture: the ring's memory let go)
            ring.release()
        }
    }
}

/**
 * Asks Android for the screen: the sound first (once, never again if refused), then its own
 * "Start now". See-through, so Home stays behind the dialogs; gone as soon as they are.
 */
class ReplayConsentActivity : Activity() {
    private var test = false

    private val giveUp = Runnable {
        if (isFinishing) return@Runnable
        Log.w("GameClips", "no answer about the screen in ${QUIET_WAIT_MS / 1000} s: let go")
        runCatching { finishActivity(ASK_SCREEN) }
        done()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        test = intent.getBooleanExtra(TEST, false)
        GameClips.asking = true
        val quiet = intent.getBooleanExtra(QUIET, false)
        // Taken again quietly as Home comes up, Android answers at once with no dialog. If it never
        // does (its own screen stalled, the process restarted under it), this see-through screen
        // must not stay over Home: it held Home's task, and Home could no longer be brought up
        // (CI run 51086516976). A dialog someone is reading has no such limit.
        if (quiet) window.decorView.postDelayed(giveUp, QUIET_WAIT_MS)
        if (!quiet && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED && !GameClips.audioAsked(this)) {
            GameClips.setAudioAsked(this)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), ASK_SOUND)
        } else {
            askScreen()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == ASK_SOUND) askScreen()
    }

    private fun askScreen() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), ASK_SCREEN)
        }.onFailure { done() }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ASK_SCREEN) return
        if (resultCode == RESULT_OK && data != null) {
            val start = Intent(this, ReplayService::class.java)
                .putExtra(ReplayService.CODE, resultCode)
                .putExtra(ReplayService.DATA, data)
                .putExtra(ReplayService.TEST, test)
            runCatching { startForegroundService(start) }.onFailure { Log.w("GameClips", "service: ${it.message}") }
        } else {
            Log.i("GameClips", "not allowed")
        }
        done()
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(giveUp)
        super.onDestroy()
    }

    private fun done() {
        GameClips.asking = false
        window.decorView.removeCallbacks(giveUp)
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val QUIET = "quiet"
        const val TEST = "test"
        private const val QUIET_WAIT_MS = 20_000L
        private const val ASK_SOUND = 1
        private const val ASK_SCREEN = 2
    }
}

/** Holds Android's right to the screen in the foreground, as Android asks of anything recording it. */
class ReplayService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(NotificationChannel(CHANNEL, "Instant replay", NotificationManager.IMPORTANCE_MIN))
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("Instant replay")
            .setContentText("Keeping the last moments of each game")
            .setOngoing(true)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            else startForeground(ID, note)
        }.onFailure { Log.w("GameClips", "foreground: ${it.message}"); stopSelf(); return START_NOT_STICKY }
        val code = intent?.getIntExtra(CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(DATA)
        val mp = data?.let { runCatching { getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, it) }.getOrNull() }
        if (mp == null) {
            Log.w("GameClips", "no projection")
            stopSelf()
            return START_NOT_STICKY
        }
        GameClips.took(applicationContext, mp, intent?.getBooleanExtra(TEST, false) == true)
        return START_NOT_STICKY
    }

    companion object {
        const val CODE = "code"
        const val DATA = "data"
        const val TEST = "test"
        private const val CHANNEL = "replay"
        private const val ID = 4107
    }
}
