package com.lumera.app.album

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Where there is somebody in a picture whose face is not to be found: a cat on the sill, a dog, two with
 * their backs to the camera looking out over a valley. NanoDet (Apache 2.0, third_party/nanodet), a small
 * net run here in plain Kotlin beside [AlbumFaces]: the cat of the house sat behind Home's tiles, for a
 * cat has no face to a finder of faces (whole-OS critic, rounds 66 and 67). Nothing leaves the box. One of
 * these holds the net's weights: made for a run through the album and let go after it.
 */
internal class AlbumFolk {
    /** Somebody, as parts of the picture; [kind]: 0 a person, else one of [BEASTS]. */
    class Body(val kind: Int, val sure: Float, val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        val wide get() = x1 - x0
        val tall get() = y1 - y0
    }

    private class Layer(val w: FloatArray, val b: FloatArray)

    /** Sheets of [w] x [h], each by itself: to split them, lay them together and shuffle them moves nothing. */
    private class Pile(val w: Int, val h: Int, val s: Array<FloatArray>)

    private val net: List<Layer>

    init {
        val bytes = AlbumFolk::class.java.getResourceAsStream("/album_folk.bin")!!.use { it.readBytes() }
        val f = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val all = ArrayList<Layer>()
        fun layer(out: Int, each: Int) {
            val scale = FloatArray(out) { f.float }
            val b = FloatArray(out) { f.float }
            all += Layer(FloatArray(out * each) { f.get() * scale[it / each] }, b)
        }
        layer(24, 3 * 9)
        var inp = 24
        for ((half, more) in STAGES) {
            layer(inp, 9); layer(half, inp)
            layer(half, inp); layer(half, 9); layer(half, half)
            repeat(more) { layer(half, half); layer(half, 9); layer(half, half) }
            inp = half * 2
        }
        for ((half, _) in STAGES) layer(NECK, half * 2)
        repeat(3) { repeat(2) { layer(NECK, 9); layer(NECK, NECK) }; layer(KINDS + 32, NECK) }
        net = all
    }

    /** Everybody in [px], a picture of [w] x [h] (about [SIDE] at its longest), the surest first. */
    fun find(px: IntArray, w: Int, h: Int): List<Body> {
        val pw = (w + 31) / 32 * 32
        val ph = (h + 31) / 32 * 32
        val first = Pile(pw, ph, Array(3) { c ->
            val v = FloatArray(pw * ph)
            for (y in 0 until h) for (x in 0 until w) v[y * pw + x] = ((px[y * w + x] shr (8 * c) and 255) - MEAN[c]) / SPAN[c]
            v
        })
        var at = 0
        fun point(s: Pile) = point(s, net[at++])
        fun deep(s: Pile, step: Int = 1) = deep(s, net[at++], step)
        var s = most(lit(stem(first, net[at++])))
        val stages = STAGES.map { (_, more) ->
            val a = lit(point(deep(s, 2)))
            val b = lit(point(deep(lit(point(s)), 2)))
            s = shuffled(a.s, b)
            repeat(more) {
                val half = s.s.size / 2
                val left = s.s.copyOfRange(0, half)
                s = shuffled(left, lit(point(deep(lit(point(Pile(s.w, s.h, s.s.copyOfRange(half, half * 2))))))))
            }
            s
        }
        val (n, m, f) = stages.map { point(it) }
        val mid = plus(m, twice(f))
        val near = plus(n, twice(mid))
        val mid2 = plus(mid, halved(near))
        val far = plus(f, halved(mid2))
        val found = ArrayList<Body>()
        listOf(near, mid2, far).forEachIndexed { k, from ->
            var t = from
            repeat(2) { t = lit(point(lit(deep(t)))) }
            t = point(t)
            val step = 8 shl k
            for (i in 0 until t.w * t.h) {
                var kind = 0
                for (c in 1 until KINDS) if (t.s[c][i] > t.s[kind][i]) kind = c
                val sure = 1f / (1f + exp(-t.s[kind][i]))
                if (sure < SURE) continue
                val cx = (i % t.w) * step + 0.5f * (step - 1)
                val cy = (i / t.w) * step + 0.5f * (step - 1)
                // (how far to each side, as the mean of eight guesses)
                fun to(side: Int): Float {
                    var top = -99f
                    for (j in 0 until 8) top = max(top, t.s[KINDS + side * 8 + j][i])
                    var sum = 0f
                    var all = 0f
                    for (j in 0 until 8) { val e = exp(t.s[KINDS + side * 8 + j][i] - top); all += e; sum += e * j }
                    return sum / all * step
                }
                found += Body(kind, sure, ((cx - to(0)) / w).coerceIn(0f, 1f), ((cy - to(1)) / h).coerceIn(0f, 1f), ((cx + to(2)) / w).coerceIn(0f, 1f), ((cy + to(3)) / h).coerceIn(0f, 1f))
            }
        }
        val kept = ArrayList<Body>()
        for (b in found.sortedByDescending { it.sure }) if (kept.size < MOST && kept.none { shared(it, b) > 0.5f }) kept += b
        return kept
    }

    private fun shared(a: Body, b: Body): Float {
        val both = max(0f, min(a.x1, b.x1) - max(a.x0, b.x0)) * max(0f, min(a.y1, b.y1) - max(a.y0, b.y0))
        return both / max(1e-6f, a.wide * a.tall + b.wide * b.tall - both)
    }

    private fun lit(p: Pile): Pile {
        for (v in p.s) for (i in v.indices) { val x = v[i]; v[i] = max(x, x * 0.1f) }
        return p
    }

    private fun shuffled(a: Array<FloatArray>, b: Pile) = Pile(b.w, b.h, Array(a.size * 2) { if (it % 2 == 0) a[it / 2] else b.s[it / 2] })

    private fun stem(p: Pile, l: Layer): Pile {
        val w = p.w / 2
        val h = p.h / 2
        return Pile(w, h, Array(l.b.size) { o ->
            val t = FloatArray(w * h) { l.b[o] }
            for (c in 0..2) for (j in 0..2) for (i in 0..2) {
                val k = l.w[((o * 3 + c) * 3 + j) * 3 + i]
                val v = p.s[c]
                for (y in (if (j == 0) 1 else 0) until h) {
                    val from = (y * 2 + j - 1) * p.w + i - 1
                    for (x in (if (i == 0) 1 else 0) until w) t[y * w + x] += k * v[from + x * 2]
                }
            }
            t
        })
    }

    /** One by one: every sheet of the next a mix of all of these. */
    private fun point(p: Pile, l: Layer): Pile {
        val n = p.w * p.h
        val inp = p.s.size
        return Pile(p.w, p.h, Array(l.b.size) { o ->
            val t = FloatArray(n) { l.b[o] }
            // (a strip at a time, so that what is read again and again stays near at hand)
            var from = 0
            while (from < n) {
                val to = min(n, from + 1024)
                var c = 0
                while (c + 3 < inp) {
                    val k0 = l.w[o * inp + c]; val k1 = l.w[o * inp + c + 1]; val k2 = l.w[o * inp + c + 2]; val k3 = l.w[o * inp + c + 3]
                    val a = p.s[c]; val b = p.s[c + 1]; val d = p.s[c + 2]; val e = p.s[c + 3]
                    for (i in from until to) t[i] += k0 * a[i] + k1 * b[i] + k2 * d[i] + k3 * e[i]
                    c += 4
                }
                while (c < inp) { val k = l.w[o * inp + c]; val a = p.s[c]; for (i in from until to) t[i] += k * a[i]; c++ }
                from = to
            }
            t
        })
    }

    /** Three by three, each sheet for itself, every [step]th pixel. */
    private fun deep(p: Pile, l: Layer, step: Int): Pile {
        val w = p.w / step
        val h = p.h / step
        return Pile(w, h, Array(p.s.size) { c ->
            val v = p.s[c]
            val t = FloatArray(w * h) { l.b[c] }
            for (y in 0 until h) for (j in 0..2) {
                val sy = y * step + j - 1
                if (sy < 0 || sy >= p.h) continue
                val from = sy * p.w
                val row = y * w
                val k0 = l.w[c * 9 + j * 3]; val k1 = l.w[c * 9 + j * 3 + 1]; val k2 = l.w[c * 9 + j * 3 + 2]
                t[row] += k1 * v[from] + k2 * v[from + 1]
                // (the last of a row has nothing beyond it, unless every other one is passed over)
                val last = if (step == 1) w - 1 else w
                for (x in 1 until last) t[row + x] += k0 * v[from + x * step - 1] + k1 * v[from + x * step] + k2 * v[from + x * step + 1]
                if (step == 1) t[row + w - 1] += k0 * v[from + w - 2] + k1 * v[from + w - 1]
            }
            t
        })
    }

    /** The most of three by three, every other pixel. */
    private fun most(p: Pile): Pile {
        val w = p.w / 2
        val h = p.h / 2
        return Pile(w, h, Array(p.s.size) { c ->
            val v = p.s[c]
            FloatArray(w * h) { i ->
                val x = i % w * 2
                val y = i / w * 2
                var top = -1e9f
                for (sy in max(0, y - 1)..min(p.h - 1, y + 1)) for (sx in max(0, x - 1)..min(p.w - 1, x + 1)) top = max(top, v[sy * p.w + sx])
                top
            }
        })
    }

    /** Twice as large, soft. */
    private fun twice(p: Pile): Pile {
        val w = p.w * 2
        val h = p.h * 2
        return Pile(w, h, Array(p.s.size) { c ->
            val v = p.s[c]
            FloatArray(w * h) { i ->
                val x = i % w; val y = i / w
                // (half a pixel in: three parts of the one it lies in, one of the one beside)
                val x0 = x / 2; val y0 = y / 2
                val x1 = (if (x % 2 == 0) x0 - 1 else x0 + 1).coerceIn(0, p.w - 1)
                val y1 = (if (y % 2 == 0) y0 - 1 else y0 + 1).coerceIn(0, p.h - 1)
                0.75f * (0.75f * v[y0 * p.w + x0] + 0.25f * v[y0 * p.w + x1]) + 0.25f * (0.75f * v[y1 * p.w + x0] + 0.25f * v[y1 * p.w + x1])
            }
        })
    }

    private fun halved(p: Pile): Pile {
        val w = p.w / 2
        return Pile(w, p.h / 2, Array(p.s.size) { c ->
            val v = p.s[c]
            FloatArray(w * (p.h / 2)) { i -> val a = i / w * 2 * p.w + i % w * 2; (v[a] + v[a + 1] + v[a + p.w] + v[a + p.w + 1]) / 4f }
        })
    }

    private fun plus(a: Pile, b: Pile) = Pile(a.w, a.h, Array(a.s.size) { c -> val x = a.s[c]; val y = b.s[c]; FloatArray(x.size) { x[it] + y[it] } })

    companion object {
        /** How large a picture is looked through, at its longest. */
        const val SIDE = 416
        private const val SURE = 0.5f
        private const val MOST = 12
        private const val KINDS = 11
        private const val NECK = 96
        /** What a [Body.kind] over 0 is. */
        val BEASTS = listOf("bird", "cat", "dog", "horse", "sheep", "cow", "elephant", "bear", "zebra", "giraffe")
        const val CAT = 2
        const val DOG = 3
        private val STAGES = listOf(58 to 3, 116 to 7, 232 to 3)
        private val MEAN = floatArrayOf(103.53f, 116.28f, 123.675f)
        private val SPAN = floatArrayOf(57.375f, 57.12f, 58.395f)

        /** How much of [a] lies in [b]. */
        private fun within(a: Body, b: Body) = max(0f, min(a.x1, b.x1) - max(a.x0, b.x0)) * max(0f, min(a.y1, b.y1) - max(a.y0, b.y0)) / max(1e-6f, a.wide * a.tall)

        /**
         * The heads of those of [all] whose face is not among [faces], as [Photo.others] keeps them: where,
         * how large (as the distance between two eyes would be, a part of the width) and the kind. [aspect]: the picture's.
         */
        fun heads(all: List<Body>, faces: FloatArray?, aspect: Float, /** Where in a body its head is, of what [head] across would be there ([Look.head]). */ look: Look? = null): FloatArray? = all.filter { b ->
            fun has(b: Body) = (0 until (faces?.size ?: 0) / 3).any { i ->
                val x = faces!![i * 3]; val y = faces[i * 3 + 1]
                x > b.x0 - b.wide * 0.1f && x < b.x1 + b.wide * 0.1f && y > b.y0 - b.tall * 0.1f && y < b.y0 + b.tall * (if (b.kind == 0) 0.6f else 1f)
            }
            // (a passer-by at the end of the street is no one to make room for; nor are the hands of somebody already seen)
            b.wide * b.tall >= 0.018f && !has(b) && all.none { c -> c !== b && has(c) && within(b, c) > (if (b.y0 > c.y0 + 0.3f * c.tall) 0.28f else 0.5f) }
        }.flatMap { b ->
            // (all in parts of the picture's width)
            val w = b.wide
            val h = b.tall / aspect
            val head = when {
                b.kind == 0 -> min(0.45f * w, h * (if (h > 1.8f * w) 0.2f else 0.4f))
                // an animal that sits has its head at the top; of one that lies or walks there is no telling which end
                h > w -> min(0.9f * w, 0.55f * h)
                else -> min(w, 0.9f * h)
            }
            val at = look?.head(b, head) ?: ((b.x0 + b.x1) / 2 to b.y0 + head / 2 * aspect)
            listOf(at.first, at.second, head / 2.1f, b.kind.toFloat())
        }.takeIf { it.isNotEmpty() }?.toFloatArray()

        /**
         * [faces] without those that are an animal's: a cat's own face was taken for somebody's, and the cat was
         * then neither among the animals nor a cat. One in somebody's box too is theirs, with the cat in their arms.
         */
        fun people(all: List<Body>, faces: FloatArray?): FloatArray? {
            val beasts = all.filter { it.kind > 0 && it.sure >= 0.55f }
            if (faces == null || beasts.isEmpty()) return faces
            fun Body.has(i: Int) = faces[i * 3] in x0..x1 && faces[i * 3 + 1] in y0..y1
            val kept = (0 until faces.size / 3).filter { i -> beasts.none { it.has(i) } || all.any { it.kind == 0 && it.has(i) } }
            return if (kept.size == faces.size / 3) faces else kept.flatMap { i -> List(3) { faces[i * 3 + it] } }.takeIf { it.isNotEmpty() }?.toFloatArray()
        }
    }

    /**
     * Where the head of somebody is in [px], the picture of [w] x [h] they were found in. The middle of the
     * box round them was an arm held up, or the sill beside the cat (critic 6): it is there, at the top of the
     * box, where as much as a head would take up is least like what is beside them.
     */
    class Look(private val px: IntArray, private val w: Int, private val h: Int) {
        fun head(b: Body, head: Float): Pair<Float, Float>? {
            val x0 = (b.x0 * w).toInt().coerceIn(0, w - 1)
            val x1 = (b.x1 * w).toInt().coerceIn(x0 + 1, w)
            val y0 = (b.y0 * h).toInt().coerceIn(0, h - 1)
            // (the face itself, a good half of what is kept clear round it)
            val side = (head * w * 0.62f).toInt().coerceIn(3, x1 - x0)
            // (an animal's may be a good way down: it lies, or looks out from under something)
            val y1 = (y0 + side * (if (b.kind == 0) 2f else 2.2f)).toInt().coerceAtMost((b.y1 * h).toInt()).coerceIn(y0 + 1, h)
            val wide = x1 - x0
            val out = max(2, wide / 7)
            // How unlike: each point from what lies beside the body on its own row, from the one side over to the other
            val far = Array(y1 - y0) { r ->
                fun mean(from: Int, to: Int): FloatArray? {
                    val a = from.coerceIn(0, w); val z = to.coerceIn(0, w)
                    if (z - a < 2) return null
                    val m = FloatArray(3)
                    for (x in a until z) { val c = px[(y0 + r) * w + x]; for (k in 0..2) m[k] += (c shr (8 * k) and 255).toFloat() }
                    for (k in 0..2) m[k] /= (z - a).toFloat()
                    return m
                }
                val left = mean(x0 - out, x0)
                val right = mean(x1, x1 + out)
                val from = left ?: right ?: return null
                val to = right ?: from
                FloatArray(wide) { i ->
                    val u = i / wide.toFloat()
                    val c = px[(y0 + r) * w + x0 + i]
                    var d = 0f
                    for (k in 0..2) { val v = (c shr (8 * k) and 255) - (from[k] + (to[k] - from[k]) * u); d += v * v }
                    min(1f, kotlin.math.sqrt(d) / 110f)
                }
            }
            val high = min(side, far.size)
            // (the best there is in each row of places, from the top down)
            val rows = (0..far.size - high step max(1, high / 8)).map { r ->
            var best = -1f
            var full = 0f
            var at = 0
            for (i in 0..wide - side step max(1, side / 12)) {
                var sum = 0f
                // (round, as heads are)
                for (y in 0 until high step 2) { val v = (y + 0.5f) / high * 2 - 1; for (x in 0 until side step 2) { val u = (x + 0.5f) / side * 2 - 1; if (u * u + v * v <= 1f) sum += far[r + y][i + x] } }
                val mean = sum / (high * side * 0.785f / 4f)
                val off = kotlin.math.abs(i + side / 2f - wide / 2f) / wide
                val worth = mean - 0.22f * off
                if (worth > best) { best = worth; at = i; full = mean }
            }
            Triple(r, at, full)
            }
            // (the head is the first of it that is as much of somebody as most of them is: under it is only more)
            val most = rows.maxOf { it.third }
            val (r, i) = rows.first { it.third >= most * 0.74f }
            // (a guess still: some of the way back to the middle of them)
            return (x0 + AlbumStage.lerp(wide / 2f, i + side / 2f, 0.7f)) / w to (y0 + r + high / 2f) / h
        }
    }
}
