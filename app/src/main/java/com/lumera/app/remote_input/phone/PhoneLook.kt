package com.lumera.app.remote_input.phone

import android.content.Context
import android.util.Log
import com.google.gson.JsonObject
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.launcher.homeLight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Neon Tokyo OS: the phone's page is lit by the Home that is on the TV: its wallpaper's light, or
 * one's own picture's. Read only while a phone has the page open.
 */
internal object PhoneLook {
    /** What the page is to wear (null: its own Deep Blue). */
    @Volatile
    var worn: JsonObject? = null
        private set

    private var watch: Job? = null

    /** The light of the Home on the TV as it is now (null: Deep Blue's own). Reads a picture: never on the main thread. */
    fun now(context: Context): PhoneLight.Look? = runCatching {
        homeLight(context.applicationContext, HomeProfiles.get(context.applicationContext).active())?.let { PhoneLight.of(it) }
    }.getOrNull()

    fun watch(context: Context, on: Boolean, changed: () -> Unit) {
        if (!on) { watch?.cancel(); watch = null; return }
        if (watch != null) return
        val app = context.applicationContext
        watch = CoroutineScope(Dispatchers.Default).launch {
            val homes = HomeProfiles.get(app)
            combine(homes.profiles, homes.activeId) { all, id -> all.firstOrNull { it.id == id } ?: all.firstOrNull() }
                .collectLatest { profile ->
                    val light = profile?.let { runCatching { homeLight(app, it) }.getOrNull() }
                    val look = light?.let { PhoneLight.of(it) }
                    val next = look?.let { l -> JsonObject().apply { addProperty("lit", l.lit); addProperty("other", l.other); addProperty("night", l.night); addProperty("deep", l.deep) } }
                    if (next == worn) return@collectLatest
                    worn = next
                    Log.i("PhoneRemote", "the page is lit by ${profile?.style?.key}: ${look?.lit ?: "its own blue"}")
                    changed()
                }
        }
    }
}

/** A Home's light as the page's four colours, each "r,g,b". */
internal object PhoneLight {
    data class Look(val lit: String, val other: String, val night: String, val deep: String) {
        /** The film room's page in it (watch_match.html). Its no is white there: coral beside an amber yes read as the same word. */
        fun room() = ":root { --lit: $lit; --lit2: $other; --dark: $night; --deep: $deep; --no: #f2f7ff; }"
    }

    /** [light]: 0xRRGGBB. A picture with next to no colour of its own gives a cool white, never a made-up hue. */
    fun of(light: Int): Look {
        val h = hsl(light).first
        // (how coloured it is, black to full: a picture's light always comes at a lamp's full strength)
        val hi = maxOf(light shr 16 and 255, light shr 8 and 255, light and 255); val lo = minOf(light shr 16 and 255, light shr 8 and 255, light and 255)
        val s = if (hi == 0) 0f else (hi - lo) / hi.toFloat()
        val colour = s > 0.12f
        val sat = if (colour) 0.4f + 0.55f * ((s - 0.35f) / 0.25f).coerceIn(0f, 1f) else 0.18f
        // (as bright to the eye whatever the hue: blue and red need more light than green and yellow)
        var l = 0.58f
        while (l < 0.86f && bright(rgb(h, sat, l)) < 0.40f) l += 0.01f
        // (its companion: a lamp's warm light turns towards rose, never towards green)
        val round = if (h in 15f..95f) -48f else 52f
        return Look(
            lit = say(rgb(h, sat, l)),
            other = say(rgb((h + round + 360f) % 360f, sat * 0.9f, 0.70f)),
            night = say(rgb(h, sat * 0.5f, 0.05f)),
            deep = say(rgb(h, sat * 0.45f, 0.115f))
        )
    }

    private fun say(c: Int) = "${c shr 16 and 255},${c shr 8 and 255},${c and 255}"

    /** Relative luminance, as contrast is counted. */
    fun bright(c: Int): Float {
        fun lin(v: Int): Double { val x = v / 255.0; return if (x <= 0.04045) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
        return (0.2126 * lin(c shr 16 and 255) + 0.7152 * lin(c shr 8 and 255) + 0.0722 * lin(c and 255)).toFloat()
    }

    fun hsl(c: Int): Triple<Float, Float, Float> {
        val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
        val hi = maxOf(r, g, b); val lo = minOf(r, g, b); val d = hi - lo; val l = (hi + lo) / 2f
        if (d < 0.001f) return Triple(0f, 0f, l)
        val h = 60f * when (hi) { r -> ((g - b) / d + 6f) % 6f; g -> (b - r) / d + 2f; else -> (r - g) / d + 4f }
        return Triple(h, d / (1f - abs(2f * l - 1f)), l)
    }

    fun rgb(h: Float, s: Float, l: Float): Int {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r, g, b) = when ((h / 60f).toInt() % 6) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun ch(v: Float) = ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
