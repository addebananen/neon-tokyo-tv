package com.lumera.app.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.lumera.app.dream.NeonDreamStyle
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAppLooks
import com.lumera.app.os.OsSounds
import org.json.JSONObject

/**
 * Neon Tokyo OS: what each person's Home is beside its picture and its glass: how it moves, what plays
 * when the box rests, the clock, the sounds, the wake, the apps on it, and the apps' looks. All of these are kept
 * once for the box, each by its own part, so one person's choice was everybody's (Adrian, 1 Jan: a
 * new profile is to feel like their own). As the person changes, what stands is put away under who
 * leaves, and what was theirs comes back for who sits down. Somebody with nothing of their own yet
 * starts with what stands.
 */
internal object ProfileOwn {
    private const val PREFS = "neon_os_own"
    private val main by lazy { Handler(Looper.getMainLooper()) }

    // (the sea's light is kept once for the box: whose Home it is that one sees, and the others' own)
    private val lights = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var here: String? = null

    /** As the profiles are first read, with who is [here]. */
    fun begin(context: Context, here: String?) {
        if (!NeonOs.active) return
        this.here = here
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.forEach { (id, v) ->
                (v as? String)?.let { JSONObject(it) }?.takeIf { it.has("light") }?.let { lights[id] = it.optString("light") }
            }
        }
    }

    /** The light Deep Blue has on [profile]'s Home: what stands for who is here, their own for anybody else. */
    fun light(profile: HomeProfile): String =
        (if (here == null || profile.id == here) null else lights[profile.id]) ?: com.lumera.app.launcher.glass.DeepBlueTide.hold

    /** The box went from [from] to [to]: always in the order it happened, on the main thread. */
    fun switched(context: Context, from: String?, to: String) {
        if (!NeonOs.active || from == null || from == to) return
        val app = context.applicationContext
        lights[from] = com.lumera.app.launcher.glass.DeepBlueTide.hold
        here = to
        main.post {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            runCatching {
                val kept = prefs.edit().putString(from, now(app).toString())
                val theirs = prefs.getString(to, null)?.let { JSONObject(it) }
                kept.apply()
                if (theirs != null) wear(app, theirs)
                Log.i("ProfileOwn", if (theirs != null) "their own again" else "nothing of their own yet")
            }.onFailure { Log.w("ProfileOwn", "left as it was", it) }
        }
    }

    /** Nothing is kept of somebody who is gone. */
    fun forget(context: Context, id: String) {
        if (!NeonOs.active) return
        val app = context.applicationContext
        lights.remove(id)
        main.post { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(id).apply() }
    }

    private fun now(app: Context): JSONObject {
        HomeMotion.load(app)
        QuietClock.load(app)
        OsAppLooks.load(app)
        return JSONObject()
            .put("lean", HomeMotion.lean.key).put("pop", HomeMotion.pop.key).put("icons", HomeMotion.icons.key)
            .put("wake", HomeMotion.wake)
            .put("dream", NeonDreamStyle.get(app)).put("clock", QuietClock.face)
            .put("sound", OsSounds.voice.key)
            .put("apps", HomeRowKept.keys(app).joinToString("\n"))
            .put("youtube", OsAppLooks.youTube.value).put("film", OsAppLooks.film.value)
            .put("light", com.lumera.app.launcher.glass.DeepBlueTide.hold)
            .put("dayNight", OsDayNight.on(app))
    }

    private fun wear(app: Context, o: JSONObject) {
        HomeMotion.load(app)
        fun text(key: String) = if (o.has(key)) o.optString(key) else null
        HomeMotion.set(
            app,
            lean = HomeMotion.Lean.entries.firstOrNull { it.key == text("lean") } ?: HomeMotion.lean,
            pop = HomeMotion.Pop.entries.firstOrNull { it.key == text("pop") } ?: HomeMotion.pop,
            icons = HomeMotion.Icons.entries.firstOrNull { it.key == text("icons") } ?: HomeMotion.icons
        )
        text("wake")?.let { if (it != HomeMotion.wake) HomeMotion.setWake(app, it) }
        text("dream")?.let { if (it != NeonDreamStyle.get(app)) NeonDreamStyle.set(app, it) }
        text("clock")?.let { if (it != QuietClock.face) QuietClock.choose(app, it) }
        text("apps")?.let { a -> a.split('\n').filter { it.isNotEmpty() }.let { if (it != HomeRowKept.keys(app)) HomeRowKept.put(app, it) } }
        text("sound")?.let { if (it != OsSounds.voice.key) OsSounds.choose(app, OsSounds.Voice.of(it)) }
        text("youtube")?.let { if (it != OsAppLooks.youTube.value) OsAppLooks.chooseYouTube(app, it) }
        text("film")?.let { if (it != OsAppLooks.film.value) OsAppLooks.chooseFilm(app, it) }
        text("light")?.let { if (it != com.lumera.app.launcher.glass.DeepBlueTide.hold) com.lumera.app.launcher.glass.DeepBlueTide.choose(app, it) }
        if (o.has("dayNight") && o.optBoolean("dayNight") != OsDayNight.on(app)) OsDayNight.set(app, o.optBoolean("dayNight"), worn = false)
    }
}
