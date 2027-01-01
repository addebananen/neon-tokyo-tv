package com.lumera.app.launcher

import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.util.Log
import androidx.compose.ui.graphics.Color
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsGames
import com.lumera.app.os.prefsOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.TimeZone

/*
 * What this box was used for, hour by hour, for the last two weeks: each person's own, kept on the
 * box and nowhere else. Home lights a window for every half hour of it (BoardWeek.kt), and a board
 * nobody has chosen takes its widgets from it, so a box that has been lived with stops looking like
 * one from the shop (round 66).
 */

/** What an hour went to, and the light its window has. */
internal enum class WeekKind(val title: String, val light: Color) {
    Films("Films and series", Color(0xFFFFC66E)),
    Clips("YouTube", Color(0xFFFF6B5E)),
    Music("Music", Color(0xFFFF8AD0)),
    Games("Games", Color(0xFF6FE8B0)),
    Bass("Bass", Color(0xFF8FB8FF))
}

/** [seconds] of [kind] in the hour [hour] of the evening's day [day] (a day goes on until five in the morning). */
internal data class WeekBit(val day: Long, val hour: Int, val kind: WeekKind, val seconds: Int)

/** [name] had [seconds] of the evening's day [day]: a show, an artist, a channel, a game. */
internal data class WeekName(val day: Long, val kind: WeekKind, val name: String, val seconds: Int)

/** One day of it: how long each thing took, and its windows in the order they were lit. */
internal data class WeekDay(val day: Long, val bits: List<WeekBit>) {
    val seconds: Int = bits.sumOf { it.seconds }
    /** A window for every half hour, the first lit first; a quarter of an hour is enough for one. */
    val windows: List<WeekKind> by lazy(LazyThreadSafetyMode.NONE) {
        val n = ((seconds + WINDOW / 2) / WINDOW).coerceAtMost(MOST)
        val each = seconds / n.coerceAtLeast(1).toFloat()
        (0 until n).map { i ->
            var at = (i + 0.5f) * each
            bits.firstOrNull { b -> at -= b.seconds; at < 0f }?.kind ?: bits.last().kind
        }
    }
    /** What took how long, the longest first. */
    val parts: List<Pair<WeekKind, Int>> get() = bits.groupBy { it.kind }.map { (k, b) -> k to b.sumOf { it.seconds } }.filter { it.second >= 300 }.sortedByDescending { it.second }

    companion object { const val WINDOW = 1800; const val MOST = 24 }
}

internal object WeekRules {
    private const val HOUR = 3_600_000L
    /** An evening that goes on after midnight is still that evening. */
    private const val NIGHT = 5 * HOUR
    private const val KEPT = 15

    fun day(at: Long, zone: TimeZone = TimeZone.getDefault()): Long = dayOf(at - NIGHT, zone)

    /** [bits] with what was on from [from] to [to]: put into the hours it fell in. */
    fun add(bits: List<WeekBit>, from: Long, to: Long, kind: WeekKind, zone: TimeZone = TimeZone.getDefault()): List<WeekBit> {
        if (to <= from) return bits
        val out = bits.toMutableList()
        var at = from
        while (at < to) {
            val end = minOf(to, (Math.floorDiv(at + zone.getOffset(at), HOUR) + 1) * HOUR - zone.getOffset(at))
            val day = day(at, zone)
            val hour = Calendar.getInstance(zone).run { timeInMillis = at; get(Calendar.HOUR_OF_DAY) }
            val s = ((end - at) / 1000L).toInt()
            val i = out.indexOfFirst { it.day == day && it.hour == hour && it.kind == kind }
            if (i >= 0) out[i] = out[i].copy(seconds = (out[i].seconds + s).coerceAtMost(3600)) else if (s > 0) out.add(WeekBit(day, hour, kind, s))
            at = end
        }
        val today = day(to, zone)
        return out.filter { it.day in today - KEPT..today }
    }

    /** The seven days that end with [today], each with what it held, the evening's hours after the day's. */
    fun week(bits: List<WeekBit>, today: Long): List<WeekDay> = (today - 6..today).map { d ->
        WeekDay(d, bits.filter { it.day == d }.sortedBy { (it.hour + 19) % 24 })
    }

    /** [names] with [name] on for [seconds] more: the longest of each kind and day are kept. */
    fun addName(names: List<WeekName>, day: Long, kind: WeekKind, name: String, seconds: Int): List<WeekName> {
        val said = name.replace(Regex("[\\s|]+"), " ").trim().take(48)
        if (said.isEmpty() || seconds <= 0) return names
        val out = names.filter { it.day in day - KEPT..day }.toMutableList()
        val i = out.indexOfFirst { it.day == day && it.kind == kind && it.name.equals(said, ignoreCase = true) }
        if (i >= 0) out[i] = out[i].copy(seconds = out[i].seconds + seconds) else out.add(WeekName(day, kind, said, seconds))
        return out.groupBy { it.day to it.kind }.values.flatMap { of -> if (of.size <= NAMES) of else of.sortedByDescending { if (it.name == said) Int.MAX_VALUE else it.seconds }.take(NAMES) }
    }
    private const val NAMES = 12

    /** What a day's page says of [kind]: those with five minutes or more, the longest first, [most] of them. */
    fun named(names: List<WeekName>, day: Long, kind: WeekKind, most: Int): List<WeekName> =
        names.filter { it.day == day && it.kind == kind && it.seconds >= 300 }.sortedByDescending { it.seconds }.take(most)

    /** All that day's page names, under the lights they belong to: as many of each as there is room for. */
    fun held(names: List<WeekName>, day: WeekDay): List<WeekName> {
        val parts = day.parts.take(5)
        val most = when { parts.size <= 2 -> 4; parts.size == 3 -> 3; parts.size == 4 -> 2; else -> 1 }
        return parts.flatMap { (kind, _) -> named(names, day.day, kind, most) }
    }

    fun writeNames(names: List<WeekName>): String = names.joinToString("\n") { "${it.day}|${it.kind.name}|${it.seconds}|${it.name}" }

    fun readNames(text: String?): List<WeekName> = text.orEmpty().split('\n').mapNotNull { line ->
        val f = line.split('|', limit = 4)
        val kind = WeekKind.entries.firstOrNull { it.name == f.getOrNull(1) } ?: return@mapNotNull null
        WeekName(f[0].toLongOrNull() ?: return@mapNotNull null, kind, f.getOrNull(3)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null, f[2].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null)
    }

    fun write(bits: List<WeekBit>): String = bits.joinToString(";") { "${it.day},${it.hour},${it.kind.name},${it.seconds}" }

    fun read(text: String?): List<WeekBit> = text.orEmpty().split(';').mapNotNull { part ->
        val f = part.split(',')
        val kind = WeekKind.entries.firstOrNull { it.name == f.getOrNull(2) } ?: return@mapNotNull null
        WeekBit(f[0].toLongOrNull() ?: return@mapNotNull null, f[1].toIntOrNull()?.takeIf { it in 0..23 } ?: return@mapNotNull null, kind, f.getOrNull(3)?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null)
    }

    /** "3 h 30 min", "45 min", to the nearest five minutes. */
    fun long(seconds: Int): String {
        val m = Math.round(seconds / 300f) * 5
        return if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min"
    }

    /** Enough has been seen to say what somebody does here: four days of it, and four hours in all. */
    fun known(bits: List<WeekBit>): Boolean = bits.groupBy { it.day }.count { (_, b) -> b.sumOf { it.seconds } >= 900 } >= 4 && bits.sumOf { it.seconds } >= 4 * 3600

    /**
     * The board two weeks of it make: what the evenings mostly go to stands first, the week itself
     * beside it, and under them what else is used and lived with here. Nothing on it is a guess. [day] null: nothing is waited for.
     */
    fun board(bits: List<WeekBit>, photos: Boolean, people: Int, lights: Boolean, day: Map<String, String>? = emptyMap(), city: BoardCity? = null): List<BoardItem> {
        val share = WeekKind.entries.associateWith { k -> bits.filter { it.kind == k }.sumOf { it.seconds } }
        val all = share.values.sum().coerceAtLeast(1)
        val out = ArrayList<BoardItem>()
        fun add(kind: BoardKind, size: BoardSize = kind.first, opts: Map<String, String> = emptyMap()) {
            val item = HomeBoard.fresh(out, kind, opts).copy(size = size)
            if (BoardRules.fits(out + item)) out.add(item)
        }
        val films = share.getValue(WeekKind.Films)
        val music = share.getValue(WeekKind.Music)
        if (music > films) add(BoardKind.Music) else add(BoardKind.Tonight)
        add(BoardKind.Week, if (city == null && day == null) BoardSize.Wide else BoardSize.Small)
        if (city != null) add(BoardKind.City, BoardSize.Small, mapOf("city" to city.key)) else if (day != null) add(BoardKind.Countdown, BoardSize.Small, day)
        // (the one of the two that is not the first has its place too, where it is more than now and then)
        if (music > films && films * 8 > all) add(BoardKind.Tonight)
        if (music <= films && music * 8 > all) add(BoardKind.Music)
        if (people > 1) add(BoardKind.Household)
        if (photos) { add(BoardKind.Photo); if (out.none { it.kind == BoardKind.Photo }) add(BoardKind.Photo, BoardSize.Wide) }
        if (city != null && day != null) add(BoardKind.Countdown, BoardSize.Small, day)
        if (lights) add(BoardKind.Lights)
        if (people > 1) add(BoardKind.Note)
        return out
    }

    /** The kinds that stand for what the evenings go to. */
    private val USED = setOf(BoardKind.Tonight, BoardKind.Music, BoardKind.Week)

    /**
     * The widgets somebody has put up themselves, in the order the weeks say ([made] is the board they
     * make of nothing): every one keeps its size and what it was told, and the first kind they use
     * and do not have is added, one at most.
     */
    fun ordered(own: List<BoardItem>, made: List<BoardItem>): List<BoardItem> {
        val rank = made.map { it.kind }.distinct()
        val sorted = own.sortedBy { item -> rank.indexOf(item.kind).let { if (it < 0) rank.size else it } }
        val missing = made.firstOrNull { m -> m.kind in USED && own.none { it.kind == m.kind } }?.takeIf { BoardRules.fits(sorted) } ?: return if (BoardRules.fits(sorted)) sorted else own
        val at = sorted.indexOfFirst { item -> rank.indexOf(item.kind).let { it < 0 || it > rank.indexOf(missing.kind) } }.let { if (it < 0) sorted.size else it }
        val more = sorted.toMutableList().apply { add(at, HomeBoard.fresh(own, missing.kind, missing.opts).copy(size = missing.size)) }
        return if (BoardRules.fits(more)) more else sorted
    }
}

/** Keeps [WeekRules]' two weeks for each person, from what the overlay service sees in front. */
internal object HomeWeek {
    private const val PREFS = "neon_home_week"
    private const val TAG = "HomeWeek"
    private const val NAMES = "names:"
    /** What is on is written down this often, so a box whose plug is pulled loses no more. */
    private const val EVERY = 5 * 60_000L
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private val thread by lazy { HandlerThread("home-week", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() } }
    private val hand by lazy { Handler(thread.looper) }
    private var app: Context? = null
    private var front: Pair<String, String?>? = null
    private var since = 0L

    fun get(context: Context, profileId: String): List<WeekBit> = WeekRules.read(context.prefsOf(PREFS).getString(profileId, null))

    /** A week of somebody's, for the emulator's shots. */
    fun stage(context: Context, profileId: String, bits: List<WeekBit>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(profileId, WeekRules.write(bits)).apply()
        _version.value += 1
    }

    fun names(context: Context, profileId: String): List<WeekName> = WeekRules.readNames(context.prefsOf(PREFS).getString(NAMES + profileId, null))

    fun forget(context: Context, profileId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(profileId).remove(NAMES + profileId).apply()
        _version.value += 1
    }

    /** [pkg]'s window [className] is in front from now on. */
    fun front(context: Context, pkg: String, className: String?) {
        if (!NeonOs.active) return
        val c = context.applicationContext
        hand.post {
            app = c
            if (front?.first == pkg && front?.second == className) return@post
            put()
            front = pkg to className
            tick()
        }
    }

    private val step = Runnable { put(); tick() }

    private fun tick() {
        hand.removeCallbacks(step)
        since = System.currentTimeMillis()
        hand.postDelayed(step, EVERY)
    }

    /** What was in front since the last time, into the week of whoever is on Home. */
    private fun put() {
        val c = app ?: return
        val (pkg, name) = front ?: return
        val now = System.currentTimeMillis()
        // (a clock that was set, a box that slept through it: nothing)
        if (since <= 0L || now - since !in 5_000L..EVERY + 60_000L) return
        if (c.getSystemService(PowerManager::class.java)?.isInteractive == false) return
        val kind = kindOf(c, pkg, name) ?: return
        val who = HomeProfiles.get(c).active().id
        val next = WeekRules.add(get(c, who), since, now, kind)
        val called = nameOf(c, pkg, kind)
        val named = if (called == null) null else WeekRules.addName(names(c, who), WeekRules.day(now), kind, called, ((now - since) / 1000).toInt())
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(who, WeekRules.write(next)).apply { if (named != null) putString(NAMES + who, WeekRules.writeNames(named)) }.apply()
        _version.value += 1
        Log.i(TAG, "${kind.name}: ${(now - since) / 1000} s")
    }

    private val sessions by lazy { app?.getSystemService(android.media.session.MediaSessionManager::class.java) }

    /** What it was, as one would say it: the show, the artist, the channel, the game; null where nobody tells. */
    private fun nameOf(c: Context, pkg: String, kind: WeekKind): String? {
        if (kind == WeekKind.Bass) return null
        fun label() = if (pkg == c.packageName) null else runCatching { c.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() } }.getOrNull()
        if (kind == WeekKind.Games) return if (pkg.startsWith("com.retroarch")) com.lumera.app.os.RetroLibrary.lastGame(c)?.name ?: label() else label()
        val playing = runCatching { sessions?.getActiveSessions(android.content.ComponentName(c, NowPlayingListener::class.java)) }.getOrNull().orEmpty()
            .filter { kind == WeekKind.Music || it.packageName == pkg }
            .firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING } ?: return label()
        val said = playing.metadata ?: return label()
        // (a series by its name and not the episode's, a song by who sings it, a video by its channel)
        return said.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() } ?: said.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: label()
    }

    private fun kindOf(c: Context, pkg: String, name: String?): WeekKind? = when {
        pkg == c.packageName -> when {
            name == null -> null
            name.endsWith("YouTubeActivity") -> if (com.lumera.app.youtube.YtPlayback.state.value.music) WeekKind.Music else WeekKind.Clips
            name.endsWith("DojoActivity") -> WeekKind.Bass
            name.endsWith("app.MainActivity") -> WeekKind.Films
            // (music goes on over Home and the box's own pages)
            else -> if (c.getSystemService(AudioManager::class.java)?.isMusicActive == true && com.lumera.app.youtube.YtPlayback.state.value.let { it.music || it.video == null }) WeekKind.Music else null
        }
        HomeCatalog.YtMusic.packages.contains(pkg) || HomeCatalog.Spotify.packages.contains(pkg) -> WeekKind.Music
        HomeCatalog.YouTube.packages.contains(pkg) -> WeekKind.Clips
        OsGames.isGame(c, pkg) || OsGames.streams(pkg) -> WeekKind.Games
        else -> when (runCatching { c.packageManager.getApplicationInfo(pkg, 0).category }.getOrDefault(ApplicationInfo.CATEGORY_UNDEFINED)) {
            ApplicationInfo.CATEGORY_AUDIO -> WeekKind.Music
            ApplicationInfo.CATEGORY_VIDEO -> WeekKind.Films
            else -> if (HomeCatalog.known(pkg, "")?.name in Films) WeekKind.Films else null
        }
    }

    private val Films = setOf("Netflix", "Prime Video", "Disney+", "HBO Max", "Viaplay", "SVT Play", "TV4 Play", "Allente", "Apple TV", "SkyShowtime", "Rakuten TV", "Google TV", "Angel", "The Chosen", "iQIYI", "Crunchyroll", "Kodi", "Plex", "VLC", "Stremio", "Live TV")
}
