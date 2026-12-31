package com.lumera.app.album

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Mosaic: the screen filled edge to edge, every picture whole and none larger than it is. One is
 * changed at a time; the new one has a shape of its own, so the others make room and the whole
 * collage settles anew. After a few changes a wholly new one glides in.
 */
internal class MosaicScene(stage: AlbumStage) : AlbumScene(stage) {
    private inner class Tile(var pic: Pic, var at: RectF) {
        var from = RectF(at)
        var old: Pic? = null
        /** A larger reading of the same picture, for a place that grows. */
        var bigger: Pic? = null
        var next: Pic? = null
        var to = RectF(at)
        var changed = 0
        val photo get() = pic.photo
    }

    private inner class Page(val tree: AlbumCollage.Cut, val tiles: List<Tile>, var clock: RectF?) {
        var clockFrom = clock
        // (the night of the picture that leads, carried over to the next one's as it comes in)
        fun toneNow() = AlbumStage.shade(tiles.maxByOrNull { it.to.width() * it.to.height() }!!.photo.tone, 0.42f)
        var tone = toneNow()
        var toneFrom = tone
        val settled get() = tiles.all { it.pic.settled }
    }

    private val gap = 14f * s
    private var now = 0.0
    private var page: Page? = null
    private var turning: Page? = null
    private var turnAt = -1.0
    private var way = 1
    private var plan: AlbumLoader.Later<Pair<AlbumCollage.Layout, List<Photo>>?>? = null
    private class Swap(val at: Int, val photo: Photo, val layout: AlbumCollage.Layout)
    private var swapPlan: AlbumLoader.Later<Swap?>? = null
    private var swap: Swap? = null
    private var swapAt = -1.0
    private var rested = 0.0
    private var changes = 0
    private var asked = 0
    private var queued = false
    private var tries = 0

    /** No collage can be made of what there is: too few pictures, or too small. */
    var hopeless = false
        private set

    override val ready get() = page != null
    override val leading get() = page?.tiles?.maxByOrNull { it.at.width() * it.at.height() }?.photo
    override val moving get() = turning != null || swapAt >= 0

    override fun step(now: Double, dt: Float) {
        this.now = now
        val p = page
        // A new collage: thought out beside the show, its pictures read, then brought on
        plan?.let { l ->
            if (!l.done) return@let
            plan = null
            val found = l.value
            if (found == null) { if (p == null) hopeless = true; asked = 0; return@let }
            val (layout, photos) = found
            val tiles = photos.mapIndexed { i, q ->
                stage.deck.take(q)
                val r = AlbumStage.rect(layout.rects[i])
                Tile(want(q, max(r.width(), r.height() * q.aspect), max(r.height(), r.width() / q.aspect)), r)
            }
            turning = Page(layout.tree, tiles, layout.clock?.let { AlbumStage.rect(it) })
        }
        val t = turning
        if (t != null) {
            if (turnAt < 0 && t.settled) {
                // (one that can't be read would leave a hole: another collage, without it)
                if (t.tiles.any { it.pic.failed } && tries++ < 4) { clear(t); turning = null; ask(); return }
                tries = 0
                if (p == null) { page = t; turning = null; rested = now } else turnAt = now
            } else if (turnAt >= 0 && now - turnAt > TURN) {
                p?.let { clear(it) }
                page = t
                turning = null
                turnAt = -1.0
                changes = 0
                rested = now
            }
            return
        }
        if (p == null) { if (plan == null && !hopeless) ask(); return }
        if (plan != null) return
        if (queued && swapAt < 0) { renew(); return }
        // One picture changed: chosen beside the show, read, then all move to where they fit it
        if (swapAt >= 0) {
            if (now - swapAt > SHIFT) {
                p.tiles.forEach { tile ->
                    tile.at = tile.to
                    tile.from = RectF(tile.at)
                    tile.old?.let { drop(it) }
                    tile.old = null
                }
                p.clockFrom = p.clock
                swapAt = -1.0
                swap = null
                rested = now
                changes++
            }
            return
        }
        val chosen = swap
        if (chosen != null) {
            val tile = p.tiles[chosen.at]
            if (tile.next?.failed == true) { drop(tile.next); tile.next = null; p.tiles.forEach { x -> x.bigger?.let { b -> stage.loader.drop(b, stage.frame) }; x.bigger = null }; swap = null; rested = now; return }
            if (tile.next?.settled == true && p.tiles.all { it.bigger?.settled != false }) {
                p.tiles.forEachIndexed { i, x ->
                    x.bigger?.let { b -> if (b.bitmap != null) { stage.loader.drop(x.pic, stage.frame); x.pic = b } else stage.loader.drop(b, stage.frame) }
                    x.bigger = null
                    x.from = RectF(x.at)
                    x.to = AlbumStage.rect(chosen.layout.rects[i])
                }
                tile.old = tile.pic
                tile.pic = tile.next!!
                tile.next = null
                tile.changed = ++asked
                p.toneFrom = p.tone
                p.tone = p.toneNow()
                p.clockFrom = p.clock
                p.clock = chosen.layout.clock?.let { AlbumStage.rect(it) }
                swapAt = now
            }
            return
        }
        swapPlan?.let { l ->
            if (!l.done) return
            swapPlan = null
            val found = l.value
            if (found == null) { ask(); return }
            swap = found
            stage.deck.take(found.photo)
            p.tiles.forEachIndexed { i, x ->
                val r = AlbumStage.rect(found.layout.rects[i])
                if (i == found.at) x.next = want(found.photo, max(r.width(), r.height() * found.photo.aspect), max(r.height(), r.width() / found.photo.aspect))
                else {
                    val rw = max(r.width(), r.height() * x.photo.aspect)
                    if (rw > x.pic.w * 1.01f) x.bigger = want(x.photo, rw, rw / x.photo.aspect)
                }
            }
            return
        }
        if (now - rested > stage.hold(REST)) {
            if (changes >= CHANGES) ask() else plansSwap(p)
        }
    }

    private fun ask() {
        val near = stage.deck.ahead(18)
        val clock = stage.look.clock
        val rnd = java.util.Random(stage.rnd.nextLong())
        plan = stage.loader.later {
            AlbumCollage.find(near, 5, 8, w, h, gap, clock, rnd)
                ?: AlbumCollage.find(near, 3, 5, w, h, gap, clock, rnd)
                ?: AlbumCollage.find(near, 2, 7, w, h, gap, false, rnd)
        }
    }

    private fun plansSwap(p: Page) {
        val near = stage.deck.ahead(18).filter { n -> p.tiles.none { it.photo == n } }
        val shown = p.tiles.map { it.photo }
        val ages = p.tiles.map { it.changed }
        val rects = p.tiles.map { RectF(it.at) }
        val newest = ages.max()
        swapPlan = stage.loader.later {
            var best: Swap? = null
            var least = Float.MAX_VALUE
            for (k in shown.indices) for ((i, q) in near.withIndex()) {
                val set = shown.toMutableList().also { it[k] = q }
                val l = AlbumCollage.solve(p.tree, FloatArray(set.size) { set[it].aspect }, IntArray(set.size) { set[it].w }, w, h, gap) ?: continue
                // the longest standing first, the next in the album first, and nobody thrown across the room
                var shift = 0f
                l.rects.forEachIndexed { j, r -> shift += (abs(r[0] - rects[j].left) + abs(r[1] - rects[j].top) + abs(r[2] - rects[j].right) + abs(r[3] - rects[j].bottom)) / w }
                val score = l.score + (if (ages[k] == newest && newest > 0) 3f else 0f) + ages[k].coerceAtMost(1) * 0.3f + i * 0.03f + shift / set.size
                if (score < least) { least = score; best = Swap(k, q, l) }
            }
            best
        }
    }

    private val r = RectF()

    override fun draw(c: Canvas, now: Double) {
        c.drawColor(GROUND)
        val p = page ?: return
        val t = turning
        if (t != null && turnAt >= 0) {
            val k = AlbumStage.ease(((now - turnAt) / TURN).toFloat())
            c.save(); c.translate(-way * k * (w + gap), 0f); paint(c, p, now); c.restore()
            c.save(); c.translate(way * (1f - k) * (w + gap), 0f); paint(c, t, now); c.restore()
        } else paint(c, p, now)
    }

    private fun paint(c: Canvas, p: Page, now: Double) {
        val k = if (swapAt >= 0 && p === page) AlbumStage.ease(((now - swapAt) / SHIFT).toFloat()) else 0f
        for (tile in p.tiles) {
            AlbumStage.lerp(tile.from, tile.to, k, r)
            val old = tile.old
            if (old != null) {
                stage.picture(c, old, r)
                // (the new one comes up as the place is on its way to its shape)
                stage.picture(c, tile.pic, r, AlbumStage.ease((k - 0.15f) / 0.7f))
            } else stage.picture(c, tile.pic, r)
        }
        val a = p.clockFrom
        val b = p.clock
        if (a != null && b != null) {
            AlbumStage.lerp(a, b, k, r)
            clockTile(c, r, if (k > 0f) AlbumStage.mix(p.toneFrom, p.tone, k) else if (swapAt >= 0 && p === page) p.toneFrom else p.tone)
        }
    }

    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The clock's own piece of the collage, in the night of the picture that leads. */
    private fun clockTile(c: Canvas, r: RectF, tone: Int) {
        plate.color = AlbumStage.mix(tone, 0xFF0B1226.toInt(), 0.55f)
        c.drawRect(r, plate)
        c.save()
        c.clipRect(r)
        stage.glow(c, r.left, r.top, r.width() * 0.9f, r.height() * 1.1f, Color.WHITE, 0.10f)
        c.restore()
        val (time, date) = stage.clockWords()
        val pad = min(r.width() * 0.1f, r.height() * 0.13f)
        val ink = stage.ink
        val small = stage.small
        ink.textAlign = Paint.Align.LEFT
        small.textAlign = Paint.Align.LEFT
        ink.color = Color.WHITE
        small.color = Color.WHITE
        ink.textSize = 100f
        val fit = 100f * (r.width() - 2 * pad) / ink.measureText(time)
        ink.textSize = min(fit * 0.86f, r.height() * 0.42f)
        small.textSize = 100f
        small.textSize = min(100f * (r.width() - 2 * pad) / small.measureText(date), min(ink.textSize * 0.27f, 52f * s))
        c.drawText(date, r.left + pad, r.bottom - pad, small.apply { alpha = 205 })
        c.drawText(time, r.left + pad - ink.textSize * 0.05f, r.bottom - pad - small.textSize * 1.55f, ink)
    }

    /** Another collage. One asked for while the pictures are moving comes as soon as they stand. */
    override fun turn(by: Int, now: Double) { way = if (by < 0) -1 else 1; queued = true }

    private fun renew() {
        queued = false
        swap?.let { s0 -> page?.tiles?.get(s0.at)?.next?.let { drop(it) }; page?.tiles?.forEach { x -> x.next = null; x.bigger?.let { b -> stage.loader.drop(b, stage.frame) }; x.bigger = null } }
        swap = null
        swapPlan = null
        ask()
    }

    private fun clear(p: Page) = p.tiles.forEach { t -> drop(t.pic); drop(t.old); drop(t.next); t.bigger?.let { stage.loader.drop(it, stage.frame) } }

    override fun leave() {
        page?.let { clear(it) }
        turning?.let { clear(it) }
        page = null
        turning = null
    }

    private companion object {
        const val GROUND = 0xFF05070C.toInt()
        const val REST = 6.5f
        const val SHIFT = 2.0
        const val TURN = 2.6
        const val CHANGES = 6
    }
}
