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
    const val MAX = 6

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
    )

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
    fun save(context: Context, name: String, profile: HomeProfile, theme: String): String {
        load(context)
        val app = context.applicationContext
        HomeMotion.load(app)
        com.lumera.app.os.OsAppLooks.load(app)
        val glass = profile.glassLook
        val next = (list.mapNotNull { it.key.removePrefix("mine:").toIntOrNull() }.maxOrNull() ?: 0) + 1
        val kept = Saved(
            key = "mine:$next",
            name = name.trim(),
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
        list = (list.filter { !it.name.equals(kept.name, ignoreCase = true) } + kept).takeLast(MAX)
        store(app)
        Log.i("OsMyLooks", "saved ${kept.key} ${kept.name}")
        return kept.key
    }

    fun forget(context: Context, key: String) {
        load(context)
        list = list.filter { it.key != key }
        store(context)
        Log.i("OsMyLooks", "forgot $key")
    }
}
