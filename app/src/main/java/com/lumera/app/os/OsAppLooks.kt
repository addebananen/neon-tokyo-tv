package com.lumera.app.os

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * The looks of the OS's own apps, for the whole box (Neon Tokyo OS only):
 * - [film]: the film app's colours, a theme id of [com.lumera.app.ui.theme.DefaultThemes]. Empty
 *   means each profile wears its own, as before; once a look is chosen in Home's theme picker every
 *   profile wears it, and choosing one in the film app's own settings then changes it for all.
 * - [youTube]: YouTube's colours, a key of [com.lumera.app.youtube.ui.YtLooks].
 * Either may be [FOLLOW_DAY]: then the look turns with the day ([filmNow], [youTubeNow]).
 *
 * Each app reads them as it starts and whenever it comes back to the screen, so a look chosen on
 * Home is on the app the next time it shows. Both are snapshot state: what draws with them follows.
 */
object OsAppLooks {
    private const val PREFS = "neon_os_app_looks"

    /**
     * A look that follows the day as Home's sea does (by the real sunrise and sunset, the season
     * and the nights of the year's own): a different one at dawn, by day, at golden hour, at dusk
     * and at night. For either app.
     */
    const val FOLLOW_DAY = "follow_day"

    val film = mutableStateOf("")
    val youTube = mutableStateOf("deep_blue")

    /** Bumped when the day turns to a look of another colour, so what follows the day is redrawn. */
    private val turned = mutableIntStateOf(0)
    @Volatile private var dayFilm = "deep_blue"
    @Volatile private var dayYouTube = "deep_blue"

    private var prefs: SharedPreferences? = null
    private var app: Context? = null

    fun load(context: Context) {
        if (!NeonOs.active) return
        app = context.applicationContext
        val p = prefs ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
        film.value = p.getString("film", "") ?: ""
        youTube.value = p.getString("youtube", "deep_blue") ?: "deep_blue"
        follow()
    }

    /** The film app's look now: the one chosen, or the day's own when it follows the day (empty = each profile's). */
    fun filmNow(): String = film.value.let { if (it == FOLLOW_DAY) { turned.intValue; dayFilm } else it }

    /** YouTube's look now: the one chosen, or the day's own when it follows the day. */
    fun youTubeNow(): String = youTube.value.let { if (it == FOLLOW_DAY) { turned.intValue; dayYouTube } else it }

    /** Where the day is, as Home's sea has it: night, predawn, dawn, day, winter, sakura, golden, dusk, or a night of the year's own. */
    fun dayPhase(context: Context, millis: Long = System.currentTimeMillis()): String = runCatching {
        com.lumera.app.launcher.glass.DeepBlueTide.load(context)
        val t = com.lumera.app.launcher.glass.DeepBlueTide.turn(millis)
        if (t.f < 0.5) t.from else t.to
    }.getOrDefault("night")

    /** The film app's look for a moment of the day: pink dawns, ice by winter, amber at golden hour, violet dusks, the sea's blue at night. */
    fun filmFor(phase: String): String = when (phase) {
        "dawn", "sakura" -> "glass_sakura"
        "winter", "moon" -> "glass_ice"
        "golden", "holiday" -> "glass_ember"
        "dusk", "newyear" -> "glass_ultraviolet"
        "aurora" -> "glass_aurora"
        "predawn" -> "glass_midnight"
        else -> "deep_blue"
    }

    /** YouTube's look for a moment of the day: its own by day, warm at golden hour, neon at dusk, deep blue at night. */
    fun youTubeFor(phase: String): String = when (phase) {
        "dawn", "day", "winter", "sakura" -> "classic"
        "golden" -> "theatre"
        "dusk", "newyear" -> "synthwave"
        "holiday" -> "tokyo_red"
        "predawn" -> "oled"
        else -> "deep_blue"
    }

    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private var ticking = false

    /** While either app follows the day, the day's looks are looked up again every five minutes. */
    private fun follow() {
        val context = app ?: return
        if (film.value != FOLLOW_DAY && youTube.value != FOLLOW_DAY) return
        val phase = dayPhase(context)
        val f = filmFor(phase)
        val y = youTubeFor(phase)
        if (f != dayFilm || y != dayYouTube) {
            dayFilm = f
            dayYouTube = y
            turned.intValue++
        }
        if (!ticking) {
            ticking = true
            ticker.postDelayed(object : Runnable {
                override fun run() {
                    if (film.value != FOLLOW_DAY && youTube.value != FOLLOW_DAY) { ticking = false; return }
                    follow()
                    ticker.postDelayed(this, 5 * 60_000L)
                }
            }, 5 * 60_000L)
        }
    }

    fun chooseFilm(context: Context, id: String) {
        if (!NeonOs.active) return
        load(context)
        film.value = id
        prefs?.edit()?.putString("film", id)?.apply()
        follow()
    }

    /** The film app's own theme settings: in step with the box once a box-wide look is in use. */
    fun filmChosenInApp(id: String) {
        if (!NeonOs.active || film.value.isEmpty()) return
        film.value = id
        prefs?.edit()?.putString("film", id)?.apply()
    }

    fun chooseYouTube(context: Context, key: String) {
        if (!NeonOs.active) return
        load(context)
        youTube.value = key
        prefs?.edit()?.putString("youtube", key)?.apply()
        follow()
    }
}
