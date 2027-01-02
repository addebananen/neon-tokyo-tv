package com.lumera.app.launcher.glass

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan
import com.lumera.app.os.prefsOf

/**
 * Deep Blue through the day and the year (Neon Tokyo OS only).
 *
 * Adrian's film stays exactly as he made it; what changes is its light. NeonGlass relights every
 * frame on the graphics chip (FS_TIDE): the brightness of each pixel is the film's own, so every
 * ray, fish and line of the art survives, and the colour comes from a "look": a tritone for the
 * water, the colour of the sun where it falls, a neon rim on the edges of the fish and the girl,
 * deeper water away from the light, and drifting plankton, marine snow or sakura petals.
 *
 * The looks live in assets/tide/looks.json, made by tools/video/tide.py (its numpy twin of the
 * shader is where they are tuned). Which look shows follows the real sun at the home's place:
 * night, blue hour, dawn, day, golden hour, dusk, night again, each melting into the next in
 * OKLab. Winter takes the place of day from December to February, sakura from April to mid-May,
 * and from 18 to 26 December the nights are the holiday's: fairy lights and snow in midnight water.
 * New Year's Eve, from dusk on 31 December to three in the morning, has fireworks over the surface.
 * And the real sky comes down into the water: on a clear winter night (the weather Home last read)
 * the night takes northern lights folding over the surface, and while it snows outside, it snows
 * in the sea too.
 */
object DeepBlueTide {
    private const val TAG = "DeepBlueTide"
    /** The looks in tide/looks.json; day is the film as made. */
    val LOOK_NAMES = setOf("day", "night", "predawn", "dawn", "golden", "dusk", "winter", "sakura", "holiday", "newyear", "aurora", "moon")
    private val COLS = arrayOf("S", "M", "X", "Hh", "sun", "rim", "far")
    private val NUMS = arrayOf("burn", "sunAmt", "rimAmt", "deep", "expo", "gamma", "keep", "sat", "plankton", "snow", "petals", "mix", "rays", "side", "sil", "neon", "lights", "bursts", "aurora", "beam")

    /** Packed uniforms: 7 colours (21 floats) then the 20 numbers. */
    const val COLOURS = 7
    const val NUMBERS = 20
    /** Which number is how many fireworks there are (New Year's Eve), counted from the first number. */
    const val BURSTS = 17
    const val FLOATS = COLOURS * 3 + NUMBERS
    /** Where in the packed uniforms: how much of the look shows (0 = the film as made), and the snow. */
    const val MIX = COLOURS * 3 + 11
    private const val SNOW = COLOURS * 3 + 9

    private class Look(val ok: Array<DoubleArray>, val nums: DoubleArray)

    @Volatile private var looks: Map<String, Look>? = null

    /** Stockholm, until the home screen knows its own place (the weather's town, see [place]). */
    @Volatile var latitude = 59.33
        private set
    @Volatile var longitude = 18.07
        private set

    /**
     * The sun follows the town the weather is for, so the sky card, the sea's light and the
     * forecast agree on sunset (round 19: the card said 13:47 for Stockholm, the forecast 15:28
     * for the town it was set to).
     */
    fun place(lat: Double, lon: Double) {
        if (lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return
        val first = !placeKnown
        placeKnown = true
        if (kotlin.math.abs(lat - latitude) < 0.01 && kotlin.math.abs(lon - longitude) < 0.01) {
            if (first) changes.intValue++
            return
        }
        latitude = lat
        longitude = lon
        changes.intValue++
    }

    /** The sun's place came from the weather's town (until then the sky card keeps its times to itself). */
    @Volatile var placeKnown = false
        private set

    /**
     * For a check: one look by name (`dusk`), or a fixed hour of the day and day of the year
     * (`21.5` or `21.5@350`); empty = the real clock. Set by the CI with
     * `am start -n <pkg>/com.lumera.app.launcher.NeonHomeActivity --es tide dusk` (`clock` clears it).
     */
    @Volatile var test: String = ""

    /**
     * The light chosen in the theme picker: empty follows the sun and the seasons, or one look
     * held all day (night, dawn, golden, dusk, winter, sakura, or day for the film as made).
     */
    @Volatile var hold: String = ""
        private set

    /** The light of the theme card in focus in the picker, not saved; null when nothing is tried. */
    @Volatile var trying: String? = null
        set(value) {
            field = value
            changes.intValue++
        }

    /** Bumped when the light is chosen or tried, so the painting's relit stills follow at once. */
    val changes = androidx.compose.runtime.mutableIntStateOf(0)

    /**
     * The evening's sea kept in the day's light (Settings, Keep the day look tonight, while the sun
     * is down): the look for noon, where the light follows the sun and none is being tried. Round 61
     * saw the day look put on over a sea still in the night, as if nothing had happened.
     */
    @Volatile var dayKept = false
        set(value) {
            if (field == value) return
            field = value
            changes.intValue++
        }

    // ---- a look in on another city ([visit]) ----

    /** How long another city's light stays, the way there and back in it. */
    const val VISIT_MS = 6_500L
    private const val THERE_MS = 700L
    private const val BACK_MS = 900L
    @Volatile private var visiting = ""
    @Volatile private var visitFrom = 0L
    @Volatile private var visitTo = 0L
    private val visitOut = FloatArray(FLOATS)
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val stillsHome = Runnable { changes.intValue++ }

    /** The sea in [look]'s light for a few seconds, and back by itself (a city's widget on Home). */
    fun visit(look: String) {
        if (look !in LOOK_NAMES) return
        val now = android.os.SystemClock.uptimeMillis()
        visiting = look
        visitFrom = now
        visitTo = now + VISIT_MS
        Log.i(TAG, "a look in: $look")
        changes.intValue++
        main.removeCallbacks(stillsHome)
        main.postDelayed(stillsHome, VISIT_MS - BACK_MS / 2)
    }

    // ---- the evening's film, kept a moment by the sea ----

    private const val FILM = "film"
    private const val FILM_MS = 9_000L
    /** How long after a film Home still takes its colours, if it is not come to at once (its page, the credits). */
    private const val FILM_KEPT_MS = 10 * 60_000L
    @Volatile private var filmLook: Look? = null
    @Volatile private var keptAt = 0L
    @Volatile private var homeOn = false
    private val filmStarts = Runnable {
        val now = android.os.SystemClock.uptimeMillis()
        if (filmLook == null || now - keptAt > FILM_KEPT_MS || !homeOn) return@Runnable
        keptAt = 0L
        visiting = FILM
        visitFrom = now
        visitTo = now + FILM_MS
        Log.i(TAG, "a look in: the film")
        changes.intValue++
        main.removeCallbacks(stillsHome)
        main.postDelayed(stillsHome, FILM_MS - BACK_MS / 2)
    }

    /**
     * What was watched just now, by its colours (a stripe for each part of it, 0 where it was not
     * seen): the next time Home shows, the light round the girl is the film's for a few seconds, and
     * the deep water stays the sea's own (round h15; an own thing where one does not expect it).
     */
    fun afterFilm(colours: IntArray) {
        val tones = filmTones(colours) ?: return
        val base = looks?.get("dusk") ?: return
        filmLook = Look(
            Array(COLS.size) { i ->
                val own = FILM_WATER[COLS[i]]?.let { toOk(hex(it)) } ?: base.ok[i]
                val tone = tones[when (COLS[i]) { "S", "M", "far" -> 0; "X", "rim" -> 1; else -> 2 }]
                val takes = when (COLS[i]) { "S" -> 0.25; "M" -> 0.42; "far" -> 0.0; "Hh" -> 0.8; "sun" -> 0.88; else -> 0.86 }
                val chroma = kotlin.math.hypot(tone[1], tone[2])
                val k = kotlin.math.hypot(own[1], own[2]) * 0.72 * minOf(1.0, chroma / 0.09) / maxOf(chroma, 1e-6)
                // (after a film in black and white the water itself has less colour)
                val water = (0.45 + 0.55 * minOf(1.0, kotlin.math.hypot(tones[1][1], tones[1][2]) / 0.05)) * (1 - takes)
                doubleArrayOf(own[0], own[1] * water + tone[1] * k * takes, own[2] * water + tone[2] * k * takes)
            },
            base.nums
        )
        keptAt = android.os.SystemClock.uptimeMillis()
        homeShows(homeOn)
    }

    /** Home is there ([on]) or left: a film just watched has its moment, once Home itself has come. */
    fun homeShows(on: Boolean) {
        homeOn = on
        if (keptAt == 0L) return
        main.removeCallbacks(filmStarts)
        if (on) main.postDelayed(filmStarts, 450L)
    }

    private val FILM_WATER = mapOf("S" to "#050B1E", "M" to "#1B3A72", "far" to "#2E6BFF")

    /**
     * A film's dark, middle and light tone in OKLab: its stripes by lightness in three, each third's
     * mean with the colourful ones counting most. Null while too little of it was seen to say.
     */
    internal fun filmTones(colours: IntArray): List<DoubleArray>? {
        val seen = colours.filter { it != 0 }
            .map { c -> toOk(doubleArrayOf(((c shr 16) and 255) / 255.0, ((c shr 8) and 255) / 255.0, (c and 255) / 255.0)) }
            .sortedBy { it[0] }
        if (seen.size < 12) return null
        val tones = (0..2).map { third ->
            val part = seen.subList(seen.size * third / 3, seen.size * (third + 1) / 3)
            val weights = part.map { 0.01 + kotlin.math.hypot(it[1], it[2]) }
            DoubleArray(3) { k -> part.indices.sumOf { part[it][k] * weights[it] } / weights.sum() }
        }
        // (the darkest third has hardly a colour of its own: it leans on the middle one)
        return listOf(DoubleArray(3) { tones[0][it] * 0.4 + tones[1][it] * 0.6 }, tones[1], tones[2])
    }

    /** Back in the home's own light, now. */
    fun home() {
        val now = android.os.SystemClock.uptimeMillis()
        if (visitTo <= now + BACK_MS) return
        visitTo = now + BACK_MS
        main.removeCallbacks(stillsHome)
        main.postDelayed(stillsHome, BACK_MS / 2)
    }

    /** How far there it is, 0 home .. 1 there; still 0 while it shows none. */
    internal fun visitShare(now: Long, from: Long = visitFrom, to: Long = visitTo): Float =
        if (now >= to || from == 0L) 0f
        else minOf(smooth(0.0, THERE_MS.toDouble(), (now - from).toDouble()), smooth(0.0, BACK_MS.toDouble(), (to - now).toDouble())).toFloat()

    /** The light is on its way there or back: every frame has another. */
    fun onItsWay(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        return now < visitTo + 60L && (now - visitFrom < THERE_MS + 60L || visitTo - now < BACK_MS)
    }

    /** The look of the stills: the city's from the press till it is half way home. */
    private fun visited(): String? {
        val now = android.os.SystemClock.uptimeMillis()
        return visiting.takeIf { it.isNotEmpty() && it != FILM && now < visitTo - BACK_MS / 2 - 8L }
    }

    /** How far ahead of now the sea is while a whole day passes over it (the picker's Hold OK), in ms; 0 = now. */
    @Volatile private var shift = 0L
    /** The same for what is drawn by Compose: read it to follow the day as it passes. */
    val passed = androidx.compose.runtime.mutableLongStateOf(0L)
    val passing: Boolean get() = shift != 0L

    /** The sea stands [ms] ahead of now (0 lets it back to now). */
    fun pass(ms: Long) {
        if (shift == ms) return
        shift = ms
        passed.longValue = ms
        if (ms == 0L) changes.intValue++
    }

    /** [to] brought only [k] of the way from [from]. A light with none of its own (the film as made) is come to, and left, by its share alone. */
    internal fun ease(from: FloatArray, to: FloatArray, k: Float) {
        val share = from[MIX] + (to[MIX] - from[MIX]) * k
        if (from[MIX] > 0.001f) for (i in 0 until FLOATS) to[i] = if (to[MIX] <= 0f) from[i] else from[i] + (to[i] - from[i]) * k
        to[MIX] = share
    }

    /** The sea's own clock: now, or the hour of the day passing over it. */
    fun clock(): Long = System.currentTimeMillis() + shift

    /** The look in force: a day passing's own hour, the kept day's, else the check's, else the one tried in the picker, else the one chosen. */
    private fun held(): String = if (passing) "" else if (dayKept && trying == null && hold.isEmpty()) noon() else
        // ("now@330", the CI's: the clock's own hour on another day of the year, under whatever is tried or held)
        if (test.startsWith("now@")) (trying ?: hold).ifEmpty { test } else test.ifEmpty { trying ?: hold }

    /** The day's own look by its season, as in the middle of the day. */
    /** What following the sun shows now, whatever look is worn or tried: for its own card. */
    fun sunNow(): Turn = turn(look = if (dayKept) noon() else "")

    private fun noon(day: Int = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)): String = when (day) {
        in 1..59, in 335..366 -> "winter"
        in 91..135 -> "sakura"
        else -> "day"
    }

    /** Keeps [look] as the light (empty = follow the sun), for good. */
    fun choose(context: Context, look: String) {
        hold = look.takeIf { it in LOOK_NAMES } ?: ""
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("hold", hold).apply()
        changes.intValue++
    }

    private const val PREFS = "deep_blue_tide"

    // ---- the film in layers: its depth through the 50 s, from tools/video/depth_atlas.py ----

    /** The depth atlas: 256x144 tiles of 1/8 s, 16 across and 25 down, two bytes a texel (nearness, rim). */
    const val DEPTH_COLS = 16
    const val DEPTH_ROWS = 25
    const val DEPTH_W = DEPTH_COLS * 256
    const val DEPTH_H = DEPTH_ROWS * 144
    const val DEPTH_FPS = 8f
    const val DEPTH_FRAMES = DEPTH_COLS * DEPTH_ROWS

    @Volatile private var assets: android.content.res.AssetManager? = null

    /**
     * Streams the depth atlas (6 MB packed, 29.5 MB as texels) on a thread of its own, [rows] rows
     * at a time, to [strip]: each strip in one of two small direct buffers (1.8 MB each at 16
     * strips), which the taker hands back with the given function once it has sent it on to the
     * GPU; the reader waits for a buffer back before it reads on. [end] is told whether every row
     * came. [stop] ends it early (a glass let go, or one that dropped its depth).
     *
     * (Not the whole atlas in one buffer: on Android a direct buffer is a Java array, so each
     * glass's read stood 29.5 MB in the Java heap until its last strip was in, two of them at a
     * rebuild; run 51265930353's health pass failed on it, 29 MB over round 2. The speed critic,
     * round 9.)
     */
    fun streamDepth(
        rows: Int,
        stop: () -> Boolean,
        strip: (buf: java.nio.ByteBuffer, row0: Int, n: Int, back: () -> Unit) -> Unit,
        end: (Boolean) -> Unit,
    ) {
        val from = assets ?: return end(false)
        Thread({
            var row = 0
            var how = "?"
            val ok = runCatching {
                val free = java.util.concurrent.ArrayBlockingQueue<java.nio.ByteBuffer>(2)
                repeat(2) { free.add(java.nio.ByteBuffer.allocateDirect(rows * DEPTH_W * 2)) }
                // The build unpacks a .gz asset and drops the extension (AGP's asset merge), so the
                // atlas is packed as tide/depth.bin; the .gz name is kept for a build that doesn't.
                val raw = runCatching { from.open("tide/depth.bin") }.getOrNull()
                how = if (raw != null) "unpacked" else "gz"
                val stream = raw ?: java.util.zip.GZIPInputStream(from.open("tide/depth.bin.gz"), 1 shl 16)
                java.io.BufferedInputStream(stream, 1 shl 16).use { input ->
                    val chunk = ByteArray(1 shl 16)
                    while (row < DEPTH_H && !stop()) {
                        // (a buffer back from the GPU's side; given up after a minute without one)
                        var buf: java.nio.ByteBuffer? = null
                        var waited = 0
                        while (buf == null) {
                            buf = free.poll(1, java.util.concurrent.TimeUnit.SECONDS)
                            if (buf == null && (stop() || ++waited >= 60)) return@use
                        }
                        val n = minOf(rows, DEPTH_H - row)
                        buf.clear()
                        buf.limit(n * DEPTH_W * 2)
                        while (buf.hasRemaining()) {
                            val got = input.read(chunk, 0, minOf(chunk.size, buf.remaining()))
                            if (got < 0) break
                            buf.put(chunk, 0, got)
                        }
                        if (buf.hasRemaining()) return@use
                        buf.flip()
                        val given = buf
                        strip(given, row, n) { free.offer(given) }
                        row += n
                    }
                }
                row >= DEPTH_H
            }.onFailure { Log.w(TAG, "no depth", it) }.getOrDefault(false)
            Log.i(TAG, "depth $how, $row of $DEPTH_H rows streamed${if (ok) "" else " (stopped)"}")
            end(ok)
        }, "TideDepth").start()
    }

    @Volatile private var filmPos = 0L
    @Volatile private var filmAt = 0L
    @Volatile private var filmLength = 0L
    @Volatile private var filmPlaying = false

    /** Where the home film is (told by its player every half second), for the depth to keep up with it. */
    fun filmClock(positionMs: Long, lengthMs: Long, playing: Boolean) {
        filmPos = positionMs
        filmLength = lengthMs
        filmPlaying = playing
        filmAt = android.os.SystemClock.elapsedRealtime()
    }

    /** Seconds into the film now, or -1 while its length isn't known. */
    fun filmSeconds(): Float {
        val length = filmLength
        if (length <= 0L) return -1f
        val ahead = if (filmPlaying) android.os.SystemClock.elapsedRealtime() - filmAt else 0L
        return ((filmPos + ahead) % length) / 1000f
    }

    private var told = ""

    private fun tell(what: String) {
        if (what == told) return
        told = what
        Log.i(TAG, what)
    }

    /** What the sky over the home is doing, from the weather Home last read (an hour old at most here). */
    @Volatile private var skyAt = 0L
    @Volatile private var clearNight = false
    @Volatile private var snowing = false
    /** How grey the sky is, 0 (clear) .. 1 (a storm): the sun's light and its shafts in the sea fade with it. */
    @Volatile private var overcast = 0f
    @Volatile private var foggy = false
    @Volatile private var storming = false
    @Volatile private var app: Context? = null

    private fun sky(now: Long) {
        if (now - skyAt < 10 * 60_000L) return
        skyAt = now
        val w = app?.let { runCatching { com.lumera.app.launcher.HomeWeather.last(it) }.getOrNull() }
            ?.takeIf { now - it.at in 0..3 * 3_600_000L }
        clearNight = w != null && w.kind == com.lumera.app.launcher.WeatherKind.Clear && !w.day
        snowing = w?.kind == com.lumera.app.launcher.WeatherKind.Snow
        overcast = when (w?.kind) {
            com.lumera.app.launcher.WeatherKind.Clouds -> 0.25f
            com.lumera.app.launcher.WeatherKind.Drizzle, com.lumera.app.launcher.WeatherKind.Snow -> 0.45f
            com.lumera.app.launcher.WeatherKind.Fog -> 0.5f
            com.lumera.app.launcher.WeatherKind.Rain -> 0.65f
            com.lumera.app.launcher.WeatherKind.Storm -> 0.85f
            else -> 0f
        }
        foggy = w?.kind == com.lumera.app.launcher.WeatherKind.Fog
        storming = w?.kind == com.lumera.app.launcher.WeatherKind.Storm
    }

    // A storm overhead: now and then lightning lights the sea from above, a flash, a flicker, a
    // second flash, and the light dying away (elapsed ms of this strike, and when the next comes)
    private var strikeAt = 0L
    private var nextStrike = 0L
    private val strikes = java.util.Random()

    /**
     * How much brighter the sea is this frame for lightning, 0 most of the time; asked every frame
     * by the renderer while the relight is on (a storm outside, not on a look held or tried).
     */
    fun lightning(now: Long): Float {
        if (!storming || hold.isNotEmpty() || trying != null) return 0f
        if (nextStrike == 0L) nextStrike = now + 4_000L + strikes.nextInt(8_000)
        if (now >= nextStrike) {
            strikeAt = now
            nextStrike = now + 7_000L + strikes.nextInt(16_000)
        }
        val t = now - strikeAt
        return when {
            strikeAt == 0L || t > 1_200L -> 0f
            t < 60L -> 0.45f
            t < 140L -> 0.08f
            t < 200L -> 0.3f
            else -> 0.3f * kotlin.math.exp(-(t - 200L) / 260f)
        }
    }

    fun load(context: Context) {
        assets = context.applicationContext.assets
        app = context.applicationContext
        hold = context.prefsOf(PREFS).getString("hold", "").orEmpty().takeIf { it in LOOK_NAMES } ?: ""
        runCatching { com.lumera.app.launcher.HomeWeather.placeSun(context) }
        if (looks != null) return
        looks = runCatching {
            val json = JSONObject(context.assets.open("tide/looks.json").bufferedReader().use { it.readText() })
            json.keys().asSequence().associateWith { k ->
                val o = json.getJSONObject(k)
                Look(
                    Array(COLS.size) { toOk(hex(o.getString(COLS[it]))) },
                    // A number an older looks.json doesn't have yet is 0 (the fairy lights, off)
                    DoubleArray(NUMS.size) { o.optDouble(NUMS[it], 0.0) }
                )
            }
        }.onFailure { Log.w(TAG, "no looks", it) }.getOrNull()
    }

    /** The two looks the hour lies between, how far from the first to the second, and the day's own look. */
    data class Turn(val from: String, val to: String, val f: Double, val dayLook: String, val rise: Double, val set: Double) {
        /** The look the sea is nearest to: a small picture of it shows this one (it showed the violet before dawn through all of dawn, round 64). */
        val nearest: String get() = if (f < 0.5) from else to
    }

    /** Where in the day's looks [millis] falls (or the look [test] names, held). */
    fun turn(millis: Long = clock(), look: String = if (passing) held() else visited() ?: held()): Turn {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val test = look
        if (test in LOOK_NAMES) return Turn(test, test, 0.0, test, 0.0, 0.0)
        val parts = test.split('@')
        val testHour = parts[0].toDoubleOrNull()
        val testDay = parts.getOrNull(1)?.toIntOrNull()
        val day = testDay ?: cal.get(Calendar.DAY_OF_YEAR)
        val hour = testHour ?: (cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0 + cal.get(Calendar.SECOND) / 3600.0)
        val tz = cal.timeZone.getOffset(millis) / 3_600_000.0
        val (rise, set) = sunTimes(day, tz)
        val dayLook = noon(day)
        // Christmas, 18 to 26 December (a day either way in a leap year): the nights take the holiday's lights;
        // New Year's Eve its fireworks, from the evening of the year's last day to three in the morning
        val lastDay = if (testDay != null) 365 else cal.getActualMaximum(Calendar.DAY_OF_YEAR)
        val early = hour < rise - 1.5
        val morning = plain(if (day in 352..360) "holiday" else "night", dayLook, testDay != null, millis)
        // (the hours after midnight belong to the evening before them)
        val evening = when {
            day in 352..360 -> "holiday"
            (!early && day >= lastDay) || (early && day == 1 && hour < 3.0) -> "newyear"
            else -> "night"
        }.let { plain(it, dayLook, testDay != null, millis) }
        // The day's beats, in hours, around the real sunrise and sunset
        val beats = listOf(
            rise - 1.5 to morning, rise - 0.75 to "predawn", rise + 0.1 to "dawn", rise + 1.2 to dayLook,
            set - 1.6 to dayLook, set - 0.6 to "golden", set + 0.35 to "dusk", set + 1.4 to evening
        )
        var a = beats.last(); var b = beats.first(); var span = b.first + 24 - a.first; var at = hour - a.first
        if (at < 0) at += 24.0
        for (i in 0 until beats.size - 1) {
            if (hour >= beats[i].first && hour < beats[i + 1].first) {
                a = beats[i]; b = beats[i + 1]; span = b.first - a.first; at = hour - a.first
            }
        }
        // Night and the full day hold (a night of fireworks until it ends); the turns between them take the whole gap
        val f = if (a.second == b.second || (a.second in NIGHTS && b.second in NIGHTS)) 0.0 else (at / span).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
        return Turn(a.second, b.second, f, dayLook, rise, set)
    }

    private val NIGHTS = setOf("night", "holiday", "newyear", "aurora", "moon")

    /**
     * A plain night as the real sky has it (a test day has none): a clear winter night has the
     * northern lights; any other night within a day and a half of the full moon, unless the sky is
     * grey, has the moon's silver light coming down through the surface.
     */
    private fun plain(night: String, dayLook: String, test: Boolean, millis: Long): String {
        if (night != "night" || test) return night
        sky(millis)
        if (dayLook == "winter" && clearNight) return "aurora"
        return if (moonLit(millis) >= 0.93 && overcast < 0.3f) "moon" else night
    }

    /** How much of the moon is lit (0 new .. 1 full), by the mean synodic month from a known new moon. */
    fun moonLit(millis: Long): Double {
        val days = (millis - NEW_MOON_2000) / 86_400_000.0
        val phase = ((days / SYNODIC) % 1.0 + 1.0) % 1.0
        return (1.0 - kotlin.math.cos(2.0 * Math.PI * phase)) / 2.0
    }

    /** It is past full, on its way to new. */
    fun moonWanes(millis: Long): Boolean = (((millis - NEW_MOON_2000) / 86_400_000.0 / SYNODIC) % 1.0 + 1.0) % 1.0 > 0.5
    private const val SYNODIC = 29.530588853
    /** The new moon of 6 January 2000, 18:14 UTC. */
    private const val NEW_MOON_2000 = 947_182_440_000L

    /** The first minutes of the new year (and its last ten seconds), when the fireworks come as a salvo. */
    fun midnight(millis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val day = cal.get(Calendar.DAY_OF_YEAR)
        val sec = cal.get(Calendar.HOUR_OF_DAY) * 3600 + cal.get(Calendar.MINUTE) * 60 + cal.get(Calendar.SECOND)
        return (day == 1 && sec < 150) || (day == cal.getActualMaximum(Calendar.DAY_OF_YEAR) && sec >= 86_390)
    }

    /**
     * The sea's own colour in the hour's look (its mid tones, round the girl), for things drawn
     * over the film to take its hue (the Top Shelf's pool under its words); null while the film
     * shows as made or the looks are not read yet. Says nothing to the log.
     */
    fun midColour(millis: Long = clock()): androidx.compose.ui.graphics.Color? {
        val all = looks ?: return null
        val out = FloatArray(FLOATS)
        val one = all[held()]
        if (one != null) mix(one, one, 0.0, out)
        else {
            val t = turn(millis)
            mix(all[t.from] ?: return null, all[t.to] ?: return null, t.f, out)
        }
        if (out[MIX] <= 0f) return null
        return androidx.compose.ui.graphics.Color(out[3], out[4], out[5])
    }

    /** The uniforms for now, or null when the looks could not be read (the film then shows as it is). */
    fun now(out: FloatArray, millis: Long = clock()): Boolean {
        if (!home(out, millis)) return false
        val k = if (passing) 0f else visitShare(android.os.SystemClock.uptimeMillis())
        val there = if (visiting == FILM) filmLook else looks?.get(visiting)
        if (k > 0f && there != null) synchronized(visitOut) {
            mix(there, there, 0.0, visitOut)
            // (a light with none of its own, the film as made, is come to by its share alone)
            val bare = visitOut[MIX] <= 0f
            for (i in 0 until FLOATS) if (!bare || i == MIX) out[i] += (visitOut[i] - out[i]) * k
        }
        return true
    }

    /** The home's own light, by its clock. */
    private fun home(out: FloatArray, millis: Long): Boolean {
        val all = looks ?: return false
        val held = held()
        all[held]?.let { one ->
            mix(one, one, 0.0, out)
            tell("look $held (set)")
            return true
        }
        val t = turn(millis, held)
        val la = all[t.from] ?: return false
        val lb = all[t.to] ?: return false
        mix(la, lb, t.f, out)
        tell(String.format(java.util.Locale.ROOT, "look %s -> %s %.1f (sun %.2f-%.2f)", t.from, t.to, t.f, t.rise, t.set))
        // The season under every hour: winter's marine snow at night too, a few petals at dusk in spring;
        // and when it snows outside, it snows in the sea
        sky(millis)
        val snowAll = if (snowing) 0.9f else if (t.dayLook == "winter") 0.45f else 0f
        if (out[MIX] > 0f && out[COLOURS * 3 + 10] <= 0f) out[SNOW] = maxOf(out[SNOW], snowAll)
        // A grey sky dims the sun in the sea and its shafts; fog thickens the far water
        if (out[MIX] > 0f && overcast > 0f) {
            out[COLOURS * 3 + 1] *= 1f - 0.55f * overcast
            out[COLOURS * 3 + 12] *= 1f - 0.6f * overcast
            out[COLOURS * 3 + 7] *= 1f - 0.18f * overcast
            if (foggy) out[COLOURS * 3 + 3] = minOf(1f, out[COLOURS * 3 + 3] + 0.25f)
        }
        return true
    }

    private fun smooth(a: Double, b: Double, x: Double): Double {
        val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    /** How much of the relight shows between two looks: into the film as made only at the very end. */
    private fun mixOf(ma: Double, mb: Double, f: Double): Double = when {
        ma == mb -> ma
        mb == 0.0 -> ma * (1 - smooth(0.85, 1.0, f))
        ma == 0.0 -> mb * smooth(0.0, 0.15, f)
        else -> ma * (1 - f) + mb * f
    }

    // Colours through OKLab (day has the film's own, so nothing passes through grey); numbers straight
    private fun mix(a: Look, b: Look, f: Double, out: FloatArray) {
        for (c in COLS.indices) {
            val rgb = fromOk(DoubleArray(3) { a.ok[c][it] * (1 - f) + b.ok[c][it] * f })
            for (k in 0..2) out[c * 3 + k] = rgb[k].toFloat()
        }
        for (n in NUMS.indices) out[COLOURS * 3 + n] = (a.nums[n] * (1 - f) + b.nums[n] * f).toFloat()
        out[MIX] = mixOf(a.nums[11], b.nums[11], f).toFloat()
    }

    /** Sunrise and sunset in local hours (NOAA's short form); polar days and nights kept to a 4 h day. */
    internal fun sunTimes(dayOfYear: Int, tz: Double): Pair<Double, Double> {
        val g = 2 * PI / 365 * (dayOfYear - 1)
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val lat = Math.toRadians(latitude)
        val c = (cos(Math.toRadians(90.833)) / (cos(lat) * cos(decl)) - tan(lat) * tan(decl)).coerceIn(-1.0, 1.0)
        val ha = Math.toDegrees(acos(c))
        val noon = (720 - 4 * longitude - eq) / 60 + tz
        val half = (ha * 4 / 60).coerceIn(2.0, 9.5)
        return (noon - half) to (noon + half)
    }

    private fun hex(s: String): DoubleArray {
        val v = s.removePrefix("#").toInt(16)
        return doubleArrayOf(((v shr 16) and 255) / 255.0, ((v shr 8) and 255) / 255.0, (v and 255) / 255.0)
    }

    private fun lin(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun srgb(c: Double) = if (c <= 0.0031308) c * 12.92 else 1.055 * c.coerceAtLeast(0.0).pow(1 / 2.4) - 0.055

    private fun toOk(c: DoubleArray): DoubleArray {
        val r = lin(c[0]); val g = lin(c[1]); val b = lin(c[2])
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        )
    }

    private fun fromOk(o: DoubleArray): DoubleArray {
        val l = (o[0] + 0.3963377774 * o[1] + 0.2158037573 * o[2]).pow(3)
        val m = (o[0] - 0.1055613458 * o[1] - 0.0638541728 * o[2]).pow(3)
        val s = (o[0] - 0.0894841775 * o[1] - 1.2914855480 * o[2]).pow(3)
        return doubleArrayOf(
            srgb(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s).coerceIn(0.0, 1.0),
            srgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s).coerceIn(0.0, 1.0),
            srgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s).coerceIn(0.0, 1.0)
        )
    }

}
