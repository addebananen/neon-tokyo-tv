package com.lumera.app.launcher

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Cinema lights: the lights on the Today row follow the film. Play dims them slowly, pause
 * brings them up softly so nobody trips on the way to the kitchen, and the credits (or leaving
 * the player) put them back exactly as bright as they were. Only lights that were on are
 * touched; one that was off stays off. Per profile, off unless switched on.
 */
internal object CinemaLights {
    private const val TAG = "CinemaLights"
    private const val PREFS = "cinema_lights"
    /** How bright the dimmed lights stay, of what they were. */
    private const val DIM = 0.06f
    private const val PAUSE_SHARE = 0.45f
    private const val PAUSE_MIN = 0.18f
    /** Buffering for a moment or a quick pause doesn't flick the lights. */
    private const val SETTLE_MS = 1_200L
    private const val FADE_DOWN_MS = 2_500
    private const val FADE_UP_MS = 1_500

    private enum class Phase { Off, Playing, Paused }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.lumera.app.os.OsHealth.guard("cinema lights"))
    /** One change to the lights at a time: a cancelled dim can't race the restore that follows it. */
    private val lock = Mutex()
    @Volatile private var job: Job? = null
    @Volatile private var phase = Phase.Off
    /** The lights that were on when the film started, with how bright they were. */
    @Volatile private var saved: List<HomeLight> = emptyList()

    fun available(context: Context): Boolean = HomeLights.linked(context)

    fun enabled(context: Context, profileId: Int?): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on.${profileId ?: 0}", false)

    fun setEnabled(context: Context, profileId: Int?, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on.${profileId ?: 0}", on).apply()
        if (!on) restore(context)
    }

    /** The film plays (true) or stands paused (false). */
    fun follow(context: Context, playing: Boolean) {
        val app = context.applicationContext
        val want = if (playing) Phase.Playing else Phase.Paused
        if (want == phase && job?.isActive != true) return
        job?.cancel()
        job = scope.launch {
            delay(SETTLE_MS)
            apply(app, want)
        }
    }

    /** The credits started or the player closed: the lights as they were. */
    fun restore(context: Context) {
        val app = context.applicationContext
        // A dim still on its way has to be undone too, even before it has saved anything
        val busy = job?.isActive == true
        job?.cancel()
        if (!busy && phase == Phase.Off && saved.isEmpty()) return
        job = scope.launch { withContext(NonCancellable) { apply(app, Phase.Off) } }
    }

    private suspend fun apply(context: Context, want: Phase) = lock.withLock {
        try {
            when (want) {
                Phase.Playing -> {
                    if (saved.isEmpty()) {
                        saved = HomeLights.forRow(context, HomeLights.all(context)).filter { it.on && it.reachable }
                    }
                    saved.forEach { light ->
                        currentCoroutineContext().ensureActive()
                        if (light.dimmable) HomeLights.set(context, light, brightness = (light.brightness * DIM).coerceAtLeast(0.01f), fadeMs = FADE_DOWN_MS)
                        else HomeLights.set(context, light, on = false, fadeMs = FADE_DOWN_MS)
                    }
                }
                Phase.Paused -> saved.forEach { light ->
                    currentCoroutineContext().ensureActive()
                    if (light.dimmable) HomeLights.set(context, light, brightness = maxOf(light.brightness * PAUSE_SHARE, PAUSE_MIN).coerceAtMost(light.brightness), fadeMs = FADE_UP_MS)
                    else HomeLights.set(context, light, on = true, fadeMs = FADE_UP_MS)
                }
                Phase.Off -> {
                    saved.forEach { light ->
                        if (light.dimmable) HomeLights.set(context, light, brightness = light.brightness, fadeMs = FADE_UP_MS)
                        else HomeLights.set(context, light, on = true, fadeMs = FADE_UP_MS)
                    }
                    saved = emptyList()
                }
            }
            phase = want
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Lights didn't follow", e)
        }
    }
}
