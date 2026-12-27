package com.lumera.app.youtube

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * Neon Tokyo OS: whether a channel's banner is its round picture over again. An artist's channel
 * often has one press photo for both, and its page showed the same face twice, three times larger
 * behind (looks critic round 69): the page's colour alone stands there then.
 */
internal object ChannelTwin {
    /** A picture as light and dark, [w] by [h], 0 to 255. */
    class Grey(val w: Int, val h: Int, val at: IntArray)

    private const val SIDE = 48
    private const val N = 12
    private const val STEPS = 8
    /** Any two faces are a little alike; two crops of one photograph are nearly the same. */
    private const val ALIKE = 0.97

    private val known = java.util.Collections.synchronizedMap(HashMap<String, Boolean>())

    suspend fun of(context: Context, banner: String, avatar: String): Boolean {
        val key = "$banner|$avatar"
        known[key]?.let { return it }
        return withContext(Dispatchers.Default) {
            val a = grey(context, avatar) ?: return@withContext false
            val b = grey(context, banner) ?: return@withContext false
            same(a, b).also { if (known.size < 200) known[key] = it }
        }
    }

    private suspend fun grey(context: Context, url: String): Grey? {
        val r = runCatching {
            coil.Coil.imageLoader(context).execute(
                coil.request.ImageRequest.Builder(context).data(url).size(coil.size.Dimension.Undefined, coil.size.Dimension.Pixels(SIDE * 2)).allowHardware(false).build()
            )
        }.getOrNull()
        val b = ((r as? coil.request.SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return null
        if (b.width < 24 || b.height < 24) return null
        val w = (b.width.toLong() * SIDE / b.height).toInt().coerceIn(SIDE / 2, SIDE * 12)
        val small = android.graphics.Bitmap.createScaledBitmap(b, w, SIDE, true)
        val px = IntArray(w * SIDE)
        small.getPixels(px, 0, w, 0, 0, w, SIDE)
        return Grey(w, SIDE, IntArray(px.size) { i -> px[i].let { ((it shr 16 and 255) * 3 + (it shr 8 and 255) * 6 + (it and 255)) / 10 } })
    }

    private class Match(val alike: Double, val x: Int, val y: Int, val s: Int, val from: Int)

    /** Whether some part of the [avatar] is what a square of the [banner]'s height shows. */
    fun same(avatar: Grey, banner: Grey): Boolean {
        val side = minOf(avatar.w, avatar.h)
        val high = minOf(banner.h, banner.w)
        val far = (banner.w - high).coerceAtLeast(0)
        // looked over roughly first
        val from = (0..STEPS * 3).map { far * it / (STEPS * 3) }.distinct().mapNotNull { x -> square(banner, x, 0, high)?.let { x to it } }
        val rough = ArrayList<Match>()
        for (part in intArrayOf(100, 82, 66, 52, 42)) {
            val s = side * part / 100
            for (y in 0..STEPS) for (x in 0..STEPS) {
                val ax = (avatar.w - s) * x / STEPS; val ay = (avatar.h - s) * y / STEPS
                val a = square(avatar, ax, ay, s) ?: continue
                from.maxByOrNull { alike(a, it.second) }?.let { rough += Match(alike(a, it.second), ax, ay, s, it.first) }
            }
        }
        // then the likeliest of them closer, for a face a few dots to the side
        return rough.sortedByDescending { it.alike }.take(8).filter { it.alike > 0.8 }.any { m ->
            val near = (-3..3).mapNotNull { square(banner, (m.from + it).coerceIn(0, far), 0, high) }
            (-3..3).any { ds -> (-2..2).any { dy -> (-2..2).any { dx ->
                val s = (m.s + ds).coerceIn(8, side)
                square(avatar, (m.x + dx).coerceIn(0, avatar.w - s), (m.y + dy).coerceIn(0, avatar.h - s), s)?.let { a -> near.any { alike(a, it) >= ALIKE } } == true
            } } }
        }
    }

    /** The square of [s] at [x0], [y0] as [N] by [N] lights about their mean, or null where it is one flat tone. */
    private fun square(g: Grey, x0: Int, y0: Int, s: Int): DoubleArray? {
        val out = DoubleArray(N * N)
        for (j in 0 until N) for (i in 0 until N) {
            val fx = x0 + s * i / N; val tx = maxOf(fx + 1, x0 + s * (i + 1) / N).coerceAtMost(g.w)
            val fy = y0 + s * j / N; val ty = maxOf(fy + 1, y0 + s * (j + 1) / N).coerceAtMost(g.h)
            var sum = 0; var n = 0
            for (y in fy until ty) for (x in fx until tx) { sum += g.at[y * g.w + x]; n++ }
            out[j * N + i] = if (n == 0) 0.0 else sum.toDouble() / n
        }
        val mean = out.average()
        var power = 0.0
        for (k in out.indices) { out[k] -= mean; power += out[k] * out[k] }
        val len = sqrt(power)
        if (len < 12.0 * N) return null
        for (k in out.indices) out[k] /= len
        return out
    }

    private fun alike(a: DoubleArray, b: DoubleArray): Double { var s = 0.0; for (k in a.indices) s += a[k] * b[k]; return s }
}
