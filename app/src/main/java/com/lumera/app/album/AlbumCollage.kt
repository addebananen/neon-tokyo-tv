package com.lumera.app.album

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * A collage that fills a screen edge to edge with every picture whole, in its own shape and never
 * larger than its own pixels. The screen is cut again and again, across or down, and each last piece
 * is given to a picture; a tree of cuts has one shape in all that keeps every picture's, and that
 * shape is the screen's when the pictures and the cuts are chosen well. The clock has a piece of its
 * own that may be wider or narrower, and takes up what is left over to the pixel.
 */
internal object AlbumCollage {
    sealed class Cut {
        /** Which picture, or [CLOCK]. */
        class Leaf(val at: Int) : Cut()
        /** Side by side ([across]) or one above the other. */
        class Split(val across: Boolean, val parts: List<Cut>) : Cut()
    }

    const val CLOCK = -1

    /** Where each picture stands, and the clock ([clock] null without one): left, top, right, bottom. */
    class Layout(val tree: Cut, val rects: List<FloatArray>, val clock: FloatArray?, val score: Float)

    // A piece's height is a straight line of its width, whatever is in it: h = a + b * w (the gaps make a)
    private class Line(val a: Double, val b: Double)

    private fun line(c: Cut, aspects: FloatArray, clock: Double, gap: Double): Line = when (c) {
        is Cut.Leaf -> Line(0.0, 1.0 / (if (c.at == CLOCK) clock else aspects[c.at].toDouble()))
        is Cut.Split -> {
            val lines = c.parts.map { line(it, aspects, clock, gap) }
            if (!c.across) Line(lines.sumOf { it.a } + gap * (lines.size - 1), lines.sumOf { it.b })
            else {
                // one height for all: w = sum((h - a) / b) + gaps
                val inv = lines.sumOf { 1.0 / it.b }
                val off = lines.sumOf { it.a / it.b } - gap * (lines.size - 1)
                Line(off / inv, 1.0 / inv)
            }
        }
    }

    private fun place(c: Cut, x: Double, y: Double, w: Double, h: Double, aspects: FloatArray, clock: Double, gap: Double, out: Array<FloatArray?>, clockOut: Array<FloatArray?>) {
        when (c) {
            is Cut.Leaf -> {
                val r = floatArrayOf(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
                if (c.at == CLOCK) clockOut[0] = r else out[c.at] = r
            }
            is Cut.Split -> {
                var at = if (c.across) x else y
                for (p in c.parts) {
                    val l = line(p, aspects, clock, gap)
                    if (c.across) {
                        val pw = (h - l.a) / l.b
                        place(p, at, y, pw, h, aspects, clock, gap, out, clockOut)
                        at += pw + gap
                    } else {
                        val ph = l.a + l.b * w
                        place(p, x, at, w, ph, aspects, clock, gap, out, clockOut)
                        at += ph + gap
                    }
                }
            }
        }
    }

    private val CLOCK_SHAPES = 1.0..2.7

    /**
     * [tree] filled with pictures of [aspects] and [widths] on a [w] x [h] screen, or null where it
     * can't be: a picture would have to be larger than it is, or too small to see. Without a clock
     * what is left over is cut from the pictures' edges, [crop] of them at most.
     */
    fun solve(tree: Cut, aspects: FloatArray, widths: IntArray, w: Float, h: Float, gap: Float, crop: Float = 0.05f, smallest: Float = 0.028f, /** How much of the screen the largest is to have, about. */ lead: Float = 0.3f): Layout? {
        val hasClock = has(tree, CLOCK)
        val hh = { c: Double -> line(tree, aspects, c, gap.toDouble()).let { it.a + it.b * w } }
        var clock = 1.6
        var stretch = 1.0
        if (hasClock) {
            // (a wider clock is a lower one, wherever it stands: the screen gets lower with it)
            var lo = CLOCK_SHAPES.start
            var hi = CLOCK_SHAPES.endInclusive
            if (hh(lo) < h || hh(hi) > h) return null
            repeat(30) { val m = (lo + hi) / 2; if (hh(m) > h) lo = m else hi = m }
            clock = (lo + hi) / 2
        } else {
            stretch = h / hh(clock)
            if (abs(stretch - 1.0) > crop) return null
        }
        val out = arrayOfNulls<FloatArray>(aspects.size)
        val clockOut = arrayOfNulls<FloatArray>(1)
        val whole = line(tree, aspects, clock, gap.toDouble()).let { it.a + it.b * w }
        place(tree, 0.0, 0.0, w.toDouble(), whole, aspects, clock, gap.toDouble(), out, clockOut)
        val area = w * h
        var biggest = 0f
        var least = 1f
        for (i in out.indices) {
            val r = out[i] ?: return null
            if (stretch != 1.0) { r[1] = (r[1] * stretch).toFloat(); r[3] = (r[3] * stretch).toFloat() }
            val rw = r[2] - r[0]
            val rh = r[3] - r[1]
            if (rw <= 0f || rh <= 0f) return null
            // never larger than its own pixels: across, and down where a crop has made it taller
            if (max(rw, rh * aspects[i]) > widths[i] * 1.004f) return null
            val part = rw * rh / area
            if (part < smallest) return null
            biggest = max(biggest, part)
            least = min(least, part)
        }
        clockOut[0]?.let {
            val part = (it[2] - it[0]) * (it[3] - it[1]) / area
            if (part < 0.035f || part > 0.085f || it[2] - it[0] < w * 0.15f || it[3] - it[1] < h * 0.13f) return null
        }
        // One picture leads and none is a stamp: about a third of the screen for the largest
        val n = aspects.size
        val leads = if (n <= 3 && lead == 0.3f) 0f else abs(biggest - lead) * 1.6f
        val even = if (n <= 2) 0f else max(0f, ln(biggest / least) - 2.0f) * 0.25f
        return Layout(tree, out.map { it!! }, clockOut[0], leads + even + abs(stretch - 1.0).toFloat() * 4f)
    }

    fun has(c: Cut, at: Int): Boolean = when (c) {
        is Cut.Leaf -> c.at == at
        is Cut.Split -> c.parts.any { has(it, at) }
    }

    /** A tree of cuts through [leaves] at random, each cut the other way from the one before. */
    private fun grow(leaves: List<Int>, across: Boolean, rnd: java.util.Random): Cut {
        if (leaves.size == 1) return Cut.Leaf(leaves[0])
        val k = if (leaves.size == 2) 2 else min(leaves.size, 2 + (if (rnd.nextInt(3) == 0) 1 else 0))
        val ends = sortedSetOf<Int>()
        while (ends.size < k - 1) ends.add(1 + rnd.nextInt(leaves.size - 1))
        val cuts = listOf(0) + ends + listOf(leaves.size)
        return Cut.Split(across, cuts.zipWithNext { a, b -> grow(leaves.subList(a, b), !across, rnd) })
    }

    /**
     * The best collage found of [few]..[most] of [photos] (earlier ones preferred), or null.
     * The chosen are given back with it, in the layout's own numbering.
     */
    fun find(photos: List<Photo>, few: Int, most: Int, w: Float, h: Float, gap: Float, clock: Boolean, rnd: java.util.Random, tries: Int = 900, lead: Float = 0.3f): Pair<Layout, List<Photo>>? {
        var best: Pair<Layout, List<Photo>>? = null
        val hi = min(most, photos.size)
        if (hi < few) return null
        for (t in 0 until tries) {
            val n = few + rnd.nextInt(hi - few + 1)
            // mostly the next ones in the album, now and then one from further on
            val pool = photos.indices.sortedBy { it + rnd.nextFloat() * 7f }.take(n)
            val chosen = pool.map { photos[it] }
            val leaves = ArrayList<Int>(chosen.indices.toList())
            if (clock) leaves.add(CLOCK)
            leaves.shuffle(rnd)
            val tree = grow(leaves, n < 4 || rnd.nextInt(4) > 0, rnd)
            val l = solve(tree, FloatArray(n) { chosen[it].aspect }, IntArray(n) { chosen[it].w }, w, h, gap, lead = lead) ?: continue
            val late = pool.sumOf { it } / (n * 40f)
            if (best == null || l.score + late < best.first.score) best = Layout(l.tree, l.rects, l.clock, l.score + late) to chosen
        }
        return best
    }
}
