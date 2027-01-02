package com.lumera.app.os

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.lumera.app.launcher.Glyph
import java.util.concurrent.ConcurrentHashMap

/**
 * Neon Tokyo OS: games on the box. Which apps are games (Android's own game category, or one of the
 * well-known ways to play on a TV: a PC streamed over the home network, games in the cloud, the
 * classic consoles), the controllers that are connected with their batteries, and game mode: the
 * TV's own low-latency mode asked for while a game is in front (HDMI ALLM), off again after.
 */
object OsGames {
    enum class Kind(val label: String) { Stream("From your PC"), Cloud("In the cloud"), Retro("Classic consoles"), Store("Games") }

    /** A way to play that the Games tab knows by name, installed or not. */
    data class Service(
        val name: String,
        val packages: List<String>,
        val glyph: Glyph,
        val color: Color,
        val kind: Kind,
        /** A few words on what it is, for the card that suggests it when it isn't installed (after "Get · ", in one line: 13 letters at most; visual critic 7 read "Stream with Ste…"). */
        val blurb: String
    )

    val services = listOf(
        Service("Steam Link", listOf("com.valvesoftware.steamlink"), Glyph.Pc, Color(0xFF66C0F4), Kind.Stream, "Steam games"),
        Service("Moonlight", listOf("com.limelight", "com.limelight.root", "com.limelight.debug"), Glyph.Moon, Color(0xFF8AB4FF), Kind.Stream, "PC, low lag"),
        Service("GeForce NOW", listOf("com.nvidia.geforcenow"), Glyph.Cloud, Color(0xFF86FF6A), Kind.Cloud, "Cloud gaming"),
        Service("RetroArch", listOf("com.retroarch", "com.retroarch.aarch64", "com.retroarch.ra32"), Glyph.Arcade, Color(0xFFB58CFF), Kind.Retro, "Classic games"),
        Service("Dolphin", listOf("org.dolphinemu.dolphinemu"), Glyph.Fish, Color(0xFF3EB8FF), Kind.Retro, "GameCube, Wii"),
        Service("PPSSPP", listOf("org.ppsspp.ppsspp", "org.ppsspp.ppssppgold"), Glyph.Gamepad, Color(0xFFFFB84D), Kind.Retro, "PSP in 4K"),
        Service("Lemuroid", listOf("com.swordfish.lemuroid"), Glyph.Star, Color(0xFFFF8AD8), Kind.Retro, "Retro games"),
        Service("Play Games", listOf("com.google.android.play.games"), Glyph.Gamepad, Color(0xFF86FF6A), Kind.Store, "Google Play")
    )

    fun serviceOf(pkg: String): Service? = services.firstOrNull { pkg in it.packages }

    private val gameCache = ConcurrentHashMap<String, Boolean>()

    /** True for a game: Android's game category or flag, or one of the known ways to play. */
    fun isGame(context: Context, pkg: String): Boolean = gameCache.getOrPut(pkg) {
        if (serviceOf(pkg) != null) return@getOrPut true
        val info = try {
            context.packageManager.getApplicationInfo(pkg, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return@getOrPut false
        }
        @Suppress("DEPRECATION")
        info.category == ApplicationInfo.CATEGORY_GAME || (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    }

    /** Forgets what it knew of [pkg] (installed again, or removed). */
    fun forget(pkg: String) { gameCache.remove(pkg) }

    // ── Game mode ──

    enum class Mode { Auto, Off }

    private const val PREFS = "neon_os_games"

    // ── Favourites ──

    /**
     * The games marked as favourites in their own options, by the game view's keys ("pc:<key>",
     * "classic:<path>", "app:<pkg>"); null until read. The view's Favourites group follows it.
     */
    var favouritesNow by mutableStateOf<Set<String>?>(null)
        private set

    /** The favourites as kept (no state written: safe to call while a view is drawn). */
    fun readFavourites(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("favourites", null).orEmpty().toSet()

    fun favourites(context: Context): Set<String> = favouritesNow ?: readFavourites(context)

    fun isFavourite(context: Context, key: String): Boolean = key in favourites(context)

    /** The CI's stand-ins, shown as marked (nothing written): the options say On for them too. */
    fun showFavourites(keys: Set<String>) {
        if (favouritesNow == null) favouritesNow = keys
    }

    fun setFavourite(context: Context, key: String, on: Boolean) {
        val now = if (on) favourites(context) + key else favourites(context) - key
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("favourites", now).apply()
        favouritesNow = now
    }

    fun mode(context: Context): Mode =
        if (context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("mode", "auto") == "off") Mode.Off else Mode.Auto

    fun setMode(context: Context, mode: Mode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", if (mode == Mode.Off) "off" else "auto").apply()
        modeNow = mode
    }

    /**
     * A game's own game mode, where one was chosen for it (its options, held OK on its card, or
     * the game bar's Y over it); else the box's.
     */
    fun modeFor(context: Context, pkg: String?): Mode {
        if (pkg == null) return mode(context)
        val own = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("mode:$pkg", null) ?: return mode(context)
        return if (own == "off") Mode.Off else Mode.Auto
    }

    fun setModeFor(context: Context, pkg: String, mode: Mode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode:$pkg", if (mode == Mode.Off) "off" else "auto").apply()
    }

    /**
     * Whether the Guide (PS) button opens the game bar over [pkg], or is left to the game: a game
     * streamed from elsewhere keeps it for its own guide unless chosen otherwise.
     */
    fun barFor(context: Context, pkg: String): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("bar:$pkg", !streams(pkg))

    fun setBarFor(context: Context, pkg: String, on: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("bar:$pkg", on).apply()
    }

    /** Neon Tokyo OS: a faint tick in the controller's hands as A (Cross) chooses on Home, as a console's does. */
    var tickNow by mutableStateOf(true)
        private set
    private var tickRead = false

    fun ticks(context: Context): Boolean {
        if (!tickRead) {
            tickRead = true
            tickNow = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("tick", true)
        }
        return tickNow
    }

    fun setTicks(context: Context, on: Boolean) {
        tickRead = true
        tickNow = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("tick", on).apply()
    }

    /** The tick itself: one short, light pulse (nothing on a controller without motors). */
    @android.annotation.SuppressLint("MissingPermission")
    fun tick(device: InputDevice) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            val manager = device.vibratorManager
            if (manager.vibratorIds.isEmpty()) return
            manager.vibrate(android.os.CombinedVibration.createParallel(android.os.VibrationEffect.createOneShot(16L, 110)))
        }
    }

    /** The mode as last read or set, for the screens that show it. */
    var modeNow by mutableStateOf(Mode.Auto)

    /** The game in front while game mode holds the TV's low-latency mode, or null. */
    var playing by mutableStateOf<String?>(null)

    /** The game in front, whether game mode is on or not (the Guide button and the game bar go by it). */
    @Volatile var inFront: String? = null

    /** When the game in front came to the front ([android.os.SystemClock.elapsedRealtime]), 0 with none. */
    @Volatile var since = 0L

    /** How long the game in front has stood still under the game menu since [since] (not play). */
    @Volatile var pausedMs = 0L

    /** A game that streams from elsewhere (Steam Link, Moonlight, GeForce NOW) has its own guide. */
    fun streams(pkg: String): Boolean = services.any { (it.kind == Kind.Stream || it.kind == Kind.Cloud) && pkg in it.packages }

    /** The last game played, for the Games tab's first card. */
    fun lastPlayed(context: Context): String? = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("last", null)

    /** When [pkg] was last played (started from Home, or seen in front), or 0. */
    fun playedAt(context: Context, pkg: String): Long =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("at:$pkg", 0L)

    fun played(context: Context, pkg: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last", pkg).putLong("lastAt", System.currentTimeMillis())
            .putLong("at:$pkg", System.currentTimeMillis()).apply()
    }

    /** The week a moment falls in, as a number that changes each Monday. */
    internal fun weekOf(millis: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long =
        // (weeks counted on, not numbered in their year: 1 January in the middle of one began the week's
        // play over; day 0 of the count was a Thursday)
        Math.floorDiv(java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay() + 3L, 7L)

    /** The key a classic game's own play time is kept under ([addPlay], [playLine]), by its file. */
    fun classicKey(path: String): String = "classic:$path"

    /** Adds [ms] of play to [pkg]'s time this week (a game leaving the front). */
    fun addPlay(context: Context, pkg: String, ms: Long) {
        if (ms < 30_000L || ms > 24 * 3_600_000L) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val week = weekOf(System.currentTimeMillis())
        val before = if (prefs.getLong("week:$pkg", 0L) == week) prefs.getLong("time:$pkg", 0L) else 0L
        val today = java.time.LocalDate.now().toEpochDay()
        prefs.edit().putString("days:$pkg", daysWith(prefs.getString("days:$pkg", null), today, (ms / 60_000L).toInt().coerceAtLeast(1))).putLong("week:$pkg", week).putLong("time:$pkg", before + ms).putLong("at:$pkg", System.currentTimeMillis()).apply()
        android.os.Handler(android.os.Looper.getMainLooper()).post { played++ }
    }

    /** Bumped as play time is added, for what shows it. */
    var played by mutableStateOf(0)
        private set

    /** Minutes played by day ("20453:35,20454:12", days since 1970), [minutes] more on [today]; two months of them are kept. */
    internal fun daysWith(kept: String?, today: Long, minutes: Int): String {
        val all = java.util.TreeMap(days(kept))
        all[today] = (all[today] ?: 0) + minutes
        return all.tailMap(today - 60L, true).entries.joinToString(",") { "${it.key}:${it.value}" }
    }

    private fun days(kept: String?): Map<Long, Int> = kept.orEmpty().split(',').mapNotNull { d ->
        val (day, m) = d.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        (day.toLongOrNull() ?: return@mapNotNull null) to (m.toIntOrNull() ?: return@mapNotNull null)
    }.toMap()

    /** The minutes in [kept] of the last thirty days up to [today]. */
    internal fun monthOf(kept: String?, today: Long): Int = days(kept).entries.sumOf { (d, m) -> if (d in (today - 29L)..today) m else 0 }

    /** How many minutes [keys] have been played these last thirty days, together. */
    fun monthMinutes(context: Context, keys: Collection<String>): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = java.time.LocalDate.now().toEpochDay()
        return keys.sumOf { monthOf(prefs.getString("days:$it", null), today) }
    }

    /** One line on [pkg]'s play: "Played 2 h 10 min this week", else when it was last played, or null. */
    fun playLine(context: Context, pkg: String, now: Long = System.currentTimeMillis()): String? {
        if (demo) return "Played 3 h 20 min this week"
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val week = weekOf(now)
        val ms = if (prefs.getLong("week:$pkg", 0L) == week) prefs.getLong("time:$pkg", 0L) else 0L
        val minutes = ms / 60_000L
        if (minutes >= 1) return "Played " + (if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min") + " this week"
        val at = prefs.getLong("at:$pkg", 0L).takeIf { it > 0L } ?: return null
        val days = ((now - at) / 86_400_000L).toInt()
        return when {
            days <= 0 -> "Played today"
            days == 1 -> "Played yesterday"
            days < 7 -> "Played $days days ago"
            else -> null
        }
    }

    // ── Controllers ──

    enum class PadKind { PlayStation, EightBitDo, Xbox, Switch, Other }

    /**
     * Whether a pad of [kind] called [name] is printed with Nintendo's letters (B at the bottom, A
     * on the right) while Android reads its buttons by place as an Xbox pad's: a Switch pad, and
     * 8BitDo's Nintendo-style ones (Pro 2, SN30, SF30, N30, Lite, Zero). The Ultimate 2C is
     * printed as an Xbox pad is.
     */
    fun nintendoLetters(kind: PadKind?, name: String?): Boolean = when (kind) {
        PadKind.Switch -> true
        PadKind.EightBitDo -> name != null && Regex("""Pro ?2|SN30|SF30|N30|NES30|Lite|Zero""", RegexOption.IGNORE_CASE).containsMatchIn(name)
        else -> false
    }

    /** A controller that is connected: its name, kind and battery (0..100, null where it doesn't say). */
    data class Pad(val id: Int, val name: String, val kind: PadKind, val battery: Int?, val charging: Boolean = false)

    /** Shown instead of the real ones for the CI's screenshots (`--es games demo`): no controller there. */
    var demo by mutableStateOf(false)

    /**
     * The games' shared state made on the main thread before anything is drawn. Such an object
     * first touched by a worker while a screen was being composed crashed Home ("reading a state
     * that was created after the snapshot was taken": a PC game's cover, CI run 52708183155).
     */
    fun states() {
        SteamArt.came
        PcLibrary.now
        RetroLibrary.now
        RetroCores.getting
        OsShortcuts.changed
        com.lumera.app.overlay.GameClips.changed
    }
    /** The game the CI's demo plays (not on the emulator: the Games tab shows it as played last). */
    const val DEMO_GAME = "com.retroarch"

    // (the owner's own: a PS5 DualSense and an 8BitDo)
    private val demoPads = listOf(
        Pad(-1, "DualSense Wireless Controller", PadKind.PlayStation, 80),
        Pad(-2, "8BitDo Ultimate 2C", PadKind.EightBitDo, 18, charging = true)
    )

    fun kindOf(name: String, vendor: Int): PadKind {
        val n = name.lowercase()
        // (an 8BitDo says its own name in most of its modes; in its Switch or X-input mode it
        // passes for those pads, and is treated as one)
        return when {
            vendor == 0x2dc8 || "8bitdo" in n -> PadKind.EightBitDo
            vendor == 0x054c || "dualsense" in n || "dualshock" in n || n.trim() == "wireless controller" -> PadKind.PlayStation
            vendor == 0x045e || "xbox" in n -> PadKind.Xbox
            vendor == 0x057e || "pro controller" in n || "joy-con" in n -> PadKind.Switch
            else -> PadKind.Other
        }
    }

    fun isPad(device: InputDevice?): Boolean {
        device ?: return false
        if (device.isVirtual) return false
        val s = device.sources
        return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    /**
     * Whether [device] is a part of a connected controller though not the one with its sticks: an
     * 8BitDo's Home may come from a keyboard-like part of its own (function critic 14), the same
     * maker and model as the pad beside it. Asked only of a Home press, never of every key.
     */
    fun isPadsOwn(device: InputDevice?): Boolean {
        device ?: return false
        if (isPad(device)) return true
        if (device.isVirtual || device.vendorId == 0) return false
        return InputDevice.getDeviceIds().any { id ->
            id != device.id && InputDevice.getDevice(id)?.let { it.vendorId == device.vendorId && it.productId == device.productId && isPad(it) } == true
        }
    }

    /** The battery a controller reports, where Android 12 and later can read it. */
    fun batteryOf(device: InputDevice): Pair<Int?, Boolean> {
        if (Build.VERSION.SDK_INT < 31) return null to false
        return runCatching {
            val state = device.batteryState
            if (!state.isPresent) return@runCatching null to false
            val level = state.capacity
            val charging = state.status == android.hardware.BatteryState.STATUS_CHARGING
            (if (level.isNaN()) null else (level * 100f).toInt().coerceIn(0, 100)) to charging
        }.getOrDefault(null to false)
    }

    fun pad(device: InputDevice): Pad {
        val (battery, charging) = batteryOf(device)
        return Pad(device.id, device.name ?: "Controller", kindOf(device.name ?: "", device.vendorId), battery, charging)
    }

    /** The controllers connected now (one entry for each, though Android may list a pad twice). */
    fun pads(context: Context): List<Pad> {
        if (demo) return com.lumera.app.launcher.HomeGamesHook.padLevel?.let { l -> demoPads.mapIndexed { i, p -> if (i == 0) p.copy(battery = kotlin.math.abs(l), charging = l < 0) else p } } ?: demoPads
        val input = context.getSystemService(InputManager::class.java) ?: return emptyList()
        return input.inputDeviceIds.toList()
            .mapNotNull { id -> input.getInputDevice(id)?.takeIf { isPad(it) } }
            .distinctBy { it.descriptor }
            .map { pad(it) }
    }

    fun glyphOf(kind: PadKind): Glyph = when (kind) {
        PadKind.Xbox -> Glyph.Xbox
        else -> Glyph.Gamepad
    }

    /** What the name says plainly: "DualSense" rather than Sony's "Wireless Controller". */
    fun shortName(pad: Pad): String = when {
        pad.kind == PadKind.PlayStation && ("dualsense" in pad.name.lowercase() || pad.name.trim().equals("Wireless Controller", true)) -> "DualSense"
        else -> pad.name.removeSuffix(" Wireless Controller").ifBlank { pad.name }
    }

    // ── Rumble ──

    /**
     * A short rumble in [device]'s hands, where Android 12 can reach its motors: [pulses] beats of
     * [ms] each, as a console says hello to a controller or helps you find one.
     */
    // (a controller's motors are reached through the input system, which asks no VIBRATE of the
    // app; should a TV's build ask it, the rumble is simply left out)
    @android.annotation.SuppressLint("MissingPermission")
    fun rumble(device: InputDevice, pulses: Int = 1, ms: Long = 90L) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            val manager = device.vibratorManager
            val ids = manager.vibratorIds
            if (ids.isEmpty()) return
            val timings = LongArray(pulses * 2) { i -> if (i % 2 == 0) (if (i == 0) 0L else 110L) else ms }
            val amps = IntArray(pulses * 2) { i -> if (i % 2 == 0) 0 else 180 }
            val effect = android.os.VibrationEffect.createWaveform(timings, amps, -1)
            manager.vibrate(android.os.CombinedVibration.createParallel(effect))
        }.onFailure { android.util.Log.w("OsGames", "no rumble for ${device.name}: ${it.message}") }
    }

    /**
     * Helps find the controller [id] (the Games tab's card): it rumbles twice, and its light bar
     * flashes white a few times before going back to its colour.
     */
    fun find(context: Context, id: Int) {
        val device = InputDevice.getDevice(id) ?: return
        rumble(device, pulses = 2, ms = 140L)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val colour = (inFront ?: playing)?.let { gameLight(context, it) } ?: hourLight()
        for (i in 0 until 6) handler.postDelayed({ light(device, if (i % 2 == 0) 0xFFFFFFFF.toInt() else colour) }, i * 220L)
    }

    // ── The light bar (DualSense) and the player light ──

    /** The OS's own colour on a controller's light bar: the deep blue of Deep Blue's night. */
    const val LIGHT_BAR = 0xFF2A7BFF.toInt()

    /** The light of each of Deep Blue's looks, as a light bar shows it (the screen's colour, made bright enough for an LED). */
    private val HOUR_LIGHTS = mapOf(
        "predawn" to 0xFF5A5CFF.toInt(), "dawn" to 0xFFFF8FB0.toInt(), "day" to 0xFF2AC8FF.toInt(),
        "sakura" to 0xFFFF9AD5.toInt(), "winter" to 0xFF9FD8FF.toInt(), "golden" to 0xFFFFA838.toInt(),
        "dusk" to 0xFFA060FF.toInt(), "night" to LIGHT_BAR, "holiday" to 0xFFFF7A30.toInt(), "newyear" to 0xFFFFD27A.toInt(),
        "aurora" to 0xFF5CFFB0.toInt(), "moon" to 0xFFC8D8FF.toInt()
    )

    /**
     * Out of a game, a controller's light bar takes the sea's light of the hour: rose at dawn,
     * clear blue by day, amber at the golden hour, violet at dusk and deep blue at night, turning
     * with Home's own film (or the look it is held on).
     */
    fun hourLight(millis: Long = System.currentTimeMillis()): Int = runCatching {
        val t = com.lumera.app.launcher.glass.DeepBlueTide.turn(millis)
        mixLight(HOUR_LIGHTS[t.from] ?: LIGHT_BAR, HOUR_LIGHTS[t.to] ?: LIGHT_BAR, t.f.toFloat().coerceIn(0f, 1f))
    }.getOrDefault(LIGHT_BAR)

    /** [a] to [b] by [f], channel by channel. */
    fun mixLight(a: Int, b: Int, f: Float): Int {
        fun ch(c: Int, shift: Int) = (c shr shift) and 0xFF
        fun m(shift: Int) = (ch(a, shift) + (ch(b, shift) - ch(a, shift)) * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
    }
    /** In a game whose icon has no colour of its own: the neon pink of Neon Tokyo. */
    const val LIGHT_BAR_GAME = 0xFFFF3D9A.toInt()

    private val gameLights = ConcurrentHashMap<String, Int>()

    /**
     * In a game, the light bar takes the game's own colour, read off its icon (RetroArch's
     * purple-blue, a racing game's red): the brightest strong colour the icon has most of, made
     * vivid enough for an LED. An icon with no such colour (grey, black and white) gives Neon
     * Tokyo's pink. Read once per game.
     */
    fun gameLight(context: Context, pkg: String): Int = gameLights.getOrPut(pkg) {
        // A service the box knows wears its own colour, as its card on the Games tab does (round
        // 33: RetroArch lavender there, its icon's blue in the game bar)
        serviceOf(pkg)?.let { return@getOrPut it.color.toArgb() }
        runCatching {
            val icon = context.packageManager.getApplicationIcon(pkg)
            val bitmap = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            icon.setBounds(0, 0, 48, 48)
            icon.draw(canvas)
            val px = IntArray(48 * 48)
            bitmap.getPixels(px, 0, 48, 0, 0, 48, 48)
            vividOf(px)
        }.getOrNull() ?: LIGHT_BAR_GAME
    }

    /**
     * The strong colour [pixels] have most of, as an LED would show it, or null when they have
     * none: hues in twelve bins, each pixel counted by how strong and bright it is.
     */
    fun vividOf(pixels: IntArray): Int? {
        val weight = FloatArray(12)
        val sumR = FloatArray(12)
        val sumG = FloatArray(12)
        val sumB = FloatArray(12)
        val hsv = FloatArray(3)
        var strong = 0
        for (c in pixels) {
            if ((c ushr 24) < 128) continue
            android.graphics.Color.colorToHSV(c, hsv)
            if (hsv[1] < 0.35f || hsv[2] < 0.35f) continue
            strong++
            val bin = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
            val w = hsv[1] * hsv[2]
            weight[bin] += w
            sumR[bin] += ((c shr 16) and 0xFF) * w
            sumG[bin] += ((c shr 8) and 0xFF) * w
            sumB[bin] += (c and 0xFF) * w
        }
        // (a few coloured pixels in a grey icon are no colour of its own)
        if (strong < pixels.size / 25) return null
        val best = weight.indices.maxByOrNull { weight[it] } ?: return null
        if (weight[best] <= 0f) return null
        val mean = android.graphics.Color.rgb(
            (sumR[best] / weight[best]).toInt().coerceIn(0, 255),
            (sumG[best] / weight[best]).toInt().coerceIn(0, 255),
            (sumB[best] / weight[best]).toInt().coerceIn(0, 255)
        )
        android.graphics.Color.colorToHSV(mean, hsv)
        hsv[1] = hsv[1].coerceAtLeast(0.75f)
        hsv[2] = 1f
        return android.graphics.Color.HSVToColor(hsv)
    }

    private val lightSessions = ConcurrentHashMap<Int, Any>()

    /**
     * Lights [device]'s light bar in [colour] (and its player light as player [player]) where it has
     * lights Android 12 can set: the DualSense's bar. The session stays open, so the colour holds
     * until the next call or the pad goes.
     */
    fun light(device: InputDevice, colour: Int, player: Int = 1) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            val manager = device.lightsManager
            val lights = manager.lights
            if (lights.isEmpty()) return
            val request = android.hardware.lights.LightsRequest.Builder()
            var any = false
            for (l in lights) {
                if (l.hasRgbControl()) {
                    request.addLight(l, android.hardware.lights.LightState.Builder().setColor(colour).build()); any = true
                } else if (l.type == android.hardware.lights.Light.LIGHT_TYPE_PLAYER_ID) {
                    request.addLight(l, android.hardware.lights.LightState.Builder().setPlayerId(player).build()); any = true
                }
            }
            if (!any) return
            val session = (lightSessions[device.id] as? android.hardware.lights.LightsManager.LightsSession)
                ?: manager.openSession().also { lightSessions[device.id] = it }
            session.requestLights(request.build())
        }.onFailure { android.util.Log.w("OsGames", "no light for ${device.name}: ${it.message}") }
    }

    /** The pad went: its light session with it. */
    fun unlight(deviceId: Int) {
        if (Build.VERSION.SDK_INT < 31) return
        (lightSessions.remove(deviceId) as? android.hardware.lights.LightsManager.LightsSession)?.let { runCatching { it.close() } }
    }

    /** Every connected pad's light in the colour for now: pink in a game, the sea's light of the hour otherwise. */
    fun lightAll(context: Context) {
        val input = context.getSystemService(InputManager::class.java) ?: return
        // (in a game, the game's own colour; out of one, the sea's light of the hour)
        val colour = (inFront ?: playing)?.let { gameLight(context, it) } ?: hourLight()
        var player = 0
        input.inputDeviceIds.toList().mapNotNull { input.getInputDevice(it)?.takeIf { d -> isPad(d) } }
            .distinctBy { it.descriptor }
            .forEach { light(it, colour, ++player) }
    }
}
