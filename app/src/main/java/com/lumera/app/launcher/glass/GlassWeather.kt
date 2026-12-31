package com.lumera.app.launcher.glass

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.launcher.HomeWeather
import com.lumera.app.launcher.WeatherKind

/**
 * The weather outside, on the glass: while it rains over the town the box is in, drops gather on
 * the tile in focus as the focus rests there, and the next press wipes them off the way it went;
 * while it snows, frost grows in from the tile's corners. Never on the tiles around it, never over
 * an icon or a word (they stand in front of the glass), and nothing at all in other weather.
 */
internal object GlassWeather {
    private const val PREFS = "neon_os_glass_weather"
    private const val ON = "on"
    /** How long the focus rests before all of it has come. */
    const val COMES_MS = 14_000L
    private const val WAITS_MS = 1_200L

    var on by mutableStateOf(true)
        private set
    private var loaded = false

    /** 0 nothing, 1 rain, 2 frost: read by the renderer on its own thread. */
    @Volatile var kind = 0
        private set

    /** The CI's own weather ("rain", "snow", "off" for the real one). */
    @Volatile private var test: String? = null

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        on = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ON, true)
    }

    fun set(context: Context, value: Boolean) {
        loaded = true
        on = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ON, value).apply()
        look(context)
    }

    fun test(context: Context, what: String?) {
        test = what?.takeIf { it != "off" }
        look(context)
    }

    /** Looks at the weather Home last read (three hours old at most). */
    fun look(context: Context) {
        load(context)
        val now = System.currentTimeMillis()
        val out = when {
            !on -> null
            test == "rain" -> WeatherKind.Rain
            test == "snow" -> WeatherKind.Snow
            else -> runCatching { HomeWeather.last(context) }.getOrNull()?.takeIf { now - it.at in 0..3 * 3_600_000L }?.kind
        }
        val next = kindOf(out)
        if (next != kind) android.util.Log.i("GlassWeather", "on the glass: ${listOf("nothing", "rain", "frost")[next]}")
        if (next != kind) { kind = next; NeonGlass.changed() }
    }

    internal fun kindOf(out: WeatherKind?): Int = when (out) {
        WeatherKind.Rain, WeatherKind.Drizzle, WeatherKind.Storm -> 1
        WeatherKind.Snow -> 2
        else -> 0
    }

    /** How much of it has come (0..1) when the focus has rested [ms]: nothing for a tile run past. */
    fun grown(ms: Long): Float {
        val t = ((ms - WAITS_MS).toFloat() / (COMES_MS - WAITS_MS)).coerceIn(0f, 1f)
        return 1f - (1f - t) * (1f - t)
    }
}
