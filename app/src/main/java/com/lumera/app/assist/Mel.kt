package com.lumera.app.assist

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Sound as the ears take it: 128 bands every 10 ms, each band evened out over the whole sentence. 16 kHz in. */
object Mel {
    const val BANDS = 128
    private const val N = 512
    private const val HOP = 160
    private const val WIN = 400
    private val window = DoubleArray(N).also { w -> for (i in 0 until WIN) w[(N - WIN) / 2 + i] = 0.5 - 0.5 * cos(2 * PI * i / (WIN - 1)) }
    private val cosT = DoubleArray(N / 2) { cos(2 * PI * it / N) }
    private val sinT = DoubleArray(N / 2) { -sin(2 * PI * it / N) }
    private val turned = IntArray(N) { Integer.reverse(it) ushr 23 }

    private fun toMel(f: Double) = if (f < 1000) f * 3 / 200 else 15 + ln(f / 1000) / (ln(6.4) / 27)
    private fun toHz(m: Double) = if (m < 15) m * 200 / 3 else 1000 * exp((ln(6.4) / 27) * (m - 15))

    private class Band(val from: Int, val w: FloatArray)
    private val bands: Array<Band> = run {
        val top = toMel(8000.0)
        val p = DoubleArray(BANDS + 2) { toHz(top * it / (BANDS + 1)) }
        Array(BANDS) { i ->
            val a = p[i]; val b = p[i + 1]; val c = p[i + 2]
            val w = DoubleArray(N / 2 + 1) { k -> val f = k * 16000.0 / N; max(0.0, min((f - a) / (b - a), (c - f) / (c - b))) * 2 / (c - a) }
            val first = w.indexOfFirst { it > 0 }.coerceAtLeast(0); val last = w.indexOfLast { it > 0 }.coerceAtLeast(first)
            Band(first, FloatArray(last - first + 1) { w[first + it].toFloat() })
        }
    }

    fun frames(samples: Int) = 1 + samples / HOP

    /** [BANDS] rows of [frames] values, one row after the other. */
    fun of(x: FloatArray, size: Int = x.size): FloatArray {
        val t = frames(size)
        val out = FloatArray(BANDS * t)
        val re = DoubleArray(N); val im = DoubleArray(N); val power = FloatArray(N / 2 + 1)
        for (f in 0 until t) {
            val start = f * HOP - N / 2
            for (i in 0 until N) {
                val k = start + i
                val v = if (k < 0 || k >= size) 0.0 else x[k] - if (k > 0) 0.97 * x[k - 1] else 0.0
                re[turned[i]] = v * window[i]; im[turned[i]] = 0.0
            }
            var len = 2
            while (len <= N) {
                val half = len / 2; val step = N / len
                var i = 0
                while (i < N) {
                    for (j in 0 until half) {
                        val c = cosT[j * step]; val s = sinT[j * step]
                        val a = i + j; val b = a + half
                        val r = re[b] * c - im[b] * s; val m = re[b] * s + im[b] * c
                        re[b] = re[a] - r; im[b] = im[a] - m; re[a] += r; im[a] += m
                    }
                    i += len
                }
                len *= 2
            }
            for (k in power.indices) power[k] = (re[k] * re[k] + im[k] * im[k]).toFloat()
            for (b in 0 until BANDS) { val band = bands[b]; var s = 0f; for (k in band.w.indices) s += band.w[k] * power[band.from + k]; out[b * t + f] = ln(s + 5.9604645e-8f) }
        }
        for (b in 0 until BANDS) {
            var mean = 0.0; for (f in 0 until t) mean += out[b * t + f]; mean /= t
            var v = 0.0; for (f in 0 until t) { val d = out[b * t + f] - mean; v += d * d }
            val sd = sqrt(v / max(1, t - 1)) + 1e-5
            for (f in 0 until t) out[b * t + f] = ((out[b * t + f] - mean) / sd).toFloat()
        }
        return out
    }
}
