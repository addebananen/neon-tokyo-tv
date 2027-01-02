package com.lumera.app.launcher

import com.lumera.app.os.osTv

import com.lumera.app.os.noWidow
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.motion.osTrailingFade
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.R
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.ui.components.NeonPalette
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * Neon Tokyo OS: themes, in a picker of their own. A row of cards at the foot of the screen, by
 * kind: Deep Blue's living light (following the sun and the seasons, or one mood held all day),
 * the films, the paintings, the neon skyline and the quiet black. The card in focus is tried on
 * the home screen behind the picker a moment after it lands, as it would really look; OK keeps
 * it, Back leaves everything as it was.
 */

/** What is being tried behind the picker, or null; Home reads each in place of the profile's own. */
internal object OsThemePreview {
    var style by mutableStateOf<HomeStyle?>(null)
    var glass by mutableStateOf<HomeGlass?>(null)
    var focus by mutableStateOf<GlassFocus?>(null)
    var icons by mutableStateOf<IconPack?>(null)
    var tint by mutableStateOf<IconTint?>(null)
    /** The file of a picture of one's own, tried with a look that keeps it. */
    var picture by mutableStateOf<String?>(null)
}

/**
 * The tab the picker opens on next (by its name, "Wake"), for Settings' rows that open one of its
 * tabs and the CI's `--es panel themes:wake`; read once, then back to the picker's own start.
 */
internal object OsThemeStart {
    @Volatile var tab: String? = null

    /** "themes:wake" -> "themes", the tab kept for the picker; any other panel as it is. */
    fun route(panel: String): String {
        if (!panel.startsWith("themes:")) return panel
        val name = panel.substringAfter(':')
        tab = ThemeTab.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.name
        return "themes"
    }

    internal fun take(): String? = tab.also { tab = null }
}

/**
 * Day & night (the Looks tab): Neon Tokyo by day, Still water after sunset, by the sun where the box
 * is. The look for the time of day is put on as Home comes up and, while Home shows, only once it
 * has gone quiet (never under someone's hands); choosing anything in the picker turns it off.
 */
internal object OsDayNight {
    private const val PREFS = "neon_os_day_night"
    const val DAY = "look:neontokyo"
    const val NIGHT = "look:still"
    /** The looks it puts on by day and after sunset (Settings › Look & feel › By day, After sunset). */
    @Volatile var day = DAY
        private set
    @Volatile var night = NIGHT
        private set
    private var loaded = false
    // (after the sun has set and before it rises: dusk and the hour before dawn count as night)
    internal val NIGHT_BEATS = setOf("dusk", "night", "holiday", "newyear", "predawn", "moon")
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private var ticking = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun on(context: Context): Boolean = com.lumera.app.os.NeonOs.active && prefs(context).getBoolean("on", false).also { if (!loaded) load(context) }

    fun load(context: Context) {
        val p = prefs(context)
        OsMyLooks.load(context)
        if (com.lumera.app.os.NeonOs.box) OsPhotoLooks.load(context)
        val keys = lookPicks().map { it.key }
        day = p.getString("day", null)?.takeIf { it in keys } ?: DAY
        night = p.getString("night", null)?.takeIf { it in keys } ?: NIGHT
        keepDay = p.getString("keepDay", null)
        turnAt = p.getString("turn", null)?.takeIf { k -> turns.any { it.key == k } } ?: "sunset"
        loaded = true
        light(p.getBoolean("on", false))
    }

    /** The look for the day ([byDay]) or the night chosen, and put on now if it is that time. */
    fun choose(context: Context, byDay: Boolean, asked: String) {
        if (!com.lumera.app.os.NeonOs.active) return
        // (a look made of a photo is made anew now and then: chosen here it is kept, as one's own)
        val key = OsPhotoLooks.list.firstOrNull { it.look.key == asked }?.let { OsMyLooks.keep(context, it.look, it.look.name) } ?: asked
        prefs(context).edit().putString(if (byDay) "day" else "night", key).noneWorn(prefs(context)).apply()
        load(context)
        android.util.Log.i("OsDayNight", "${if (byDay) "by day" else "after sunset"}: $key")
        follow(context)
    }

    /** The whole looks it can put on (not itself). */
    // (each with its own line, so the caption beside the list tells of the look in focus, as every
    // other value list does: round t7 read After sunset's own line under "Still Water")
    // (one's own first, then those made of one's photos: they were not to be had here at all, critic t13)
    fun choices(): List<SetChoice> = lookPicks().filter { !it.dayNight }.let { all ->
        val (own, rest) = all.partition { it.key.startsWith("mine:") }
        (own + madeOfPhotos().filter { p -> own.none { it.label == p.label } } + rest).map { SetChoice(it.key, it.label, it.blurb.typeset()) }
    }

    fun nameOf(key: String): String = lookPicks().firstOrNull { it.key == key }?.label ?: key

    /** On or off; [worn]: the look for now counts as put on (the picker has just put it on). */
    fun set(context: Context, on: Boolean, worn: Boolean = true) {
        if (!com.lumera.app.os.NeonOs.active) return
        val p = prefs(context)
        if (!on && !p.getBoolean("on", false)) return
        p.edit().putBoolean("on", on).noneWorn(p).apply { if (on && worn) putString(wornBy(HomeProfiles.get(context).active().id), phase()) }.apply()
        android.util.Log.i("OsDayNight", "day & night ${if (on) "on" else "off"}")
        light(on)
        if (on) tick(context)
    }

    // (which look each profile has had put on: with one mark for the box, only the profile in use as
    // the sun turned changed its look, and the others stayed in the day's; the speed critic, round 19)
    private fun wornBy(profile: String) = "worn:$profile"
    private fun android.content.SharedPreferences.Editor.noneWorn(p: android.content.SharedPreferences) = apply {
        p.all.keys.filter { it.startsWith("worn") }.forEach { remove(it) }
    }

    /** Whether the sun is down where the box is (whatever light the sea is held in; the CI's test light counts). */
    fun nightNow(millis: Long = System.currentTimeMillis()): Boolean = runCatching {
        val tide = DeepBlueTide
        if (tide.test.isNotEmpty()) {
            // (the sun as the check has it, not the light a kept day shows in it)
            val t = tide.turn(millis, look = tide.test)
            return@runCatching (if (t.f < 0.5) t.from else t.to) in NIGHT_BEATS
        }
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY) + cal.get(java.util.Calendar.MINUTE) / 60.0
        val tz = cal.timeZone.getOffset(millis) / 3_600_000.0
        val (rise, set) = tide.sunTimes(cal.get(java.util.Calendar.DAY_OF_YEAR), tz)
        hour >= eveningAt(set) || hour < rise - 0.75
    }.getOrDefault(false)

    /** When the evening look comes on (Settings › Look & feel › Evening look): by the sun, or at an hour. */
    @Volatile var turnAt = "sunset"
        private set
    val turns = listOf(
        SetChoice("sunset", "At sunset", osTv("As the sun goes down where the box is")),
        SetChoice("sunset+1", "An hour after sunset", "Once the last of the light has gone"),
        SetChoice("20", "At 20:00", "Every evening at eight, whenever the sun sets"),
        SetChoice("21", "At 21:00", "Every evening at nine, whenever the sun sets"),
        SetChoice("22", "At 22:00", "Every evening at ten, whenever the sun sets")
    )
    /** The clock at which the evening begins with [key] today ("15:55"). */
    fun clockOf(key: String): String = runCatching {
        // (the real sun's: a sea held in one light knows no sunset, and said 00:21)
        val cal = java.util.Calendar.getInstance()
        val h = eveningAt(DeepBlueTide.sunTimes(cal.get(java.util.Calendar.DAY_OF_YEAR), cal.timeZone.getOffset(cal.timeInMillis) / 3_600_000.0).second, key)
        // (as every other sunset on the box says it: 15:35 here and 15:36 there, critic t13)
        OsSky.clock(h)
    }.getOrDefault("")

    private fun eveningAt(set: Double, key: String = turnAt): Double = when (key) {
        "sunset+1" -> set + 1.0
        "20" -> 20.0
        "21" -> 21.0
        "22" -> 22.0
        else -> set
    }

    fun chooseTurn(context: Context, key: String) {
        if (!com.lumera.app.os.NeonOs.active || turns.none { it.key == key }) return
        turnAt = key
        prefs(context).edit().putString("turn", key).apply()
        android.util.Log.i("OsDayNight", "evening look $key")
        follow(context)
    }

    /** The sea's own light with the look: the day's, for as long as the day look is kept after dark. */
    private fun light(on: Boolean) { DeepBlueTide.dayKept = on && com.lumera.app.os.NeonOs.active && keptDay() && nightNow() }

    /** The look just turned to with the evening or the morning, said on Home once it is awake: "Evening look", "Still Water". */
    class Turned(val evening: Boolean, val look: String)
    var turned by mutableStateOf<Turned?>(null)

    private fun phase() = if (nightNow() && !keptDay()) "night" else "day"

    /**
     * The evening a time belongs to, by its date twelve hours before: from noon one day to noon the
     * next is one evening, so a night that runs past midnight stays one; [ahead]: by day, the evening
     * still to come (today's).
     */
    private fun evening(millis: Long, ahead: Boolean): String {
        val at = if (ahead) millis else millis - 12 * 3_600_000L
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date(at))
    }

    @Volatile private var keepDay: String? = null

    /** Whether the day look is kept this evening (Settings › Look & feel › Keep the day look tonight). */
    fun keptDay(millis: Long = System.currentTimeMillis()): Boolean {
        val kept = keepDay ?: return false
        return kept == evening(millis, ahead = !nightNow(millis))
    }

    /**
     * The day look kept for this evening ([keep]), or the evening given back to the sun: for a late
     * film or friends round, without turning Day & night off and on again. Asked again each evening.
     */
    fun keepDayTonight(context: Context, keep: Boolean) {
        if (!com.lumera.app.os.NeonOs.active) return
        val now = System.currentTimeMillis()
        keepDay = if (keep) evening(now, ahead = !nightNow(now)) else null
        prefs(context).edit().putString("keepDay", keepDay).apply()
        android.util.Log.i("OsDayNight", if (keep) "day look kept tonight ($keepDay)" else "tonight by the sun again")
        light(on(context))
        follow(context)
    }

    /**
     * When it next turns, in the OS's clock ("Evening look from 16:05", "Day look from 08:12"),
     * by the sun where the box is; null where the sea is held in a test light (round t2: nothing
     * said when the look would turn).
     */
    fun nextTurn(millis: Long = System.currentTimeMillis()): String? = runCatching {
        if (keptDay(millis)) return@runCatching "The day look kept tonight"
        if (DeepBlueTide.test.isNotEmpty()) return@runCatching null
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        val tz = cal.timeZone.getOffset(millis) / 3_600_000.0
        val (rise, set) = DeepBlueTide.sunTimes(cal.get(java.util.Calendar.DAY_OF_YEAR), tz)
        val night = nightNow(millis)
        val at = if (night) rise - 0.75 else eveningAt(set)
        val text = OsSky.clock(at)
        if (night) "Day look from $text" else "Evening look from $text"
    }.getOrNull()

    /** The look for now put on, where the sun has turned since the last one ([quietOnly]: only on a quiet Home). */
    fun follow(context: Context, quietOnly: Boolean = false) {
        if (!on(context)) return
        val app = context.applicationContext
        DeepBlueTide.load(app)
        tick(app)
        light(true)
        val now = phase()
        val p = prefs(app)
        val profiles = HomeProfiles.get(app)
        val profile = profiles.active()
        if (p.getString(wornBy(profile.id), null) == now) return
        if (quietOnly && !HomeAmbient.on) return
        val pick = lookPicks().firstOrNull { it.key == if (now == "night") night else day } ?: return
        val first = p.getString(wornBy(profile.id), null) == null
        putOn(app, profiles, profile, pick, scheduled = true)
        p.edit().putString(wornBy(profile.id), now).apply()
        // (only where the sun turned it: not as it is switched on or its looks are chosen)
        if (!first) turned = Turned(now == "night", pick.label)
        android.util.Log.i("OsDayNight", "put on the $now look (${pick.key})")
    }

    /** Looked at again every five minutes while it is on. */
    private fun tick(context: Context) {
        if (ticking) return
        ticking = true
        val app = context.applicationContext
        ticker.postDelayed(object : Runnable {
            override fun run() {
                if (!on(app)) { ticking = false; return }
                ticking = false
                follow(app, quietOnly = true)
            }
        }, 5 * 60_000L)
    }
}

/** One card in the picker: a style, and for Deep Blue the light it holds (empty = follow the sun). */
internal class OsTheme(
    val key: String,
    val style: HomeStyle,
    val light: String?,
    val name: String,
    val blurb: String,
    val tags: List<String>,
    val group: String
)

private const val DEEP = "Deep Blue · living light"

private fun deep(light: String, name: String, blurb: String, tag: String) =
    OsTheme("deepblue:$light", HomeStyle.DeepBlue, light, name, blurb, listOf("Living film", tag, "Liquid glass"), DEEP)

/** The themes, in the order the picker shows them. */
internal val OsThemes: List<OsTheme> by lazy {
    // (the TV app's OS look plays Deep Blue as it was filmed: the relight by sun and season needs
    // the SK3's GPU, so its lights are not offered on the TCL)
    if (com.lumera.app.os.NeonOs.lite) return@lazy allThemes().filter { it.light.isNullOrEmpty() && it.style in HomeStyle.choices }.map {
        if (it.key != "deepblue") it else OsTheme(
            it.key, it.style, it.light, it.name,
            "The girl adrift under the sea, in 4K at 60 frames as it was filmed, drifting behind Home all day.",
            listOf("Living film", "4K60", "Liquid glass"), "Films"
        )
    }
    // (on the SK3 its own films, and none of the paintings Adrian took off it: 2026-12-24)
    allThemes().filter { it.style in HomeStyle.choices }
}

private fun allThemes(): List<OsTheme> =
    listOf(
        OsTheme(
            "deepblue", HomeStyle.DeepBlue, "", "Deep Blue",
            "The girl adrift under the sea, relit by the real sun and sky: dawn, golden hour, neon nights, rain, storms and snow as they come, the full moon, northern lights, Christmas and New Year.",
            listOf("Living film", "Turns with the sun", "Seasons"), DEEP
        ),
        deep("night", "Deep Blue Night", "The sea after dark, lit in neon from far away, all day long.", "Always night"),
        deep("dawn", "Deep Blue Dawn", "The first cold light reaching down through the water.", "Always dawn"),
        deep("golden", "Deep Blue Golden Hour", "Warm low sun through the surface, the shafts turned to gold.", "Always golden"),
        deep("dusk", "Deep Blue Dusk", "The last violet light of the day, the rim of every shape glowing.", "Always dusk"),
        deep("winter", "Deep Blue Winter", "Ice-blue water and marine snow drifting through the light.", "Snow"),
        deep("sakura", "Deep Blue Sakura", "Spring light with cherry petals sinking slowly past.", "Petals"),
        deep("holiday", "Deep Blue Holiday", "Christmas under the sea: warm fairy lights drifting through midnight water, snow falling, red and gold neon at the edges.", "Fairy lights"),
        deep("newyear", "Deep Blue New Year", "New Year's Eve under the sea: fireworks bursting over the surface in gold, magenta and ice, seen through the water, a salvo at midnight.", "Fireworks"),
        deep("moon", "Deep Blue Full Moon", "A full moon over the sea: its silver light coming down through the surface in one cold shaft, the water quiet and pale, the shapes rimmed in white.", "Moonlight"),
        deep("aurora", "Deep Blue Northern Lights", "A clear winter night under the sea: green curtains of the northern lights folding over the surface, violet in the far water, their glow on every shape.", "Northern lights"),
        deep("day", "Deep Blue As Filmed", "The film just as it was made, untouched by the clock.", "As filmed"),
        OsTheme(
            "icelake", HomeStyle.IceLake, null, "Ice Lake",
            HomeStyle.IceLake.blurb + ".", listOf("Living film", "Liquid glass"), "Films"
        ),
        OsTheme("falls", HomeStyle.Falls, null, "Silent Falls", HomeStyle.Falls.blurb + ".", listOf("Living film", "Painted", "Liquid glass"), "Films"),
        OsTheme("sakuratree", HomeStyle.SakuraTree, null, "Sakura Tree", HomeStyle.SakuraTree.blurb + ".", listOf("Living film", "Painted", "Liquid glass"), "Films"),
        OsTheme("blocksunset", HomeStyle.BlockSunset, null, "Block Sunset", HomeStyle.BlockSunset.blurb + ".", listOf("Living film", "Golden hour", "Liquid glass"), "Films"),
        OsTheme("synthwave", HomeStyle.Synthwave, null, "Synthwave", HomeStyle.Synthwave.blurb + ".", listOf("Living film", "Retro", "Liquid glass"), "Films"),
        OsTheme("aurora", HomeStyle.Aurora, null, "Aurora", HomeStyle.Aurora.blurb + ".", listOf("Painting", "Moving light", "Liquid glass"), "Paintings"),
        OsTheme("dusk", HomeStyle.Dusk, null, "Golden Dusk", HomeStyle.Dusk.blurb + ".", listOf("Painting", "Moving light"), "Paintings"),
        OsTheme("nature", HomeStyle.Nature, null, "Nature", HomeStyle.Nature.blurb + ".", listOf("Photo", "Slow drift", "Frosted glass"), "Paintings"),
        OsTheme("neon", HomeStyle.Neon, null, "Neon", HomeStyle.Neon.blurb + ".", listOf("Drawn live", "Follows the focus"),
            // (alone in its row on the SK3 now Clean is off it)
            if (com.lumera.app.os.NeonOs.box) "Drawn live" else "Neon & quiet"),
        OsTheme("clean", HomeStyle.Clean, null, "Clean", HomeStyle.Clean.blurb + ".", listOf("Still", "Frosted glass"), "Neon & quiet")
    )

/**
 * The whole look (the picker's Looks tab) [profile] wears now, by its name, or null when what it
 * wears is no one look whole: so the Control Center calls it what the picker does (round 23: the
 * picker ticked "Neon Tokyo" while the Control Center said "Deep Blue").
 */
internal fun wornLookName(context: android.content.Context, profile: HomeProfile): String? = WornNames.of(context, profile, "look") { lookNameOf(context, profile) }

/**
 * Neon Tokyo OS: the names Settings and the Control Center say of what a profile wears. Each was found
 * by making every card of the picker again, a dozen times for one page of Settings (speed critic,
 * round 30); kept here by everything it hangs on, so it is never out of date.
 */
private object WornNames {
    private val kept = java.util.concurrent.ConcurrentHashMap<List<Any?>, String>()

    inline fun of(context: Context, profile: HomeProfile, what: String, find: () -> String?): String? {
        if (!com.lumera.app.os.NeonOs.box) return find()
        val app = context.applicationContext
        val key = runCatching {
            DeepBlueTide.load(app); QuietClock.load(app); com.lumera.app.os.OsAppLooks.load(app); OsMyLooks.load(app); OsPhotoLooks.load(app); HomeMotion.load(app)
            listOf(
                what, profile, DeepBlueTide.hold, QuietClock.face, com.lumera.app.dream.NeonDreamStyle.get(app), HomeMotion.wake, com.lumera.app.os.OsSounds.voice,
                com.lumera.app.os.OsAppLooks.youTube.value, com.lumera.app.os.OsAppLooks.film.value, OsDayNight.on(app), OsMyLooks.list, OsPhotoLooks.list
            )
        }.getOrNull() ?: return find()
        kept[key]?.let { return it.ifEmpty { null } }
        val found = find()
        if (kept.size > 120) kept.clear()
        kept[key] = found.orEmpty()
        return found
    }
}

private fun lookNameOf(context: android.content.Context, profile: HomeProfile): String? = runCatching {
    val app = context.applicationContext
    DeepBlueTide.load(app)
    QuietClock.load(app)
    com.lumera.app.os.OsAppLooks.load(app)
    OsMyLooks.load(app)
    val inUse = OsThemes.firstOrNull { it.style == profile.style && (it.light == null || it.light == DeepBlueTide.hold) }
        ?: OsThemes.first { it.style == profile.style || it.style == HomeStyle.DeepBlue }
    if (com.lumera.app.os.NeonOs.box) OsPhotoLooks.load(app)
    (lookPicks() + madeOfPhotos()).firstOrNull { wears(app, profile, inUse, it) }?.label
}.getOrNull()

/** A look is in use only when everything it puts on is what the box has now. */
private fun wears(context: android.content.Context, profile: HomeProfile, inUse: OsTheme, p: ThemePick): Boolean =
    // (Day & night is in use while it turns the looks; the look it has put on then isn't chosen on its own)
    if (p.dayNight || (p.look && OsDayNight.on(context))) p.dayNight && OsDayNight.on(context) else
    (if (p.photo != null) profile.background != null && (profile.background == p.photo || profile.background == p.photoFrom) else (profile.background == null || p.theme == null) && p.theme === inUse) &&
        p.glass == profile.glassLook && p.icons == profile.icons &&
        (p.icons == IconPack.Neon || p.tint == profile.tint) && (p.motion == null || p.motion == profile.focusMotion) &&
        p.clock == QuietClock.face &&
        // (the album as the screensaver is the household's own pictures, in any look: the first photo sent
        // from the phone turned "Neon Tokyo" into "Your Mix", run 1067)
        com.lumera.app.dream.NeonDreamStyle.get(context).let { now -> p.dream == now || com.lumera.app.os.NeonOs.box && now == com.lumera.app.dream.NeonDreamStyle.ALBUM } &&
        p.wake == HomeMotion.let { it.load(context); it.wake } && p.sound == com.lumera.app.os.OsSounds.voice &&
        (p.yt == null || p.yt == com.lumera.app.os.OsAppLooks.youTube.value) &&
        (p.film == null || p.film == com.lumera.app.os.OsAppLooks.film.value.ifEmpty { com.lumera.app.os.NeonOs.baseThemeId })

/** The card in use on a tab: what [profile] wears there now (the first card when nothing matches). */
private fun inUseOn(context: Context, profile: HomeProfile, inUse: OsTheme, tab: ThemeTab, picks: List<ThemePick>): ThemePick = when (tab) {
    ThemeTab.Looks -> picks.firstOrNull { wears(context, profile, inUse, it) } ?: picks.first()
    ThemeTab.Wallpaper -> picks.firstOrNull { it.key == OWN_PHOTO && profile.background != null } ?: picks.first { it.theme === inUse }
    ThemeTab.Glass -> picks.firstOrNull { it.glass == profile.glassLook } ?: picks.first()
    ThemeTab.Icons -> picks.firstOrNull { it.icons == profile.icons && (it.icons == IconPack.Neon || it.tint == profile.tint) } ?: picks.first()
    ThemeTab.Motion -> picks.firstOrNull { it.motion == profile.focusMotion } ?: picks.first()
    ThemeTab.Clock -> picks.firstOrNull { it.clock == QuietClock.face } ?: picks.first()
    ThemeTab.Screensaver -> com.lumera.app.dream.NeonDreamStyle.get(context).let { now -> picks.firstOrNull { it.dream == now } } ?: picks.first()
    ThemeTab.Wake -> HomeMotion.let { it.load(context); picks.firstOrNull { p -> p.wake == it.wake } } ?: picks.first()
    ThemeTab.Sound -> picks.firstOrNull { it.sound == com.lumera.app.os.OsSounds.voice } ?: picks.first()
    ThemeTab.YouTube -> picks.firstOrNull { it.yt == com.lumera.app.os.OsAppLooks.youTube.value } ?: picks.first()
    // (no box-wide look yet: each profile wears its own, Deep Blue unless changed)
    ThemeTab.Films -> com.lumera.app.os.OsAppLooks.film.value.ifEmpty { com.lumera.app.os.NeonOs.baseThemeId }.let { now -> picks.firstOrNull { it.film == now } } ?: picks.first()
}

/**
 * What [profile] wears on one of the picker's tabs ("Wake", "Glass"...), by the name its card in
 * the picker says, for Settings' Look & feel rows; null for a whole look not worn whole.
 */
internal fun wornOn(context: Context, profile: HomeProfile, tab: String): String? = WornNames.of(context, profile, tab) { nameOn(context, profile, tab) }

private fun nameOn(context: Context, profile: HomeProfile, tab: String): String? = runCatching {
    val t = ThemeTab.entries.firstOrNull { it.name == tab } ?: return@runCatching null
    val app = context.applicationContext
    DeepBlueTide.load(app)
    QuietClock.load(app)
    com.lumera.app.os.OsAppLooks.load(app)
    OsMyLooks.load(app)
    val inUse = inUseOf(profile)
    // (a look made of one's photo is a look like any other: Settings said "Your own mix" of one, run 1039)
    if (t == ThemeTab.Looks && com.lumera.app.os.NeonOs.box) OsPhotoLooks.load(app)
    val picks = picksOf(app, t, profile, inUse).let { if (t == ThemeTab.Looks) it + madeOfPhotos() else it }
    if (t == ThemeTab.Looks && picks.none { wears(app, profile, inUse, it) }) return@runCatching null
    inUseOn(app, profile, inUse, t, picks).label
}.getOrNull()

/** The picker's cards on one of its tabs as a list of values for a Settings row, and what choosing one does. */
internal class TabValues(val choices: List<SetChoice>, val chosen: String, val chosenTitle: String, val choose: (String) -> Unit)

/**
 * The cards of the picker's tab [tab] ("Glass", "Icons", "Motion"...) for [profile], as a value
 * list in Settings: the same cards in the same order under the same names (round t1: the profile
 * editor said "Original" and "Soft glass" for the picker's "As Drawn" and "Soft Glass", and left
 * out the motion in use), the one it wears ticked, and choosing one putting it on as OK in the
 * picker does.
 */
internal fun tabValues(context: Context, profiles: HomeProfiles, profile: HomeProfile, tab: String): TabValues? = runCatching {
    val t = ThemeTab.entries.firstOrNull { it.name == tab } ?: return@runCatching null
    val app = context.applicationContext
    DeepBlueTide.load(app)
    QuietClock.load(app)
    com.lumera.app.os.OsAppLooks.load(app)
    val inUse = inUseOf(profile)
    val picks = picksOf(app, t, profile, inUse)
    val now = inUseOn(app, profile, inUse, t, picks)
    // (the blurbs without their full stop, as every caption in Settings is written: round t3)
    TabValues(picks.map { SetChoice(it.key, it.label, it.blurb.typeset().removeSuffix(".")) }, now.key, now.label) { key ->
        val pick = picks.firstOrNull { it.key == key } ?: return@TabValues
        putOn(app, profiles, profiles.profiles.value.firstOrNull { it.id == profile.id } ?: profile, pick)
    }
}.getOrNull()

/** Whether [profile] has a picture of its own behind Home (not a video, which has no still to show small). */
private fun ownPicture(profile: HomeProfile): Boolean = profile.background?.let { !isVideo(it) } == true

/** The cards of a tab. */
private fun picksOf(context: Context, tab: ThemeTab, profile: HomeProfile, inUse: OsTheme): List<ThemePick> = when (tab) {
    ThemeTab.Looks -> lookPicks()
    ThemeTab.Wallpaper -> ownPhotoPicks(profile) + wallpaperPicks()
    ThemeTab.Glass -> glassPicks(if (ownPicture(profile)) "your photo" else inUse.name)
    ThemeTab.Icons -> iconPicks()
    ThemeTab.Motion -> motionPicks(profile.glassLook == HomeGlass.Liquid)
    ThemeTab.Clock -> clockPicks()
    ThemeTab.Screensaver -> dreamPicks(context, inUse.name, ownPicture(profile))
    ThemeTab.Wake -> wakePicks()
    ThemeTab.Sound -> soundPicks()
    ThemeTab.YouTube -> youTubePicks()
    ThemeTab.Films -> filmPicks()
}

/** The name a profile's theme goes by in the OS, with Deep Blue's held light. */
internal fun osThemeName(style: HomeStyle, light: String = DeepBlueTide.hold): String = OsThemes.firstOrNull {
    it.style == style && (it.light == null || it.light == light)
}?.name ?: style.title

/** The same, short: what its look is called on its card ("Northern Lights" in the guide was "Deep Blue Northern Lights" in Settings). */
internal fun osThemeShort(style: HomeStyle, light: String = DeepBlueTide.hold): String =
    osThemeName(style, light).let { n -> if (n.startsWith("Deep Blue ")) n.removePrefix("Deep Blue ") else n }

/** The kinds of theme the picker offers, one tab each. */
internal enum class ThemeTab(val title: String, val use: String) {
    // (a new tab gets its line in OsGuide.themes: what the guided start says of it)
    // (each by the name Settings' rows give it too, round t1)
    Looks("Look", "Use this look"),
    Wallpaper("Wallpaper", "Use this wallpaper"),
    Glass("Glass", "Use this glass"),
    Icons("Icons", "Use these icons"),
    Motion("Motion", "Use this motion"),
    Clock("Clock", "Use this clock"),
    Screensaver("Screensaver", "Use this screensaver"),
    Wake("Wake", "Wake this way"),
    Sound("Sound", "Use these sounds"),
    YouTube("YouTube", "Use on YouTube"),
    Films("Films", "Use in the film app")
}

/** The picker's words with their apostrophes typeset (the styles' own blurbs are shared with the TV app). */
private fun String.typeset(): String = replace('\'', '\u2019').noWidow()

/** Words a card's name keeps small in title case ("Follows the Day"). */
private val SMALL_WORDS = setOf("a", "an", "the", "of", "to", "in", "on", "and", "as", "at", "for", "by", "with")

/** A card's name in title case, as every look is named ("Northern Lights", "Night Drive"), whichever tab it is on. */
private fun String.titled(): String = split(' ').mapIndexed { i, w ->
    if (w.isEmpty() || w[0].isUpperCase() || (i > 0 && w.lowercase() in SMALL_WORDS)) w else w.replaceFirstChar { it.uppercaseChar() }
}.joinToString(" ")

/** One card of any tab: what it is called, what it says, and what OK puts on the profile. */
private class ThemePick(
    val key: String,
    name: String,
    label: String,
    val blurb: String,
    val tags: List<String>,
    val group: String,
    val theme: OsTheme? = null,
    val glass: HomeGlass? = null,
    val motion: GlassFocus? = null,
    val clock: String? = null,
    val dream: String? = null,
    val icons: IconPack? = null,
    val tint: IconTint? = null,
    val sound: com.lumera.app.os.OsSounds.Voice? = null,
    val wake: String? = null,
    /** A look for the OS's YouTube ([com.lumera.app.youtube.ui.YtLooks]) or its film app (a theme id). */
    val yt: String? = null,
    val film: String? = null,
    /** A whole look: every field above at once. */
    val look: Boolean = false,
    /** Day & night: the whole look for the time of day, turned by the sun ([OsDayNight]). */
    val dayNight: Boolean = false,
    /** A picture of one's own kept in the look, behind Home in place of [theme]; which of the album's; and the file it was kept from. */
    val photo: String? = null,
    val album: String? = null,
    val photoFrom: String? = null
) {
    val name = name.titled()
    val label = if (key == OsMyLooks.MIX) label else label.titled()

    /** The same look as one to put on, not the card that deals the next. */
    fun worn() = ThemePick(
        "mine:mix", name, name, blurb, tags, group, theme, glass, motion, clock, dream, icons, tint, sound, wake, yt, film, look = true
    )
}

/** The picture of one's own Home wears behind the picker (its key from [roomWallpaper]), or null: what a card lays on Home's wallpaper lies on it. */
private val LocalHomePicture = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** The cards here lie on the picture of its own [profile] has behind Home, when it has one. */
@Composable
private fun OnHomePicture(profile: HomeProfile, content: @Composable () -> Unit) {
    val own = if (ownPicture(profile)) roomWallpaper(profile) else null
    androidx.compose.runtime.CompositionLocalProvider(LocalHomePicture provides own, content = content)
}

/** The wallpaper Home wears now, on a card: a picture of one's own, or [theme]'s. */
@Composable
private fun WornPicture(theme: OsTheme) {
    val own = LocalHomePicture.current
    if (own != null) OwnPictureOf(own) else ThemePicture(theme)
}

/** A picture of one's own behind Home, from the album (the box alone): OK opens the album to choose it. */
private const val OWN_PHOTO = "own:photo"
/** Before the file of a picture of one's own, where a wallpaper is told by its key. */
private const val OWN_FILE = "own:file:"
private const val OWN_ALBUM = "dream:album"
private fun ownPhotoPicks(profile: HomeProfile): List<ThemePick> = if (!com.lumera.app.os.NeonOs.box) emptyList() else listOf(
    ThemePick(
        OWN_PHOTO, "Your photo", if (profile.background?.let { isVideo(it) } == true) "Your video" else "Your photo",
        "A picture of your own behind Home. One with the pixels fills the screen, a smaller one stands at its real size in its own light.",
        listOf("Your own", "Full resolution"), "Yours"
    )
)

private fun wallpaperPicks(): List<ThemePick> = OsThemes.map {
    ThemePick(it.key, it.name, it.name.removePrefix("Deep Blue ").ifBlank { it.name }, it.blurb, it.tags, it.group, theme = it)
}

private fun glassPicks(on: String): List<ThemePick> {
    val group = "On $on"
    return listOf(
        ThemePick("glass:liquid", "Liquid glass", "Liquid glass", "Clear glass lit at its rim, a gloss across the top and every app's own icon on it.", listOf("Clear", "Lit rim", "Own icons"), group, glass = HomeGlass.Liquid),
        ThemePick("glass:soft", "Soft glass", "Soft glass", "Frosted glass with a little of liquid glass's rim and gloss: calmer, the picture softer behind it.", listOf("Frosted", "Soft rim"), group, glass = HomeGlass.Soft),
        ThemePick("glass:frost", "Frost", "Frost", "Smoked glass the picture shows through, white signs on it and a white plate behind whatever has the focus.", listOf("Smoked", "White focus"), group, glass = HomeGlass.Frost),
        ThemePick("glass:off", "Lit edges", "Lit edges", "No glass at all: the theme's own dark tiles, lit along their edges in its colour.", listOf("Solid", "Neon edges"), group, glass = HomeGlass.Off)
    )
}

/**
 * The apps' icons on Home's tiles: their own (as drawn, or remixed into one set of colours, as an
 * 80s record sleeve or an arcade screen), or Neon Tokyo's own line signs. Each card shows three apps.
 */
private fun iconPicks(): List<ThemePick> {
    fun own(t: IconTint, name: String, blurb: String, vararg tags: String) =
        ThemePick("icons:original:${t.key}", name, name, blurb, tags.toList(), "Their own icons", icons = IconPack.Original, tint = t)
    fun remix(t: IconTint, blurb: String, vararg tags: String) =
        ThemePick("icons:original:${t.key}", t.title, t.title, blurb, tags.toList(), "Remixed", icons = IconPack.Original, tint = t)
    return listOf(
        own(IconTint.Own, "As drawn", "Every app's own icon, as its makers drew it, under a flare of liquid glass.", "Original", "Liquid glass"),
        own(IconTint.Vivid, "Vivid", "The apps' own icons with their colours turned up, bright against the dark sea.", "Original", "Bolder colour"),
        own(IconTint.Night, "Night", "The apps' own icons dimmed and cooled a little: quiet for a dark room.", "Original", "Softer"),
        remix(IconTint.Synthwave, "Every icon in deep violet and hot pink, as on an 80s record sleeve.", "Remix", "80s"),
        remix(IconTint.Ice, "Every icon from midnight blue to ice cyan, one cold set with Deep Blue.", "Remix", "Cool"),
        remix(IconTint.Sunset, "Every icon from wine red to warm amber, as the sun goes down over the bay.", "Remix", "Warm"),
        remix(IconTint.Sakura, "Every icon from plum to blossom pink, as cherry petals in spring light.", "Remix", "Spring"),
        remix(IconTint.Arcade, "Green phosphor on black, as an arcade screen.", "Remix", "Retro"),
        remix(IconTint.Mono, "Black and white, clean: the picture behind keeps all the colour.", "Remix", "Calm"),
        ThemePick(
            "icons:neon", "Neon signs", "Neon signs",
            "Line signs drawn for Neon Tokyo, white on the glass and lit in each app's own colour as the focus lands.",
            listOf("Drawn for Neon Tokyo", "Line icons"), "Drawn for Neon Tokyo", icons = IconPack.Neon, tint = IconTint.Own
        )
    )
}

/**
 * YouTube's looks: its night and the light its focus is drawn in, in other colours (YouTube's red
 * stays in all), and one that lights the night with the video in focus. For the whole box.
 */
private fun youTubePicks(): List<ThemePick> = com.lumera.app.youtube.ui.YtLooks.all.map {
    ThemePick("youtube:${it.key}", it.title, it.title, it.blurb, it.tags, if (it.ambient) "Living" else "Night colours", yt = it.key)
} + ThemePick(
    "youtube:${com.lumera.app.os.OsAppLooks.FOLLOW_DAY}", "Follows the day", "Follows the day",
    "YouTube's own by day, gold at golden hour, neon violet at dusk and the sea's deep blue at night, by the real sunrise and sunset.",
    listOf("Living", "Turns with the sun"), "Living", yt = com.lumera.app.os.OsAppLooks.FOLLOW_DAY
)

/**
 * The film app's looks: Deep Blue's glass with the backdrop, the panels and the light in focus in
 * another colour. For every profile on the box.
 */
private fun filmPicks(): List<ThemePick> = com.lumera.app.ui.theme.DefaultThemes.OS_LOOKS.map {
    val (blurb, tags) = when (it.id) {
        "deep_blue" -> "The sea's blue through frosted glass, white writing and an ice-blue light in focus." to listOf("Default", "Calm")
        "glass_midnight" -> "Graphite and white, as quiet as a cinema before the lights go down." to listOf("Neutral", "Dark room")
        "glass_ice" -> "Frost over dark water: the light in focus a cold, clear white-blue." to listOf("Cool", "Clear")
        "glass_aurora" -> "Northern lights: green and teal over a dark sea." to listOf("Green", "Night sky")
        "glass_ember" -> "Embers and lamplight: warm amber on brown-black, for late films." to listOf("Warm", "Evening")
        "glass_sakura" -> "Cherry blossom at dusk: soft pink on plum." to listOf("Pink", "Spring")
        "glass_ultraviolet" -> "Violet light, as a city after the rain." to listOf("Violet", "City")
        else -> "Neon Tokyo's own magenta and cyan on a black night, in glass instead of tubes." to listOf("Magenta", "Neon")
    }
    ThemePick("films:${it.id}", it.name, it.name, blurb, tags, if (it.category == "dark") "Calm" else "Colour", film = it.id)
} + ThemePick(
    "films:${com.lumera.app.os.OsAppLooks.FOLLOW_DAY}", "Follows the day", "Follows the day",
    if (com.lumera.app.os.NeonOs.lite) "Pink at dawn, ice on winter days, amber at golden hour, violet at dusk and the sea's blue at night: the film app turns with the sun." else "Pink at dawn, ice on winter days, amber at golden hour, violet at dusk and the sea's blue at night: the film app turns with the sun, as Home's sea does.",
    listOf("Living", "Turns with the sun"), "Living", film = com.lumera.app.os.OsAppLooks.FOLLOW_DAY
)

/**
 * How the box's sounds are played: the approved set as it is, a little lower and slower, a little
 * higher, at half the level, or none. Each card plays OK's drop in its voice as it settles in focus.
 */
private fun soundPicks(): List<ThemePick> {
    val group = "Interface sounds"
    fun pick(v: com.lumera.app.os.OsSounds.Voice, blurb: String, vararg tags: String) =
        ThemePick("sound:${v.key}", v.title, v.title, blurb, tags.toList(), group, sound = v)
    return listOf(
        pick(com.lumera.app.os.OsSounds.Voice.Soft, "Faint ticks as the focus moves, a small drop of water on OK and a lower one on Back.", "Faint", "Water"),
        pick(com.lumera.app.os.OsSounds.Voice.Wood, "A marimba played gently: a small knock as the focus moves, one warm wooden note on OK, little runs as panels open and close.", "Wooden", "Warm notes"),
        pick(com.lumera.app.os.OsSounds.Voice.Warm, "The same sounds a little lower and slower, rounder through a TV's own speakers.", "Lower", "Rounder"),
        pick(com.lumera.app.os.OsSounds.Voice.Light, "The same sounds a little higher and quieter, quick under the fingers.", "Higher", "Quick"),
        pick(com.lumera.app.os.OsSounds.Voice.Whisper, "Half as loud: there when the room is quiet, gone under anything playing.", "Very faint"),
        pick(com.lumera.app.os.OsSounds.Voice.Off, "No interface sounds at all; the film start keeps its own.", "Silent")
    )
}

/**
 * Whole looks: a wallpaper with the glass, icons, motion, clock, screensaver, wake and sounds that
 * go with it, and the looks of YouTube and the film app to match, put on together. A motion is
 * left as it is where the look's glass can't play one.
 */
private fun lookPicks(): List<ThemePick> {
    val group = "Everything together"
    // What each look dresses YouTube and the film app in (its key: YouTube's look, then the film app's)
    val apps = mapOf(
        "neontokyo" to ("deep_blue" to "deep_blue"),
        "still" to ("oled" to "glass_midnight"),
        "aurora" to ("deep_blue" to "glass_aurora"),
        "holiday" to ("tokyo_red" to "glass_ember"),
        "midnight" to ("synthwave" to "glass_neon_night"),
        "sunset" to ("theatre" to "glass_ember"),
        "sakura" to ("classic" to "glass_sakura"),
        "ice" to ("oled" to "glass_ice"),
        "arcade" to ("oled" to "glass_aurora"),
        "minimal" to ("classic" to "glass_midnight")
    )
    fun look(
        key: String, name: String, blurb: String, tags: List<String>, wallpaper: String,
        glass: HomeGlass, icons: IconPack, tint: IconTint, motion: GlassFocus?, clock: String,
        dream: String, wake: String, sound: com.lumera.app.os.OsSounds.Voice
    ) = ThemePick(
        "look:$key", name, name, blurb, tags, group,
        theme = OsThemes.firstOrNull { it.key == wallpaper } ?: OsThemes.first { it.key == "deepblue" }, glass = glass, motion = motion, clock = clock, dream = dream,
        icons = icons, tint = tint, sound = sound, wake = wake,
        yt = apps[key]?.first, film = apps[key]?.second, look = true
    )
    val home = com.lumera.app.dream.NeonDreamStyle.HOME
    // (the SK3 has no Golden Dusk or Clean any more: Sunset drive and Minimal wear its own films)
    val box = com.lumera.app.os.NeonOs.box
    val every = listOf(
        look(
            "neontokyo", "Neon Tokyo", if (com.lumera.app.os.NeonOs.lite) "The OS as it was made: Deep Blue, liquid glass and every app's own icon, the neon sign as the TV comes on."
                else "The OS as it was made: Deep Blue following the sun, liquid glass and every app's own icon, the neon sign as the box wakes.",
            listOf("Deep Blue", "Liquid glass", "Neon sign"), "deepblue", HomeGlass.Liquid, IconPack.Original, IconTint.Own, GlassFocus.Depth, "classic", home, "neon", com.lumera.app.os.OsSounds.Voice.Soft
        ),
        look(
            "still", "Still Water", if (com.lumera.app.os.NeonOs.lite) "For late evenings: soft glass, quieter icons, a bedside clock, the rising tide as it wakes and sounds at a whisper."
                else "For late evenings: the sea held at night, soft glass, quieter icons, a bedside clock, the rising tide as it wakes and sounds at a whisper.",
            listOf("Calm", "Night", "Whisper"), "deepblue:night", HomeGlass.Soft, IconPack.Original, IconTint.Night, null, "centre", home, "tide", com.lumera.app.os.OsSounds.Voice.Whisper
        ),
        look(
            "aurora", "Northern lights", "The sea under the northern lights all night, icons in ice, a ring in the water as the focus lands and a bedside clock.",
            listOf("Aurora", "Ice icons", "Water"), "deepblue:aurora", HomeGlass.Liquid, IconPack.Original, IconTint.Ice, GlassFocus.Drop, "centre", home, "tide", com.lumera.app.os.OsSounds.Voice.Soft
        ),
        look(
            "holiday", "Holiday", "Christmas under the sea: fairy lights in the water, icons warm as candlelight, a breathing light in focus and warmer sounds.",
            listOf("Christmas", "Warm"), "deepblue:holiday", HomeGlass.Liquid, IconPack.Original, IconTint.Sunset, GlassFocus.Breathe, "classic", home, "neon", com.lumera.app.os.OsSounds.Voice.Warm
        ),
        look(
            "midnight", "Neon City", osTv("The city drawn live: the neon skyline, line signs lit in each app's colour, a neon tube clock and the skyline when the box rests."),
            listOf("Neon", "Line signs", "Skyline"), "neon", HomeGlass.Liquid, IconPack.Neon, IconTint.Own, GlassFocus.Rim, "neon", com.lumera.app.dream.NeonDreamStyle.SKYLINE, "neon", com.lumera.app.os.OsSounds.Voice.Light
        ),
        look(
            "sunset", "Sunset drive", if (box) "The synthwave drive into a striped sun, icons remixed from wine red to amber, the stacked clock and a night drive when the box rests."
                else osTv("Golden Dusk's painted sky, icons remixed from wine red to amber, the stacked clock and a night drive when the box rests."),
            listOf("Warm", if (box) "Synthwave" else "Painting", "Night drive"), if (box) "synthwave" else "dusk", HomeGlass.Liquid, IconPack.Original, IconTint.Sunset, GlassFocus.Glow, "stacked", com.lumera.app.dream.NeonDreamStyle.DRIVE, "neon", com.lumera.app.os.OsSounds.Voice.Warm
        ),
        look(
            "sakura", "Sakura", "Spring under the sea: cherry petals sinking through the light, every icon in blossom pink, a breathing light in focus and a glass dial.",
            listOf("Spring", "Petals", "Blossom icons"), "deepblue:sakura", HomeGlass.Liquid, IconPack.Original, IconTint.Sakura, GlassFocus.Breathe, "dial", home, "tide", com.lumera.app.os.OsSounds.Voice.Light
        ),
        look(
            "ice", "Ice", "Ice Lake's frozen water behind smoked glass, every icon from midnight blue to ice cyan, a glass dial for the clock, the rising tide as it wakes.",
            listOf("Cool", "Frost", "Glass dial"), "icelake", HomeGlass.Frost, IconPack.Original, IconTint.Ice, null, "dial", home, "tide", com.lumera.app.os.OsSounds.Voice.Light
        ),
        look(
            "arcade", "Arcade", osTv("The neon city on dark tiles lit at their edges, green phosphor icons as on an arcade screen, and the box comes on as an old set warming up."),
            listOf("Retro", "Lit edges", "Old TV"), "neon", HomeGlass.Off, IconPack.Original, IconTint.Arcade, null, "neon", com.lumera.app.dream.NeonDreamStyle.SKYLINE, "crt", com.lumera.app.os.OsSounds.Voice.Light
        ),
        look(
            "minimal", "Minimal", if (box) "Quiet and grey: Silent Falls behind frosted glass, black and white icons, no intro and the quietest sounds."
                else "Clean and still: frosted glass, black and white icons, no intro and the quietest sounds. All the colour is in what you watch.",
            listOf(if (box) "Quiet" else "Still", "Mono", "Instant"), if (box) "falls" else "clean", HomeGlass.Frost, IconPack.Original, IconTint.Mono, null, "classic", home, "off", com.lumera.app.os.OsSounds.Voice.Whisper
        )
    )
    // (the looks made of one of Deep Blue's lights are the SK3's: on the TCL the film plays as filmed)
    val relit = setOf("aurora", "holiday", "sakura")
    val all = if (com.lumera.app.os.NeonOs.lite) every.filter { it.key.removePrefix("look:") !in relit } else every
    // Day & night: the OS as made by day and Still water after sunset, put on by themselves as the
    // sun goes (OsDayNight); tried on as the one for now
    fun named(key: String, or: String) = all.firstOrNull { it.key == key } ?: all.first { it.key == or }
    val byDay = named(OsDayNight.day, OsDayNight.DAY)
    val byNight = named(OsDayNight.night, OsDayNight.NIGHT)
    val now = if (OsDayNight.nightNow()) byNight else byDay
    val dayNight = ThemePick(
        "look:daynight", "Day & night", "Day & night",
        // (the pair is chosen in Settings › Look & feel once it is on)
        if (byDay.key == OsDayNight.DAY && byNight.key == OsDayNight.NIGHT)
            osTv("Neon Tokyo by day and Still Water after sunset, by the sun where the box is: the glass, the icons, the wake and the sounds turn calmer for the evening by themselves. Choose the two in Settings \u203a Look & feel.")
        else osTv("${byDay.label} by day and ${byNight.label} after sunset, by the sun where the box is, each put on whole by itself as the sun goes.") +
            (OsDayNight.nextTurn()?.let { " $it." } ?: ""),
        listOf("Turns with the sun", "Automatic"), group,
        theme = now.theme, glass = now.glass, motion = now.motion, clock = now.clock, dream = now.dream,
        icons = now.icons, tint = now.tint, sound = now.sound, wake = now.wake, yt = now.yt, film = now.film,
        look = true, dayNight = true
    )
    return myLookPicks() + all.take(2) + dayNight + all.drop(2)
}

/** The looks kept in Settings ([OsMyLooks]), whole looks of the person's own, first among the Looks. */
private fun myLookPicks(): List<ThemePick> = OsMyLooks.list.reversed().mapNotNull { savedPick(it, "Your own look:") }

/** The Looks tab's first group: everything there that is the person's own. */
private const val YOURS = "Yours"

/** A look put together from its pieces' keys as a card: one kept, what is worn now, or a mix just dealt. */
private fun savedPick(s: OsMyLooks.Saved, opens: String, vararg tags: String, group: String = YOURS): ThemePick? = runCatching {
    // (a look kept on a wallpaper since taken off the box wears Deep Blue in its place)
    val theme = OsThemes.firstOrNull { it.key == s.theme } ?: OsThemes.first { it.key == "deepblue" }
    // (its own picture, or, where the file is gone, the wallpaper that lay under it)
    val photo = s.photo?.takeIf { java.io.File(it).exists() } ?: s.from?.takeIf { s.photo != null && java.io.File(it).exists() }
    val glass = HomeGlass.valueOf(s.glass)
    val voice = com.lumera.app.os.OsSounds.Voice.valueOf(s.sound)
    val wake = when (s.wake) {
        "neon" -> osTv("the neon sign as the box wakes")
        "tide" -> "the rising tide as it wakes"
        "crt" -> "the old TV as it wakes"
        "day" -> "a wake that follows the day"
        else -> "straight to Home as it wakes"
    }
    val on = when (glass) {
        HomeGlass.Off -> "on its own lit tiles"
        HomeGlass.Frost -> "behind frosted glass"
        HomeGlass.Soft -> "behind soft glass"
        HomeGlass.Liquid -> "behind liquid glass"
    }
    ThemePick(
        s.key, s.name, if (s.key == OsMyLooks.MIX) "Mix Me a Look" else s.name,
        "$opens ${if (photo != null) "a picture of your own" else theme.name} $on, $wake and ${voice.title.lowercase()} sounds.",
        tags.toList().ifEmpty { listOf("Yours") } + if (photo != null) "Your photo" else theme.name.removePrefix("Deep Blue ").ifBlank { theme.name }, group,
        theme = theme, glass = glass, motion = s.motion?.let { GlassFocus.valueOf(it) }, clock = s.clock, dream = s.dream,
        icons = IconPack.valueOf(s.icons), tint = IconTint.valueOf(s.tint), sound = voice, wake = s.wake,
        yt = s.yt, film = s.film, look = true,
        photo = photo, album = s.album, photoFrom = s.from
    )
}.getOrNull()

/** The Looks tab's second group on the box: whole looks made from the album's photos. */
private const val FROM_PHOTOS = "From your photos"

/** The looks made of the person's own photos, none where there are none. */
private fun madeOfPhotos(): List<ThemePick> = if (OsPhotoLooks.list.isEmpty()) emptyList() else photoLookPicks(OsPhotoLooks.list, true).filter { it.look }

/** The looks made of the person's own photos ([OsPhotoLooks]), or, with no photo to make one of, the way to send some. */
private fun photoLookPicks(made: List<OsPhotoLooks.Made>, any: Boolean): List<ThemePick> = if (!com.lumera.app.os.NeonOs.box) emptyList() else
    made.mapNotNull { m -> savedPick(m.look, "Its own colours all through the box:", *listOfNotNull("Made of its light", m.day).toTypedArray(), group = FROM_PHOTOS) }.ifEmpty {
        listOf(ThemePick(
            OWN_PHOTO, "A look from your photo", "A look from your photo",
            if (any) "The box is reading the light in your pictures: in a moment there are looks made of them here."
            else "Send a picture from your phone, and the box dresses itself in its colours: the glass, the icons, the clock, the sounds and the apps.",
            listOf("Your own", "One press"), FROM_PHOTOS
        ))
    }

/** [look] put on the profile that is home, whole, from outside the picker (the album's own page). */
internal fun putOnLook(context: Context, look: OsMyLooks.Saved) {
    val profiles = HomeProfiles.get(context)
    savedPick(look, "")?.let { putOn(context.applicationContext, profiles, profiles.active(), it) }
}

/** The wallpaper card [profile] wears now, by its key, for a look kept from it. */
internal fun wornThemeKey(profile: HomeProfile): String = inUseOf(profile).key

/** How the TV wakes: the neon sign (the film start), the rising tide, or straight to Home. */
private fun wakePicks(): List<ThemePick> {
    val group = osTv("As the box wakes")
    return listOf(
        ThemePick(
            "wake:neon", "Neon sign", "Neon sign",
            "A spark at the horizon draws out into a tube, the rainy city comes up in its light, Neon Tokyo lights in glass letters with a greeting for the hour, and the city tears open onto Home.",
            listOf("Bright", "With sound", "Three seconds"), group, wake = "neon"
        ),
        ThemePick(
            "wake:tide", "Rising tide", "Rising tide",
            "The night holds a moment with the greeting in small letters, then opens from the middle as a ring of light spreading on water, Home coming up inside it.",
            listOf("Calm", "Soft sound", "Two seconds"), group, wake = "tide"
        ),
        ThemePick(
            "wake:crt", "Old TV", "Old TV",
            "A point of light in the dark glass draws out into a line, the picture opens out of it bright and settles as an old set warms up, the greeting in the corner in the set's own green letters.",
            listOf("Retro", "With sound", "Three seconds"), group, wake = "crt"
        ),
        // (the wake for the hour: round t1 asked for one that knows the evening)
        ThemePick(
            "wake:day", "Follows the day", "Follows the day",
            osTv("The neon sign while the sun is up, the rising tide after it has set: the box wakes bright by day and quietly in the evening, by itself."),
            listOf("Turns with the sun", "Neon sign", "Rising tide"), group, wake = "day"
        ),
        ThemePick(
            "wake:off", "Straight to Home", "Straight to Home",
            osTv("No intro at all: Home is there the moment the box wakes."),
            listOf("Instant", "No sound"), group, wake = "off"
        )
    )
}

/** The faces the quiet Home's clock can wear (Home goes quiet after a minute and a half with no key). */
private fun clockPicks(): List<ThemePick> = QuietClock.faces.map {
    ThemePick("clock:${it.key}", it.name, it.name, it.blurb, it.tags, "When Home goes quiet", clock = it.key)
}

/** What plays when the TV rests: Home's own wallpaper, the neon skyline, the night drive, or a video of yours. */
private fun dreamPicks(context: android.content.Context, wallpaper: String, own: Boolean = false): List<ThemePick> {
    val group = osTv("When the box rests")
    return listOfNotNull(
        if (own) ThemePick(
            "dream:home", "Your photo, resting", "Your photo",
            "The picture you have behind Home, on its own: the rows and the glass gone, a quiet clock in its corner.",
            listOf("Calm", "Follows your wallpaper"), group, dream = com.lumera.app.dream.NeonDreamStyle.HOME
        ) else ThemePick(
            "dream:home", "$wallpaper, resting", wallpaper,
            "Home's own wallpaper plays on alone, the rows and the glass gone" + (if (wallpaper.startsWith("Deep Blue")) ", the sea keeping its light of the hour." else "."),
            listOf("Calm", "Follows your wallpaper"), group, dream = com.lumera.app.dream.NeonDreamStyle.HOME
        ),
        ThemePick(
            "dream:skyline", "Neon skyline", "Neon skyline",
            "The Neon Tokyo night: an 80s sun going down behind the towers, a neon clock and now and then a shooting star.",
            listOf("Neon", "Clock"), group, dream = com.lumera.app.dream.NeonDreamStyle.SKYLINE
        ),
        ThemePick(
            "dream:drive", "Night drive", "Night drive",
            "A slow drive into the city at night along a neon expressway, the towers coming closer and the lights going by.",
            listOf("Motion", "Neon"), group, dream = com.lumera.app.dream.NeonDreamStyle.DRIVE
        ),
        if (com.lumera.app.os.NeonOs.box) ThemePick(
            OWN_ALBUM, "Your album", "Your album",
            "Your own pictures whole, on this day in other years, as a mosaic, a gallery wall, prints on a table, a contact sheet, rivers, lanterns, or a little of each. Each in its real resolution.",
            listOf("Your own", "Eight views"), group, dream = com.lumera.app.dream.NeonDreamStyle.ALBUM
        ) else null,
        if (com.lumera.app.dream.DreamVideo.exists(context)) ThemePick(
            "dream:video", "Your video", "Your video",
            "The video you sent from your phone, on a loop and without sound.",
            listOf("Your own"), group, dream = com.lumera.app.dream.NeonDreamStyle.VIDEO
        ) else null
    )
}

private fun motionPicks(liquid: Boolean): List<ThemePick> {
    val group = "As the focus lands"
    val extra = if (liquid) emptyList() else listOf("Turns on liquid glass")
    fun pick(m: GlassFocus, blurb: String, vararg tags: String) =
        ThemePick("motion:${m.key}", m.title, m.title, blurb, tags.toList() + extra, group, motion = m)
    return GlassFocus.choices.sortedBy { if (it == GlassFocus.Depth) 0 else 1 }.map { m ->
        when (m) {
            GlassFocus.Depth -> pick(m, "The glass tips in from where the focus came and stands up, then floats with a slow sway, the icon hovering above it.", "Parallax", "Floating")
            GlassFocus.Glow -> pick(m, "The tile grows a little and a light sweeps across it once.", "Calm")
            GlassFocus.Breathe -> pick(m, "A light sweeps across, then the light inside breathes slowly while the tile has the focus.", "Calm", "Breathing light")
            GlassFocus.Tilt -> pick(m, "The tile leans toward where the focus came from and straightens, a spot of light sliding across.", "Lean")
            GlassFocus.Liquid -> pick(m, "Lands like a drop of water: squashed, stretched and settled, the icon bobbing with it.", "Playful")
            GlassFocus.Rim -> pick(m, "A light runs once round the rim of the glass.", "Rim light")
            GlassFocus.Drop -> pick(m, "A ring spreads from the middle inside the glass, as a drop falling into water.", "Water")
            GlassFocus.Layers -> pick(m, "The icon lifts off the glass with a soft shadow under it.", "Lift")
        }
    }
}

/** The wallpaper card [profile] wears now (Deep Blue with its held light). */
private fun inUseOf(profile: HomeProfile): OsTheme =
    OsThemes.firstOrNull { it.style == profile.style && (it.light == null || it.light == ProfileOwn.light(profile)) }
        ?: OsThemes.first { it.style == profile.style || it.style == HomeStyle.DeepBlue }

/** The wallpaper [profile] wears, by its card's key, and that card's small picture ([context] null: only if it is read already). */
internal fun roomWallpaper(profile: HomeProfile): String =
    profile.background?.takeIf { !isVideo(it) }?.let { OWN_FILE + it } ?: inUseOf(profile).key
internal fun roomPicture(context: Context?, key: String): ImageBitmap? {
    ThemeThumbs.cached(ThemeThumbs.nowKey(key))?.let { return it }
    if (key.startsWith(OWN_FILE)) return if (context == null) null else ThemeThumbs.file(key, key.removePrefix(OWN_FILE))
    val theme = OsThemes.firstOrNull { it.key == key } ?: return null
    if (context == null) return null
    val look = if (theme.style != HomeStyle.DeepBlue) null else if (theme.light.isNullOrEmpty()) DeepBlueTide.turn().nearest else theme.light
    return ThemeThumbs.load(context, ThemeThumbs.nowKey(key), theme.style, look)
}

/** The same picture as wide as a screen, for who stands before it: read afresh, kept by nobody but the page that shows it. */
internal fun wideRoomPicture(context: Context, key: String): ImageBitmap? {
    if (key.startsWith(OWN_FILE)) return ThemeThumbs.wideFile(key.removePrefix(OWN_FILE))
    val theme = OsThemes.firstOrNull { it.key == key } ?: return null
    val look = if (theme.style != HomeStyle.DeepBlue) null else if (theme.light.isNullOrEmpty()) DeepBlueTide.turn().nearest else theme.light
    return ThemeThumbs.read(context, key, theme.style, look, WIDE)
}
private const val WIDE = 1280

/** A picture of one's own behind Home, small, by its key from [roomWallpaper]. */
@Composable
internal fun OwnPictureOf(key: String) {
    val context = LocalContext.current
    val picture by androidx.compose.runtime.produceState(roomPicture(null, key), key) {
        value = roomPicture(null, key) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { roomPicture(context.applicationContext, key) }
    }
    picture?.let { androidx.compose.foundation.Image(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
}

/** Nothing tried stays on Home: its own look again, in its own voice. */
private fun clearTried() {
    OsThemePreview.style = null
    OsThemePreview.picture = null
    OsThemePreview.glass = null
    OsThemePreview.focus = null
    OsThemePreview.icons = null
    OsThemePreview.tint = null
    com.lumera.app.os.OsSounds.trying = null
    DeepBlueTide.trying = null
}

/** [pick] tried on Home behind, without keeping it. */
private fun tryOn(pick: ThemePick) {
    if (pick.key == OWN_PHOTO) { OsThemePreview.style = null; DeepBlueTide.trying = null }
    if (pick.theme != null) OsThemePreview.picture = pick.photo
    pick.theme?.let { theme ->
        OsThemePreview.style = theme.style
        DeepBlueTide.trying = theme.light?.takeIf { theme.style == HomeStyle.DeepBlue }
    }
    pick.glass?.let { OsThemePreview.glass = it }
    pick.motion?.let { OsThemePreview.focus = it }
    pick.icons?.let { OsThemePreview.icons = it; OsThemePreview.tint = pick.tint }
    // a sound set is heard, not seen: its drop plays once, and every press after it is in its voice
    // (a whole look only changes the voice: running along the looks plays no drops)
    pick.sound?.let { if (!pick.look) com.lumera.app.os.OsSounds.taste(it); com.lumera.app.os.OsSounds.trying = it }
    if (pick.look && pick.motion == null) OsThemePreview.focus = null
    android.util.Log.i("OsThemes", "trying ${pick.key}")
}

/**
 * [pick] put on [profile] (and on the box, for what is box-wide) for good. Choosing anything turns
 * Day & night off, as a choice of one's own; Day & night itself turns it on ([scheduled]: put on by it).
 */
private fun putOn(context: Context, profiles: HomeProfiles, profile: HomeProfile, pick: ThemePick, scheduled: Boolean = false) {
    // One's own pictures are chosen in the album, where they can be seen
    if (pick.key == OWN_PHOTO || pick.key == OWN_ALBUM) { com.lumera.app.album.AlbumActivity.open(context, if (pick.key == OWN_PHOTO) "photos" else "view"); return }
    if (!scheduled) OsDayNight.set(context, pick.dayNight)
    pick.theme?.let { theme ->
        // (a wallpaper chosen takes the place of a picture of one's own; Day & night's turns leave it)
        // (chosen by hand it stays: no picture of the album comes in over it in the morning)
        if (!scheduled && com.lumera.app.album.AlbumWallpaper.changesDaily(context)) com.lumera.app.album.AlbumStore.set(context) { it.copy(daily = false) }
        if (pick.photo != null) com.lumera.app.album.AlbumWallpaper.wornAgain(context, profile.id, pick.album, pick.photo)
        // (a look kept with a picture of one's own puts that very picture up; its file is the look's, never the profile's to delete)
        profiles.edit(profile.id) { p -> p.wearing(theme.style).let { if (scheduled) it else it.copy(background = pick.photo) } }
        if (theme.style == HomeStyle.DeepBlue) DeepBlueTide.choose(context.applicationContext, theme.light.orEmpty())
    }
    pick.glass?.let { glass -> profiles.edit(profile.id) { it.copy(glass = glass) } }
    pick.icons?.let { pack -> profiles.edit(profile.id) { it.copy(icons = pack, tint = pick.tint ?: IconTint.Own) } }
    pick.clock?.let { QuietClock.choose(context.applicationContext, it) }
    pick.sound?.let { com.lumera.app.os.OsSounds.choose(context.applicationContext, it) }
    pick.dream?.let { com.lumera.app.dream.NeonDreamStyle.set(context.applicationContext, it) }
    pick.wake?.let { HomeMotion.setWake(context.applicationContext, it) }
    pick.yt?.let { com.lumera.app.os.OsAppLooks.chooseYouTube(context.applicationContext, it) }
    pick.film?.let { com.lumera.app.os.OsAppLooks.chooseFilm(context.applicationContext, it) }
    // A motion plays on liquid glass only, so choosing one puts the tiles in liquid glass
    pick.motion?.takeIf { !pick.look || pick.glass == HomeGlass.Liquid }?.let { motion ->
        profiles.edit(profile.id) { p -> p.copy(focus = motion, glass = if (p.glassLook == HomeGlass.Liquid) p.glass else HomeGlass.Liquid) }
    }
    android.util.Log.i("OsThemes", "chose ${pick.key}")
    // (a whole look chosen by hand signs itself over Home, once)
    if (pick.look && !scheduled) LookSign.light(pick.name, signLight(pick))
}

/**
 * The turn of Day & night shown on Home at any hour (Settings › Day & night › See the evening
 * come): the day's look, then the evening's, each signing its name. Nothing is kept: when it is
 * over, or a press ends it, Home is as it was.
 */
internal suspend fun playDayTurn(context: Context) {
    OsDayNight.load(context)
    val looks = lookPicks() + madeOfPhotos()
    try {
        for (evening in listOf(false, true)) {
            val pick = looks.firstOrNull { it.key == if (evening) OsDayNight.night else OsDayNight.day } ?: continue
            // (over a picture of one's own the evening comes in it first, its gold and then its night, and the
            // glass and the icons turn with the last of it: they had turned over a beach at midday, critic t15)
            if (HomeProfiles.get(context).active().background != null && pick.photo == null) PhotoEvening.play(evening)
            tryOn(pick)
            // (a picture of one's own stays behind both, as Day & night's own turns leave it: only the rest changes)
            val own = HomeProfiles.get(context).active().background != null && pick.photo == null
            if (own) { OsThemePreview.style = null; DeepBlueTide.trying = null }
            // (a sea that follows the sun stands in the hour that is told of, not in this one)
            if (!own && pick.theme?.style == HomeStyle.DeepBlue && pick.theme.light.isNullOrEmpty()) DeepBlueTide.trying = if (evening) "night" else "day"
            delay(900)
            // (behind a picture of one's own it is the hour that shows, no look's own world: "Neon Tokyo" was lit
            // over a beach at sunset, round 67)
            LookSign.light(if (own) (if (evening) "Evening" else "Daytime") else pick.name, signLight(pick))
            android.util.Log.i("OsDayNight", "shows the ${if (evening) "evening" else "day"} (${pick.key})")
            delay(if (evening) 6_500 else 4_200)
        }
    } finally { PhotoEvening.played(); clearTried() }
}

/** The light a look signs itself in: its photo's, its icons' where they are remixed, or its wallpaper's. */
private fun signLight(pick: ThemePick): Color {
    OsPhotoLooks.list.firstOrNull { it.look.key == pick.key || (pick.album != null && it.id == pick.album) }?.let { return OsPhotoLooks.tubeOf(it.light) }
    val own = pick.theme?.style?.look?.accent ?: Color(0xFF6EC8FF)
    return pick.tint?.takeIf { it != IconTint.Mono }?.glow(own) ?: own
}

/**
 * Every part of [profile]'s look back as the OS was made (Neon Tokyo, Day & night off): Settings ›
 * Look & feel › Start again from Neon Tokyo (round t3 asked for a way back from any mix).
 */
internal fun putOnFirstLook(context: Context, profiles: HomeProfiles, profile: HomeProfile) {
    val pick = lookPicks().firstOrNull { it.key == OsDayNight.DAY } ?: return
    putOn(context.applicationContext, profiles, profile, pick)
}

/** The whole looks the first-run welcome offers: the OS as made, two most unlike it, and beside them one made of the person's own photo. */
private val WELCOME_LOOKS = listOf("look:neontokyo", "look:aurora", "look:sakura")

/**
 * The first-run welcome's look step: four whole looks as the picker's cards, each tried on Home
 * behind a moment after the focus lands on it, and put on with OK. [first] goes on the look worn
 * now (Neon Tokyo on a new box); [onFocused] hears each card's name and blurb as it is reached.
 */
@Composable
internal fun WelcomeLooks(
    profiles: HomeProfiles,
    profile: HomeProfile,
    first: FocusRequester,
    onFocused: (name: String, blurb: String) -> Unit,
    onChosen: (name: String) -> Unit,
    onTried: (OsTheme?, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    remember { DeepBlueTide.load(context.applicationContext) }
    remember { QuietClock.load(context.applicationContext) }
    remember { com.lumera.app.os.OsAppLooks.load(context.applicationContext) }
    remember { OsMyLooks.load(context.applicationContext) }
    remember { OsPhotoLooks.load(context.applicationContext) }
    // (the box can be one's own from its very first evening: OK sends a photo from the phone, and
    // back here its card is the look made of it)
    val lives = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lives) { lives.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { OsPhotoLooks.refresh(context.applicationContext) } }
    val made = OsPhotoLooks.list
    val offered = remember { lookPicks().filter { it.key in WELCOME_LOOKS }.sortedBy { WELCOME_LOOKS.indexOf(it.key) } }
    val picks = remember(made) { offered + photoLookPicks(made, false).take(1) }
    val worn = remember(profile) { inUseOf(profile).let { inUse -> picks.firstOrNull { wears(context, profile, inUse, it) } } }
    val start = worn ?: picks.first()
    var focused by remember { mutableStateOf<ThemePick?>(null) }
    // (the photo's look has come while its card had the focus: it is the one tried now)
    LaunchedEffect(picks) { if (focused != null && focused !in picks) focused = picks.last() }
    LaunchedEffect(focused) {
        val pick = focused ?: return@LaunchedEffect
        onFocused(pick.name, OsGuide.looks[if (pick.key == OWN_PHOTO) "photo" else if (pick.key.startsWith(OsPhotoLooks.KEY)) "photo:made" else pick.key] ?: pick.blurb.typeset())
        // (its own picture behind the welcome at once: Home takes seconds to put a look on)
        onTried(pick.theme, pick.key)
        delay(350)
        tryOn(pick)
        // (Home's blurred still behind the welcome is taken again at once, not at its next turn)
        HomeSheets.touch()
    }
    DisposableEffect(Unit) { onDispose { clearTried() } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { picks.chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        pair.forEach { pick ->
            ThemeCard(
                pick.label,
                inUse = pick === worn,
                modifier = if (pick === start) Modifier.focusRequester(first) else Modifier,
                waiting = pick === start && focused == null,
                onFocus = { focused = pick },
                onPick = {
                    if (pick.key == OWN_PHOTO) com.lumera.app.album.AlbumActivity.open(context, "photos", add = true)
                    else {
                        putOn(context, profiles, profile, pick)
                        clearTried()
                        onChosen(pick.name)
                    }
                }
            ) { k -> CardPicture(pick, inUseOf(profile), k, mark = false) }
        }
    } } }
}

/**
 * What a look of one's own photo is, before there is a photo: Home dressed in the colours of each
 * of the card's three prints, one after the other (the prints alone said nothing, critic t14).
 */
@Composable
private fun PhotoLooksShown() {
    val prints = remember {
        listOf(
            listOf(Color(0xFF2A0F4F), Color(0xFFB0307E), Color(0xFFFFB066)) to IconTint.Sunset,
            listOf(Color(0xFF0B2A3D), Color(0xFF1C8A96), Color(0xFFBFF3E6)) to IconTint.Ice,
            listOf(Color(0xFF14264F), Color(0xFF6D3B7D), Color(0xFFFF8A6B)) to IconTint.Synthwave
        )
    }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { if (!com.lumera.app.os.OsAccess.still) while (true) { delay(1_900); at = (at + 1) % prints.size } }
    // (all three there from the start, each seen in turn: one put up as its turn came stood with its first
    // tile empty until the icon was coloured, round 67)
    prints.forEachIndexed { i, (colours, tint) ->
        val seen by animateFloatAsState(if (i == at) 1f else 0f, tween(520), label = "PhotoLooks")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen }.background(Brush.verticalGradient(colours))) { LookHome(HomeGlass.Liquid, IconPack.Original, tint) }
    }
}

/** The whole look [key] on the room's TV (300 dp across): Home in it, then all else it dresses. */
@Composable
internal fun LookOnTv(key: String, profile: HomeProfile) {
    if (key == OWN_PHOTO) { Magnified(300.dp) { PhotoLooksShown() }; return }
    val pick = remember(key) { (lookPicks() + madeOfPhotos()).firstOrNull { it.key == key } } ?: return
    OnHomePicture(profile) { LargePicture(pick, remember(profile) { inUseOf(profile) }, profile, wide = 300.dp) }
}

/**
 * The picker, over Home with nothing dimmed. Eleven tabs: whole looks (all of the rest put on
 * together), the wallpaper (Deep Blue's living light, the films, the paintings, neon and quiet),
 * the glass the tiles and menus are made of, the apps' icons on them (their own, remixed, or neon
 * line signs), the motion a tile plays as the focus lands, the face of the clock when Home goes
 * quiet, the screensaver when the TV rests, the way it wakes, the voice of the box's sounds, and
 * the looks of the OS's own YouTube and film app (drawn on their cards, worn the next time they open).
 * It opens on the wallpaper. The card in focus is tried on Home itself after 350 ms at rest (a fast run along the row doesn't swap films under it at every card); a motion plays on
 * its own card. OK keeps it, Back leaves everything as it was.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun OsThemeSheet(profiles: HomeProfiles, profile: HomeProfile, onDismiss: () -> Unit) {
    val context = LocalContext.current
    remember { DeepBlueTide.load(context.applicationContext) }
    remember { QuietClock.load(context.applicationContext) }
    remember { com.lumera.app.os.OsAppLooks.load(context.applicationContext) }
    remember { OsMyLooks.load(context.applicationContext) }
    val inUse = remember(profile.style) { inUseOf(profile) }
    // (on Wallpaper, unless Settings or the CI asked for another tab)
    var tab by remember { mutableStateOf(OsThemeStart.take()?.let { n -> ThemeTab.entries.firstOrNull { it.name == n } } ?: ThemeTab.Wallpaper) }
    // A mix dealt for the Looks tab: OK on the card that mixes deals the next one, shown beside it as a look
    val dealt = remember { ArrayDeque<String>() }
    fun deal(): OsMyLooks.Saved {
        val now = java.util.Calendar.getInstance()
        return OsLookMix.deal(OsThemes.map { it.key }, dealt.toList() + inUse.key, now.get(java.util.Calendar.MONTH), now.get(java.util.Calendar.DAY_OF_MONTH))
            .also { dealt.addLast(it.theme); while (dealt.size > 5) dealt.removeFirst() }
    }
    /** The mix with its wallpaper kept and the rest dealt again ([wallpaper]), or the rest kept on another wallpaper. */
    fun dealAgain(of: OsMyLooks.Saved, wallpaper: Boolean): OsMyLooks.Saved {
        val now = java.util.Calendar.getInstance()
        return OsLookMix.again(of, wallpaper, OsThemes.map { it.key }, dealt.toList(), now.get(java.util.Calendar.MONTH), now.get(java.util.Calendar.DAY_OF_MONTH))
            .also { if (!wallpaper) { dealt.addLast(it.theme); while (dealt.size > 5) dealt.removeFirst() } }
    }
    var mix by remember { mutableStateOf(deal()) }
    // (back from the album, opened from its card: what it wears there may be another)
    var fromAlbum by remember { mutableStateOf(0) }
    // Looks made of the album's photos. Those that come while the row stands wait until they push no
    // card in focus away: taken up on another tab, or with the focus on what stands before them
    remember { OsPhotoLooks.load(context.applicationContext) }
    LaunchedEffect(fromAlbum) { OsPhotoLooks.refresh(context.applicationContext) }
    var photoLooks by remember { mutableStateOf(OsPhotoLooks.list) }
    val anyPhoto = remember(fromAlbum) { com.lumera.app.os.NeonOs.box && com.lumera.app.album.AlbumStore.any(context) }
    val picks = remember(tab, profile, mix, OsMyLooks.list, fromAlbum, photoLooks) {
        val all = picksOf(context, tab, profile, inUse)
        if (tab != ThemeTab.Looks) all else {
            val (own, rest) = all.partition { it.group == YOURS }
            // What Home wears now, when that is no look: the first card, OK keeps it under a name
            val made = photoLookPicks(photoLooks, anyPhoto)
            val now = if (all.any { wears(context, profile, inUse, it) } || made.any { it.look && wears(context, profile, inUse, it) }) null
                else savedPick(OsMyLooks.worn(context, profile, inUse.key), "Put together by you:", "Your mix")
            // (the card that mixes, and beside it the mix as a look like any other: OK wears a look on every
            // card but the one that says it mixes, round 63)
            val dealtNow = "Mixed for you, its parts chosen to go together:"
            listOfNotNull(now) + own + listOfNotNull(
                savedPick(mix, dealtNow, "New each time"), savedPick(mix.called(OsMyLooks.DEALT, mix.name), dealtNow, "Just mixed")
            ) + made + rest
        }
    }
    // The card the focus was on last on this tab, found again as the cards are dealt or renamed
    val lastOn = remember { arrayOf<String?>(null) }
    var naming by remember { mutableStateOf<ThemePick?>(null) }
    var menuOf by remember { mutableStateOf<ThemePick?>(null) }
    var removed by remember { mutableStateOf(0) }
    // A whole day passing over Deep Blue (Hold OK on its card), and whether OK has been let go of since
    var dayPasses by remember { mutableStateOf(false) }
    var dayLetGo by remember { mutableStateOf(0) }
    // A card's look seen beside the one worn, with the line between them (LookBeside.kt)
    var beside by remember { mutableStateOf<Pair<ThemePick, LookLine>?>(null) }
    // A look is in use only when everything it puts on is what the box has now
    fun wearing(p: ThemePick): Boolean = wears(context, profile, inUse, p)
    val lookWorn = remember(picks) { tab != ThemeTab.Looks || picks.any { wearing(it) } }
    val inUsePick = remember(picks) { inUseOn(context, profile, inUse, tab, picks) }
    var focused by remember(picks) { mutableStateOf(picks.firstOrNull { it.key == lastOn[0] } ?: inUsePick) }
    LaunchedEffect(OsPhotoLooks.list, tab, focused.group) {
        if (tab != ThemeTab.Looks || focused.group == YOURS || focused.group == FROM_PHOTOS) photoLooks = OsPhotoLooks.list
    }
    fun clear() = clearTried()
    fun leave() {
        clear()
        onDismiss()
    }
    // Another tab leaves what the last one was trying; the card at rest is tried a moment later
    LaunchedEffect(tab) {
        val all = tab == ThemeTab.Looks
        if (tab != ThemeTab.Wallpaper && !all) { OsThemePreview.style = null; DeepBlueTide.trying = null }
        if (tab != ThemeTab.Glass && !all) OsThemePreview.glass = null
        if (tab != ThemeTab.Motion && !all) OsThemePreview.focus = null
        if (tab != ThemeTab.Icons && !all) { OsThemePreview.icons = null; OsThemePreview.tint = null }
        if (tab != ThemeTab.Sound && !all) com.lumera.app.os.OsSounds.trying = null
        if (all) {
            // a look leaves on Home only what it sets itself
            OsThemePreview.focus = null
        }
    }
    LaunchedEffect(focused) {
        delay(350)
        tryOn(focused)
    }
    var toAlbum by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (toAlbum) { toAlbum = false; fromAlbum++ }
        onPauseOrDispose { }
    }
    // Whatever closes the picker (Home pressed, the app left), nothing tried stays on Home
    DisposableEffect(Unit) { onDispose { clear() } }
    fun choose(pick: ThemePick) {
        if (pick.key == OsMyLooks.MIX) { mix = deal(); android.util.Log.i("OsThemes", "dealt ${mix.name}: ${mix.theme}"); return }
        if (pick.key == OsMyLooks.WORN) { naming = pick; return }
        // (the album opens over the picker, so one Back from it is the picker again: both went away,
        // and Back landed on Home two steps on, critic round 27)
        if (pick.key == OWN_PHOTO || pick.key == OWN_ALBUM) { putOn(context, profiles, profile, pick); toAlbum = true; return }
        putOn(context, profiles, profile, pick)
        leave()
    }
    // A wake played full screen from its card (OK held, or Play): the picker steps aside for it
    var previewWake by remember { mutableStateOf<String?>(null) }
    var previewSkip by remember { mutableStateOf(false) }
    LaunchedEffect(previewWake) { previewSkip = false; previewWake?.let { android.util.Log.i("OsThemes", "playing wake $it") } }
    Dialog(onDismissRequest = { if (beside != null) beside?.second?.back() else if (dayPasses) dayLetGo++ else if (previewWake != null) previewSkip = true else leave() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Home behind stays as bright as it is: it is the preview
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        val first = remember { FocusRequester() }
        val tabFocus = remember { ThemeTab.entries.map { FocusRequester() } }
        val row = androidx.compose.foundation.lazy.rememberLazyListState()
        val groups = remember(picks) { picks.groupBy { it.group }.toList() }
        // Each tab's row from its own start (round 52: the Looks row came up scrolled as far as the
        // Films row had been, its first card cut at the keyline)
        LaunchedEffect(tab) { if (row.firstVisibleItemIndex > 0 || row.firstVisibleItemScrollOffset > 0) row.scrollToItem(0) }
        // The card in use takes the focus as the picker opens, its group scrolled into view first.
        // Until it has, a tab the window happens to focus first (Looks, the first of them) opens
        // nothing: the picker opens on Wallpaper, on the card in use
        var settled by remember { mutableStateOf(false) }
        // The card in use is drawn lit from the first frame, before the window has the focus to give
        // it (round 32: on a slow box the picker stood with its name over a row where nothing was lit)
        var reached by remember { mutableStateOf(false) }
        // (the card a window put the focus on by itself before that: it neither lights nor gives its name
        // meanwhile, or two cards stood ringed at once, run 958)
        val stray = remember { arrayOfNulls<ThemePick>(1) }
        LaunchedEffect(Unit) {
            // (one that stands within the first four cards needs no scroll: what is yours stays in view before it)
            groups.indexOfFirst { (_, list) -> inUsePick in list }.takeIf { it > 0 && picks.indexOf(inUsePick) > 3 }?.let { row.scrollToItem(it) }
            try {
                // (asked until it has landed, a few seconds at most: a request made before the card
                // is placed doesn't throw, it is only lost, and round t6's picker opened on a tab
                // stood with Home's profile button or the Look tab still lit beside the card)
                val from = android.os.SystemClock.uptimeMillis()
                while (!reached && android.os.SystemClock.uptimeMillis() - from < 6_000L) {
                    withFrameNanos { }
                    runCatching { first.requestFocus() }
                    kotlinx.coroutines.delay(90)
                }
            } finally {
                settled = true
                if (!reached) stray[0]?.let { reached = true; lastOn[0] = it.key; focused = it }
            }
        }
        val rise = remember { Animatable(0f) }
        // (said once it stands, for the CI: round 38's first shot of it came with Home hushed and
        // the picker not yet risen on the slow emulator)
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(240)); withFrameNanos { }; android.util.Log.i("OsThemes", "shown") }
        // (and it steps away while a look gets its name, Home behind as light: the keys stood over the
        // cards and the tabs, run 947)
        // (and it is gone under a look's own menu too: the menu's glass lay over the large
        // picture and read as under it, round 63)
        // (gone at once under a name being typed: half faded, its words stood between the keys, round t12)
        val under by animateFloatAsState(if (SubSheet.on || dayPasses || beside != null || naming != null || menuOf != null) 0f else 1f, if (naming != null) androidx.compose.animation.core.snap() else tween(200), label = "PickerUnder")
        Box(
            Modifier
                .fillMaxSize()
                // (while a wake plays full screen, the picker is gone and any key ends the wake)
                .graphicsLayer { alpha = if (previewWake != null) 0f else under }
                .onPreviewKeyEvent { e -> beside?.second?.key(e.nativeKeyEvent) == true }
                // (a day passing: letting OK go, or any key pressed anew, takes it home to now)
                .onPreviewKeyEvent { e ->
                    if (!dayPasses) return@onPreviewKeyEvent false
                    val ev = e.nativeKeyEvent
                    if (ev.action == android.view.KeyEvent.ACTION_UP || ev.repeatCount == 0) dayLetGo++
                    // (the OK that began it is still the card's to end: its own release must reach it)
                    ev.action == android.view.KeyEvent.ACTION_DOWN
                }
                .onPreviewKeyEvent { e ->
                    if (previewWake == null) return@onPreviewKeyEvent false
                    // (a fresh press only: the OK still held from starting it repeats until let go)
                    if (e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN && e.nativeKeyEvent.repeatCount == 0) previewSkip = true
                    true
                }
                // Play on a wake's card plays it full screen too
                .onPreviewKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    val play = code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                    if (!play || (tab != ThemeTab.Wake && tab != ThemeTab.Screensaver)) return@onPreviewKeyEvent false
                    if (e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP) {
                        if (tab == ThemeTab.Wake) focused.wake?.takeIf { it != "off" }?.let { previewWake = it }
                        else focused.dream?.let { watchDream(context, it) }
                    }
                    true
                }
        ) {
            // (round a picture of one's own the night is that picture's own, as under Home's rows: the
            // picker laid the sea's navy across a golden beach, critic t14)
            val ownNight = LocalPictureLight.current.night ?: Color(0xFF040914)
            val ground by androidx.compose.animation.animateColorAsState(ownNight, tween(420), label = "PickerNight")
            Box(Modifier.fillMaxSize()
                .drawBehind {
                    val dark = ground
                    // A pool of night at the left behind the tabs and the name of the card in focus,
                    // so a bright look being tried (golden hour, sakura) never washes them out. Low
                    // and wide, so Home's clock above keeps its own light (round t6: 305's clock went
                    // grey under it); the clock has a pool of its own under it while the picker is up
                    scale(1f, 0.5f, Offset(size.width * 0.24f, size.height * 0.52f)) {
                        drawCircle(
                            Brush.radialGradient(
                                0f to dark.copy(alpha = 0.6f),
                                0.5f to dark.copy(alpha = 0.35f),
                                1f to Color.Transparent,
                                center = Offset(size.width * 0.24f, size.height * 0.52f),
                                radius = size.width * 0.52f
                            ),
                            radius = size.width * 0.52f,
                            center = Offset(size.width * 0.24f, size.height * 0.52f)
                        )
                    }
                    // Night under the foot of the screen, where the picker lies, so the rows behind never read through
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.36f to Color.Transparent,
                            0.62f to dark.copy(alpha = 0.78f),
                            1f to dark.copy(alpha = 0.95f)
                        )
                    )
                })
            // The card in focus, large in a frame of its own at the right, on every tab but the
            // wallpaper's (Home itself wears that). It is the focused card's from the press on: round 62
            // found Ember in focus beside a green Aurora, the frame having waited for the focus to rest
            val large = focused.takeIf { tab != ThemeTab.Wallpaper }
            androidx.compose.animation.Crossfade(
                // (an arrow held: each swaps at once; every step began a fade of its own over the last)
                large, animationSpec = if (com.lumera.app.ui.motion.KeyPace.held()) androidx.compose.animation.core.snap() else tween(if (com.lumera.app.os.OsAccess.still) 80 else 130), label = "PickerLarge",
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 206.dp).size(width = 278.dp, height = 156.4.dp)
            ) { pick ->
                // (a photo of one's own stands behind, whole: the frame is there only while it has something
                // else to show, and then leaves the people in it uncovered, critic t15)
                var home by remember(pick) { mutableStateOf(pick?.photo != null) }
                val framed by animateFloatAsState(if (home && pick?.photo != null) 0f else 1f, tween(420), label = "PickerFrame")
                if (pick != null) Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = rise.value * framed
                            shadowElevation = 20.dp.toPx()
                            shape = RoundedCornerShape(16.dp)
                            clip = true
                        }
                        .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                ) { OnHomePicture(profile) { LargePicture(pick, inUse, profile, onHome = { home = it }) } }
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = rise.value
                        translationY = (1f - rise.value) * 36.dp.toPx()
                    }
                    .padding(bottom = 26.dp)
            ) {
                // (52 dp at the end: the capsule, 4 dp left of the keyline to hold its tabs' words on
                // it, runs to the right keyline too; round 38 found it stopping at 1138 px)
                Column(Modifier.padding(start = 56.dp, end = 52.dp)) {
                    // The tabs: the focus on one opens it, as tvOS tab bars do; Down goes to its card in use.
                    // They lie on a capsule of night glass, as tvOS's tab bar does, so they read on any look
                    Row(
                        Modifier
                            .offset(x = (-4).dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            // (denser night: round 60 couldn't read Clock to Sound over Synthwave's sun)
                            .background(Color(0xB8060C1C))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ThemeTab.entries.forEachIndexed { i, t ->
                            SheetTab(
                                t.title,
                                open = t == tab,
                                // (no tab takes the focus while the picker is still on its way to the
                                // card in use: round 61 saw Look lit white beside the open Wake)
                                modifier = Modifier
                                    .focusProperties { canFocus = settled }
                                    .focusRequester(tabFocus[i])
                                    .onPreviewKeyEvent { e ->
                                        if (e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN && e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                                            runCatching { first.requestFocus() }.isSuccess
                                        } else false
                                    },
                                onFocus = { if (settled && tab != t) { lastOn[0] = null; tab = t } }
                            )
                        }
                    }
                    // (room enough that the tabs stand clear over the girl's head in Deep Blue, not
                    // across it: round 61)
                    Spacer(Modifier.height(24.dp))
                    BasicText(
                        focused.name.typeset(),
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                        maxLines = 1
                    )
                    Spacer(Modifier.height(6.dp))
                    // What it is in a word or two on one line right under the name, then the blurb
                    // (up to three short lines, in a column narrow enough to stay left of the
                    // wallpaper's subject), in a block of one fixed height: the tabs and the name
                    // above, these chips and the cards below never move (round 42: under the
                    // blurb's last line, the chips stood a line or two higher from look to look)
                    Column(Modifier.height(81.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            focused.tags.forEach { tag ->
                                BasicText(
                                    tag.typeset(),
                                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.86f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.11f))
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        BasicText(
                            focused.blurb.typeset(),
                            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.72f)),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 400.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                androidx.compose.runtime.key(tab) {
                    // Sideways a card at a time to a card's edge: what the row shows always starts with a
                    // whole card on the keyline, never the stub of one (round 35: the Films tab's
                    // group name stood 70 px right of the keyline over a cut card)
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val step = remember(row, groups, density) {
                        with(density) {
                            CardStepSpec(row, 56.dp.toPx(), (164 + 16).dp.toPx()) { key -> groups.firstOrNull { it.first == key }?.second?.size ?: 0 }
                        }
                    }
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides step) {
                        LazyRow(
                            state = row,
                            modifier = Modifier
                                // Cards that have scrolled past either edge melt away there, rather than
                                // leaving a sliver and a stray letter of their names at the screen's
                                // edges (round 23: "V", "R" and "S" at the right edge)
                                // (the card before the keyline wholly gone by the gap before it: round 39 found its
                                // stub and check mark still half there in the margin)
                                .osLeadingFade(clearUntil = 40.dp, opaqueAt = 50.dp)
                                // (only while a card stands past the right keyline: the row's end room
                                // below can still scroll with the last card whole in view)
                                .osTrailingFade(76.dp, clear = 12.dp) {
                                    val info = row.layoutInfo
                                    val keyline = 56f * density.density
                                    info.visibleItemsInfo.any { it.offset + it.size > info.viewportSize.width - 2f * keyline + 1f }
                                }
                                // Up from any card goes back to its own tab (a search up from a card far to the
                                // right would land on whichever tab is nearest and open that one instead)
                                .onPreviewKeyEvent { e ->
                                    if (e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                                        if (e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) runCatching { tabFocus[tab.ordinal].requestFocus() }
                                        true
                                    } else false
                                },
                            // A card's pitch of room after the last card, so that the row's end too
                            // stops with a whole card on the left keyline (round 37: the last step
                            // was held by the row's end and left a cut card at the left)
                            contentPadding = PaddingValues(start = 56.dp, end = 56.dp + (164 + 16).dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(30.dp)
                        ) {
                            items(groups, key = { it.first }) { (group, list) ->
                                var labelWide by remember { mutableStateOf(0) }
                                Column {
                                    BasicText(
                                        group.uppercase(),
                                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Color.White.copy(alpha = 0.7f)),
                                        modifier = Modifier
                                            .padding(bottom = 10.dp)
                                            .onSizeChanged { labelWide = it.width }
                                            // A group's name stays on the keyline while its cards pass under
                                            // it, and leaves with the last of them (round 30: "VING LIGHT" cut
                                            // at the screen's edge once the row had scrolled)
                                            .graphicsLayer {
                                                val at = row.layoutInfo.visibleItemsInfo.firstOrNull { it.key == group }
                                                translationX = if (at == null || at.offset >= 0) 0f
                                                else (-at.offset).coerceAtMost((at.size - labelWide).coerceAtLeast(0)).toFloat()
                                                // ...and fades as it is pushed off it: run 50468350707 read the
                                                // one leaving and the next as one phrase ("CALM  COLOUR")
                                                alpha = if (at == null || at.offset >= 0) 1f
                                                else (((at.size - labelWide) + at.offset) / 56.dp.toPx()).coerceIn(0f, 1f)
                                            }
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        list.forEach { pick ->
                                            val here = pick === inUsePick
                                            ThemeCard(
                                                pick.label,
                                                inUse = here && lookWorn,
                                                // (the ends of the row hold the focus: Right from the last of a few
                                                // cards went on to the tab further right on the bar above and opened
                                                // that one instead, Night Drive to Wake in run 764)
                                                modifier = (if (here) Modifier.focusRequester(first) else Modifier).focusProperties {
                                                    if (pick === groups.first().second.first()) left = FocusRequester.Cancel
                                                    if (pick === groups.last().second.last()) right = FocusRequester.Cancel
                                                },
                                                waiting = here && !reached,
                                                // (a window with the focus to give puts it on the first card: that is not yet the one in use)
                                                hushed = !reached && !here,
                                                onFocus = {
                                                    if (settled || reached || pick.key == inUsePick.key) { reached = true; lastOn[0] = pick.key; focused = pick }
                                                    else stray[0] = pick
                                                },
                                                onPick = { choose(pick) },
                                                // (a wake played full screen, as the box will wake)
                                                onHold = pick.wake?.takeIf { tab == ThemeTab.Wake && it != "off" }?.let { w -> { previewWake = w } }
                                                    ?: pick.dream?.takeIf { tab == ThemeTab.Screensaver }?.let { d -> { watchDream(context, d) } }
                                                    ?: (if (pick.key == OsMyLooks.DEALT || pick.key.startsWith("mine:") || pick.key.startsWith(OsPhotoLooks.KEY)) ({ menuOf = pick }) else null)
                                                    ?: (if (passesDay(tab, pick, ownPicture(profile))) ({ dayPasses = true }) else null)
                                                    ?: (if (standsBeside(tab, pick) && !(here && lookWorn)) ({ beside = pick to LookLine() }) else null)
                                            ) { k ->
                                                OnHomePicture(profile) { CardPicture(pick, inUse, k, worn = here && lookWorn) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.padding(start = 56.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    // (on the card already worn OK has nothing to put on: it says so, and Back only
                    // closes; round t7 read "OK Use this wallpaper" on the card with the tick)
                    val onWorn = lookWorn && focused === inUsePick
                    val mine = focused.key.startsWith("mine:")
                    if (focused.key == OsMyLooks.WORN) SheetHint("OK", "Keep it as a look of yours")
                    else if (focused.key == OsMyLooks.MIX) SheetHint("OK", "Mix another")
                    else if (focused.key == OWN_PHOTO && tab == ThemeTab.Looks) SheetHint("OK", if (anyPhoto) "Open your photos" else "Send a picture")
                    else if (focused.key == OWN_PHOTO) SheetHint("OK", if (onWorn) "Choose another picture" else "Choose a picture")
                    else if (focused.key == OWN_ALBUM) SheetHint("OK", "Open the album")
                    else if (onWorn) Row(verticalAlignment = Alignment.CenterVertically) {
                        NeonGlyph(Glyph.Check, Color.White.copy(alpha = 0.85f), Modifier.size(14.dp), plain = true)
                        HintWords("In use")
                    } else SheetHint("OK", tab.use)
                    // (on the app tabs it says whose look it is: "Deep Blue" is also the wallpaper's
                    // name, round 22)
                    val whose = when (tab) { ThemeTab.YouTube -> " on YouTube"; ThemeTab.Films -> " in the film app"; else -> "" }
                    SheetHint("Back", if (onWorn) "Close" else if (lookWorn) "Keep \u2018${inUsePick.label}\u2019$whose" else "Keep yours")
                    if (focused.key == OsMyLooks.DEALT) SheetHint("Hold OK", "Keep a part, or name it")
                    if (mine) SheetHint("Hold OK", "Rename or remove")
                    if (focused.key.startsWith(OsPhotoLooks.KEY)) SheetHint("Hold OK", "Another photo, or name it")
                    if (passesDay(tab, focused, ownPicture(profile))) SheetHint("Hold OK", "Watch a day go by")
                    else if (standsBeside(tab, focused) && !onWorn) SheetHint("Hold OK", "See it beside yours")
                    if (tab == ThemeTab.Wake && focused.wake != "off") SheetHint("Hold OK", "Play it full screen")
                    if (tab == ThemeTab.Screensaver && focused.dream != null) SheetHint("Hold OK", "Play it full screen")
                }
            }
        }
        // The wake in focus played over Home as the box will play it, the picker out of the way
        if (dayPasses) DayPasses(letGo = { dayLetGo }) { dayPasses = false; trimDayStills() }
        beside?.let { (pick, line) ->
            Box(Modifier.fillMaxSize()) {
                LookBeside(
                    line, worn = if (tab == ThemeTab.Looks) wornLookName(context, profile) ?: "What you wear now" else inUsePick.label, name = pick.name, light = signLight(pick),
                    tried = true, clear = { clear() }, tryIt = { tryOn(pick) },
                    onKeep = { beside = null; choose(pick) }, onBack = { beside = null }
                )
            }
        }
        previewWake?.let { style -> WakePreview(style, previewSkip) { previewWake = null } }
        // (a look removed takes its card with it: the focus goes to the one in use)
        LaunchedEffect(removed) {
            if (removed == 0) return@LaunchedEffect
            lastOn[0] = null
            for (i in 0 until 12) { withFrameNanos { }; runCatching { first.requestFocus() }; delay(70); if (lastOn[0] != null) break }
        }
    }
    menuOf?.let { pick ->
        if (pick.key == OsMyLooks.DEALT) MixMenu(
            mix.name, { savedPick(mix, "")?.let { LookPicture(it, inUse, LookMenuWide) } }, wallpaper = pick.label.let { _ -> OsThemes.firstOrNull { it.key == mix.theme }?.name.orEmpty() },
            // (what the menu shows now: halves dealt again since it opened are the look that gets the name)
            onName = { menuOf = null; naming = savedPick(mix.called(OsMyLooks.DEALT, mix.name), "") ?: pick },
            onBeside = { menuOf = null; beside = (savedPick(mix.called(OsMyLooks.DEALT, mix.name), "") ?: pick) to LookLine() },
            // (dealt again under the open menu, Home behind trying it at once: press on until it is right)
            onDeal = { keepWallpaper -> mix = dealAgain(mix, keepWallpaper); savedPick(mix, "")?.let { tryOn(it) }; android.util.Log.i("OsThemes", "dealt again ${mix.name}: ${mix.theme}") },
            onClose = { menuOf = null }
        ) else if (pick.key.startsWith(OsPhotoLooks.KEY)) PhotoLookMenu(
            pick.name, { LookPicture(pick, inUse, LookMenuWide) }, OsPhotoLooks.list.firstOrNull { it.look.key == pick.key }?.day, OsPhotoLooks.list.firstOrNull { it.look.key == pick.key }?.light,
            onName = { menuOf = null; naming = pick },
            onBeside = { menuOf = null; beside = pick to LookLine() },
            onColours = {
                OsPhotoLooks.recolour(context, pick.key)?.let { l -> photoLooks = OsPhotoLooks.list; savedPick(l, "", group = FROM_PHOTOS)?.let { menuOf = it; tryOn(it) } }
            },
            onPhoto = { said ->
                OsPhotoLooks.another(context, pick.key) { l ->
                    said(l != null)
                    if (l != null) { photoLooks = OsPhotoLooks.list; lastOn[0] = l.key; savedPick(l, "", group = FROM_PHOTOS)?.let { if (menuOf != null) { menuOf = it; tryOn(it) } } }
                }
            },
            onClose = { menuOf = null }
        ) else OwnLookMenu(
            pick.name, { LookPicture(pick, inUse, LookMenuWide) },
            onRename = { menuOf = null; naming = pick },
            onBeside = { menuOf = null; beside = pick to LookLine() },
            onRemove = { menuOf = null; OsMyLooks.forget(context, pick.key); removed++ },
            onClose = { menuOf = null }
        )
    }
    naming?.let { pick ->
        VeilsHome()
        OsNameSheet(
            night = true,
            title = if (pick.key.startsWith("mine:")) "Rename this look" else "Name this look",
            initial = if (pick.key == OsMyLooks.WORN) "My look" else pick.name,
            face = null, maxLength = 18, extra = "0123456789", mark = Glyph.Palette,
            // (the look itself on the TV while it gets its name, not a blank blue one, critic t17)
            onTv = { LookPicture(pick, inUse, 300.dp) },
            onDone = { n ->
                naming = null
                when {
                    pick.key.startsWith("mine:") -> OsMyLooks.rename(context, pick.key, n)
                    pick.key == OsMyLooks.WORN -> OsMyLooks.save(context, n, profile, inUse.key)
                    // (a mix kept is a mix worn: it goes on as it gets its name)
                    pick.key.startsWith(OsPhotoLooks.KEY) -> {
                        OsPhotoLooks.list.firstOrNull { it.look.key == pick.key }?.let { OsMyLooks.keep(context, it.look, n) }
                        choose(pick)
                    }
                    else -> {
                        OsMyLooks.keep(context, mix, n)
                        choose(pick.worn())
                    }
                }
            },
            onClose = { naming = null }
        )
    }
}

/** What can be done with a look of one's own: another name, or gone (asked twice). */
@Composable
private fun OwnLookMenu(name: String, picture: @Composable () -> Unit, onRename: () -> Unit, onBeside: () -> Unit, onRemove: () -> Unit, onClose: () -> Unit) {
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(asked) { if (asked) { delay(4000); asked = false } }
    LookMenu(name, "A look of yours", picture, onClose) { look, first ->
        PanelButton("Rename", look, sheet = true, modifier = first, onClick = onRename)
        PanelButton("See it beside yours", look, sheet = true, onClick = onBeside)
        PanelButton(if (asked) "OK again to remove it" else "Remove", look, sheet = true) { if (asked) onRemove() else asked = true }
        PanelButton("Back to looks", look, sheet = true, onClick = onClose)
    }
}

/** The night a sheet over a photo of the light [light] is made of: that light's own, nearly gone. */
private fun photoNight(light: String?): Color {
    val navy = Color(0xFF0A1224)
    if (light == null) return navy
    val t = OsPhotoLooks.tubeOf(light)
    return androidx.compose.ui.graphics.lerp(navy, Color(t.red * 0.13f, t.green * 0.13f, t.blue * 0.13f), 0.8f)
}

/** What can be done with a look made of a photo: another photo in its place, the rest chosen anew round this one, or a name to keep it by. */
@Composable
private fun PhotoLookMenu(name: String, picture: @Composable () -> Unit, day: String?, light: String?, onName: () -> Unit, onBeside: () -> Unit, onColours: () -> Unit, onPhoto: (said: (Boolean) -> Unit) -> Unit, onClose: () -> Unit) {
    // (a photo made ready takes a second or two: the button says so at the press)
    var busy by remember { mutableStateOf(false) }
    var none by remember { mutableStateOf(false) }
    LookMenu(name, if (day != null) "Made of your photo from $day" else "Made of your photo", picture, onClose, night = photoNight(light)) { look, first ->
        PanelButton(if (none) "No more photos" else if (busy) "One moment\u2026" else "Another photo", look, sheet = true, modifier = first) {
            if (!busy) { busy = true; none = false; onPhoto { found -> busy = false; none = !found } }
        }
        PanelButton("New colours", look, sheet = true, onClick = onColours)
        PanelButton("Name and wear it", look, sheet = true, onClick = onName)
        PanelButton("See it beside yours", look, sheet = true, onClick = onBeside)
        PanelButton("Back to looks", look, sheet = true, onClick = onClose)
    }
}

/** What can be done with a mix: one half of it held while the other is dealt again, seen on Home behind at each press, or a name. */
@Composable
private fun MixMenu(name: String, picture: @Composable () -> Unit, wallpaper: String, onName: () -> Unit, onBeside: () -> Unit, onDeal: (keepWallpaper: Boolean) -> Unit, onClose: () -> Unit) {
    LookMenu(name, "On $wallpaper. Keep the picture or the colours, and change the other", picture, onClose) { look, first ->
        PanelButton("New wallpaper", look, sheet = true, modifier = first) { onDeal(false) }
        PanelButton("New colours", look, sheet = true) { onDeal(true) }
        PanelButton("Name and wear it", look, sheet = true, onClick = onName)
        PanelButton("See it beside yours", look, sheet = true, onClick = onBeside)
        PanelButton("Back to looks", look, sheet = true, onClick = onClose)
    }
}

/** A look's own menu, low over the picker, on a plate of night of its own: nothing of the picker reads through it. */
@Composable
private fun LookMenu(name: String, says: String, /** The look as it is now, beside its name: new colours are seen there as they are pressed for. */ picture: @Composable () -> Unit, onClose: () -> Unit, /** The plate's own night: a look of a photo has its photo's. */ night: Color = Color(0xFF0A1224), buttons: @Composable androidx.compose.foundation.layout.RowScope.(HomeLook, Modifier) -> Unit) {
    val look = LocalHomeLook.current
    val first = remember { FocusRequester() }
    var landed by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        FocusOnceShown(first) { landed }
        Box(Modifier.fillMaxSize().padding(bottom = 66.dp), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.panelIn().widthIn(min = 420.dp).shadow(26.dp, RoundedCornerShape(20.dp)).background(night.copy(alpha = 0.94f), RoundedCornerShape(20.dp))
                    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0.1f))), RoundedCornerShape(20.dp))
                    .padding(horizontal = 26.dp, vertical = 20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(LookMenuWide, LookMenuWide * 9f / 16f).clip(RoundedCornerShape(12.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))) { picture() }
                    Spacer(Modifier.width(20.dp))
                    Column {
                        PanelTitle(name, look)
                        Spacer(Modifier.height(4.dp))
                        BasicText(says.typeset(), style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.72f)), maxLines = 2, modifier = Modifier.widthIn(max = 380.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    buttons(look, Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) landed = true })
                }
            }
        }
    }
}

private val LookMenuWide = 196.dp

/** The look [pick] as its card shows it, [width] across, melting into the next as it changes. */
@Composable
private fun LookPicture(pick: ThemePick, inUse: OsTheme, width: androidx.compose.ui.unit.Dp) = Box(Modifier.fillMaxSize()) {
    androidx.compose.animation.Crossfade(pick, animationSpec = tween(if (com.lumera.app.os.OsAccess.still) 120 else 240), label = "LookPicture") { p -> Magnified(width) { CardPicture(p, inUse, 1f, mark = false) } }
}

/** A card's picture (164 dp across) at [width], everything in it as much larger. */
@Composable
private fun Magnified(width: androidx.compose.ui.unit.Dp, picture: @Composable () -> Unit) {
    val k = width / 164.dp
    Box(
        Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .requiredSize(164.dp, 92.25.dp)
            .graphicsLayer { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
    ) { picture() }
}

/** The picture behind [profile]'s Home, or the wallpaper [look]'s by its key: for the guide's small Home. */
@Composable
internal fun HomePictureOf(profile: HomeProfile, look: String? = null) {
    val theme = remember(look) { look?.let { k -> OsThemes.firstOrNull { it.key == k } } }
    if (theme != null) ThemePicture(theme, home = true) else OnHomePicture(profile) { WornPicture(remember(profile) { inUseOf(profile) }) }
}

/** What plays as the box rests, [dream] by its key, over [profile]'s own picture: for the guide. */
@Composable
internal fun RestPictureOf(dream: String, profile: HomeProfile) = OnHomePicture(profile) { DreamPicture(dream, remember(profile) { inUseOf(profile) }) }

/** The picker's card, for the guide's choices. */
@Composable
internal fun GuideCard(label: String, inUse: Boolean, modifier: Modifier, waiting: Boolean, onFocus: () -> Unit, onPick: () -> Unit, high: androidx.compose.ui.unit.Dp = 92.dp, /** The chosen one stays in full light, focus or not. */ lightens: Boolean = false, picture: @Composable () -> Unit) =
    ThemeCard(label, inUse, modifier, waiting = waiting, onFocus = onFocus, onPick = onPick, high = high, clear = lightens && inUse) { picture() }

/** What a whole look dresses, one after the other in the large picture while its card has the focus. */
private enum class LookPart(val said: String) { Home("Home"), Quiet("When you leave it alone"), YouTube("YouTube"), Films("Films") }

/**
 * The card in focus as its large picture. The glass and the icons are shown on a whole little Home;
 * a look goes once round everything it dresses (Home, the clock when Home goes quiet, YouTube, the
 * films) and comes to rest on Home again.
 */
@Composable
private fun LargePicture(pick: ThemePick, inUse: OsTheme, profile: HomeProfile, wide: androidx.compose.ui.unit.Dp = 278.dp, /** Hears whether it shows Home, as Home behind it does. */ onHome: (Boolean) -> Unit = {}) {
    when {
        pick.look && !pick.dayNight && pick.theme != null -> {
            var part by remember(pick) { mutableStateOf(LookPart.Home) }
            LaunchedEffect(pick) {
                if (com.lumera.app.os.OsAccess.still) return@LaunchedEffect
                for (p in listOf(LookPart.Quiet, LookPart.YouTube, LookPart.Films, LookPart.Home)) { delay(if (part == LookPart.Home) 2600 else 2000); part = p }
            }
            androidx.compose.runtime.SideEffect { onHome(part == LookPart.Home) }
            androidx.compose.animation.Crossfade(part, animationSpec = tween(420), label = "LookPart") { p ->
                Box(Modifier.fillMaxSize()) {
                    Magnified(wide) {
                        when (p) {
                            LookPart.Home -> CardPicture(pick, inUse, 1f, mark = false)
                            LookPart.Quiet -> { if (pick.photo != null) OwnPictureOf(OWN_FILE + pick.photo) else ThemePicture(pick.theme); QuietClockSample(pick.clock ?: "classic") }
                            LookPart.YouTube -> YtLookSample(com.lumera.app.youtube.ui.YtLooks.of(pick.yt ?: "deep_blue"), playing = false)
                            LookPart.Films -> FilmLookSample(com.lumera.app.ui.theme.DefaultThemes.getById(pick.film ?: com.lumera.app.os.NeonOs.baseThemeId))
                        }
                    }
                    if (p != LookPart.Home) BasicText(
                        p.said,
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Color.White),
                        // (the films' at the foot: their look's own ornament is in the top corner)
                        modifier = Modifier.align(if (p == LookPart.Films) Alignment.BottomEnd else Alignment.TopEnd).padding(9.dp).background(Color(0xB3060C1C), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }
        // (split between its two, as its card: it showed the one of now, any other look's picture)
        pick.dayNight -> Magnified(wide) { DayNightSample(playing = !com.lumera.app.os.OsAccess.still) }
        pick.glass != null -> Magnified(wide) { WornPicture(inUse); LookHome(pick.glass, profile.icons, profile.tint) }
        pick.icons != null -> Magnified(wide) { WornPicture(inUse); LookHome(profile.glassLook, pick.icons, pick.tint ?: IconTint.Own) }
        pick.dream == com.lumera.app.dream.NeonDreamStyle.ALBUM -> com.lumera.app.album.AlbumDreamViews()
        else -> Magnified(wide) { CardPicture(pick, inUse, 1f) }
    }
}

/**
 * Home small, on a card (164 dp across): the clock, the tabs and the row of apps on [glass], the
 * first of them in focus, their icons as [pack] and [tint] draw them.
 */
@Composable
private fun LookHome(glass: HomeGlass, pack: IconPack, tint: IconTint, corner: Boolean = true, clock: Boolean = true) {
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0f to Color(0x33040914), 0.4f to Color.Transparent, 1f to Color(0x66040914))) }) {
        if (clock) BasicText(
            rememberOsClock(),
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.White),
            modifier = Modifier.padding(start = 9.dp, top = 5.dp)
        )
        Canvas(Modifier.fillMaxSize()) {
            val d = 1.dp.toPx()
            fun bar(x: Float, y: Float, w: Float, h: Float, a: Float) = drawRoundRect(Color.White.copy(alpha = a), Offset(x * d, y * d), Size(w * d, h * d), CornerRadius(h * d / 2f))
            if (clock) bar(9.5f, 21.5f, 25f, 1.8f, 0.55f)
            if (corner) for (i in 0..2) drawCircle(Color.White.copy(alpha = 0.4f), 2.6f * d, Offset((154f - i * 8f) * d, 12f * d))
            // the tabs, Home's own open
            bar(9f, 41.5f, 17f, 6.4f, 0.24f); bar(12.5f, 43.8f, 10f, 1.8f, 0.95f)
            for (i in 0..2) bar(32f + i * 16f, 43.8f, 10f, 1.8f, 0.5f)
            val r = CornerRadius(4.2f * d)
            for (i in 0..3) {
                val lit = i == 0
                val g = if (lit) 1.6f else 0f
                val at = Offset((9f + i * 37.4f - g) * d, (53f - g) * d); val box = Size((33.8f + 2 * g) * d, (25f + 2 * g) * d)
                when (glass) {
                    HomeGlass.Off -> { drawRoundRect(Color(0xF20A1222), at, box, r); drawRoundRect(NeonPalette.Cyan.copy(alpha = if (lit) 1f else 0.42f), at, box, r, style = Stroke((if (lit) 1.3f else 0.8f) * d)) }
                    HomeGlass.Frost -> if (lit) drawRoundRect(Color.White.copy(alpha = 0.94f), at, box, r) else { drawRoundRect(Color(0x9E070D1C), at, box, r); drawRoundRect(Color.White.copy(alpha = 0.12f), at, box, r, style = Stroke(0.7f * d)) }
                    else -> {
                        val soft = glass == HomeGlass.Soft
                        if (soft) drawRoundRect(Color(0xFF0E1A30).copy(alpha = if (lit) 0.6f else 0.46f), at, box, r)
                        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (lit) 0.42f else if (soft) 0.12f else 0.22f), Color.White.copy(alpha = if (lit) 0.16f else 0.05f)), startY = at.y, endY = at.y + box.height), at, box, r)
                        drawRoundRect(Color.White.copy(alpha = if (lit) 0.85f else 0.3f), at, box, r, style = Stroke((if (lit) 1.1f else 0.7f) * d))
                    }
                }
            }
            bar(18f, 84f, 16f, 1.8f, 0.95f)
        }
        listOf(HomeCatalog.YouTube, HomeCatalog.YtMusic, HomeCatalog.Spotify, HomeCatalog.NeonTokyo).forEachIndexed { i, app ->
            val s = if (i == 0) 18.5f else 17f
            AppIconSample(app, pack, tint, Modifier.offset(x = (9f + i * 37.4f + 16.9f - s / 2f).dp, y = (65.5f - s / 2f).dp).size(s.dp), painted = true)
        }
    }
}

/** A card's picture in the picker, at [k] in focus (above a half: its sample plays). */
@Composable
private fun CardPicture(pick: ThemePick, inUse: OsTheme, k: Float, /** The star or palette of a look of your own: a card's alone. */ mark: Boolean = true, worn: Boolean = false) {
    when {
        pick.key == OWN_PHOTO -> com.lumera.app.album.OwnPhotoCard()
        pick.dayNight -> DayNightSample(playing = k > 0.5f)
        mark && pick.key == OsMyLooks.MIX && pick.theme != null -> MixingCard(pick.theme, k)
        pick.look && pick.theme != null -> {
            if (pick.photo != null) OwnPictureOf(OWN_FILE + pick.photo) else ThemePicture(pick.theme, home = true)
            // (Home itself, small: round 62 still read a look as three icons)
            // (no buttons in the corner where the tick of the look in use lies on them, round t12)
            LookHome(pick.glass ?: HomeGlass.Liquid, pick.icons ?: IconPack.Original, pick.tint ?: IconTint.Own, corner = !worn)
            // A look of your own carries its name and a star on its picture (round t3: "Evenings"
            // was the Neon Tokyo card to the pixel)
            if (mark && pick.key.startsWith("mine:")) OwnLookMark(Glyph.Star)
            else if (mark && pick.key == OsMyLooks.DEALT) OwnLookMark(Glyph.Palette)
        }
        pick.theme != null -> {
            ThemePicture(pick.theme)
            // (by night the card that follows the sun was the Night card to the pixel: it carries its day)
            if (pick.theme.style == HomeStyle.DeepBlue && pick.theme.light.isNullOrEmpty()) SunLine()
        }
        pick.glass != null -> {
            WornPicture(inUse)
            GlassSample(pick.glass)
        }
        pick.motion != null -> {
            WornPicture(inUse)
            MotionSample(pick.motion, playing = k > 0.5f)
        }
        pick.clock != null -> {
            WornPicture(inUse)
            QuietClockSample(pick.clock)
        }
        pick.dream != null -> DreamPicture(pick.dream, inUse)
        pick.sound != null -> {
            WornPicture(inUse)
            SoundSample(pick.sound, playing = k > 0.5f)
        }
        pick.wake != null -> WakeSample(pick.wake, inUse, playing = k > 0.5f)
        pick.yt == com.lumera.app.os.OsAppLooks.FOLLOW_DAY -> DayLookSample(playing = k > 0.5f) { phase ->
            YtLookSample(com.lumera.app.youtube.ui.YtLooks.of(com.lumera.app.os.OsAppLooks.youTubeFor(phase)), playing = false)
        }
        pick.yt != null -> YtLookSample(com.lumera.app.youtube.ui.YtLooks.of(pick.yt), playing = k > 0.5f)
        pick.film == com.lumera.app.os.OsAppLooks.FOLLOW_DAY -> DayLookSample(playing = k > 0.5f) { phase ->
            FilmLookSample(com.lumera.app.ui.theme.DefaultThemes.getById(com.lumera.app.os.OsAppLooks.filmFor(phase)))
        }
        pick.film != null -> FilmLookSample(com.lumera.app.ui.theme.DefaultThemes.getById(pick.film))
        pick.icons != null -> {
            WornPicture(inUse)
            IconSample(pick.icons, pick.tint ?: IconTint.Own, painted = true)
        }
        else -> {}
    }
}

/**
 * The card that mixes: four of the box's wallpapers in slanted strips, dealt anew at each press as
 * cards are, the mix's own ([theme]) first among them. The mix itself stands beside it as a look.
 */
@Composable
private fun MixingCard(theme: OsTheme, k: Float) {
    var hand by remember { mutableStateOf(emptyList<OsTheme>()) }
    val come = remember { Animatable(1f) }
    LaunchedEffect(theme) {
        val others = OsThemes.filter { it !== theme && it.style != theme.style }.shuffled().distinctBy { it.style }.take(3)
        val began = hand.isNotEmpty()
        hand = listOf(theme) + others
        if (began && !com.lumera.app.os.OsAccess.still) { come.snapTo(0f); come.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 260f)) }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0A1424))) {
        hand.forEachIndexed { i, t ->
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    // (every other strip from above, the rest from below, one just after the other)
                    val p = ((come.value * 1.45f) - i * 0.15f).coerceIn(0f, 1.2f)
                    translationY = (1f - p) * size.height * (if (i % 2 == 0) -1.05f else 1.05f)
                    clip = true
                    shape = StripShape(i, 4)
                }
            ) { ThemePicture(t) }
        }
        Box(Modifier.align(Alignment.Center).size(34.dp).graphicsLayer { rotationZ = 0f; val s = 1f + 0.06f * k; scaleX = s; scaleY = s }.background(Color(0xD9060C1C), CircleShape).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
            NeonGlyph(Glyph.Palette, { Color.White }, Modifier.size(19.dp), plain = true, lines = true)
        }
    }
}

/** One of [of] slanted strips side by side, a hair of night between them. */
private class StripShape(private val i: Int, private val of: Int) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val lean = size.height * 0.2f
        val w = size.width / of
        val gap = size.width * 0.005f
        val l = if (i == 0) -lean * 2 else i * w + gap
        val r = if (i == of - 1) size.width + lean * 2 else (i + 1) * w - gap
        return androidx.compose.ui.graphics.Outline.Generic(androidx.compose.ui.graphics.Path().apply {
            moveTo(l + lean, 0f); lineTo(r + lean, 0f); lineTo(r - lean, size.height); lineTo(l - lean, size.height); close()
        })
    }
}

/**
 * The mark on a look of your own's picture: a star on a disc of night at its foot (its name is
 * under the card already: round t4 read the name twice, on a pill and below it).
 */
@Composable
@Suppress("UNUSED_PARAMETER")
private fun OwnLookMark(mark: Glyph) {
    // (beside the little Home's clock: at the foot it lay on the first app)
    Box(Modifier.fillMaxSize().padding(start = 46.dp, top = 5.dp), contentAlignment = Alignment.TopStart) {
        Box(
            Modifier.size(18.dp).background(Color(0xB3050A1A), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            NeonGlyph(mark, { if (mark == Glyph.Star) Color(0xFFFFD66B) else Color.White }, Modifier.size(10.dp), plain = true, lines = true)
        }
    }
}

/**
 * The picture of the picker's card [key] on its tab [tab] ("Glass", "Motion"...) for [profile],
 * as the card shows it in focus: for Settings' value lists of the same cards (round t2: text-only
 * lists under a generic glyph).
 */
@Composable
internal fun PickPicture(tab: String, key: String, profile: HomeProfile) {
    val context = LocalContext.current
    val app = context.applicationContext
    val t = remember(tab) { ThemeTab.entries.firstOrNull { it.name == tab } } ?: return
    val inUse = remember(profile) { inUseOf(profile) }
    // (the looks made of one's photos too: Day & night's lists offer them, and the TV stayed black)
    val pick = remember(t, key, profile) {
        runCatching { (picksOf(app, t, profile, inUse) + if (t == ThemeTab.Looks) madeOfPhotos() else emptyList()).firstOrNull { it.key == key } }.getOrNull()
    } ?: return
    Magnified(300.dp) {
        OnHomePicture(profile) {
            // (a whole look has a glass of its own too: it was drawn with the icons worn now, critic t15)
            if (pick.glass != null && !pick.look) { WornPicture(inUse); LookHome(pick.glass, profile.icons, profile.tint) }
            else if (pick.icons != null && !pick.look) { WornPicture(inUse); LookHome(profile.glassLook, pick.icons, pick.tint ?: IconTint.Own) }
            else CardPicture(pick, inUse, 1f)
        }
    }
}

/** A screensaver card's own screensaver, full screen at once (any key ends it), before it is chosen. */
private fun watchDream(context: Context, dream: String) {
    android.util.Log.i("OsThemes", "watching screensaver $dream")
    runCatching {
        context.startActivity(
            android.content.Intent(context, com.lumera.app.dream.NeonDreamPreviewActivity::class.java)
                .putExtra("dream", dream)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** A wake played full screen from the picker, as the box will wake: Home behind, the greeting by name. */
@Composable
private fun WakePreview(chosen: String, skip: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val style = remember(chosen) { wakeForNow(chosen) }
    val greeting = remember { com.lumera.app.os.OsGreeting.say(com.lumera.app.os.OsProfilesWake.nameFor(context)).uppercase() }
    val night = Color(0xFF030B1F)
    when (style) {
        "crt" -> CrtWake(tag = greeting, skip = skip, night = night, onDone = onDone)
        "tide" -> TideWake(
            tag = greeting, skip = skip, night = night,
            onRing = { x, y -> com.lumera.app.launcher.glass.NeonGlass.ripple(x, y) },
            onDone = onDone,
            line = remember { wakeWeatherLine(context) }
        )
        "neon" -> com.lumera.app.ui.player.os.NeonFilmStart(title = "Neon Tokyo", lifted = true, skip = skip, tag = greeting, onDone = onDone)
        else -> LaunchedEffect(Unit) { onDone() }
    }
}

/** A tab of the picker: its name, white and underlined while open, a white capsule in focus. */
@Composable
private fun SheetTab(title: String, open: Boolean, modifier: Modifier, onFocus: () -> Unit) {
    // As Home's own tabs: words in mixed case, the open tab on a breath of glass, the one in focus
    // a white capsule with dark writing (one tab style across the OS)
    var lit by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if (lit) 1f else 0f, tween(140), label = "sheetTab")
    val o by animateFloatAsState(if (open) 1f else 0f, tween(200), label = "sheetTabOpen")
    Box(
        modifier
            .onFocusChanged {
                lit = it.isFocused
                if (it.isFocused) onFocus()
            }
            .focusable()
            .clip(RoundedCornerShape(50))
            .background(androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.16f * o), Color.White.copy(alpha = 0.92f), k))
            .padding(horizontal = 13.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            title,
            style = TextStyle(
                fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp,
                color = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.72f + 0.28f * o), Color(0xFF0A1530), k),
                shadow = if (k < 0.5f) androidx.compose.ui.graphics.Shadow(Color(0x66000000), blurRadius = 8f) else null
            )
        )
    }
}

/**
 * A key's name in a small cap and what it does: the one way the OS tells its keys, in every sheet,
 * the Settings, the app switcher and the captures ([SheetHint] with a [HintMark] for a drawn key).
 */
@Composable
internal fun SheetHint(key: String, what: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .height(HintCap)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(key, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = Color.White.copy(alpha = 0.85f)))
        }
        HintWords(what)
    }
}

/** The keys an OS hint can draw rather than name: a press of Up or Down, Up held, and OK. */
internal enum class HintMark { Up, Down, UpHeld, Ok }

@Composable
internal fun SheetHint(mark: HintMark, what: String) {
    // OK is said as the word on every sheet, never a dot (round 52: "●" on the share pages, "OK" elsewhere)
    if (mark == HintMark.Ok) { SheetHint("OK", what); return }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(HintCap)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .drawBehind {
                    val c = Color.White.copy(alpha = 0.85f)
                    val w = size.width
                    val line = Stroke(width = 1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                    fun chevron(tip: Float, up: Boolean) {
                        val base = if (up) tip + 0.14f else tip - 0.14f
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(w * 0.32f, w * base)
                            lineTo(w * 0.5f, w * tip)
                            lineTo(w * 0.68f, w * base)
                        }
                        drawPath(path, c, style = line)
                    }
                    when (mark) {
                        HintMark.Ok -> drawCircle(c, radius = w * 0.12f)
                        HintMark.Up -> chevron(0.42f, up = true)
                        HintMark.Down -> chevron(0.58f, up = false)
                        HintMark.UpHeld -> { chevron(0.3f, up = true); chevron(0.54f, up = true) }
                    }
                }
        )
        HintWords(what)
    }
}

@Composable
private fun HintWords(what: String) {
    Spacer(Modifier.width(8.dp))
    BasicText(
        what,
        style = TextStyle(
            fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp,
            color = Color.White.copy(alpha = if (com.lumera.app.os.OsAccess.contrast) 0.85f else 0.62f)
        ),
        // (always beside its key: a long one broke onto a second line under it, round 67)
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
    )
}

private val HintCap = 20.dp

/** Whether [pick] is seen on Home itself, so that Home can show it beside what is worn; looks with a menu of their own on Hold OK have it there. */
private fun standsBeside(tab: ThemeTab, pick: ThemePick): Boolean = com.lumera.app.os.NeonOs.box && when (tab) {
    ThemeTab.Looks -> pick.look && pick.key !in listOf(OsMyLooks.MIX, OsMyLooks.WORN, OsMyLooks.DEALT, OWN_PHOTO) && !pick.key.startsWith("mine:") && !pick.key.startsWith(OsPhotoLooks.KEY)
    ThemeTab.Wallpaper -> pick.key != OWN_PHOTO && pick.key != OWN_ALBUM
    ThemeTab.Glass, ThemeTab.Icons -> true
    else -> false
}

/** Deep Blue as it follows the sun: the one wallpaper with a day to watch go by. */
private fun passesDay(tab: ThemeTab, pick: ThemePick, /** A photo of one's own is on Home: it has its evening too. */ own: Boolean = false): Boolean =
    tab == ThemeTab.Wallpaper && com.lumera.app.os.NeonOs.box && (pick.key == OWN_PHOTO && own && PhotoEvening.on) || tab == ThemeTab.Wallpaper && com.lumera.app.os.NeonOs.box && pick.theme?.let { it.style == HomeStyle.DeepBlue && it.light.isNullOrEmpty() } == true

/** A card: its picture at 16:9, lifted, ringed in white and lit in focus, its name under it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ThemeCard(label: String, inUse: Boolean, modifier: Modifier, waiting: Boolean = false, hushed: Boolean = false, onFocus: () -> Unit, onPick: () -> Unit, onHold: (() -> Unit)? = null, high: androidx.compose.ui.unit.Dp = 92.dp, clear: Boolean = false, picture: @Composable (k: Float) -> Unit) {
    var lit by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if ((lit && !hushed) || waiting) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f), label = "themeCard")
    val shape = RoundedCornerShape(13.dp)
    // Where the card starts on the screen: a card the row has carried past the screen's left edge
    // keeps no name under it, which would read as a stray half word (round 24: "kyo Red", "mber")
    var left by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    Column(Modifier.onGloballyPositioned { left = it.positionInRoot().x }, horizontalAlignment = Alignment.Start) {
        Surface(
            onClick = onPick,
            onLongClick = onHold,
            modifier = modifier
                .size(width = 164.dp, height = high)
                .onFocusChanged {
                    lit = it.isFocused
                    if (it.isFocused) onFocus()
                }
                .graphicsLayer {
                    val s = 1f + 0.1f * k
                    scaleX = s
                    scaleY = s
                    shadowElevation = 18.dp.toPx() * k
                    this.shape = shape
                    clip = false
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF0A1424), focusedContainerColor = Color(0xFF0A1424)),
            border = ClickableSurfaceDefaults.border(),
            glow = ClickableSurfaceDefaults.glow()
        ) {
            Box(Modifier.fillMaxSize()) {
                picture(k)
                // Cards not in focus step back a little, so the one in focus reads at once
                if (!clear) Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.32f * (1f - k) }.background(Color(0xFF040914)))
                // A soft gloss from the top, and the white rim of every OS focus
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        if (k > 0.01f) {
                            drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f * k), 0.45f to Color.Transparent))
                            val w = 2.dp.toPx()
                            drawRoundRect(
                                Color.White.copy(alpha = 0.95f * k),
                                topLeft = Offset(w / 2, w / 2),
                                size = Size(size.width - w, size.height - w),
                                cornerRadius = CornerRadius(13.dp.toPx() - w / 2),
                                style = Stroke(w)
                            )
                        }
                    }
                )
                if (inUse) {
                    // In use: a small white disc with a dark tick
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .size(18.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(Modifier.size(10.dp)) {
                            val p = androidx.compose.ui.graphics.Path().apply {
                                moveTo(size.width * 0.12f, size.height * 0.55f)
                                lineTo(size.width * 0.4f, size.height * 0.82f)
                                lineTo(size.width * 0.9f, size.height * 0.2f)
                            }
                            drawPath(p, Color(0xFF0A1530), style = Stroke(1.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        BasicText(
            label,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.7f + 0.3f * k)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(164.dp).graphicsLayer { alpha = ((left - 8.dp.toPx()) / 32.dp.toPx()).coerceIn(0f, 1f) }
        )
    }
}

/** The little app icon every sample tile carries: a rounded square of blue light with a play mark. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.sampleIcon(center: Offset, side: Float, alpha: Float = 1f, dark: Boolean = false) {
    val half = side / 2f
    drawRoundRect(
        Brush.linearGradient(listOf(Color(0xFF52D8FF), Color(0xFF3346E8)), start = Offset(center.x - half, center.y - half), end = Offset(center.x + half, center.y + half)),
        topLeft = Offset(center.x - half, center.y - half),
        size = Size(side, side),
        cornerRadius = CornerRadius(side * 0.26f),
        alpha = alpha
    )
    val t = side * 0.2f
    val play = androidx.compose.ui.graphics.Path().apply {
        moveTo(center.x - t * 0.8f, center.y - t)
        lineTo(center.x + t * 1.1f, center.y)
        lineTo(center.x - t * 0.8f, center.y + t)
        close()
    }
    drawPath(play, if (dark) Color(0xFF0A1530) else Color.White, alpha = alpha)
}

/**
 * A sound set drawn as its sound: a soft wave across the card, slower and taller for Warm, quicker
 * for Light, low for Whisper, a flat line for Off; it ripples while the card has the focus.
 */
@Composable
private fun SoundSample(voice: com.lumera.app.os.OsSounds.Voice, playing: Boolean) {
    val t = if (playing) {
        val tr = androidx.compose.animation.core.rememberInfiniteTransition(label = "soundSample")
        tr.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(1600, easing = androidx.compose.animation.core.LinearEasing)), label = "wave").value
    } else 0.25f
    // Each voice drawn as it sounds (round t1: all five cards showed one wave): the drop of water,
    // the marimba's struck bars dying away, the warm set's round low swell, the light set's quick
    // small ripple, the whisper a hairline, and none a flat line struck through
    Canvas(Modifier.fillMaxSize().background(Color(0x59020814))) {
        val mid = size.height / 2f
        val ink = Color.White.copy(alpha = 0.85f)
        val left = size.width * 0.1f
        val span = size.width * 0.8f
        fun wave(amp: Float, cycles: Float, env: (Float) -> Float, width: Float) {
            val path = androidx.compose.ui.graphics.Path()
            val n = 72
            for (i in 0..n) {
                val u = i.toFloat() / n
                val y = mid - amp * env(u) * kotlin.math.sin((u * cycles - t) * 2f * Math.PI.toFloat())
                if (i == 0) path.moveTo(left + span * u, y) else path.lineTo(left + span * u, y)
            }
            drawPath(path, ink, style = Stroke(width, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        val h = size.height
        when (voice) {
            com.lumera.app.os.OsSounds.Voice.Wood -> {
                // three notes struck along the card, each a bar of short strokes dying away
                val bar = 3.dp.toPx()
                val gap = 3.dp.toPx()
                for (note in 0 until 3) {
                    val x0 = left + span * (0.04f + note * 0.33f)
                    val lift = 0.85f - note * 0.18f
                    var k = 0
                    var x = x0
                    while (k < 9) {
                        // (the strokes ripple a little while the card plays)
                        val ripple = 1f + 0.12f * kotlin.math.sin((t * 6f - k * 0.5f) * Math.PI.toFloat())
                        val tall = h * 0.32f * lift * kotlin.math.exp(-k * 0.34f) * ripple
                        drawRoundRect(ink, Offset(x, mid - tall), Size(bar, tall * 2f), androidx.compose.ui.geometry.CornerRadius(bar / 2f))
                        x += bar + gap
                        k++
                    }
                }
            }
            com.lumera.app.os.OsSounds.Voice.Warm -> wave(h * 0.24f, 1.1f, { u -> kotlin.math.sin(u * Math.PI.toFloat()) }, 3.dp.toPx())
            com.lumera.app.os.OsSounds.Voice.Light -> wave(h * 0.12f, 6.5f, { u -> (1f - u) * kotlin.math.min(1f, u * 10f) }, 1.4.dp.toPx())
            com.lumera.app.os.OsSounds.Voice.Whisper -> wave(h * 0.05f, 3f, { u -> (1f - u) * kotlin.math.min(1f, u * 6f) }, 0.8.dp.toPx())
            com.lumera.app.os.OsSounds.Voice.Off -> {
                drawLine(Color.White.copy(alpha = 0.35f), Offset(left, mid), Offset(left + span, mid), 1.6.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.6f), Offset(size.width * 0.44f, mid - 9.dp.toPx()), Offset(size.width * 0.56f, mid + 9.dp.toPx()), 1.8.dp.toPx())
            }
            // the drop: quick to rise, dying away along the card
            else -> wave(h * 0.22f * voice.gain.coerceAtLeast(0f), 2.2f * voice.rate, { u -> (1f - u) * (1f - u) * kotlin.math.min(1f, u * 6f) }, 1.6.dp.toPx())
        }
    }
}

/**
 * How the TV wakes, drawn small: the neon sign (a tube across the dark city, Neon Tokyo lit over
 * it), the rising tide (the night opening from the middle in a ring onto the wallpaper), or the
 * wallpaper alone. In focus the first two play round; at rest each holds its telling moment.
 */
@Composable
private fun WakeSample(style: String, theme: OsTheme, playing: Boolean) {
    // (at rest, each holds its telling moment: the old set's picture half open and glaring)
    // (the old set at rest: its settled picture in the rounded glass with the green greeting; round
    // t1 found the half-open glare a washed band, round t3 its bright line alone a black card)
    if (style == "day") { WakeDaySample(theme); return }
    val still = when (style) { "tide" -> 0.5f; "crt" -> 0.55f; else -> 1f }
    val clock = remember(style) { Animatable(still) }
    LaunchedEffect(playing) {
        if (!playing || style == "off") { clock.snapTo(still); return@LaunchedEffect }
        // (the old set plays as far as its settled picture with the greeting and holds there: played
        // to its end it is plain Home, the same as Straight to Home beside it, round t2)
        val end = if (style == "crt") 0.74f else 1f
        // (the old set is looked at with its picture on for a moment first: the card in focus was a black screen, critic t17)
        if (style == "crt") delay(900)
        while (true) {
            clock.snapTo(0f)
            clock.animateTo(end, tween((when (style) { "neon" -> 2600; "crt" -> CRT_MS; else -> 2000 } * end).toInt(), easing = androidx.compose.animation.core.LinearEasing))
            delay(if (style == "crt") 1800 else 700)
        }
    }
    // read while drawing, so a playing card redraws each frame without being composed again
    when (style) {
        "neon" -> NeonSignSample { clock.value }
        "tide" -> {
            WornPicture(theme)
            TideSample { clock.value }
        }
        "crt" -> {
            WornPicture(theme)
            // (no clock under the set's green greeting: round t4 read the two on top of each other)
            MiniHome(clock = false)
            val paint = remember { crtPaint() }
            val tag = remember { com.lumera.app.os.OsGreeting.now().uppercase() }
            Canvas(Modifier.fillMaxSize()) { crtCardShade(); crtFrame(clock.value, Color(0xFF030B1F), tag, paint, osd = 0.1f); crtCardGlass() }
        }
        else -> {
            WornPicture(theme)
            MiniHome()
        }
    }
}

/** "Follows the day" drawn small: the neon sign on the day's side of a slant, the rising tide on the night's. */
@Composable
private fun WakeDaySample(theme: OsTheme) {
    val night = remember {
        androidx.compose.foundation.shape.GenericShape { sz, _ ->
            moveTo(sz.width * 0.6f, 0f); lineTo(sz.width, 0f); lineTo(sz.width, sz.height); lineTo(sz.width * 0.36f, sz.height); close()
        }
    }
    Box(Modifier.fillMaxSize()) {
        NeonSignSample { 1f }
        Box(Modifier.fillMaxSize().clip(night)) {
            ThemePicture(OsThemes.firstOrNull { it.key == "deepblue:night" } ?: theme)
            TideSample { 0.5f }
        }
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawLine(
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0f)), Offset(w * 0.6f, 0f), Offset(w * 0.36f, h)),
                Offset(w * 0.6f, 0f), Offset(w * 0.36f, h), 1.4.dp.toPx()
            )
            val m = Offset(w * 0.86f, h * 0.2f)
            val mr = 5.dp.toPx()
            drawCircle(Color(0xFFE6EEFF).copy(alpha = 0.25f), mr * 1.9f, m)
            drawCircle(Color(0xFFE6EEFF), mr, m)
            drawCircle(Color(0xFF0B1630), mr * 0.86f, Offset(m.x + mr * 0.5f, m.y - mr * 0.28f))
        }
    }
}

/** The wake "Follows the day" plays now: the neon sign while the sun is up, the rising tide after it has set. */
internal fun wakeForNow(style: String): String = if (style != "day") style else if (OsDayNight.nightNow()) "tide" else "neon"

/**
 * Day & night drawn small, split along a slant (round t1: one look at a time read as any other
 * card): Neon Tokyo by day on the left under the sun's arc, Still water after sunset on the right
 * under the moon, the same three icons crossing from one to the other. In focus the sun crosses
 * its arc and sets, and the night's side opens wider as it goes down.
 */
@Composable
private fun DayNightSample(playing: Boolean) {
    val looks = remember {
        lookPicks().let { l ->
            fun named(key: String, or: String) = l.firstOrNull { it.key == key } ?: l.first { it.key == or }
            named(OsDayNight.day, OsDayNight.DAY) to named(OsDayNight.night, OsDayNight.NIGHT)
        }
    }
    // (Deep Blue following the sun drawn in its light for that side)
    fun lit(t: OsTheme?, light: String) =
        if (t != null && t.style == HomeStyle.DeepBlue && t.light.isNullOrEmpty()) OsThemes.firstOrNull { it.key == "deepblue:$light" } ?: t else t
    val dayLight = remember { lit(looks.first.theme, "day") }
    val nightLight = remember { lit(looks.second.theme, "night") }
    val sun = remember { Animatable(0.3f) }
    LaunchedEffect(playing) {
        if (!playing) { sun.snapTo(0.3f); return@LaunchedEffect }
        while (true) {
            sun.animateTo(1f, tween(3600, easing = androidx.compose.animation.core.LinearEasing))
            delay(900)
            sun.snapTo(0f)
        }
    }
    // where the slant crosses the top and the foot (the night's side widening as the sun goes down)
    val k = sun.value
    val top = 0.64f - 0.12f * k
    val foot = 0.4f - 0.12f * k
    val night = remember(top, foot) {
        androidx.compose.foundation.shape.GenericShape { sz, _ ->
            moveTo(sz.width * top, 0f); lineTo(sz.width, 0f); lineTo(sz.width, sz.height); lineTo(sz.width * foot, sz.height); close()
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (dayLight != null) ThemePicture(dayLight)
            LookHome(looks.first.glass ?: HomeGlass.Liquid, looks.first.icons ?: IconPack.Original, looks.first.tint ?: IconTint.Own, corner = false, clock = false)
        }
        Box(Modifier.fillMaxSize().clip(night)) {
            if (nightLight != null) ThemePicture(nightLight)
            LookHome(looks.second.glass ?: HomeGlass.Soft, looks.second.icons ?: IconPack.Original, looks.second.tint ?: IconTint.Night, corner = false, clock = false)
        }
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // the seam: a fine line of light along the slant
            drawLine(
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0f)), Offset(w * top, 0f), Offset(w * foot, h)),
                Offset(w * top, 0f), Offset(w * foot, h), 1.4.dp.toPx()
            )
            // the sun's arc over the day, and the sun on it
            val r = w * 0.13f
            // (clear of the girl's head, where the sun came down on it)
            val c = Offset(w * 0.27f, h * 0.31f)
            drawArc(Color.White.copy(alpha = 0.45f), 180f, 180f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(1.2.dp.toPx()))
            drawLine(Color.White.copy(alpha = 0.35f), Offset(c.x - r - 6.dp.toPx(), c.y), Offset(c.x + r + 6.dp.toPx(), c.y), 1.dp.toPx())
            val a = Math.PI * (1.0 + k)
            val p = Offset(c.x + r * kotlin.math.cos(a).toFloat(), c.y + r * kotlin.math.sin(a).toFloat())
            val warm = androidx.compose.ui.graphics.lerp(Color(0xFFFFF4D6), Color(0xFFFFB46B), (k * 1.4f - 0.4f).coerceIn(0f, 1f))
            drawCircle(warm.copy(alpha = 0.3f), 9.dp.toPx(), p)
            drawCircle(warm, 4.5.dp.toPx(), p)
            // the moon over the night, and a few stars
            val m = Offset(w * 0.76f, h * 0.27f)
            val mr = 7.dp.toPx()
            drawCircle(Color(0xFFE6EEFF).copy(alpha = 0.25f), mr * 1.9f, m)
            drawCircle(Color(0xFFE6EEFF), mr, m)
            drawCircle(Color(0xFF0B1630), mr * 0.86f, Offset(m.x + mr * 0.5f, m.y - mr * 0.28f))
            for ((x, y) in listOf(0.72f to 0.14f, 0.93f to 0.4f, 0.68f to 0.32f)) drawCircle(Color.White.copy(alpha = 0.75f), 1.2.dp.toPx(), Offset(w * x, h * y))
        }
    }
}

/** Home drawn small on whatever is under it, 300 dp across, as Settings' room shows it on its TV. */
@Composable
internal fun MiniHomeOn() = Magnified(300.dp) { LookHome(HomeGlass.Liquid, IconPack.Original, IconTint.Own, corner = false) }

/** Home drawn small over the wallpaper: the clock and the row of tiles, there at once. */
@Composable
private fun MiniHome(clock: Boolean = true) {
    Box(Modifier.fillMaxSize()) {
        if (clock) BasicText(
            rememberOsClock(),
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Color.White),
            modifier = Modifier.padding(start = 12.dp, top = 9.dp)
        )
        Canvas(Modifier.fillMaxSize()) {
            val side = size.width * 0.055f
            val gap = size.width * 0.02f
            val w = (size.width - 2 * side - 3 * gap) / 4f
            val h = w * 0.56f
            val top = size.height * 0.56f
            val corner = androidx.compose.ui.geometry.CornerRadius(h * 0.16f)
            for (i in 0 until 4) {
                val at = Offset(side + i * (w + gap), top)
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f)), startY = top, endY = top + h), at, Size(w, h), corner)
                drawRoundRect(Color.White.copy(alpha = 0.3f), at, Size(w, h), corner, style = Stroke(1.dp.toPx()))
            }
        }
    }
}

@Composable
private fun NeonSignSample(progress: () -> Float) {
    val context = LocalContext.current
    val face = remember {
        runCatching {
            // (the wake's own letters, lines within lines, not another sign: critic t14)
            androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromAsset(context.assets, "fonts/monoton.ttf")))
        }.getOrNull() ?: OutfitFamily
    }
    val greeting = remember { com.lumera.app.os.OsGreeting.now().uppercase() }
    Canvas(Modifier.fillMaxSize()) {
        // the tube draws out from a spark in the middle (to 30%), the city comes up in its light, the letters light (35-60%)
        val tube = easeOut(((progress() - 0.04f) / 0.26f).coerceIn(0f, 1f))
        drawRect(Brush.verticalGradient(listOf(Color(0xFF05040F), Color(0xFF0D0721), Color(0xFF170A2E))))
        val horizon = size.height * 0.66f
        // the city above the tube, lit from below by it
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xFF39C6FF).copy(alpha = 0.32f * tube), Color.Transparent),
                center = Offset(size.width / 2f, horizon),
                radius = size.width * 0.6f
            )
        )
        val rnd = java.util.Random(11)
        var x = -size.width * 0.02f
        while (x < size.width) {
            val w = size.width * (0.05f + rnd.nextFloat() * 0.07f)
            val h = size.height * (0.12f + rnd.nextFloat() * 0.3f)
            drawRect(Color(0xFF0A0616), topLeft = Offset(x, horizon - h), size = Size(w, h))
            drawRect(Color(0xFF7FDBFF).copy(alpha = 0.22f * tube), topLeft = Offset(x, horizon - h), size = Size(w, 1.dp.toPx()))
            if (rnd.nextFloat() < 0.55f) drawRect(
                Color(0xFFFFC58A).copy(alpha = 0.5f * tube),
                topLeft = Offset(x + w * 0.3f, horizon - h * 0.6f),
                size = Size(1.5.dp.toPx(), 1.5.dp.toPx())
            )
            x += w + size.width * 0.004f
        }
        // the street's mirror under the tube
        drawRect(Color(0xFF06040E), topLeft = Offset(0f, horizon), size = Size(size.width, size.height - horizon))
        drawRect(
            Brush.verticalGradient(listOf(Color(0xFF39C6FF).copy(alpha = 0.18f * tube), Color.Transparent), startY = horizon, endY = size.height),
            topLeft = Offset(0f, horizon), size = Size(size.width, size.height - horizon)
        )
        if (tube > 0f) {
            val half = size.width * 0.46f * tube
            val a = Offset(size.width / 2f - half, horizon)
            val b = Offset(size.width / 2f + half, horizon)
            drawLine(Color(0xFF39C6FF).copy(alpha = 0.28f), a, b, 7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Color(0xFF39C6FF).copy(alpha = 0.6f), a, b, 2.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Color(0xFFF4FBFF), a, b, 1.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
    run {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((progress() - 0.35f) / 0.25f).coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
            Column(Modifier.padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(
                    "NEON TOKYO",
                    style = TextStyle(
                        fontFamily = face,
                        fontSize = 14.sp,
                        color = Color(0xFFD9F5FF),
                        shadow = androidx.compose.ui.graphics.Shadow(Color(0xFF39C6FF), Offset.Zero, 12f)
                    ),
                    maxLines = 1, softWrap = false
                )
                BasicText(
                    greeting,
                    style = TextStyle(
                        fontFamily = OutfitFamily, fontWeight = FontWeight.Medium,
                        fontSize = 5.sp, letterSpacing = 1.1.sp,
                        color = Color(0xFFFFB3E0),
                        shadow = androidx.compose.ui.graphics.Shadow(Color(0xFFFF4FC0), Offset.Zero, 8f)
                    ),
                    maxLines = 1, softWrap = false
                )
            }
        }
    }
}

/** The rising tide on a card: the night around a ring that opens from the middle onto the wallpaper. */
@Composable
private fun TideSample(progress: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val p = progress()
        val c = Offset(size.width * 0.5f, size.height * 0.45f)
        val far = kotlin.math.hypot(size.width * 0.5f, size.height * 0.55f)
        val feather = size.height * 0.2f
        val u = ((p - 0.25f) / 0.6f).coerceIn(0f, 1f)
        val open = u * u * (3f - 2f * u)
        val r = open * (far + feather)
        val night = Color(0xFF030B1F)
        if (open < 1f) {
            val inner = ((r - feather) / (far + feather)).coerceIn(0f, 1f)
            val outer = (r / (far + feather)).coerceIn(inner + 0.0001f, 1f)
            drawRect(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    inner to Color.Transparent,
                    (inner + outer) / 2f to night.copy(alpha = 0.72f),
                    outer to night,
                    1f to night,
                    center = c,
                    radius = far + feather
                )
            )
        }
        if (u > 0f && u < 1f) {
            val fade = (1f - u) * kotlin.math.min(1f, u * 8f)
            val edge = (r - feather * 0.5f).coerceAtLeast(1f)
            drawCircle(Color(0xFF6FE3FF).copy(alpha = 0.2f * fade), edge, c, style = Stroke(4.dp.toPx()))
            drawCircle(Color(0xFFDDF8FF).copy(alpha = 0.7f * fade), edge, c, style = Stroke(1.dp.toPx()))
        }
        val glint = (p / 0.25f).coerceIn(0f, 1f) * (1f - u) * (1f - u)
        if (glint > 0f) drawCircle(
            Brush.radialGradient(
                0f to Color(0xFFEAFBFF).copy(alpha = 0.9f * glint),
                0.2f to Color(0xFF8FE9FF).copy(alpha = 0.35f * glint),
                1f to Color.Transparent,
                center = c,
                radius = size.height * 0.22f
            ),
            size.height * 0.22f,
            c
        )
    }
}

/** Three apps (YouTube, Spotify, Neon Tokyo) on little panes of glass, their icons as the card would show them. */
@Composable
private fun IconSample(pack: IconPack, tint: IconTint, painted: Boolean = false) {
    Row(
        Modifier.fillMaxSize().background(Color(0x59020814)).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(HomeCatalog.YouTube, HomeCatalog.Spotify, HomeCatalog.NeonTokyo).forEach { app ->
            val pane = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .size(width = 40.dp, height = 40.dp)
                    .clip(pane)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.06f))))
                    .border(1.dp, Color.White.copy(alpha = 0.32f), pane),
                contentAlignment = Alignment.Center
            ) {
                AppIconSample(app, pack, tint, Modifier.size(if (pack == IconPack.Neon) 24.dp else if (painted) 31.dp else 28.dp), painted = painted)
            }
        }
    }
}

/**
 * A glass card's sample: two tiles of that glass over the wallpaper, the left one at rest and the
 * right one as it looks in focus, so the material shows both ways.
 */
@Composable
private fun GlassSample(glass: HomeGlass) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width * 0.34f
        val h = w * 0.62f
        val r = CornerRadius(h * 0.22f)
        val y = (size.height - h) / 2f + size.height * 0.04f
        listOf(false, true).forEachIndexed { i, focus ->
            val s = if (focus) 1.1f else 1f
            val tw = w * s
            val th = h * s
            val x = size.width * (if (i == 0) 0.27f else 0.69f) - tw / 2f
            val top = y - (th - h) / 2f
            val at = Offset(x, top)
            val box = Size(tw, th)
            val c = Offset(x + tw / 2f, top + th / 2f)
            when (glass) {
                HomeGlass.Liquid -> {
                    drawRoundRect(Color.White.copy(alpha = if (focus) 0.14f else 0.06f), at, box, r)
                    drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = if (focus) 0.34f else 0.18f), 0.45f to Color.Transparent, startY = top, endY = top + th), at, box, r)
                    drawRoundRect(
                        Brush.sweepGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.1f), Color.White.copy(alpha = 0.9f)), center = c),
                        at, box, r, style = Stroke(if (focus) 1.6f.dp.toPx() else 1.dp.toPx())
                    )
                    sampleIcon(c, th * 0.5f)
                }
                HomeGlass.Soft -> {
                    drawRoundRect(Color(0xFF0E1A30).copy(alpha = if (focus) 0.62f else 0.48f), at, box, r)
                    drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = if (focus) 0.2f else 0.1f), 0.5f to Color.Transparent, startY = top, endY = top + th), at, box, r)
                    drawRoundRect(Color.White.copy(alpha = if (focus) 0.55f else 0.22f), at, box, r, style = Stroke(1.dp.toPx()))
                    sampleIcon(c, th * 0.5f)
                }
                HomeGlass.Frost -> {
                    if (focus) {
                        // the white plate lifted off the picture: its shadow under it, a little of
                        // the picture's light through its foot and a bright top edge (round 54: a
                        // flat grey slab)
                        drawRoundRect(Color.Black.copy(alpha = 0.32f), Offset(x + 2.dp.toPx(), top + 5.dp.toPx()), box, r)
                        drawRoundRect(
                            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.97f), 0.6f to Color(0xFFEFF4FB).copy(alpha = 0.93f), 1f to Color(0xFFD6E2F2).copy(alpha = 0.86f), startY = top, endY = top + th),
                            at, box, r
                        )
                        drawRoundRect(
                            Brush.verticalGradient(0f to Color.White, 0.18f to Color.White.copy(alpha = 0f), startY = top, endY = top + th),
                            at, box, r, style = Stroke(1.2f.dp.toPx())
                        )
                        sampleIcon(c, th * 0.5f, dark = true)
                    } else {
                        // smoked glass: the picture darkened through it, a faint sheen at the top
                        drawRoundRect(Color(0xFF070D1C).copy(alpha = 0.62f), at, box, r)
                        drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.1f), 0.45f to Color.Transparent, startY = top, endY = top + th), at, box, r)
                        drawRoundRect(Color.White.copy(alpha = 0.12f), at, box, r, style = Stroke(1.dp.toPx()))
                        sampleIcon(c, th * 0.5f)
                    }
                }
                HomeGlass.Off -> {
                    drawRoundRect(Color(0xFF0A1222).copy(alpha = 0.95f), at, box, r)
                    val edge = NeonPalette.Cyan.copy(alpha = if (focus) 1f else 0.45f)
                    if (focus) drawRoundRect(NeonPalette.Cyan.copy(alpha = 0.22f), Offset(x - 3.dp.toPx(), top - 3.dp.toPx()), Size(tw + 6.dp.toPx(), th + 6.dp.toPx()), CornerRadius(r.x + 3.dp.toPx()), style = Stroke(4.dp.toPx()))
                    drawRoundRect(edge, at, box, r, style = Stroke(if (focus) 1.5f.dp.toPx() else 1.dp.toPx()))
                    sampleIcon(c, th * 0.5f)
                }
            }
        }
    }
}

/**
 * A motion card's sample: one tile of liquid glass that plays the motion over and over while the
 * card has the focus (a landing, then a moment at rest), and stands still otherwise.
 */
@Composable
private fun MotionSample(motion: GlassFocus, playing: Boolean) {
    // At rest each card holds its motion's own moment (the lean, the squash, the light halfway
    // across), so the row tells them apart before one plays; in focus it plays round
    val still = when (motion) {
        GlassFocus.Glow, GlassFocus.Rim -> 0.19f
        GlassFocus.Breathe -> 0.62f
        GlassFocus.Tilt -> 0.05f
        GlassFocus.Liquid -> 0.07f
        GlassFocus.Drop -> 0.22f
        GlassFocus.Depth -> 0.14f
        GlassFocus.Layers -> 0.999f
    }
    val clock = remember(motion) { Animatable(still) }
    LaunchedEffect(playing) {
        if (!playing) { clock.snapTo(still); return@LaunchedEffect }
        while (true) {
            clock.snapTo(0f)
            clock.animateTo(1f, tween(2400, easing = androidx.compose.animation.core.LinearEasing))
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val p = clock.value
        // The landing takes the first 0.9 s of each 2.4 s, then the tile rests (or sways, or breathes)
        val land = (p / 0.375f).coerceIn(0f, 1f)
        val e = easeOut(land)
        val rest = ((p - 0.375f) / 0.625f).coerceIn(0f, 1f)
        val w0 = size.width * 0.42f
        val h0 = w0 * 0.6f
        val cx = size.width / 2f
        val cy = size.height / 2f + size.height * 0.03f
        var sx = 1f
        var sy = 1f
        var lean = 0f // -1..1: the tile turned toward one side
        var iconDx = 0f
        var iconDy = 0f
        var sweep = -1f // 0..1 across the tile, or off
        var glow = 0.06f
        var ring = -1f
        var rimAt = -1f
        var shadow = 0f
        val grow = when (motion) {
            GlassFocus.Layers -> 1f + 0.06f * e
            GlassFocus.Depth -> 1f + 0.08f * e
            else -> 1f + 0.1f * e
        }
        when (motion) {
            GlassFocus.Glow -> sweep = land
            GlassFocus.Breathe -> {
                sweep = land
                glow = 0.06f + 0.1f * (0.5f - 0.5f * kotlin.math.cos(rest * 2f * Math.PI.toFloat()))
            }
            GlassFocus.Tilt -> {
                lean = -(1f - e)
                sweep = 0.15f + 0.7f * e
            }
            GlassFocus.Liquid -> {
                val wob = kotlin.math.sin(land * Math.PI.toFloat() * 2.5f) * (1f - land)
                sx = 1f + 0.14f * wob
                sy = 1f - 0.14f * wob
                iconDy = -4.dp.toPx() * kotlin.math.sin(land * Math.PI.toFloat() * 2f) * (1f - land)
            }
            GlassFocus.Rim -> rimAt = land
            GlassFocus.Drop -> ring = land
            GlassFocus.Layers -> {
                iconDy = -5.dp.toPx() * e
                shadow = 0.4f * e
                sweep = land
            }
            GlassFocus.Depth -> {
                val sway = kotlin.math.sin(rest * 2f * Math.PI.toFloat())
                lean = -(1f - e) + 0.18f * sway * e
                iconDx = 3.dp.toPx() * (0.18f * sway * e - (1f - e))
                iconDy = -3.dp.toPx() * e
                shadow = 0.3f * e
                sweep = 0.5f - 0.35f * lean
            }
        }
        val tw = w0 * grow * sx
        val th = h0 * grow * sy
        // A lean narrows the far side, as a pane turning on its upright (enough to read on a small card)
        val near = 1f + 0.18f * kotlin.math.abs(lean)
        val far = 1f - 0.18f * kotlin.math.abs(lean)
        val left = cx - tw / 2f
        val top = cy - th / 2f
        val r = h0 * 0.22f
        val tile = androidx.compose.ui.graphics.Path().apply {
            val lh = th * (if (lean < 0f) far else near)
            val rh = th * (if (lean < 0f) near else far)
            val lx = left + tw * 0.09f * kotlin.math.abs(lean) * (if (lean < 0f) 1f else 0f)
            val rx = left + tw - tw * 0.09f * kotlin.math.abs(lean) * (if (lean > 0f) 1f else 0f)
            addRoundRect(androidx.compose.ui.geometry.RoundRect(lx, cy - lh / 2f, rx, cy + rh / 2f, CornerRadius(r)))
            if (kotlin.math.abs(lean) > 0.01f) {
                reset()
                moveTo(lx + r, cy - lh / 2f)
                lineTo(rx - r, cy - rh / 2f)
                quadraticBezierTo(rx, cy - rh / 2f, rx, cy - rh / 2f + r)
                lineTo(rx, cy + rh / 2f - r)
                quadraticBezierTo(rx, cy + rh / 2f, rx - r, cy + rh / 2f)
                lineTo(lx + r, cy + lh / 2f)
                quadraticBezierTo(lx, cy + lh / 2f, lx, cy + lh / 2f - r)
                lineTo(lx, cy - lh / 2f + r)
                quadraticBezierTo(lx, cy - lh / 2f, lx + r, cy - lh / 2f)
                close()
            }
        }
        // At rest, a faint trace of the motion round its moment, as a sketch's motion lines (round
        // t3: the row read alike until a card played)
        if (!playing) {
            val thin = Stroke(1.dp.toPx())
            fun pane(w: Float, h: Float, dx: Float = 0f, dy: Float = 0f, a: Float = 0.22f, dashed: Boolean = false) = drawRoundRect(
                Color.White.copy(alpha = a), Offset(cx - w / 2f + dx, cy - h / 2f + dy), Size(w, h), CornerRadius(r),
                style = if (dashed) Stroke(1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))) else thin
            )
            when (motion) {
                // how far it grows
                GlassFocus.Glow -> pane(w0 * 1.1f, h0 * 1.1f, dashed = true)
                // the light swelling out and back
                GlassFocus.Breathe -> { pane(tw + 10.dp.toPx(), th + 10.dp.toPx(), a = 0.2f); pane(tw + 20.dp.toPx(), th + 20.dp.toPx(), a = 0.09f) }
                // where it straightens to
                GlassFocus.Tilt -> pane(w0 * 1.1f, h0 * 1.1f, dashed = true)
                // its squash and its stretch
                GlassFocus.Liquid -> { pane(w0 * 1.24f, h0 * 0.84f, a = 0.2f); pane(w0 * 0.88f, h0 * 1.2f, a = 0.13f) }
                // the drop's rings running on past the tile
                GlassFocus.Drop -> listOf(0.55f to 0.18f, 0.82f to 0.1f).forEach { (k, a) ->
                    drawCircle(Color.White.copy(alpha = a), radius = tw * 0.62f * k + tw * 0.2f, center = Offset(cx, cy), style = thin)
                }
                // the far end of its sway
                GlassFocus.Depth -> pane(tw * 0.97f, th * 0.97f, dx = -9.dp.toPx(), dy = -2.dp.toPx(), a = 0.16f)
                // the panes it lifts out of
                GlassFocus.Layers -> { pane(tw * 0.94f, th * 0.94f, dx = 7.dp.toPx(), dy = 7.dp.toPx(), a = 0.2f); pane(tw * 0.88f, th * 0.88f, dx = 14.dp.toPx(), dy = 14.dp.toPx(), a = 0.1f) }
                // the light's trail round the rim (drawn below, after the tile)
                GlassFocus.Rim -> Unit
            }
        }
        if (shadow > 0f) {
            drawRoundRect(Color.Black.copy(alpha = shadow * 0.6f), Offset(left + 3.dp.toPx(), top + 6.dp.toPx()), Size(tw, th), CornerRadius(r))
        }
        drawPath(tile, Color.White.copy(alpha = glow + 0.06f * e))
        drawPath(tile, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 0.45f to Color.Transparent, startY = top, endY = top + th))
        clipPath(tile) {
            if (sweep in 0f..1f) {
                val bx = left - tw * 0.4f + (tw * 1.8f) * sweep
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.32f), 1f to Color.Transparent,
                        start = Offset(bx - tw * 0.22f, top), end = Offset(bx + tw * 0.22f, top + th)
                    )
                )
            }
            if (ring in 0f..1f) {
                drawCircle(Color.White.copy(alpha = 0.55f * (1f - ring)), radius = tw * 0.62f * ring, center = Offset(cx, cy), style = Stroke(1.6f.dp.toPx()))
            }
        }
        drawPath(tile, Color.White.copy(alpha = 0.5f + 0.4f * e), style = Stroke(1.2f.dp.toPx()))
        if (rimAt in 0f..1f) {
            // A light running once round the rim, clockwise from the top left
            val perim = 2f * (tw + th)
            fun along(d: Float) = when {
                d < tw -> Offset(left + d, top)
                d < tw + th -> Offset(left + tw, top + (d - tw))
                d < 2f * tw + th -> Offset(left + tw - (d - tw - th), top + th)
                else -> Offset(left, top + th - (d - 2f * tw - th))
            }
            val d = perim * rimAt
            val pt = along(d)
            // at rest, the way it came: a tail fading behind the light
            if (!playing) for (i in 0 until 16) {
                val a0 = (d - perim * 0.32f * (i + 1) / 16f).coerceAtLeast(0f)
                val a1 = (d - perim * 0.32f * i / 16f).coerceAtLeast(0f)
                if (a1 > a0) drawLine(Color.White.copy(alpha = 0.6f * (1f - i / 16f)), along(a0), along(a1), strokeWidth = 2.dp.toPx())
            }
            drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center = pt, radius = 9.dp.toPx()), radius = 9.dp.toPx(), center = pt, alpha = 1f - rimAt * 0.3f)
        }
        if (shadow > 0f) drawCircle(Color.Black.copy(alpha = shadow * 0.5f), radius = th * 0.24f, center = Offset(cx + iconDx * 0.3f, cy + 3.dp.toPx()))
        sampleIcon(Offset(cx + iconDx, cy + iconDy), th * 0.48f)
    }
}

/**
 * A screensaver's card: Home's wallpaper with the rows gone and the light lowered, the skyline's
 * painting, the expressway running into the city, or a film frame for a video of your own.
 */
@Composable
private fun DreamPicture(dream: String, wallpaper: OsTheme) {
    when (dream) {
        com.lumera.app.dream.NeonDreamStyle.SKYLINE -> {
            Image(androidx.compose.ui.res.painterResource(R.drawable.nt_dream_sky), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            // its neon clock, small, in the screensaver's own face: the slanted white figures and the
            // cyan spaced date under them (round 60: the card had an upright pink clock of its own)
            Column(Modifier.padding(start = 12.dp, top = 9.dp)) {
                BasicText(
                    rememberOsClock(),
                    style = TextStyle(fontFamily = com.lumera.app.ui.theme.KanitFamily, fontWeight = FontWeight.SemiBold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 17.sp, color = Color(0xFFF6EAFF), shadow = androidx.compose.ui.graphics.Shadow(NeonPalette.Magenta, blurRadius = 14f))
                )
                BasicText(
                    remember { com.lumera.app.os.osDate(System.currentTimeMillis()).uppercase() },
                    style = TextStyle(fontFamily = com.lumera.app.ui.theme.KanitFamily, fontWeight = FontWeight.Medium, fontSize = 5.sp, letterSpacing = 1.4.sp, color = Color(0xFF3EF0FF))
                )
            }
        }
        com.lumera.app.dream.NeonDreamStyle.DRIVE -> Canvas(Modifier.fillMaxSize()) {
            // The expressway seen from the car: the road running to a vanishing point under the city
            drawRect(Brush.verticalGradient(0f to Color(0xFF0A0520), 0.5f to Color(0xFF3A0E52), 0.62f to Color(0xFF110626), 1f to Color(0xFF05020D)))
            val vx = size.width * 0.5f
            val vy = size.height * 0.58f
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFF4FB0).copy(alpha = 0.55f), Color.Transparent), center = Offset(vx, vy), radius = size.width * 0.45f), radius = size.width * 0.45f, center = Offset(vx, vy))
            // towers on the horizon, a few windows lit
            val rnd = java.util.Random(7)
            var x = 0f
            while (x < size.width) {
                val w = size.width * (0.03f + 0.04f * rnd.nextFloat())
                val h = size.height * (0.06f + 0.22f * rnd.nextFloat()) * (1f - 0.6f * kotlin.math.abs(x + w / 2 - vx) / size.width)
                drawRect(Color(0xFF14082A), topLeft = Offset(x, vy - h), size = Size(w, h))
                repeat(3) {
                    drawRect(Color(0xFFFFC46B).copy(alpha = 0.7f), topLeft = Offset(x + w * rnd.nextFloat() * 0.8f, vy - h * rnd.nextFloat()), size = Size(1.2f.dp.toPx(), 1.2f.dp.toPx()))
                }
                x += w + size.width * 0.004f
            }
            // the road's edges and lane lines in neon
            val foot = size.height
            fun line(fromX: Float, color: Color, width: Float) = drawLine(color, Offset(vx, vy), Offset(fromX, foot), strokeWidth = width)
            line(size.width * 0.02f, Color(0xFF39C6FF), 1.6f.dp.toPx())
            line(size.width * 0.98f, Color(0xFF39C6FF), 1.6f.dp.toPx())
            for (i in 0 until 6) {
                val t0 = (i / 6f)
                val t1 = t0 + 0.06f
                fun at(t: Float) = Offset(vx, vy + (foot - vy) * t * t)
                drawLine(Color(0xFFFF4FB0).copy(alpha = 0.85f), at(t0), at(t1), strokeWidth = 1.4f.dp.toPx())
            }
            // tail lights ahead
            drawCircle(Color(0xFFFF3050), radius = 1.6f.dp.toPx(), center = Offset(vx - size.width * 0.05f, vy + size.height * 0.06f))
            drawCircle(Color(0xFFFF3050), radius = 1.6f.dp.toPx(), center = Offset(vx - size.width * 0.035f, vy + size.height * 0.06f))
        }
        com.lumera.app.dream.NeonDreamStyle.ALBUM -> com.lumera.app.album.AlbumDreamCard()
        com.lumera.app.dream.NeonDreamStyle.VIDEO -> NeonThumb()
        else -> {
            WornPicture(wallpaper)
            // resting: a touch darker than Home, nothing on it
            Box(Modifier.fillMaxSize().background(Color(0x40020814)))
        }
    }
}

/** The card's picture: Deep Blue's relit still for its light, a style's own painting, or the neon skyline drawn small. */
@Composable
internal fun ThemePicture(theme: OsTheme, /** Under a little Home: the neon city then has the light of its first app in focus. */ home: Boolean = false) {
    val context = LocalContext.current
    // Follow the sun shows the light of the hour now
    val look = when {
        theme.style != HomeStyle.DeepBlue -> null
        // (the sun's own, not the look tried a moment ago: Neon Tokyo's card had Sakura's petals, critic t16)
        theme.light.isNullOrEmpty() -> DeepBlueTide.sunNow().nearest
        else -> theme.light
    }
    // (the neon city takes its light from the app in focus: a violet card of it stood beside a wine
    // red Home, critic t11)
    val key = if (home && theme.style == HomeStyle.Neon) theme.key + ThemeThumbs.LIT else ThemeThumbs.nowKey(theme.key)
    val picture by produceState(ThemeThumbs.cached(key), key) {
        // (read again for the new key: the state outlives a change of it, and a mix just dealt kept the
        // picture of the one before, run 947)
        value = ThemeThumbs.cached(key) ?: withContext(Dispatchers.IO) { ThemeThumbs.load(context, key, theme.style, look) }
    }
    // (until its picture is read the card has the theme's own light, never an empty dark card: round 66)
    val there = picture
    if (there == null) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(groundOf(theme.style, look))))
    else Image(there, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    // Sakura's own petals on its card, sinking through the light as on Home (round t3: its still
    // read as Golden Dusk's violet-pink)
    if (look == "sakura") SakuraPetals()
}

/** The sky and the ground of a theme, two colours of its own picture. */
private fun groundOf(style: HomeStyle, light: String?): List<Color> = when {
    style == HomeStyle.Neon -> listOf(Color(0xFF3A1450), Color(0xFF0B0A20))
    style != HomeStyle.DeepBlue -> listOf(androidx.compose.ui.graphics.lerp(style.look.accent, Color(0xFF0A1424), 0.62f), Color(0xFF0A1424))
    light == "dawn" || light == "dusk" || light == "sunset" || light == "golden" -> listOf(Color(0xFF7A4A50), Color(0xFF15182C))
    light == "sakura" -> listOf(Color(0xFF8A5C78), Color(0xFF1C1830))
    light == "night" || light == "midnight" -> listOf(Color(0xFF12264A), Color(0xFF050B1C))
    else -> listOf(Color(0xFF1C5C88), Color(0xFF071C38))
}

/** The day's own line low over the card that follows the sun: the sun's way over the horizon, and where it is on it now. */
@Composable
private fun SunLine() {
    val now = remember { DeepBlueTide.clock() }
    val cal = remember { java.util.Calendar.getInstance().apply { timeInMillis = now } }
    val (rise, set) = remember { DeepBlueTide.sunTimes(cal.get(java.util.Calendar.DAY_OF_YEAR), cal.timeZone.getOffset(now) / 3_600_000.0) }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(0.52f to Color.Transparent, 1f to Color(0xA6040914)))
        val u = size.height / 100f
        val left = 10f * u; val right = size.width - 10f * u; val sea = 84f * u; val high = 17f * u
        fun x(h: Float) = left + h / 24f * (right - left)
        val noon = ((rise + set) / 2).toFloat(); val half = ((set - rise) / 2).toFloat()
        // (over the horizon by day, a shallower dip under it by night)
        fun y(h: Float): Float {
            val d = kotlin.math.abs(h - noon).let { if (it > 12f) 24f - it else it }
            return if (d <= half) sea - high * kotlin.math.cos(Math.PI.toFloat() / 2f * d / half)
            else sea + 7f * u * kotlin.math.sin(Math.PI.toFloat() * (d - half) / (12f - half).coerceAtLeast(1f) / 2f)
        }
        drawLine(Color.White.copy(alpha = 0.28f), Offset(left, sea), Offset(right, sea), 0.9f * u)
        val path = androidx.compose.ui.graphics.Path()
        for (i in 0..72) (i / 3f).let { h -> if (i == 0) path.moveTo(x(h), y(h)) else path.lineTo(x(h), y(h)) }
        drawPath(path, Color.White.copy(alpha = 0.7f), style = Stroke(1.5f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY) + cal.get(java.util.Calendar.MINUTE) / 60f
        val up = h > rise && h < set
        val at = Offset(x(h), y(h))
        val glow = if (up) Color(0xFFFFD79A) else Color(0xFFBFD4FF)
        drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.75f), Color.Transparent), at, 11f * u), 11f * u, at)
        drawCircle(if (up) Color(0xFFFFEBC8) else Color(0xFFEAF1FF), 4.2f * u, at)
    }
}

/** A scatter of cherry petals over a card, fixed in place (a card at rest holds still). */
@Composable
private fun SakuraPetals() {
    Canvas(Modifier.fillMaxSize()) {
        val rnd = java.util.Random(23)
        val u = size.minDimension / 100f
        repeat(18) {
            val x = rnd.nextFloat() * size.width
            val y = rnd.nextFloat() * size.height
            val r = (1.6f + rnd.nextFloat() * 2.2f) * u
            val turn = rnd.nextFloat() * 180f
            val pink = if (rnd.nextBoolean()) Color(0xFFFFC4DA) else Color(0xFFFFE3EE)
            rotate(turn, Offset(x, y)) {
                drawOval(pink.copy(alpha = 0.55f + rnd.nextFloat() * 0.35f), topLeft = Offset(x - r, y - r * 0.6f), size = Size(r * 2f, r * 1.2f))
            }
        }
    }
}

/** The neon skyline drawn small, for the screensaver that draws it live. */
@Composable
private fun NeonThumb() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0D0721), Color(0xFF2A0F4F), Color(0xFF4A1050))))
        val horizon = size.height * 0.74f
        drawRect(
            Brush.radialGradient(listOf(NeonPalette.Magenta.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.5f, horizon), radius = size.width * 0.55f)
        )
        // Towers of a few heights, a lit window here and there
        val rnd = java.util.Random(7)
        var x = 0f
        while (x < size.width) {
            val w = size.width * (0.045f + rnd.nextFloat() * 0.07f)
            val h = size.height * (0.16f + rnd.nextFloat() * 0.42f)
            drawRect(Color(0xFF0B0518), topLeft = Offset(x, horizon - h), size = Size(w, h + size.height - horizon))
            repeat(3) {
                if (rnd.nextFloat() < 0.7f) {
                    val c = if (rnd.nextBoolean()) NeonPalette.Cyan else NeonPalette.Magenta
                    drawRect(c.copy(alpha = 0.85f), topLeft = Offset(x + w * (0.2f + rnd.nextFloat() * 0.5f), horizon - h * (0.2f + rnd.nextFloat() * 0.7f)), size = Size(w * 0.14f, size.height * 0.012f))
                }
            }
            x += w + size.width * 0.006f
        }
        // The street's wet floor under it
        drawRect(Brush.verticalGradient(listOf(NeonPalette.Magenta.copy(alpha = 0.25f), Color(0xFF07030F)), startY = horizon, endY = size.height), topLeft = Offset(0f, horizon), size = Size(size.width, size.height - horizon))
        drawRect(NeonPalette.Cyan.copy(alpha = 0.8f), topLeft = Offset(0f, horizon - 0.5f), size = Size(size.width, 1.2f))
    }
}

/** The picker's pictures read ahead, off the main thread, so its cards open with them (OS Home calls it once, a while after it shows). */
internal fun warmThemeThumbs(context: Context) {
    OsThemes.forEach { theme ->
        val look = when {
            theme.style != HomeStyle.DeepBlue -> null
            theme.light.isNullOrEmpty() -> DeepBlueTide.turn().from
            else -> theme.light
        }
        // (under the key the card asks for: Deep Blue's was read ahead under another, and its card stood empty)
        ThemeThumbs.load(context, ThemeThumbs.nowKey(theme.key), theme.style, if (theme.style == HomeStyle.DeepBlue && theme.light.isNullOrEmpty()) DeepBlueTide.turn(look = DeepBlueTide.test).nearest else look)
        if (theme.style == HomeStyle.Neon) ThemeThumbs.load(context, theme.key + ThemeThumbs.LIT, theme.style, look)
    }
}

/** Small copies of the themes' pictures, read once and kept while the app runs (about 30 KB each). */
private object ThemeThumbs {
    /** The neon city as the first app in focus lights it. */
    const val LIT = ":lit"
    private val pictures = HashMap<String, ImageBitmap>()

    // (small pictures for the theme picker: let go when the box runs low, made again when shown)
    init { com.lumera.app.os.OsMemory.onLow { synchronized(this) { pictures.clear() } } }

    @Synchronized
    fun cached(key: String): ImageBitmap? = pictures[key]

    /** [key] with the light of this hour (never of the look being tried, critic t13), for the sea that follows the sun: its picture was kept from the hour it was first read (round 64). */
    fun nowKey(key: String): String = if (key == "deepblue") "$key:now:${DeepBlueTide.turn(look = DeepBlueTide.test).nearest}" else key

    /** A picture of one's own, from its [path]. */
    fun file(key: String, path: String): ImageBitmap? {
        val image = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth) })
        }.getOrNull()?.asImageBitmap()?.also { it.prepareToDraw() } ?: return null
        synchronized(this) { pictures[key] = image }
        return image
    }

    fun load(context: Context, key: String, style: HomeStyle, look: String?): ImageBitmap? {
        cached(key)?.let { return it }
        val image = read(context, key, style, look, 400) ?: return null
        synchronized(this) { pictures[key] = image }
        return image
    }

    fun wideFile(path: String): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, WIDE) })
    }.getOrNull()?.asImageBitmap()?.also { it.prepareToDraw() }

    /** The picture read from the box itself, at least [least] px wide where it has them. */
    fun read(context: Context, key: String, style: HomeStyle, look: String?, least: Int): ImageBitmap? {
        val bitmap = runCatching {
            if (look != null && look != "day") {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.assets.open("tide/still_$look.webp").use { BitmapFactory.decodeStream(it, null, bounds) }
                val options = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, least) }
                context.assets.open("tide/still_$look.webp").use { BitmapFactory.decodeStream(it, null, options) }
            } else {
                val id = when {
                    style != HomeStyle.Neon -> style.backdrop
                    key.endsWith(LIT) -> com.lumera.app.projectivy.NeonWallpaper.CRIMSON.drawable
                    else -> com.lumera.app.projectivy.NeonWallpaper.TOKYO.drawable
                } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeResource(context.resources, id, bounds)
                BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, least) })
            }
        }.getOrNull() ?: return null
        return bitmap.asImageBitmap().also { it.prepareToDraw() }
    }

    /** A power of two that brings a picture to about 400 px across (the card is 164 dp, lifted 1.1). */
    private fun sample(width: Int, least: Int = 400): Int {
        var s = 1
        while (width / (s * 2) >= least) s *= 2
        return s
    }
}

/**
 * The theme row's way along: a card that is past the right edge comes in by as few cards as
 * bring it whole into view, the row then starting with a whole card on the keyline (its group's
 * name held there over it); one left of the keyline comes back to it. The cards stand in groups,
 * so a card's edge is read from where its group stands, a card's pitch apart within it.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class CardStepSpec(
    private val row: androidx.compose.foundation.lazy.LazyListState,
    private val keyline: Float,
    private val pitch: Float,
    private val cardsIn: (Any) -> Int
) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    @Deprecated("", level = DeprecationLevel.HIDDEN)
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float>
        get() = androidx.compose.animation.core.spring(
            stiffness = com.lumera.app.ui.motion.Glide.stiffness(),
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy
        )

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val from = offset - keyline
        val room = containerSize - 2f * keyline
        if (from < -1f) return from
        if (from + size <= room + 1f) return 0f
        // The nearest card edge at or past what would just bring the card in (the card's own edge
        // at the latest); an item's offset is counted from the keyline
        val need = from + size - room
        var best = from
        for (item in row.layoutInfo.visibleItemsInfo) {
            for (i in 0 until cardsIn(item.key)) {
                val x = item.offset + i * pitch
                if (x >= need - 0.5f && x < best) best = x
            }
        }
        return best
    }
}
