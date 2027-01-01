package com.lumera.app.album

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Where the faces are in a picture: YuNet (MIT, third_party/yunet), a small net run here in plain
 * Kotlin. Android's own finder saw 4 of the 18 test pictures with people in them, so Home put its tiles
 * over the others. It only tells where a face is, never whose, and nothing leaves the box. Once for each
 * picture, as it arrives.
 */
internal object AlbumFaces {
    /** What [find] is now: raised when it gets better, and the album's pictures are then gone through again. */
    const val FACES = 3
    /** And with [AlbumFolk] asked too, which takes its time: done behind everything else once the picture is in. */
    const val FINDER = 4
    private const val SURE = 0.6f
    private const val MOST = 12

    private class Layer(val inp: Int, val out: Int, val kernel: Int, val deep: Boolean, val w: FloatArray, val b: FloatArray)

    /** A stack of [c] sheets of [w] x [h]. */
    private class Sheets(val c: Int, val w: Int, val h: Int, val v: FloatArray = FloatArray(c * w * h))

    // (the order they lie in the file: the stem, pairs of a point and a deep layer, then the heads)
    private fun layers(): List<Layer> {
        val bytes = AlbumFaces::class.java.getResourceAsStream("/album_faces.bin")!!.use { it.readBytes() }
        val f = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        fun take(n: Int) = FloatArray(n).also { f.get(it) }
        val all = ArrayList<Layer>()
        all += Layer(3, 16, 3, false, take(16 * 3 * 9), take(16))
        fun pair(inp: Int, out: Int) {
            all += Layer(inp, out, 1, false, take(inp * out), take(out))
            all += Layer(out, out, 3, true, take(out * 9), take(out))
        }
        pair(16, 16); pair(16, 16); pair(16, 32); pair(32, 32); pair(32, 64)
        repeat(6) { pair(64, 64) }
        repeat(3) { pair(64, 64) }
        for (out in intArrayOf(1, 4, 1, 10)) repeat(3) { pair(64, out) }
        return all
    }

    /**
     * The faces in [px], a picture of [w] x [h], as [Photo.faces] keeps them (the middle of the eyes, and how
     * far apart they are, as parts of it), the surest first; null when there are none.
     */
    fun find(px: IntArray, w: Int, h: Int, sure: Float = SURE): FloatArray? {
        val net = layers()
        val pw = (w + 31) / 32 * 32
        val ph = (h + 31) / 32 * 32
        val first = Sheets(3, pw, ph)
        for (y in 0 until h) for (x in 0 until w) {
            val c = px[y * w + x]
            val i = y * pw + x
            first.v[i] = (c and 255).toFloat()
            first.v[i + pw * ph] = (c shr 8 and 255).toFloat()
            first.v[i + 2 * pw * ph] = (c shr 16 and 255).toFloat()
        }
        var at = 0
        fun pair(s: Sheets, lit: Boolean = true): Sheets {
            val point = point(s, net[at++])
            return deep(point, net[at++]).also { if (lit) lit(it) }
        }
        var s = stem(first, net[at++]).also { lit(it) }
        s = half(pair(s))
        s = pair(pair(s))
        s = half(pair(pair(s)))
        val near = pair(pair(s))
        val mid = pair(pair(half(near)))
        val far = pair(pair(half(mid)))
        val c = pair(far)
        val b = pair(plus(mid, c))
        val a = pair(plus(near, b))
        val scales = listOf(a, b, c)
        val heads = (0 until 4).map { scales.map { pair(it, false) } }

        class Face(val sure: Float, val x: Float, val y: Float, val w: Float, val h: Float, val ex: Float, val ey: Float, val eyes: Float)
        val found = ArrayList<Face>()
        for (k in 0..2) {
            val step = 8 shl k
            val cls = heads[0][k]; val box = heads[1][k]; val obj = heads[2][k]; val kps = heads[3][k]
            val n = cls.w * cls.h
            for (i in 0 until n) {
                val how = sqrt(sig(cls.v[i]) * sig(obj.v[i]))
                if (how < sure) continue
                val cx = (i % cls.w).toFloat()
                val cy = (i / cls.w).toFloat()
                fun eye(j: Int) = (if (j % 2 == 0) cx else cy).plus(kps.v[j * n + i]) * step
                val bw = exp(box.v[2 * n + i]) * step
                val bh = exp(box.v[3 * n + i]) * step
                // (in profile the eyes stand close together though the head is as large)
                val apart = max(abs(eye(2) - eye(0)), bw * 0.42f)
                found += Face(how, (cx + box.v[i]) * step, (cy + box.v[n + i]) * step, bw, bh, (eye(0) + eye(2)) / 2, (eye(1) + eye(3)) / 2, apart)
            }
        }
        val kept = ArrayList<Face>()
        for (f in found.sortedByDescending { it.sure }) {
            if (f.ex < 0 || f.ey < 0 || f.ex >= w || f.ey >= h) continue
            if (kept.none { k -> shared(f.x, f.y, f.w, f.h, k.x, k.y, k.w, k.h) > 0.3f }) kept += f
            if (kept.size == MOST) break
        }
        // (somebody far behind the ones it is of is no one to make room for)
        val largest = kept.maxOfOrNull { it.w } ?: return null
        return kept.filter { it.w > largest * 0.22f }.flatMap { listOf(it.ex / w, it.ey / h, it.eyes / w) }.toFloatArray()
    }

    private fun shared(x: Float, y: Float, w: Float, h: Float, x2: Float, y2: Float, w2: Float, h2: Float): Float {
        val a = max(0f, min(x + w / 2, x2 + w2 / 2) - max(x - w / 2, x2 - w2 / 2)) * max(0f, min(y + h / 2, y2 + h2 / 2) - max(y - h / 2, y2 - h2 / 2))
        return a / (w * h + w2 * h2 - a)
    }

    private fun sig(v: Float) = 1f / (1f + exp(-v))

    private fun lit(s: Sheets) { val v = s.v; for (i in v.indices) v[i] = max(0f, v[i]) }

    /** Three by three, every other pixel. */
    private fun stem(s: Sheets, l: Layer): Sheets {
        val w = s.w / 2
        val h = s.h / 2
        val out = Sheets(l.out, w, h)
        val n = s.w * s.h
        for (o in 0 until l.out) for (y in 0 until h) {
            val row = (o * h + y) * w
            for (x in 0 until w) out.v[row + x] = l.b[o]
            for (c in 0 until 3) for (j in 0..2) {
                val sy = y * 2 + j - 1
                if (sy < 0 || sy >= s.h) continue
                val from = c * n + sy * s.w
                for (i in 0..2) {
                    val k = l.w[((o * 3 + c) * 3 + j) * 3 + i]
                    for (x in (if (i == 0) 1 else 0) until w) out.v[row + x] += k * s.v[from + x * 2 + i - 1]
                }
            }
        }
        return out
    }

    /** One by one: every sheet of the next a mix of all of these. */
    private fun point(s: Sheets, l: Layer): Sheets {
        val out = Sheets(l.out, s.w, s.h)
        val n = s.w * s.h
        val v = s.v
        val t = out.v
        for (o in 0 until l.out) for (y in 0 until s.h) {
            val row = o * n + y * s.w
            val from = y * s.w
            for (x in 0 until s.w) t[row + x] = l.b[o]
            var c = 0
            while (c + 3 < l.inp) {
                val k0 = l.w[o * l.inp + c]; val k1 = l.w[o * l.inp + c + 1]; val k2 = l.w[o * l.inp + c + 2]; val k3 = l.w[o * l.inp + c + 3]
                val a = from + c * n; val b = a + n; val d = b + n; val e = d + n
                for (x in 0 until s.w) t[row + x] += k0 * v[a + x] + k1 * v[b + x] + k2 * v[d + x] + k3 * v[e + x]
                c += 4
            }
        }
        return out
    }

    /** Three by three, each sheet for itself. */
    private fun deep(s: Sheets, l: Layer): Sheets {
        val out = Sheets(s.c, s.w, s.h)
        val n = s.w * s.h
        for (c in 0 until s.c) for (y in 0 until s.h) {
            val row = c * n + y * s.w
            for (x in 0 until s.w) out.v[row + x] = l.b[c]
            for (j in 0..2) {
                val sy = y + j - 1
                if (sy < 0 || sy >= s.h) continue
                val from = c * n + sy * s.w
                val k0 = l.w[c * 9 + j * 3]; val k1 = l.w[c * 9 + j * 3 + 1]; val k2 = l.w[c * 9 + j * 3 + 2]
                for (x in 1 until s.w - 1) out.v[row + x] += k0 * s.v[from + x - 1] + k1 * s.v[from + x] + k2 * s.v[from + x + 1]
                out.v[row] += k1 * s.v[from] + k2 * s.v[from + 1]
                out.v[row + s.w - 1] += k0 * s.v[from + s.w - 2] + k1 * s.v[from + s.w - 1]
            }
        }
        return out
    }

    private fun half(s: Sheets): Sheets {
        val out = Sheets(s.c, s.w / 2, s.h / 2)
        val n = s.w * s.h
        var i = 0
        for (c in 0 until s.c) for (y in 0 until out.h) for (x in 0 until out.w) {
            val a = c * n + y * 2 * s.w + x * 2
            out.v[i++] = max(max(s.v[a], s.v[a + 1]), max(s.v[a + s.w], s.v[a + s.w + 1]))
        }
        return out
    }

    /** [s] with [small] over it, twice as large. */
    private fun plus(s: Sheets, small: Sheets): Sheets {
        val out = Sheets(s.c, s.w, s.h)
        var i = 0
        for (c in 0 until s.c) for (y in 0 until s.h) for (x in 0 until s.w) { out.v[i] = s.v[i] + small.v[(c * small.h + y / 2) * small.w + x / 2]; i++ }
        return out
    }
}
