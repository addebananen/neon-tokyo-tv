package com.lumera.app.launcher

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.launcher.glass.NeonGlass
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: a photo of one's own behind Home has its evening, as Deep Blue has. As the sun goes
 * down where the box stands it warms, its shadows turning blue; after sunset it rests a little lower,
 * and late at night lower still, so a bright beach never lights up a dark room. The photo itself is
 * never touched: the light is laid on it as it is drawn. The film wallpapers rest with it too, a
 * little less. A switch in Settings › Look & feel keeps them all as they were taken.
 */
internal object PhotoEvening {
    private const val PREFS = "neon_os_photo_evening"

    /** What lies on the photo now: [gold], a low sun's light, and [night], how far into the night (each 0 to 1). */
    class Light(val gold: Float, val night: Float) {
        val none: Boolean get() = gold < 0.004f && night < 0.004f
    }
    private val Day = Light(0f, 0f)

    var on by mutableStateOf(true)
        private set
    var light by mutableStateOf(Day)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        on = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
        light = now()
    }

    fun set(context: Context, value: Boolean) {
        load(context)
        on = value
        light = now()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", value).apply()
        android.util.Log.i("PhotoEvening", if (value) "on" else "off")
    }

    private fun step(a: Double, b: Double, x: Double): Double = ((x - a) / (b - a)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    /**
     * The light at [hour] of a day whose sun rises at [rise] and sets at [set]: gold from an hour and
     * a half before sunset, at its warmest as the sun goes, gone an hour after; half the night's once
     * it is dark, all of it from eleven; and the same the other way, paler, as the sun comes up.
     */
    internal fun at(hour: Double, rise: Double, set: Double): Light {
        val evening = step(set - 1.5, set - 0.15, hour) * (1 - step(set + 0.15, set + 1.0, hour))
        val morning = step(rise - 0.6, rise + 0.1, hour) * (1 - step(rise + 0.3, rise + 1.5, hour)) * 0.6
        // (the hours after midnight are the evening's before them)
        val dark = maxOf(step(set, set + 1.3, hour), 1 - step(rise - 1.0, rise + 0.2, hour))
        val late = maxOf(step(21.5, 23.0, hour), 1 - step(5.0, 6.5, hour))
        return Light(maxOf(evening, morning).toFloat(), (dark * (0.5 + 0.5 * late)).toFloat())
    }

    /** An evening shown before its hour ("See the evening come"), in place of the sky's own. */
    private var shown by mutableStateOf<Light?>(null)

    /** The day over the photo at once, or its evening: the sun going down in it, then the first of the night. */
    suspend fun play(evening: Boolean) {
        if (!on) return
        if (!evening) { shown = Day; return }
        val n = if (com.lumera.app.os.OsAccess.still) 1 else 44
        for (i in 1..n) {
            val t = i / n.toFloat()
            shown = Light(gold = (step(0.0, 0.5, t.toDouble()) * (1 - 0.6 * step(0.6, 1.0, t.toDouble()))).toFloat() * 0.95f, night = (step(0.45, 1.0, t.toDouble()) * 0.62).toFloat())
            delay(80)
        }
    }

    fun played() { shown = null }

    private fun now(): Light {
        shown?.let { return it }
        if (!on) return Day
        val ms = DeepBlueTide.clock()
        val cal = Calendar.getInstance().apply { timeInMillis = ms }
        // (the CI's own hour and day, "21.5@172")
        val asked = if (DeepBlueTide.passing) emptyList() else DeepBlueTide.test.split('@')
        val hour = asked.firstOrNull()?.toDoubleOrNull() ?: (cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0)
        val day = asked.getOrNull(1)?.toIntOrNull() ?: cal.get(Calendar.DAY_OF_YEAR)
        val (rise, set) = DeepBlueTide.sunTimes(day, cal.timeZone.getOffset(ms) / 3_600_000.0)
        return at(hour, rise, set)
    }

    /** A wallpaper that is a film of its own light rests with the evening too, but keeps more of it: it was dark already. */
    const val FILM = 0.62f

    /** Keeps [light] with the hour while Home is in sight, and tells the glass. */
    @Composable
    fun Follow(context: Context, /** How much of the evening what Home shows takes: a photo all of it, a film [FILM], the sea none (it has its own). */ much: Float) {
        val life = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(much, on) {
            load(context.applicationContext)
            if (much <= 0f) { NeonGlass.evening(0f, 0f); return@LaunchedEffect }
            fun turn() {
                val next = now().let { Light(it.gold * much, it.night * much) }
                if (kotlin.math.abs(next.gold - light.gold) >= 0.004f || kotlin.math.abs(next.night - light.night) >= 0.004f || next.none != light.none) light = next
                NeonGlass.evening(light.gold, light.night)
            }
            turn()
            android.util.Log.i("PhotoEvening", "gold ${"%.2f".format(light.gold)} night ${"%.2f".format(light.night)}")
            launch { snapshotFlow { DeepBlueTide.passed.longValue to shown }.collect { turn() } }
            // (minutes for a step one can see: nothing runs behind an app)
            life.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { turn(); delay(if (DeepBlueTide.test.isNotEmpty()) 1_000 else 20_000) } }
        }
    }

    /** The same light over the photo where Compose draws it: until the glass shows it, and on a box without. */
    fun filter(): ColorFilter? {
        val l = light
        if (!com.lumera.app.os.NeonOs.box || !on || l.none) return null
        fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
        val r = mix(1f, 1.05f, l.gold)
        val g = mix(1f, 0.92f, l.gold)
        val b = mix(1f, 0.74f, l.gold)
        // (each row: how much of the picture's red, green and blue the night lets into it)
        fun n(row: Int, of: Int) = mix(if (row == of) 1f else 0f, NIGHT[row * 3 + of], l.night)
        val up = l.gold * 255f
        return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            n(0, 0) * r, n(0, 1) * g, n(0, 2) * b, 0f, 0.012f * up,
            n(1, 0) * r, n(1, 1) * g, n(1, 2) * b, 0f, 0.008f * up,
            n(2, 0) * r, n(2, 1) * g, n(2, 2) * b, 0f, 0.035f * up,
            0f, 0f, 0f, 1f, 0f
        )))
    }

    /** A veil with about the night's own weight, for where the photo plays on a surface of its own (the screensaver). */
    fun veil(): Color = if (!on) Color.Transparent else Color(0xFF060D26).copy(alpha = 0.46f * light.night)

    // What the deepest night leaves of a photo. A yellow sky only dimmed goes olive and its sun
    // lavender (run 1070): green leans on blue here, so what is lit yellow goes amber as it darkens,
    // while white, blue and grass keep their hue
    private val NIGHT = floatArrayOf(
        0.56f, 0.00f, 0.00f,
        0.00f, 0.44f, 0.06f,
        0.03f, 0.04f, 0.42f
    )
}
