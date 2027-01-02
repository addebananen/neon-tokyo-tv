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
    // (a few large, some, or many small: how much of the screen the largest is to have goes with it)
    private val few = if (stage.look.many < 0) 3 else if (stage.look.many > 0) 9 else 5
    private val most = if (stage.look.many < 0) 4 else if (stage.look.many > 0) 13 else 8
    private val share = if (stage.look.many < 0) 0.46f else if (stage.look.many > 0) 0.18f else 0.3f
    private var now = 0.0
    private var page: Page? = null
    /** What comes next and what was there before, both read and waiting: a press is answered in the next frame. */
    private var ahead: Page? = null
    private var behind: Page? = null
    /** The one coming in, and how far it has come (0..1). */
    private var turning: Page? = null
    private var turned = 0f
    private var turnFor = TURN
    private var way = 1
    private var plan: AlbumLoader.Later<Pair<AlbumCollage.Layout, List<Photo>>?>? = null
    private var askAt = 0.0
    private class Swap(val at: Int, val photo: Photo, val layout: AlbumCollage.Layout)
    private var swapPlan: AlbumLoader.Later<Swap?>? = null
    private var swap: Swap? = null
    /** How far the pictures have moved to make room (0..1), or -1 while they stand. */
    private var swapped = -1f
    private var rested = 0.0
    private var changes = 0
    private var asked = 0
    /** Presses not yet answered: on (more than 0) or back (less). */
    private var owed = 0
    private var tries = 0
    // Farther back only how a collage was laid is kept, not its pictures
    private class Laid(val tree: AlbumCollage.Cut, val photos: List<Photo>, val rects: List<RectF>, val clock: RectF?)
    private val history = ArrayDeque<Laid>()

    /** No collage can be made of what there is: too few pictures, or too small. */
    var hopeless = false
        private set

    override val ready get() = page != null
    override val leading get() = page?.tiles?.maxByOrNull { it.at.width() * it.at.height() }?.photo
    override fun shown(each: (Photo) -> Unit) { page?.tiles?.forEach { t -> each(t.photo); t.old?.let { each(it.photo) } }; turning?.tiles?.forEach { each(it.photo) } }
    override val calm get() = turning == null && swapped < 0f
    override val moving get() = turning != null || swapped >= 0f || fresh
    /** A sharper reading has just taken a picture's place: drawn once more. */
    private var fresh = false

    private fun laid(tree: AlbumCollage.Cut, photos: List<Photo>, rects: List<RectF>, clock: RectF?) = Page(tree, photos.mapIndexed { i, q ->
        take(q)
        val r = rects[i]
        Tile(want(q, max(r.width(), r.height() * q.aspect), max(r.height(), r.width() / q.aspect)), r)
    }, clock)

    /** One laid earlier, its pictures read anew; null when one of them is no longer in the album. */
    private fun again(l: Laid): Page? = if (l.photos.any { !stage.deck.has(it) }) null else laid(l.tree, l.photos, l.rects, l.clock)

    override fun step(now: Double, dt: Float) {
        this.now = now
        fresh = false
        val p = page
        // (each picture read anew for the size it came to stand in: one that had been larger stayed softened by it)
        if (p != null && swap == null && swapped < 0f) p.tiles.forEach { x -> x.bigger?.let { b -> if (b.settled) { sharpen(x); fresh = true } } }
        // The next collage: thought out beside the show and its pictures read, long before it is wanted
        plan?.let { l ->
            if (!l.done) return@let
            plan = null
            val found = l.value
            if (found == null) { if (p == null) hopeless = true; askAt = now + 6; return@let }
            val (layout, photos) = found
            ahead = laid(layout.tree, photos, photos.indices.map { AlbumStage.rect(layout.rects[it]) }, layout.clock?.let { AlbumStage.rect(it) })
        }
        // (one that can't be read would leave a hole: another collage, without it)
        ahead?.let { n -> if (n.settled && n.tiles.any { it.pic.failed } && tries++ < 4) { clear(n); ahead = null } else if (n.settled) tries = 0 }
        if (ahead == null && plan == null && now >= askAt && !hopeless && turning == null) ask()
        if (p == null) {
            val first = ahead ?: return
            if (first.settled) { page = first; ahead = null; rested = now; askAt = now + 1.5 }
            return
        }
        if (behind == null && turning == null && ahead?.settled == true) while (behind == null && history.isNotEmpty()) behind = again(history.removeLast())

        // The whole screen on to the next, or back to the one before
        val t = turning
        if (t != null) {
            turned += dt / (if (owed != 0) 0.3f else turnFor)
            if (turned < 1f) return
            if (way > 0) { behind?.let { b -> history.addLast(Laid(b.tree, b.tiles.map { it.photo }, b.tiles.map { it.to }, b.clock)); clear(b) }; behind = p }
            else { ahead?.let { clear(it) }; ahead = p }
            while (history.size > 30) history.removeFirst()
            page = t
            turning = null
            changes = 0
            rested = now
            return
        }
        // One picture changed: chosen beside the show, read, then all move to where they fit it
        if (swapped >= 0f) {
            swapped += dt / (if (owed != 0) 0.3f else SHIFT)
            if (swapped < 1f) return
            settle(p)
            rested = now
            changes++
            return
        }
        if (owed < 0 && behind == null && history.isEmpty()) owed = 0
        val rest = now - rested > stage.hold(REST)
        if (owed != 0 || (rest && changes >= CHANGES && goes)) {
            val next = if (owed < 0) behind else ahead
            if (next?.settled != true) return
            unplan(p)
            way = if (owed < 0) -1 else 1
            if (way < 0) behind = null else ahead = null
            turnFor = if (owed != 0) 0.55f else TURN
            owed -= Integer.signum(owed)
            turned = 0f
            turning = next
            return
        }
        val chosen = swap
        if (chosen != null) {
            val tile = p.tiles[chosen.at]
            if (tile.next?.failed == true) { unplan(p); rested = now; return }
            if (tile.next?.settled == true && p.tiles.all { it.bigger?.settled != false }) {
                p.tiles.forEachIndexed { i, x ->
                    sharpen(x)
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
                swapped = 0f
            }
            return
        }
        swapPlan?.let { l ->
            if (!l.done) return
            swapPlan = null
            val found = l.value
            if (found == null) { changes = CHANGES; return }
            swap = found
            take(found.photo)
            p.tiles.forEachIndexed { i, x ->
                val r = AlbumStage.rect(found.layout.rects[i])
                if (i == found.at) x.next = want(found.photo, max(r.width(), r.height() * found.photo.aspect), max(r.height(), r.width() / found.photo.aspect))
                else {
                    val rw = max(r.width(), r.height() * x.photo.aspect)
                    x.bigger?.let { stage.loader.drop(it, stage.frame) }
                    x.bigger = null
                    if (rw > x.pic.w * 1.01f) x.bigger = want(x.photo, rw, rw / x.photo.aspect)
                }
            }
            return
        }
        if (rest && !closing) plansSwap(p)
    }

    private fun sharpen(x: Tile) {
        x.bigger?.let { b -> if (b.bitmap != null) { stage.loader.drop(x.pic, stage.frame); x.pic = b } else stage.loader.drop(b, stage.frame) }
        x.bigger = null
    }

    /** Everything stands where it was going. */
    private fun settle(p: Page) {
        p.tiles.forEach { tile ->
            tile.at = tile.to
            tile.from = RectF(tile.at)
            tile.old?.let { drop(it) }
            tile.old = null
            val rw = max(tile.at.width(), tile.at.height() * tile.photo.aspect)
            if (tile.bigger == null && abs(rw - tile.pic.w) > max(2f, tile.pic.w * 0.004f)) tile.bigger = want(tile.photo, rw, rw / tile.photo.aspect)
        }
        p.clockFrom = p.clock
        p.toneFrom = p.tone
        swapped = -1f
        swap = null
    }

    /** The picture about to be changed isn't, after all. */
    private fun unplan(p: Page) {
        p.tiles.forEach { x -> drop(x.next); x.next = null; x.bigger?.let { b -> stage.loader.drop(b, stage.frame) }; x.bigger = null }
        swap = null
        swapPlan = null
    }

    private fun ask() {
        // (those of its thread alone while there are enough of them for a collage: one from elsewhere and the thread is not told)
        val near = nextUp(18, few + 1)
        val must = lead
        val clock = stage.look.clock
        val rnd = java.util.Random(stage.rnd.nextLong())
        val many = stage.look.many
        plan = stage.loader.later {
            // (with the picture handed over from the view before, if any collage of this few has room for it)
            (if (must == null) null else (0 until 6).firstNotNullOfOrNull { AlbumCollage.find(near.take(if (many < 0) 9 else 12), few, most, w, h, gap, clock, rnd, 300, share)?.takeIf { (_, photos) -> must in photos } })
                ?: AlbumCollage.find(near, few, most, w, h, gap, clock, rnd, if (many > 0) 1600 else 900, share)
                ?: AlbumCollage.find(near, 5, 8, w, h, gap, clock, rnd)
                ?: AlbumCollage.find(near, 3, 5, w, h, gap, clock, rnd)
                ?: AlbumCollage.find(near, 2, 7, w, h, gap, false, rnd)
        }
    }

    private fun plansSwap(p: Page) {
        val near = ahead(18, 3).filter { n -> p.tiles.none { it.photo == n } }
        val shown = p.tiles.map { it.photo }
        val ages = p.tiles.map { it.changed }
        val rects = p.tiles.map { RectF(it.at) }
        val newest = ages.max()
        val stays = keep
        swapPlan = stage.loader.later {
            var best: Swap? = null
            var least = Float.MAX_VALUE
            for (k in shown.indices) if (shown[k] != stays) for ((i, q) in near.withIndex()) {
                val set = shown.toMutableList().also { it[k] = q }
                val l = AlbumCollage.solve(p.tree, FloatArray(set.size) { set[it].aspect }, IntArray(set.size) { set[it].w }, w, h, gap, lead = share) ?: continue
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

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        val tile = page?.takeIf { turning == null }?.tiles?.firstOrNull { it.photo == p && it.old == null } ?: return false
        return out.set(tile.pic, AlbumStage.lerp(tile.from, tile.to, if (swapped >= 0f) AlbumStage.ease(swapped) else 0f, r))
    }

    override fun draw(c: Canvas, now: Double) {
        c.drawColor(GROUND)
        val p = page ?: return
        val t = turning
        if (t != null) {
            val k = if (turnFor < 1f) AlbumStage.land(turned) else AlbumStage.ease(turned)
            c.save(); c.translate(-way * k * (w + gap), 0f); paint(c, p, now); c.restore()
            c.save(); c.translate(way * (1f - k) * (w + gap), 0f); paint(c, t, now); c.restore()
        } else paint(c, p, now)
    }

    private fun paint(c: Canvas, p: Page, now: Double) {
        val k = if (swapped >= 0f && p === page) AlbumStage.ease(swapped) else 0f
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
            clockTile(c, r, if (k > 0f) AlbumStage.mix(p.toneFrom, p.tone, k) else if (swapped >= 0f && p === page) p.toneFrom else p.tone)
        }
    }

    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The clock's own piece of the collage, in the night of the picture that leads. */
    private fun clockTile(c: Canvas, r: RectF, tone: Int) {
        // (a piece of the collage, in a picture's own colour: it was the same navy whatever lay round it, critic 8)
        plate.color = AlbumStage.mix(AlbumStage.shade(tone, min(0.62f, 82f / (Color.red(tone) * 0.3f + Color.green(tone) * 0.59f + Color.blue(tone) * 0.11f).coerceAtLeast(1f))), 0xFF0B1226.toInt(), 0.22f)
        c.drawRect(r, plate)
        c.save()
        c.clipRect(r)
        stage.glow(c, r.left, r.top, r.width() * 0.9f, r.height() * 1.1f, Color.WHITE, 0.10f)
        c.restore()
        stage.clockAt = "plate"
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
        // (about the same from collage to collage, however large its part)
        ink.textSize = min(min(fit * 0.86f, r.height() * 0.42f), 164f * s)
        small.textSize = 100f
        small.textSize = min(100f * (r.width() - 2 * pad) / small.measureText(date), min(ink.textSize * 0.27f, 52f * s))
        // (what they have in common stands under the date, as in every other view; the clock makes room as that comes and goes)
        var foot = r.bottom - pad
        stage.told?.takeIf { stage.look.dates }?.let { t ->
            val size = min(small.textSize * 1.13f, small.textSize * (r.width() - 2 * pad) / small.measureText(t.title))
            if (r.height() - 2 * pad - ink.textSize * 0.8f - small.textSize * 1.6f > size * 1.3f) {
                val time = ink.textSize
                ink.textSize = size
                ink.alpha = (245 * stage.toldBy * stage.fine * stage.clockBy * stage.saidBy).toInt()
                c.drawText(t.title, r.left + pad, foot, ink)
                ink.textSize = time
                foot -= size * 1.35f * stage.toldBy
            }
        }
        ink.alpha = (255 * stage.clockBy).toInt()
        c.drawText(date, r.left + pad, foot, small.apply { alpha = (205 * stage.fine * stage.clockBy).toInt() })
        c.drawText(time, r.left + pad - ink.textSize * 0.05f, foot - small.textSize * 1.55f, ink)
    }

    /** The next collage, or the one before. Asked for while the pictures are moving it comes as soon as they stand, and they hurry. */
    override fun turn(by: Int, now: Double) {
        if (by < 0 && behind == null && history.isEmpty() && !(turning != null && way > 0)) return
        owed = if (by * owed < 0) by else (owed + by).coerceIn(-2, 2)
    }

    private fun clear(p: Page) = p.tiles.forEach { t -> drop(t.pic); drop(t.old); drop(t.next); t.bigger?.let { stage.loader.drop(it, stage.frame) } }

    override fun leave() {
        listOfNotNull(page, turning, ahead, behind).forEach { clear(it) }
        page = null; turning = null; ahead = null; behind = null
        history.clear()
    }

    private companion object {
        const val GROUND = 0xFF05070C.toInt()
        const val REST = 6.5f
        const val SHIFT = 2.0f
        const val TURN = 2.6f
        const val CHANGES = 6
    }
}
