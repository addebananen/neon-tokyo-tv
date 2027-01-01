package com.lumera.app.ui.player.os

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Neon Tokyo OS: a film's colours, one stripe for each hundred-and-twentieth of it, taken from the
 * picture as it is watched. They slide in under the film as its credits roll, and are printed along
 * the foot of its ticket, so a shelf of tickets is a shelf of palettes (whole-OS critic round 63;
 * Adrian, 30 December: things of its own, where one does not expect them). What wasn't seen stays
 * blank paper. Kept on this box, for the profile that watched.
 */
internal object OsFilmColours {
    const val STRIPES = 120
    private const val PREFS = "os_film_colours"
    private const val KEPT = 240

    private fun key(profile: Int?, id: String) = "${profile ?: 0}|$id"

    /** Which stripe [at] of [length] falls on. */
    fun stripe(at: Long, length: Long): Int =
        if (length <= 0L) -1 else (at.coerceIn(0L, length) * STRIPES / length).toInt().coerceAtMost(STRIPES - 1)

    /** The colours as text, four letters each, a blank for a part not seen. */
    fun words(colours: IntArray): String = buildString(STRIPES * 4) {
        for (c in colours) if (c == 0) append("----") else {
            val r = (c shr 19) and 31; val g = (c shr 10) and 63; val b = (c shr 3) and 31
            append(((r shl 11) or (g shl 5) or b).toString(16).padStart(4, '0'))
        }
    }

    fun read(words: String?): IntArray? {
        if (words == null || words.length != STRIPES * 4) return null
        return IntArray(STRIPES) { i ->
            val v = words.substring(i * 4, i * 4 + 4).toIntOrNull(16) ?: return@IntArray 0
            val r = (v shr 11) and 31; val g = (v shr 5) and 63; val b = v and 31
            (0xFF shl 24) or ((r * 255 / 31) shl 16) or ((g * 255 / 63) shl 8) or (b * 255 / 31)
        }
    }

    fun of(context: Context, profile: Int?, id: String): IntArray? =
        read(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(profile, id), null))

    fun keep(context: Context, profile: Int?, id: String, colours: IntArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val k = key(profile, id)
        // (the oldest go once there are [KEPT]: a list of the keys in the order they came)
        val order = prefs.getString("order", null).orEmpty().split('\n').filter { it.isNotBlank() && it != k } + k
        val edit = prefs.edit().putString(k, words(colours)).putString("order", order.takeLast(KEPT).joinToString("\n"))
        order.dropLast(KEPT).forEach { edit.remove(it) }
        edit.apply()
    }

    /** Enough of it to be worth showing: a tenth of the film. */
    fun enough(colours: IntArray?): Boolean = colours != null && colours.count { it != 0 } >= STRIPES / 10

    /** Enough of what was seen up to [share] of it to draw that part in its own colours: half its stripes. */
    fun known(colours: IntArray, share: Float): Boolean {
        val upTo = (share.coerceIn(0f, 1f) * STRIPES).toInt()
        return upTo > 0 && (0 until upTo).count { colours[it] != 0 } * 2 >= upTo
    }

    /** The band is new to the viewer: its name stands by it the first [times] times. */
    fun named(context: Context, times: Int = 4): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val n = prefs.getInt("named", 0)
        if (n < times) prefs.edit().putInt("named", n + 1).apply()
        return n < times
    }

    /** Between two looks at a film [length] long: a stripe's time, a minute at most. */
    fun everyMs(length: Long): Long = (length / STRIPES).coerceIn(1_000L, 60_000L)

    /**
     * As it is shown: what was jumped over takes the colour between its neighbours, so a scrub leaves
     * no holes in the band; from where the viewer left it on, it stays blank.
     */
    fun filled(colours: IntArray): IntArray {
        val out = colours.copyOf()
        var last = -1
        for (i in out.indices) if (colours[i] != 0) {
            if (last < i - 1) for (k in last + 1 until i) {
                val from = if (last < 0) colours[i] else colours[last]
                val t = if (last < 0) 1f else (k - last) / (i - last).toFloat()
                fun mix(at: Int) = (((from shr at) and 255) * (1f - t) + ((colours[i] shr at) and 255) * t).toInt()
                out[k] = (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
            }
            last = i
        }
        return out
    }

    /** One frame as one colour: what carries it, over its own middle, so a dark film stays dark. */
    fun colourOf(frame: Bitmap): Int {
        var r = 0L; var g = 0L; var b = 0L
        val n = frame.width * frame.height
        val px = IntArray(n).also { frame.getPixels(it, 0, frame.width, 0, 0, frame.width, frame.height) }
        for (p in px) { r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255 }
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsv)
        // (a mean is always greyer and darker than what one remembers of the scene)
        hsv[1] = (hsv[1] * 1.5f).coerceAtMost(0.85f)
        hsv[2] = (0.12f + hsv[2] * 1.15f).coerceAtMost(0.95f)
        val mean = android.graphics.Color.HSVToColor(hsv)
        val carries = strongest(frame)?.let { android.graphics.Color.argb((it.alpha * 255).toInt(), (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) } ?: return mean
        fun mix(at: Int) = (((mean shr at) and 255) * 6 + ((carries shr at) and 255) * 4) / 10
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /** A made-up film's colours for the CI's tickets, [upTo] of it seen: dusk, neon, night, dawn. */
    fun made(seed: Int, upTo: Float = 1f): IntArray = IntArray(STRIPES) { i ->
        if (i >= STRIPES * upTo) 0 else {
            val t = i / STRIPES.toFloat()
            val hue = ((seed * 67 + 40) % 360 + 70f * kotlin.math.sin(t * 5.1f + seed) + (if ((i * 7 + seed) % 11 < 3) 150f else 0f) + 720f) % 360f
            val v = 0.3f + 0.5f * kotlin.math.abs(kotlin.math.sin(i * 0.37f + seed)) * (0.6f + 0.4f * kotlin.math.cos(t * 9f))
            android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.35f + 0.4f * ((i * 5 + seed) % 7) / 7f, v.coerceIn(0.12f, 0.95f)))
        }
    }

    /** One texel a stripe, drawn stretched with no smoothing: a shelf of tickets is a few pictures, not a thousand boxes. */
    fun picture(colours: IntArray): ImageBitmap = Bitmap.createBitmap(filled(colours), STRIPES, 1, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * The colours of what plays as [id], kept as it is watched while [on]: a look at the picture a
 * minute. [at] is where the film is and how long; null until there is something to show.
 */
@Composable
internal fun rememberFilmColours(on: Boolean, profile: Int?, id: String, at: () -> Pair<Long, Long>): State<IntArray?> {
    val context = LocalContext.current.applicationContext
    val root = LocalView.current
    val state = remember(profile, id) { mutableStateOf<IntArray?>(null) }
    LaunchedEffect(on, profile, id) {
        if (!on) return@LaunchedEffect
        val colours = state.value ?: OsFilmColours.of(context, profile, id) ?: IntArray(OsFilmColours.STRIPES)
        val frame = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val main = Handler(Looper.getMainLooper())
        var fresh = 0
        try {
            while (true) {
                val (now, length) = at()
                val surface = if (length > 0L) findSurface(root.rootView) else null
                if (surface != null) {
                    val ok = runCatching {
                        suspendCancellableCoroutine { cont ->
                            PixelCopy.request(surface, frame, { r -> if (cont.isActive) cont.resume(r == PixelCopy.SUCCESS) }, main)
                        }
                    }.getOrDefault(false)
                    if (ok) {
                        colours[OsFilmColours.stripe(now, length)] = OsFilmColours.colourOf(frame)
                        state.value = colours.copyOf()
                        if (++fresh % 5 == 0) OsFilmColours.keep(context, profile, id, colours)
                        if (fresh % 5 == 1) com.lumera.app.ui.watchlist.OsTickets.company(context, profile, id)
                    }
                }
                delay(if (surface == null) 2_000L else OsFilmColours.everyMs(length))
            }
        } finally {
            if (fresh > 0) {
                OsFilmColours.keep(context, profile, id, colours)
                // (Home's sea has the film's light for a moment when one comes back to it)
                if (com.lumera.app.os.NeonOs.active) com.lumera.app.launcher.glass.DeepBlueTide.afterFilm(colours)
                android.util.Log.i("NeonFilm", "film's colours: ${colours.count { it != 0 }} of ${OsFilmColours.STRIPES} for $id")
            }
        }
    }
    return state
}

/** The film's colours sliding in, stripe by stripe, from under the picture above them, into one band. */
@Composable
internal fun OsFilmBand(seen: IntArray, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    val colours = remember(seen) { OsFilmColours.filled(seen) }
    val come = remember { Animatable(if (OsAccess.reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(900)
        come.animateTo(1f, tween(1_300, easing = LinearEasing))
    }
    Box(
        modifier.width(width).height(height).clip(RoundedCornerShape(3.dp)).drawBehind {
            val p = come.value
            val w = size.width / colours.size
            for (i in colours.indices) {
                // (each has a fifth of the time to itself, the last lands as the time is up)
                val k = ((p - i / colours.size.toFloat() * 0.8f) / 0.2f).coerceIn(0f, 1f)
                if (k <= 0f) continue
                val eased = 1f - (1f - k) * (1f - k) * (1f - k)
                val c = colours[i]
                drawRect(
                    if (c == 0) Color.White.copy(alpha = 0.1f) else Color(c),
                    Offset(i * w, -size.height * (1f - eased)), Size(w + 0.6f, size.height), alpha = if (c == 0) k else 0.95f
                )
            }
        }
    )
}
