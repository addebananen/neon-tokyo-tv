package com.lumera.app.launcher

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: looks of the person's own. A mix of the theme picker's tabs (a wallpaper, glass,
 * icons, a clock, a screensaver, a wake, sounds, YouTube's and the film app's looks) kept under a
 * name from Settings › Look & feel › Save as a look, and shown first among the Looks as any other
 * whole look, to come back to after trying others. Box-wide, as the Looks are.
 */
internal object OsMyLooks {
    private const val PREFS = "neon_os_my_looks"
    /** The keys of what is worn now and of a mix just dealt, before either is kept. */
    const val WORN = "look:yours"
    const val MIX = "look:mix"
    const val MAX = 12

    /** One kept look: its key ("mine:<n>"), its name, and what it puts on, by each piece's own key. */
    class Saved(
        val key: String,
        val name: String,
        val theme: String,
        val glass: String,
        val motion: String?,
        val icons: String,
        val tint: String,
        val clock: String,
        val dream: String,
        val wake: String,
        val sound: String,
        val yt: String?,
        val film: String?
    ) {
        fun called(key: String, name: String) = Saved(key, name, theme, glass, motion, icons, tint, clock, dream, wake, sound, yt, film)
    }

    var list by mutableStateOf<List<Saved>>(emptyList())
        private set
    private var loaded = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        list = runCatching {
            val a = JSONArray(prefs(context).getString("looks", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Saved(
                    o.getString("key"), o.getString("name"), o.getString("theme"), o.getString("glass"),
                    o.optString("motion").ifEmpty { null }, o.getString("icons"), o.getString("tint"),
                    o.getString("clock"), o.getString("dream"), o.getString("wake"), o.getString("sound"),
                    o.optString("yt").ifEmpty { null }, o.optString("film").ifEmpty { null }
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun store(context: Context) {
        val a = JSONArray()
        for (s in list) a.put(
            JSONObject()
                .put("key", s.key).put("name", s.name).put("theme", s.theme).put("glass", s.glass)
                .put("motion", s.motion.orEmpty()).put("icons", s.icons).put("tint", s.tint)
                .put("clock", s.clock).put("dream", s.dream).put("wake", s.wake).put("sound", s.sound)
                .put("yt", s.yt.orEmpty()).put("film", s.film.orEmpty())
        )
        prefs(context).edit().putString("looks", a.toString()).apply()
    }

    /**
     * Keeps what [profile] wears now as a look called [name] (a look of the same name is replaced;
     * past [MAX] the oldest goes). [theme] is the wallpaper card worn now.
     */
    fun save(context: Context, name: String, profile: HomeProfile, theme: String): String = keep(context, worn(context, profile, theme), name)

    /** What [profile] wears now, piece by piece, as a look not kept yet. */
    fun worn(context: Context, profile: HomeProfile, theme: String): Saved {
        val app = context.applicationContext
        HomeMotion.load(app)
        com.lumera.app.os.OsAppLooks.load(app)
        val glass = profile.glassLook
        return Saved(
            key = WORN,
            name = "Your mix",
            theme = theme,
            glass = glass.name,
            // (a motion plays on liquid glass only)
            motion = if (glass == HomeGlass.Liquid) profile.focusMotion.name else null,
            icons = profile.icons.name,
            tint = profile.tint.name,
            clock = QuietClock.face,
            dream = com.lumera.app.dream.NeonDreamStyle.get(app),
            wake = HomeMotion.wake,
            sound = com.lumera.app.os.OsSounds.voice.name,
            yt = com.lumera.app.os.OsAppLooks.youTube.value,
            film = com.lumera.app.os.OsAppLooks.film.value.ifEmpty { com.lumera.app.os.NeonOs.baseThemeId }
        )
    }

    /** Keeps [look] (a mix dealt in the picker, or what is worn now) under [name], and says its key. */
    fun keep(context: Context, look: Saved, name: String): String {
        load(context)
        val next = (list.mapNotNull { it.key.removePrefix("mine:").toIntOrNull() }.maxOrNull() ?: 0) + 1
        val kept = look.called("mine:$next", name.trim())
        list = (list.filter { !it.name.equals(kept.name, ignoreCase = true) } + kept).takeLast(MAX)
        store(context)
        Log.i("OsMyLooks", "saved ${kept.key} ${kept.name}")
        return kept.key
    }

    /** Another name for the look [key]; one taken already gets a number after it. */
    fun rename(context: Context, key: String, name: String) {
        load(context)
        val free = freeName(name.trim(), list.filter { it.key != key }.map { it.name })
        list = list.map { if (it.key == key) it.called(key, free) else it }
        store(context)
        Log.i("OsMyLooks", "renamed $key $free")
    }

    internal fun freeName(name: String, taken: List<String>): String {
        if (taken.none { it.equals(name, ignoreCase = true) }) return name
        return generateSequence(2) { it + 1 }.map { "$name $it" }.first { n -> taken.none { it.equals(n, ignoreCase = true) } }
    }

    fun forget(context: Context, key: String) {
        load(context)
        list = list.filter { it.key != key }
        store(context)
        Log.i("OsMyLooks", "forgot $key")
    }
}

/**
 * A look dealt from the box's own parts: a wallpaper, and the glass, icons, clock, screensaver,
 * wake, sounds and the apps' looks that go with its light, so every mix hangs together, under a
 * name of its own. Never one of the last few wallpapers again.
 */
internal object OsLookMix {
    private class Tone(val icons: List<String>, val yt: List<String>, val film: List<String>, val names: List<String>, val clocks: List<String>, val sounds: List<String>, val wakes: List<String>)

    private val Quiet = listOf("classic", "centre", "dial", "stacked", "flip")
    private val tones = mapOf(
        "blue" to Tone(listOf("Own", "Ice", "Vivid"), listOf("deep_blue", "classic"), listOf("deep_blue", "glass_ice"), listOf("Blue", "Deep", "Open"), Quiet, listOf("Soft", "Light"), listOf("neon", "tide", "day")),
        "ice" to Tone(listOf("Ice", "Mono", "Night"), listOf("oled", "deep_blue"), listOf("glass_ice"), listOf("Frosted", "Cold", "Clear"), Quiet, listOf("Light", "Whisper"), listOf("tide", "day")),
        "warm" to Tone(listOf("Sunset", "Own", "Vivid"), listOf("theatre", "tokyo_red"), listOf("glass_ember"), listOf("Amber", "Golden", "Lantern"), Quiet, listOf("Warm", "Wood"), listOf("neon", "tide", "day")),
        "violet" to Tone(listOf("Synthwave", "Neon", "Vivid"), listOf("synthwave"), listOf("glass_ultraviolet", "glass_neon_night"), listOf("Violet", "Neon", "Electric"), listOf("neon", "stacked", "flip"), listOf("Light", "Soft"), listOf("neon", "crt")),
        "pink" to Tone(listOf("Sakura", "Own"), listOf("classic", "synthwave"), listOf("glass_sakura"), listOf("Rose", "Blossom", "Petal"), Quiet, listOf("Light", "Wood"), listOf("tide", "day")),
        "green" to Tone(listOf("Ice", "Own", "Night"), listOf("deep_blue", "oled"), listOf("glass_aurora"), listOf("Emerald", "Northern", "Jade"), Quiet, listOf("Soft", "Wood"), listOf("tide", "day")),
        "silver" to Tone(listOf("Mono", "Night"), listOf("oled", "classic"), listOf("glass_midnight"), listOf("Silver", "Quiet", "Pale"), Quiet, listOf("Whisper", "Soft"), listOf("tide", "off"))
    )

    /** Each wallpaper's light, and the word its mixes are named by. */
    private val lights = mapOf(
        "deepblue" to ("blue" to "Sea"), "deepblue:night" to ("violet" to "Tide"), "deepblue:dawn" to ("blue" to "Morning"),
        "deepblue:golden" to ("warm" to "Water"), "deepblue:dusk" to ("violet" to "Current"), "deepblue:winter" to ("ice" to "Drift"),
        "deepblue:sakura" to ("pink" to "Tide"), "deepblue:holiday" to ("warm" to "Christmas"), "deepblue:newyear" to ("warm" to "Midnight"),
        "deepblue:moon" to ("silver" to "Moon"), "deepblue:aurora" to ("green" to "Lights"), "icelake" to ("ice" to "Lake"),
        "falls" to ("silver" to "Falls"), "sakuratree" to ("pink" to "Garden"), "blocksunset" to ("warm" to "Block"),
        "synthwave" to ("violet" to "Drive"), "aurora" to ("green" to "Sky"), "dusk" to ("warm" to "Dusk"),
        "nature" to ("green" to "Forest"), "neon" to ("violet" to "City")
    )

    /** A mix from the wallpapers [have], none of the last ones [not]; [month] (0 to 11) and [day] keep Christmas and New Year to their time. */
    fun deal(have: List<String>, not: List<String>, month: Int, day: Int, random: kotlin.random.Random = kotlin.random.Random.Default): OsMyLooks.Saved {
        val inSeason = have.filter { k ->
            k in lights && when (k) {
                "deepblue:holiday" -> month == 11
                "deepblue:newyear" -> (month == 11 && day >= 27) || (month == 0 && day <= 2)
                else -> true
            }
        }
        val from = inSeason.filter { it !in not }.ifEmpty { inSeason }.ifEmpty { listOf("deepblue") }
        val wallpaper = from.random(random)
        val (light, noun) = lights[wallpaper] ?: ("blue" to "Sea")
        val tone = tones.getValue(light)
        val icons = tone.icons.random(random)
        val glass = listOf("Liquid", "Liquid", "Liquid", "Soft", "Frost").random(random)
        val home = com.lumera.app.dream.NeonDreamStyle.HOME
        return OsMyLooks.Saved(
            key = OsMyLooks.MIX,
            name = (when (wallpaper) {
                // (named by what one sees: the city's light is its first app's, the night sea is blue)
                "neon" -> listOf("Electric", "Crimson", "Midnight")
                "deepblue:night" -> listOf("Night", "Midnight", "Electric")
                else -> tone.names
            }).random(random) + " " + noun,
            theme = wallpaper,
            glass = glass,
            motion = if (glass == "Liquid") GlassFocus.choices.random(random).name else null,
            icons = if (icons == "Neon") "Neon" else "Original",
            tint = if (icons == "Neon") "Own" else icons,
            clock = tone.clocks.random(random),
            dream = if (light == "violet") listOf(home, com.lumera.app.dream.NeonDreamStyle.SKYLINE, com.lumera.app.dream.NeonDreamStyle.DRIVE).random(random) else home,
            wake = tone.wakes.random(random),
            sound = tone.sounds.random(random),
            yt = tone.yt.random(random),
            film = tone.film.random(random)
        )
    }
}
