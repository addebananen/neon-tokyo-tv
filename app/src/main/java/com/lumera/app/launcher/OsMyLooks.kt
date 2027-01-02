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
    /** The card of the mix itself, beside the one that deals the next. */
    const val DEALT = "look:dealt"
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
        val film: String?,
        /** A picture of one's own behind Home in place of [theme]: its file, and which of the album's it is. */
        val photo: String? = null,
        val album: String? = null,
        /** The file Home wore as the look was kept, before the look had a copy of its own. */
        val from: String? = null
    ) {
        fun called(key: String, name: String, photo: String? = this.photo, from: String? = this.from) =
            Saved(key, name, theme, glass, motion, icons, tint, clock, dream, wake, sound, yt, film, photo, album, from)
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
                    o.optString("yt").ifEmpty { null }, o.optString("film").ifEmpty { null },
                    o.optString("photo").ifEmpty { null }, o.optString("album").ifEmpty { null }, o.optString("from").ifEmpty { null }
                )
            }
        }.getOrDefault(emptyList())
        if (list.any { it.photo != null } || java.io.File(context.filesDir, "looks").exists()) tidy(context)
    }

    private fun store(context: Context) {
        val a = JSONArray()
        for (s in list) a.put(
            JSONObject()
                .put("key", s.key).put("name", s.name).put("theme", s.theme).put("glass", s.glass)
                .put("motion", s.motion.orEmpty()).put("icons", s.icons).put("tint", s.tint)
                .put("clock", s.clock).put("dream", s.dream).put("wake", s.wake).put("sound", s.sound)
                .put("yt", s.yt.orEmpty()).put("film", s.film.orEmpty())
                .put("photo", s.photo.orEmpty()).put("album", s.album.orEmpty()).put("from", s.from.orEmpty())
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
            film = com.lumera.app.os.OsAppLooks.film.value.ifEmpty { com.lumera.app.os.NeonOs.baseThemeId },
            photo = profile.background?.takeIf { !isVideo(it) },
            album = profile.background?.takeIf { !isVideo(it) }?.let { com.lumera.app.album.AlbumWallpaper.worn(app) }
        )
    }

    /** The pictures the looks keep: theirs alone, so a look still has its own once Home wears another. */
    private fun pictures(context: Context) = java.io.File(context.filesDir, "looks").apply { mkdirs() }

    /**
     * A picture worn is kept with the look: copied behind the press (a few megabytes), the look
     * standing on the one Home wears until the copy is there.
     */
    private fun keepPicture(context: Context, look: Saved) {
        val from = look.photo ?: return
        val app = context.applicationContext
        com.lumera.app.album.AlbumWallpaper.making {
            val to = java.io.File(pictures(app), "${java.util.UUID.randomUUID()}.jpg")
            val part = java.io.File(to.path + ".part")
            if (!runCatching { java.io.File(from).copyTo(part, overwrite = true); part.renameTo(to) }.getOrDefault(false)) { part.delete(); return@making }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (list.none { it.key == look.key }) { to.delete(); return@post }
                list = list.map { if (it.key == look.key) it.called(it.key, it.name, photo = to.path, from = from) else it }
                store(app)
                Log.i("OsMyLooks", "${look.key} keeps its picture (${to.length() / 1024} kB)")
            }
        }
    }

    /** Pictures no look has any more go, but one Home still wears. */
    private fun tidy(context: Context) {
        val app = context.applicationContext
        val worn = HomeProfiles.get(app).profiles.value.mapNotNull { it.background }
        val kept = (list.mapNotNull { it.photo } + worn + OsPhotoLooks.files(app)).toSet()
        com.lumera.app.album.AlbumWallpaper.making {
            pictures(app).listFiles()?.filter { f -> kept.none { f.path.startsWith(it) } && System.currentTimeMillis() - f.lastModified() > 60_000L }?.forEach { it.delete() }
        }
    }

    /** Keeps [look] (a mix dealt in the picker, or what is worn now) under [name], and says its key. */
    fun keep(context: Context, look: Saved, name: String): String {
        load(context)
        val next = (list.mapNotNull { it.key.removePrefix("mine:").toIntOrNull() }.maxOrNull() ?: 0) + 1
        val kept = look.called("mine:$next", name.trim())
        list = (list.filter { !it.name.equals(kept.name, ignoreCase = true) } + kept).takeLast(MAX)
        store(context)
        keepPicture(context, kept)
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
        tidy(context)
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

    /** One of the words a look of [light] is named by. */
    fun word(light: String, random: kotlin.random.Random): String = (tones[light] ?: tones.getValue("blue")).names.random(random)

    /**
     * A look round a photo of one's own in [light]: the picture [photo] (the album's [album]) behind
     * Home, and everything else of the tone that goes with it. [resting]: the album is its
     * screensaver, else the photo alone. The same [random] gives the same look.
     */
    fun round(light: String, name: String, photo: String, album: String, resting: Boolean, random: kotlin.random.Random, /** Taken in the warm half of the year: no frost on its films (June wore snowflakes, whole-OS round 70). */ mild: Boolean = false): OsMyLooks.Saved {
        val tone = tones[light] ?: tones.getValue("blue")
        // (never neon signs or the icons as drawn: the photo's own colour is to be seen in them)
        val icons = tone.icons.filter { it != "Neon" && it != "Own" }.random(random)
        val glass = listOf("Liquid", "Liquid", "Soft", "Frost").random(random)
        return OsMyLooks.Saved(
            key = OsPhotoLooks.KEY + album, name = name,
            // (what lies under it should the photo go)
            theme = lights.entries.firstOrNull { it.value.first == light && it.key !in setOf("deepblue:holiday", "deepblue:newyear") }?.key ?: "neon",
            glass = glass,
            motion = if (glass == "Liquid") GlassFocus.choices.random(random).name else null,
            icons = "Original", tint = icons, clock = tone.clocks.random(random),
            dream = if (resting) com.lumera.app.dream.NeonDreamStyle.ALBUM else com.lumera.app.dream.NeonDreamStyle.HOME,
            wake = tone.wakes.random(random), sound = tone.sounds.random(random),
            // (the apps' nearest to its light, never another of them: a golden beach had a crimson YouTube, critic t14)
            yt = tone.yt.first(), film = if (mild && light == "ice") "deep_blue" else tone.film.first(),
            photo = photo, album = album
        )
    }

    private val Quiet = listOf("classic", "centre", "dial", "stacked", "flip")
    private val tones = mapOf(
        "blue" to Tone(listOf("Own", "Ice", "Vivid"), listOf("deep_blue", "classic"), listOf("deep_blue", "glass_ice"), listOf("Blue", "Deep", "Open"), Quiet, listOf("Soft", "Light"), listOf("neon", "tide", "day")),
        "ice" to Tone(listOf("Ice", "Mono", "Night"), listOf("oled", "deep_blue"), listOf("glass_ice"), listOf("Frosted", "Cold", "Clear"), Quiet, listOf("Light", "Whisper"), listOf("tide", "day")),
        "warm" to Tone(listOf("Sunset", "Own", "Vivid"), listOf("theatre", "tokyo_red"), listOf("glass_ember"), listOf("Amber", "Golden", "Lantern"), Quiet, listOf("Warm", "Wood"), listOf("neon", "tide", "day")),
        "violet" to Tone(listOf("Synthwave", "Neon", "Vivid"), listOf("synthwave"), listOf("glass_ultraviolet", "glass_neon_night"), listOf("Violet", "Neon", "Electric"), listOf("neon", "stacked", "flip"), listOf("Light", "Soft"), listOf("neon", "crt")),
        "magenta" to Tone(listOf("Synthwave", "Vivid"), listOf("synthwave"), listOf("glass_ultraviolet", "glass_neon_night"), listOf("Magenta", "Neon", "Electric"), listOf("neon", "stacked", "flip"), listOf("Light", "Soft"), listOf("neon", "day")),
        "red" to Tone(listOf("Sunset", "Vivid"), listOf("tokyo_red", "theatre"), listOf("glass_ember", "glass_neon_night"), listOf("Crimson", "Ruby", "Scarlet"), Quiet, listOf("Warm", "Wood"), listOf("neon", "day")),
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

    /**
     * [of] again with its wallpaper kept and all the rest dealt anew ([wallpaper]), or the other
     * way round: the rest kept, on another wallpaper. Never the same mix again.
     */
    fun again(of: OsMyLooks.Saved, wallpaper: Boolean, have: List<String>, not: List<String>, month: Int, day: Int, random: kotlin.random.Random = kotlin.random.Random.Default): OsMyLooks.Saved {
        if (wallpaper) {
            fun parts(s: OsMyLooks.Saved) = listOf(s.glass, s.motion, s.icons, s.tint, s.clock, s.dream, s.wake, s.sound, s.yt, s.film)
            var next = of
            for (i in 0 until 12) {
                next = deal(listOf(of.theme), emptyList(), month, day, random)
                // (told apart at a glance: other icons or another glass, not the wake alone)
                if (parts(next) != parts(of) && (next.tint != of.tint || next.icons != of.icons || next.glass != of.glass)) break
            }
            return next
        }
        // (of the same light if there is one: the parts were chosen to go with it)
        val light = lights[of.theme]?.first
        val near = have.filter { it != of.theme && lights[it]?.first == light && it !in not }
        val other = deal(near.ifEmpty { have.filter { it != of.theme } }, not, month, day, random)
        return OsMyLooks.Saved(other.key, other.name, other.theme, of.glass, of.motion, of.icons, of.tint, of.clock, of.dream, of.wake, of.sound, of.yt, of.film)
    }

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
