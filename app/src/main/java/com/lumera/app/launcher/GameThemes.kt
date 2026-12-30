package com.lumera.app.launcher

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.lumera.app.os.GameThemeMatch
import com.lumera.app.youtube.YtAhead
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtMusicApi
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sqrt

/**
 * Neon Tokyo OS: every game's own main theme, for its channel ([GameChannel]). The OS ships no
 * music: the theme is looked for by the game's name with the box's own YouTube part, on YouTube
 * Music's songs and YouTube's videos at once, and played only where [GameThemeMatch] is sure of it.
 * What was found is remembered, so it is asked once a game; the owner can choose another of what
 * was found, or none, and that stands. The sound is kept on the box after its first play (the
 * least used let go first), so it starts with the game's picture the next time.
 *
 * Nothing is written to the owner's YouTube history: the streams are asked for, never reported.
 */
internal object GameThemes {
    private const val TAG = "GameThemes"
    private const val PREFS = "neon_game_themes"
    private const val ON = "on"
    private const val KEPT_BYTES = 320L * 1024 * 1024
    private const val PART = 1024L * 1024
    /** A game nothing was found for is asked again after two days; a find, after ninety. */
    private const val NONE_MS = 2 * 86_400_000L
    private const val FOUND_MS = 90 * 86_400_000L

    class Theme(val id: String, val title: String, val by: String, val ms: Long)

    /** What is known of a game's theme: the one that plays ([now], null: none), and what else was found. */
    class Found(
        val now: Theme?, val others: List<Theme>, /** the owner chose it (or chose silence) */ val chosen: Boolean, val at: Long,
        /** How many of [others], from the first, are surely the theme too: played should the first not. */
        val sure: Int = 0
    )

    /** Where a theme's sound is read: a file on the box, or YouTube's address and who it was made for. */
    class Sound(val uri: Uri, val agent: String?, /** how much of its strength is played, so one theme is as loud as the next */ val gain: Float = 1f)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val asking = ConcurrentHashMap<String, Deferred<Found?>>()
    private val sounding = ConcurrentHashMap<String, Deferred<Sound?>>()
    private val lanes = Semaphore(2)
    /** Sounds YouTube wouldn't give, and until when they are left alone. */
    private val refused = ConcurrentHashMap<String, Long>()
    private val reading = ConcurrentHashMap<String, Deferred<Boolean>>()
    private val http by lazy {
        com.lumera.app.os.OsNet.builder().connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS).readTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** How loud YouTube says a sound is, kept beside it: a quiet old recording and a loud remaster play alike. */
    private fun gain(context: Context, id: String): Float = prefs(context).getFloat("g:$id", 1f)

    fun on(context: Context): Boolean = prefs(context).getBoolean(ON, true)
    fun turn(context: Context, to: Boolean) = prefs(context).edit().putBoolean(ON, to).apply()

    private fun keyOf(title: String, console: String?) = "t:" + GameThemeMatch.keyOf(title) + "|" + console.orEmpty()

    private fun JSONObject.theme() = Theme(getString("i"), optString("t"), optString("b"), optLong("m"))
    private fun Theme.json() = JSONObject().put("i", id).put("t", title).put("b", by).put("m", ms)

    /** What is known already, at once; null: never asked, or too long ago. */
    fun known(context: Context, title: String, console: String?): Found? = runCatching {
        val o = JSONObject(prefs(context).getString(keyOf(title, console), null) ?: return null)
        val others = o.optJSONArray("o") ?: JSONArray()
        val f = Found(o.optJSONObject("n")?.theme(), (0 until others.length()).map { others.getJSONObject(it).theme() }, o.optBoolean("c"), o.optLong("at"), o.optInt("s"))
        val age = System.currentTimeMillis() - f.at
        // (a sound that is on the box is played for as long as it is there, with or without a network)
        f.takeIf { it.chosen || age in 0..(if (it.now == null) NONE_MS else FOUND_MS) || it.now?.let { t -> here(context, t.id) } == true }
    }.getOrNull()

    private fun keep(context: Context, title: String, console: String?, f: Found) {
        val o = JSONObject().put("c", f.chosen).put("at", f.at).put("s", f.sure).put("o", JSONArray().apply { f.others.forEach { put(it.json()) } })
        f.now?.let { o.put("n", it.json()) }
        prefs(context).edit().putString(keyOf(title, console), o.toString()).apply()
    }

    /** The owner's own choice for a game: one of what was found, or none. */
    fun choose(context: Context, title: String, console: String?, theme: Theme?): Found {
        val was = known(context, title, console)
        val f = Found(theme, was?.others.orEmpty().ifEmpty { listOfNotNull(theme) }, chosen = true, at = System.currentTimeMillis(), sure = was?.sure ?: 0)
        keep(context, title, console, f)
        Log.i(TAG, "\"$title\": the owner chose ${theme?.title ?: "none"}")
        return f
    }

    /** What was found or chosen for a game let go of: asked for anew the next time. */
    fun forget(context: Context, title: String, console: String?) = prefs(context).edit().remove(keyOf(title, console)).apply()

    /**
     * The theme of [title]: what is known, else asked for (one ask at a time a game, shared by who
     * waits for it). Null: YouTube didn't answer, which is not kept.
     */
    suspend fun find(context: Context, title: String, console: String?): Found? {
        known(context, title, console)?.let { return it }
        val app = context.applicationContext
        val key = keyOf(title, console)
        // (two games asked for at once at the most, however fast somebody goes through them)
        val job = once(asking, key) { runCatching { lanes.withPermit { ask(app, title, console) } }.onFailure { Log.w(TAG, "\"$title\": ${it.message}") }.getOrNull() }
        return job.await()
    }

    /** One job a [key] at a time, however many ask for it at once (the tab's card and its channel). */
    private fun <T> once(jobs: ConcurrentHashMap<String, Deferred<T>>, key: String, work: suspend CoroutineScope.() -> T): Deferred<T> {
        jobs[key]?.let { return it }
        val mine = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY, block = work)
        val first = jobs.putIfAbsent(key, mine)
        if (first != null) { mine.cancel(); return first }
        // (gone as it ends, whoever still waits: an old answer was given to the next that asked)
        mine.invokeOnCompletion { jobs.remove(key, mine) }
        mine.start()
        return mine
    }

    private suspend fun ask(context: Context, title: String, console: String?): Found? {
        val t0 = android.os.SystemClock.elapsedRealtime()
        YtEngine.init(context, warm = false)
        val hits = ArrayList<GameThemeMatch.Hit>()
        var answered = false
        var whole = true
        var best: GameThemeMatch.Picked? = null
        for (q in GameThemeMatch.asks(title, console)) {
            coroutineScope {
                val songs = async { withTimeoutOrNull(9_000L) { runCatching { YtMusicApi.searchKind(q, -1) }.getOrNull() } }
                val videos = async { withTimeoutOrNull(9_000L) { runCatching { YtEngine.searchQuietly(q) }.getOrNull() } }
                val v = videos.await()
                val s = songs.await()
                if (v != null || s != null) answered = true
                if (v == null || s == null) whole = false
                v.orEmpty().flatMap { it.items }.take(20).forEach { hits += hit(it, song = false) }
                s.orEmpty().flatMap { it.items }.take(12).forEach { hits += hit(it, song = true) }
            }
            best = GameThemeMatch.pick(title, console, hits)
            // (a theme by its own name, or plainly the main theme: no need to ask further)
            if (best != null && best!!.first && best!!.score >= GameThemeMatch.SURE + 1.6f) break
        }
        if (!answered) { Log.w(TAG, "\"$title\": no answer from YouTube"); return null }
        val all = GameThemeMatch.ranked(title, console, hits)
        // (to choose among: those that are surely it, one of a kind; where none is, the nearest few)
        val sure = all.filter { it.score >= GameThemeMatch.SURE }
        val offered = sure.distinctBy { GameThemeMatch.shown(it.hit.title, title).lowercase().removeSuffix(" theme") to it.hit.ms / 60_000 }.take(4)
            .ifEmpty { all.filter { it.score >= GameThemeMatch.SURE - 2f }.take(3) }
        fun theme(p: GameThemeMatch.Picked) = Theme(p.hit.id, p.hit.title, p.hit.by, p.hit.ms)
        val f = Found(best?.let(::theme), offered.map(::theme), chosen = false, at = System.currentTimeMillis(), sure = if (sure.isEmpty()) 0 else offered.size)
        // (the CI reads what else there was, to judge the choice)
        if (com.lumera.app.os.OsGames.demo) all.take(6).forEach { p -> Log.i(TAG, "    ${"%.1f".format(java.util.Locale.US, p.score)} ${if (p.hit.song) "song" else "video"} ${p.hit.title} / ${p.hit.by} / ${p.hit.line.take(60)}") }
        // (the owner chose while it was looked for: that stands. And "none" is only kept when both of
        // YouTube's searches answered, not for two days after one that timed out)
        known(context, title, console)?.takeIf { it.chosen }?.let { return it }
        if (best != null || whole) keep(context, title, console, f)
        Log.i(TAG, "\"$title\" (${console ?: "PC"}): ${best?.let { "%.1f ".format(java.util.Locale.US, it.score) + it.hit.title + " / " + it.hit.by + " " + it.hit.ms / 1000 + " s" } ?: "none sure of ${hits.size}, nearest ${all.firstOrNull()?.let { "%.1f ".format(java.util.Locale.US, it.score) + it.hit.title } ?: "-"}"} in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
        return f
    }

    private fun hit(v: YtVideo, song: Boolean) =
        if (!v.playable || v.isLive || v.isShorts) GameThemeMatch.Hit(v.id, "", "", "", 1L, song)
        else GameThemeMatch.Hit(v.id, v.title, v.channel, v.subtitle, v.durationMs, song)

    private fun file(context: Context, id: String) = File(File(context.filesDir, "game_themes"), "$id.sound")

    /** Whether [id]'s sound is on the box: it starts with the picture. */
    fun here(context: Context, id: String): Boolean = file(context, id).exists()

    /** [theme]'s sound: from the box, else YouTube's address for it (kept on the box behind). */
    suspend fun sound(context: Context, theme: Theme): Sound? {
        // (one ask a sound at a time: the card in focus and its channel wait for the same one)
        val app = context.applicationContext
        return once(sounding, theme.id) { runCatching { soundOf(app, theme) }.onFailure { if (it is CancellationException) throw it; Log.w(TAG, "${theme.id}: ${it.message}") }.getOrNull() }.await()
    }

    private suspend fun soundOf(context: Context, theme: Theme): Sound? = withContext(Dispatchers.IO) {
        val f = file(context, theme.id)
        if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return@withContext Sound(Uri.fromFile(f), null, gain(context, theme.id)) }
        YtEngine.init(context, warm = false)
        // (the CI: YouTube gives its machines no streams, so a sound of its own stands in there)
        if (com.lumera.app.os.OsGames.demo) File("/data/local/tmp/theme.m4a").takeIf { it.canRead() }?.let { return@withContext Sound(Uri.fromFile(it), null) }
        val formats = withTimeoutOrNull(15_000L) { runCatching { YtEngine.formats(theme.id) }.onFailure { if (it is CancellationException) throw it; Log.w(TAG, "${theme.id}: ${it.javaClass.simpleName} ${it.message?.take(120)}") }.getOrNull() }
        if (formats == null) { refused[theme.id] = System.currentTimeMillis() + 3_600_000L; return@withContext null }
        // (AAC first: every box decodes it in a moment, and a file of it is read from anywhere)
        val s = YtAhead.soundOf(formats, "140") ?: return@withContext null
        val agent = formats.clientInfo?.userAgent?.takeIf { it.isNotBlank() } ?: "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"
        val level = runCatching { formats.volumeLevel }.getOrDefault(0.5f)
        // (a loud one down, a quiet one up as far as there is room over [GameThemePlayer]'s own strength)
        val gain = com.lumera.app.youtube.YtAv.volumeOf(level) * Math.pow(10.0, com.lumera.app.youtube.YtAv.raiseDbOf(level) / 20.0).toFloat().coerceAtMost(1.7f)
        prefs(context).edit().putFloat("g:${theme.id}", gain).apply()
        read(context, theme.id, s, agent)
        Sound(Uri.parse(s.url), agent, gain)
    }

    /** Reads a theme's sound whole to the box, behind. */
    private fun read(context: Context, id: String, s: YtAhead.Sound, agent: String): Deferred<Boolean> {
        val app = context.applicationContext
        return once(reading, id) {
            val to = file(app, id)
            val part = File(to.path + ".part")
            val ok = runCatching {
                to.parentFile?.mkdirs()
                part.outputStream().use { out ->
                    var at = 0L
                    // (a megabyte at a time: YouTube sends a whole file asked for at once slowly)
                    while (s.bytes <= 0L || at < s.bytes) {
                        ensureActive()
                        val end = if (s.bytes > 0L) minOf(at + PART, s.bytes) - 1 else at + PART - 1
                        val n = http.newCall(Request.Builder().url(s.url).header("User-Agent", agent).header("Range", "bytes=$at-$end").build()).execute().use { r ->
                            if (r.code == 416) return@use 0L
                            check(r.isSuccessful) { "HTTP ${r.code}" }
                            val body = r.body ?: error("no body")
                            body.byteStream().copyTo(out)
                        }
                        at += n
                        if (n <= 0L || (s.bytes <= 0L && n < PART)) break
                    }
                    check(at > 0L && (s.bytes <= 0L || at >= s.bytes)) { "$at of ${s.bytes}" }
                }
                check(part.renameTo(to)) { "not renamed" }
            }.onFailure { part.delete(); if (it is CancellationException) throw it; Log.i(TAG, "$id not kept: ${it.message}") }.isSuccess
            if (ok) { Log.i(TAG, "$id kept, ${to.length() / 1024} kB"); tidy(app) }
            ok
        }
    }

    private fun tidy(context: Context) {
        val all = File(context.filesDir, "game_themes").listFiles().orEmpty().filter { it.name.endsWith(".sound") }.sortedByDescending { it.lastModified() }
        var sum = 0L
        all.forEach { f -> sum += f.length(); if (sum > KEPT_BYTES) f.delete() }
    }

    /**
     * A game the focus rests on: its theme found and its sound brought to the box behind, so its
     * channel opens with the music there. Quiet about everything that goes wrong.
     */
    suspend fun ahead(context: Context, title: String, console: String?) {
        if (!on(context) || !com.lumera.app.os.NeonOs.box) return
        val theme = find(context, title, console)?.now ?: return
        if (!here(context, theme.id) && (refused[theme.id] ?: 0L) < System.currentTimeMillis()) runCatching { sound(context, theme) }.onFailure { if (it is CancellationException) throw it }
    }

    /**
     * The themes of [games] (title, console), one at a time and unhurried, kept on the box: the
     * first press on a game has its music there too, with nothing asked of the network.
     */
    suspend fun library(context: Context, games: List<Pair<String, String?>>) {
        if (!on(context) || !com.lumera.app.os.NeonOs.box) return
        var new = 0
        for ((title, console) in games) {
            val was = known(context, title, console)
            if (was != null && (was.now == null || here(context, was.now.id) || (refused[was.now.id] ?: 0L) > System.currentTimeMillis())) continue
            ahead(context, title, console)
            known(context, title, console)?.now?.id?.let { id -> reading[id]?.let { job -> runCatching { job.await() }.onFailure { if (it is CancellationException) throw it } } }
            new++
            delay(1500)
        }
        if (new > 0) Log.i(TAG, "the library's themes: $new looked for")
    }

    /** The owner's own music is playing (Spotify, YouTube Music): it goes on, and the theme stays quiet. */
    fun othersPlay(context: Context): Boolean =
        runCatching { context.applicationContext.getSystemService(AudioManager::class.java)?.isMusicActive == true }.getOrDefault(false)

    /** The CI: what is found for each of [games] ("Title@Console;Title"), in the log. */
    fun probe(context: Context, games: String) {
        val app = context.applicationContext
        scope.async {
            var found = 0
            val list = games.split(';').map { it.trim() }.filter { it.isNotEmpty() }
            for (g in list) if (find(app, g.substringBefore('@'), g.substringAfter('@', "").ifEmpty { null })?.now != null) found++
            Log.i(TAG, "probe done: $found of ${list.size}")
        }
    }
}

/**
 * Plays one theme, round and round, low enough for a room, for as long as a channel is open: it
 * fades in as it comes and out as it goes. [level] is how strong the sound is right now (0..1),
 * for the light that moves with it. Main thread only.
 */
@OptIn(UnstableApi::class)
internal class GameThemePlayer(
    private val context: Context,
    /** The channel's own: what is under way ends with it. */
    private val scope: CoroutineScope,
    /** Waited for before a player is made (the way in is drawn first: making one holds the main thread a moment). */
    private val ready: suspend () -> Unit
) {
    enum class Now { Quiet, Looking, Playing, None, Off, Yours, Failed }

    var now by mutableStateOf(Now.Quiet)
        private set
    var theme by mutableStateOf<GameThemes.Theme?>(null)
        private set
    /** What is heard, by its own name ("Overworld"), and who made it where that is known. */
    var name by mutableStateOf<String?>(null)
        private set
    var maker by mutableStateOf<String?>(null)
        private set
    private var player: ExoPlayer? = null
    /** The one thing it does now: looking for a theme and playing it, or going quiet. */
    private var job: Job? = null
    /** Nothing is heard while this holds: the game starts, or another app is in front. */
    private var held = false
    private var loops = 0
    private var ear = Ear()
    /** The strength this theme is played at. */
    private var loud = LOUD

    /** The level of what is heard now: the sound's own, read where the player is in it. */
    fun level(): Float {
        val p = player ?: return 0f
        if (!p.isPlaying) return 0f
        return ear.at(p.currentPosition + loops * p.duration.coerceAtLeast(0L)) * p.volume / loud
    }

    /** Another game's theme, the one before it faded out; [after] ms are waited first (a game only passed asks nothing). */
    fun show(title: String, console: String?, yours: Boolean, after: Long = 0): Job = instead {
        if (now == Now.Playing) quiet(200) else player?.stop()
        name = null; maker = null; theme = null
        now = Now.Looking
        delay(after)
        open(title, console, yours)
    }

    /** The owner's choice for [title], heard at once; null: silence. */
    fun choose(t: GameThemes.Theme?, title: String): Job = instead {
        if (now == Now.Playing) quiet(160) else player?.stop()
        if (t != null) play(t, title) else { name = null; maker = null; theme = null; now = Now.Off }
    }

    /** Quiet from now on: nothing that was under way is heard later. */
    fun hush(ms: Int, to: Now = Now.Quiet): Job { held = true; return instead { quiet(ms, to) } }

    /** Heard again, after [hush]. */
    fun again() { held = false }

    private fun instead(work: suspend () -> Unit): Job {
        job?.cancel()
        return scope.launch { work() }.also { job = it }
    }

    /** Finds and plays the theme of [title]; returns once it plays, or it is known that none will. */
    private suspend fun open(title: String, console: String?, yours: Boolean = false) {
        player?.stop()
        theme = null
        name = null
        maker = null
        if (!GameThemes.on(context)) { now = Now.Off; return }
        if (yours) { now = Now.Yours; Log.i("GameThemes", "the owner's own music plays on"); return }
        now = Now.Looking
        val found = GameThemes.find(context, title, console)
        val t = found?.now
        if (t == null) { now = if (found == null) Now.Failed else Now.None; return }
        // (one that YouTube no longer plays: the next that is surely the theme)
        val next = if (found.chosen) emptyList() else found.others.take(found.sure).filter { it.id != t.id }.take(2)
        for (x in listOf(t) + next) if (play(x, title)) return
    }

    /** Plays [t], a theme of the game [title], from its start; false: it wouldn't. */
    private suspend fun play(t: GameThemes.Theme, title: String): Boolean {
        theme = t
        name = GameThemeMatch.shown(t.title, title)
        maker = t.by.removeSuffix(" - Topic").takeIf { GameThemeMatch.maker(it) }
        now = Now.Looking
        val t0 = android.os.SystemClock.elapsedRealtime()
        val s = runCatching { GameThemes.sound(context, t) }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        if (s == null) { now = Now.Failed; return false }
        // (one made while the focus rested is there already: the music comes with the picture)
        if (player == null && spare == null) ready()
        val p = player ?: take().also { player = it }
        loud = LOUD * s.gain
        p.volume = 0f
        loops = 0
        ear.restart()
        val from = if (s.agent == null) DefaultDataSource.Factory(context) else OkHttpDataSource.Factory(com.lumera.app.os.OsNet.builder().build()).setUserAgent(s.agent)
        p.setMediaSource(ProgressiveMediaSource.Factory(from).createMediaSource(MediaItem.fromUri(s.uri)))
        p.prepare()
        p.playWhenReady = !held
        // (twelve seconds of its own to begin; time under another app doesn't count)
        var waited = 0
        while (!p.isPlaying && p.playerError == null && waited < 12_000) { delay(16); if (!held) waited += 16 }
        val heard = p.isPlaying
        if (!heard) { now = Now.Failed; Log.w("GameThemes", "${t.id} didn't play: ${p.playerError?.errorCodeName ?: "no sound in time"}"); p.stop(); return false }
        now = Now.Playing
        Log.i("GameThemes", "playing ${t.title} (${if (s.agent == null) "from the box" else "from YouTube"}) after ${android.os.SystemClock.elapsedRealtime() - t0} ms")
        fade(loud, 900)
        return true
    }

    private suspend fun fade(to: Float, ms: Int) {
        val p = player ?: return
        val from = p.volume
        val t0 = android.os.SystemClock.uptimeMillis()
        while (true) {
            val f = ((android.os.SystemClock.uptimeMillis() - t0) / ms.toFloat()).coerceIn(0f, 1f)
            p.volume = from + (to - from) * f
            if (f >= 1f) break
            delay(16)
        }
    }

    private suspend fun quiet(ms: Int, to: Now = Now.Quiet) {
        fade(0f, ms)
        player?.stop()
        now = to
        if (to != Now.Quiet) theme = null
    }

    fun pause() { held = true; player?.playWhenReady = false }
    fun goOn() { held = false; if (now == Now.Playing || now == Now.Looking) player?.playWhenReady = true }

    /** Ends it. [keep]: the player stays ready a while for the next channel; false: the game has the memory. */
    fun release(keep: Boolean = false) {
        job?.cancel()
        inUse = false
        now = Now.Quiet
        val p = player
        player = null
        if (p == null) { if (!keep) letGo(); return }
        p.removeListener(eye)
        if (keep && spare == null) {
            p.stop()
            p.clearMediaItems()
            spare = Kit(p, ear)
            later()
        } else p.release()
        if (!keep) letGo()
    }

    init { inUse = true }

    private val eye = object : Player.Listener {
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) loops++
        }
        override fun onPlayerError(error: PlaybackException) { if (now == Now.Playing) now = Now.Failed }
    }

    private fun take(): ExoPlayer {
        val kit = spare ?: build(context.applicationContext)
        spare = null
        ear = kit.ear
        kit.player.addListener(eye)
        com.lumera.app.control.NeonEq.ownPlayer(context, kit.player.audioSessionId)
        return kit.player
    }

    /** A player and the ear on its sound. */
    private class Kit(val player: ExoPlayer, val ear: Ear)

    /** Hears the sound on its way out: one level for every 20 ms of it, read back where the player is. */
    private class Ear : TeeAudioProcessor.AudioBufferSink {
        private val levels = FloatArray(4096)
        @Volatile private var written = 0
        private var rate = 48_000
        private var channels = 2
        private var pcm = true
        private var sum = 0.0
        private var count = 0
        private var top = 0.12f

        fun restart() { written = 0; sum = 0.0; count = 0; levels.fill(0f) }

        fun at(ms: Long): Float {
            val i = (ms / HOP_MS).toInt()
            return if (i < 0 || i >= written || written - i > levels.size) 0f else levels[i % levels.size]
        }

        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            rate = sampleRateHz; channels = channelCount.coerceAtLeast(1); pcm = encoding == C.ENCODING_PCM_16BIT
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            if (!pcm) return
            val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val hop = rate / (1000 / HOP_MS) * channels
            while (b.remaining() >= 2) {
                val v = b.short / 32768.0
                sum += v * v
                if (++count >= hop) {
                    val rms = sqrt(sum / count).toFloat()
                    // (against the loudest it has been lately, so a soft old recording moves the light as a loud one does)
                    top = maxOf(rms, top * 0.9995f, 0.03f)
                    levels[written % levels.size] = (rms / top).coerceIn(0f, 1f)
                    written++
                    sum = 0.0; count = 0
                }
            }
        }

        private companion object { const val HOP_MS = 20 }
    }

    companion object {
        /** Music under a menu, not a concert. */
        private const val LOUD = 0.55f
        private const val KEPT_MS = 180_000L

        /** A player made ahead, for the next channel to open with its music at once; let go when none has for three minutes. */
        private var spare: Kit? = null
        private var inUse = false
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        private val end = Runnable { letGo() }

        /** Main thread, while nothing moves: making a player holds it a moment. */
        fun warm(context: Context) {
            // (never while a channel is open: it has one, or is just making it)
            if (inUse) return
            if (spare == null) spare = build(context.applicationContext)
            later()
        }

        private fun later() { main.removeCallbacks(end); main.postDelayed(end, KEPT_MS) }

        fun letGo() { main.removeCallbacks(end); spare?.player?.release(); spare = null }

        private fun build(app: Context): Kit {
            val ear = Ear()
            val renderers = object : DefaultRenderersFactory(app) {
                override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                    DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(TeeAudioProcessor(ear))).build()
            }
            val p = ExoPlayer.Builder(app, renderers)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .build()
            p.repeatMode = Player.REPEAT_MODE_ONE
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
            return Kit(p, ear)
        }
    }
}
