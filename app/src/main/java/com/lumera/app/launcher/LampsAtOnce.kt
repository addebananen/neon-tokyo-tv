package com.lumera.app.launcher

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.mutableStateMapOf
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: Home's lamps as they were asked to be, from the press on. The hub is told behind
 * it, one change at a time for each lamp: pressed or dimmed again meanwhile, only what is wanted by
 * then goes next, so a slider held to the right never ends on the change that happened to arrive
 * last. A hub that didn't take it is said, once, and the lamp shows what it is again. The list Home
 * asks for every 15 s never turns a lamp back that is on its way (the speed critic, round 25).
 */
internal class LampsAtOnce(
    private val scope: CoroutineScope,
    private val refused: (HomeLight) -> Unit,
    private val send: suspend (HomeLight, Boolean?, Float?, LightTone?) -> Boolean
) {
    constructor(scope: CoroutineScope, context: Context, refused: (HomeLight) -> Unit) : this(
        scope, refused, { light, on, brightness, tone -> HomeLights.set(context, light, on, brightness, tone) }
    )

    private class Ask(val on: Boolean?, val brightness: Float?, val tone: LightTone?)

    private val wished = mutableStateMapOf<String, HomeLight>()
    private val next = HashMap<String, Ask>()
    private val busy = HashSet<String>()
    private val sentAt = HashMap<String, Long>()

    /** The lamp as it is shown: as wished, or as the hub says ([told]). */
    fun shown(told: HomeLight): HomeLight = wished[told.key] ?: told

    fun shown(key: String): HomeLight? = wished[key]

    /** Shows [show] now and has [light]'s hub do it. Main thread. */
    fun ask(light: HomeLight, show: HomeLight, on: Boolean? = null, brightness: Float? = null, tone: LightTone? = null) {
        val key = light.key
        wished[key] = show
        // (what waits and isn't sent yet goes along: a new tone while a new brightness waits)
        val waits = next[key]
        next[key] = when {
            on == false || waits == null || waits.on == false -> Ask(on, brightness, tone)
            else -> Ask(on, brightness ?: waits.brightness, tone ?: waits.tone)
        }
        if (!busy.add(key)) return
        scope.launch {
            try {
                while (true) {
                    val ask = next.remove(key) ?: break
                    val took = send(light, ask.on, ask.brightness, ask.tone)
                    if (!took && next[key] == null) {
                        wished.remove(key)
                        refused(light)
                        return@launch
                    }
                }
            } finally {
                busy.remove(key)
            }
            val at = SystemClock.elapsedRealtime()
            sentAt[key] = at
            // (a hub whose list never says the same: its own word again after two askings)
            delay(LET_GO_MS)
            if (sentAt[key] == at && key !in busy) wished.remove(key)
        }
    }

    /** The hub's own list came: it stands for every lamp but those on their way. */
    fun told(lights: List<HomeLight>) {
        wished.toMap().forEach { (key, want) ->
            if (key in busy) return@forEach
            val real = lights.firstOrNull { it.key == key }
            // (asked for before the change and answered after it: a list as old as that is no news)
            val settling = SystemClock.elapsedRealtime() - (sentAt[key] ?: 0L) < SETTLE_MS
            if (real == null || !settling || same(real, want)) wished.remove(key)
        }
    }

    private fun same(a: HomeLight, b: HomeLight) =
        a.on == b.on && a.color == b.color && (!a.on || abs(a.brightness - b.brightness) < 0.02f)

    private companion object {
        const val SETTLE_MS = 8_000L
        const val LET_GO_MS = 32_000L
    }
}
