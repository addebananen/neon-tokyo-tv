package com.lumera.app.album

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Full picture: one at a time over the whole screen, pixel for pixel. One larger than the screen is
 * looked over slowly toward what it is of, a panorama walked along from end to end; upright ones stand
 * two or three side by side, as the screen is wide, or one stands whole beside what it is of seen close.
 * A wide one a little short of the screen fills it within a paper edge, one with fewer pixels hangs by
 * itself as large as it is, and only those that wouldn't fill half of it hang together. An edge is the screen's own, a hair of night between
 * two, or white paper: no picture melts into what is round it (whole-OS critic, round 70).
 */
internal class FullScene(stage: AlbumStage) : AlbumScene(stage) {
    /** [from], [to]: for a part of a picture seen close, which point of it stands in the corner of [r] as it comes and as it goes. */
    private class Piece(val pic: Pic, val r: RectF, val from: android.graphics.PointF? = null, val to: android.graphics.PointF? = null)
    private inner class Page(val pieces: List<Piece>, val kind: Kind, val from: Float, val to: Float, val zoomFrom: Float, val zoomTo: Float, corner: Pair<AlbumStage.Corner, Boolean>? = null, /** A panorama, gone along from one end to the other. */ val walked: Boolean = false) {
        /** What fills the screen round one that can't: the colours along its own edges, carried on. */
        /** It doesn't reach the edges of the screen: there is paper round it, and its light round that. */
        val inset = kind == Kind.Fill && pieces[0].r.left > 0f
        val light = if (kind == Kind.Hung || inset) pieces[0].let { stage.loader.later { AlbumWall(it.pic.photo, stage.w, stage.h) { p, w, h -> stage.loader.now(p, w, h) }.light(it.r, LIGHT) } } else null
        var since = -1.0
        val lead get() = pieces.first().pic.photo
        val settled get() = pieces.all { it.pic.settled } && light?.done != false
        val spot = corner ?: when (kind) { Kind.Fill -> stage.quietCorner(listOf(seen(pieces[0], to)), listOf(seen(pieces[0], from)), RectF(pieces[0].r.left, pieces[0].r.top, pieces[0].r.left, pieces[0].r.top)); Kind.Row -> stage.quietCorner(pieces.map { seen(it) }); else -> AlbumStage.Corner.BottomLeft to false }
        // (a row of several says when only if it is true of them all)
        // (its own words are on its paper where it has that, else under the clock)
        private var told: String? = null
        private var toldOf: Any? = this
        /** What somebody has written on it, for under the clock. */
        var own: String? = null
            private set
        val caption: String? get() {
            if (toldOf !== lead.words) {
                toldOf = lead.words
                val of = pieces.map { p -> stage.whenFor(p.pic.photo) }
                own = lead.words?.takeIf { kind != Kind.Hung && pieces.all { p -> p.pic.photo.words == it } }
                told = of[0]?.takeIf { of.distinct().size == 1 }
            }
            return told
        }
        var fade = FADE
        /** 0..1 as it comes in over the one before. */
        var k = 0f
        // (as long as a panorama is, at a stroll)
        val life = (if (walked) max(stage.hold(HOLD), (pieces.sumOf { it.pic.w } - w) / (STROLL * s) * stage.hold(1f)) else stage.hold(HOLD)) + 2 * FADE
    }

    private enum class Kind { Fill, Row, Near, Hung }

    /** Where all of [p]'s picture lies, seen through its own place on the screen. */
    private fun seen(p: Piece, pan: Float? = null): AlbumStage.Seen {
        val photo = p.pic.photo
        val k = max(p.r.width() / photo.w, p.r.height() / photo.h)
        val pw = photo.w * k
        val ph = photo.h * k
        val x = (pw - p.r.width()) * (pan ?: ((photo.fx * pw - p.r.width() / 2) / max(1f, pw - p.r.width())).coerceIn(0f, 1f))
        val y = (ph - p.r.height()) * (pan ?: ((photo.fy * ph - p.r.height() * 0.42f) / max(1f, ph - p.r.height())).coerceIn(0f, 1f))
        return AlbumStage.Seen(photo, RectF(p.r.left - x, p.r.top - y, p.r.left - x + pw, p.r.top - y + ph), p.r)
    }

    private var now = 0.0
    private var page: Page? = null
    /** What Right gives and what Left gives, both read and waiting: a press is answered in the next frame. */
    private var ahead: Page? = null
    private var behind: Page? = null
    /** The one on its way out: it stands on in [ahead] or [behind]. */
    private var before: Page? = null
    /** Presses of the remote not yet answered: on (more than 0) or back (less). */
    private var owed = 0
    // Farther away than the one next to it only how a page was laid is kept, not its pictures
    private val history = ArrayDeque<Page>()
    private val onward = ArrayDeque<Page>()
    private var wayBack: Photo? = null
    private var turned = 0
    private var upright = 0
    private var held: Photo? = null
    /** The one likely to be held after it, read meanwhile. */
    private var likely: Photo? = null

    /** [photo] at once, by itself, and nothing after it until another is asked for: what the album page looks at. */
    fun hold(photo: Photo, then: Photo? = null) {
        likely = then?.takeIf { it != photo }
        if (held == photo) return
        held = photo
        // (the one that was thought to come next, and it is read)
        ahead?.takeIf { it !== before && it.pieces.size == 1 && it.lead == photo }?.let { wayBack = null; onward.clear(); owed = 1; return }
        if (before != null && before === ahead) before = null
        let(ahead)
        ahead = null
        onward.clear()
        // (back to the one it came from, which is still read)
        val b = behind?.takeIf { it.pieces.size == 1 && it.lead == photo && it.settled }
        if (b != null) { behind = null; ahead = b; wayBack = null } else wayBack = photo
        owed = 1
    }

    override val ready get() = page != null
    override val leading get() = (page ?: ahead)?.lead
    override fun shown(each: (Photo) -> Unit) { page?.pieces?.forEach { each(it.pic.photo) }; before?.pieces?.forEach { each(it.pic.photo) } }
    override val calm get() = (page?.k ?: 0f) >= 1f
    override val moving: Boolean
        get() {
            val p = page ?: return true
            return p.k < 1f || before != null || (p.kind == Kind.Hung && !stage.look.still) || (p.kind == Kind.Near && !stage.look.still && now - p.since < p.life) || ((p.from != p.to || p.zoomFrom != p.zoomTo) && now - p.since < p.life)
        }

    private fun let(p: Page?) { p?.pieces?.forEach { drop(it.pic) } }

    /** [p] laid as it was, its pictures read anew; null when one of them is no longer in the album. */
    private fun again(p: Page): Page? {
        if (p.pieces.any { !stage.deck.has(it.pic.photo) }) return null
        return Page(p.pieces.map { take(it.pic.photo); Piece(want(it.pic.photo, it.pic.w.toFloat(), it.pic.h.toFloat()), it.r, it.from, it.to) }, p.kind, p.from, p.to, p.zoomFrom, p.zoomTo, p.spot, p.walked)
    }

    override fun step(now: Double, dt: Float) {
        this.now = now
        if (ahead == null) {
            while (ahead == null && held == null && onward.isNotEmpty()) ahead = again(onward.removeFirst())
            if (ahead == null && held != null && wayBack == null && (page?.k ?: 0f) >= 1f && page?.lead == held) likely?.let { wayBack = it; likely = null }
            if (ahead == null && (held == null || wayBack != null)) ahead = compose()
        }
        // (the one before is read once the one on the screen has come, never in its way)
        if (behind == null && held == null && (page?.k ?: 0f) >= 1f && ahead?.settled != false) while (behind == null && history.isNotEmpty()) behind = again(history.removeLast())
        val p = page
        // (someone going through them quickly: the one on its way in gets there sooner, and never jumps)
        if (p != null && p.k < 1f) p.k = (p.k + dt / (if (owed != 0) 0.18f else p.fade)).coerceAtMost(1f)
        if (p == null || p.k >= 1f) before = null
        if (owed < 0 && behind == null && history.isEmpty()) owed = 0
        val back = owed < 0
        val next = if (back) behind else ahead
        val due = p == null || owed != 0 || (held == null && goes && now - p.since > p.life - FADE)
        if (next == null || !next.settled || !due || (p != null && p.k < 1f)) return
        // (a picture that can't be read is passed over)
        if (next.pieces.all { it.pic.failed }) { let(next); if (back) behind = null else ahead = null; return }
        if (back) { ahead?.let { onward.addFirst(it); let(it) }; ahead = p; behind = null }
        else { behind?.let { history.addLast(it); let(it) }; behind = p; ahead = null }
        while (history.size > 40) history.removeFirst()
        while (onward.size > 40) onward.removeLast()
        before = p
        page = next
        next.since = now
        if (next.kind == Kind.Near) android.util.Log.i("Album", "full: whole beside its own close part")
        next.fade = if (held != null || owed != 0) 0.3f else FADE
        // (the first there is stands there as the show opens on it)
        next.k = if (p == null) 1f else 0f
        owed -= Integer.signum(owed)
    }

    private fun compose(): Page? {
        if (stage.deck.size == 0) return null
        val near = nextUp(14, 3)
        val p = wayBack?.also { wayBack = null } ?: near.first()
        val cover = max(w / p.w, h / p.h)
        val shown = (w * h) / (p.w * cover * p.h * cover)
        // A panorama with the height for it: the whole of it is seen, from the one end to the other
        if (cover <= 1.004f && shown < 0.62f && p.w > p.h && p.w * cover <= w * PANORAMA && !stage.look.still) {
            take(p)
            val r = RectF(0f, 0f, w, h)
            turned++
            val on = if (turned % 2 == 0) 0f else 1f
            // (read in strips: no graphics memory holds one that long in one piece)
            val full = Math.round(p.w * cover)
            val n = kotlin.math.ceil(full / (w * 1.05f)).toInt()
            val strips = (0 until n).map { i ->
                val a = full * i / n
                if (i > 0) take(p)
                Piece(want(p.slice(full, a), (full * (i + 1) / n - a).toFloat(), h), r)
            }
            return Page(strips, Kind.Fill, on, 1f - on, 1f, 1f, stage.quietCorner((0..4).map { seen(strips[0], it / 4f) }), walked = true)
        }
        if (cover <= 1.004f && shown >= 0.62f) {
            take(p)
            // Looked over along the side that doesn't fit, a hand's breadth at most, ending on what it is
            // of; with pixels to spare it also comes a little nearer, never past its own
            val zoom = min(1f / cover, 1.06f).let { if (it < 1.02f || stage.look.still) 1f else it }
            val pic = want(p, p.w * cover * zoom, p.h * cover * zoom)
            val over = max(p.w * cover - w, p.h * cover - h)
            val wide = p.w * cover - w > p.h * cover - h
            val best = if (over < 2f) 0.5f
            else if (wide) ((p.fx * p.w * cover - w / 2) / over).coerceIn(0f, 1f)
            else highest(p, cover, h, over).first
            val travel = if (stage.look.still || over < 2f) 0f else min(1f, 250f * s / over)
            val from = if (best > 0.5f) best - travel else best + travel
            turned++
            val nearer = turned % 2 == 0
            return Page(listOf(Piece(pic, RectF(0f, 0f, w, h))), Kind.Fill, from.coerceIn(0f, 1f), best, if (nearer) 1f else zoom, if (nearer) zoom else 1f)
        }
        // A little short of the screen: it fills it all the same, pixel for pixel within an edge of paper
        val short = max((w - p.w) / 2, (h - p.h) / 2)
        if (p.w > p.h && short > 0f && short <= w * 0.052f) {
            val rw = w - 2 * short
            val rh = h - 2 * short
            val k = max(rw / p.w, rh / p.h)
            if (rw * rh / (p.w * k * p.h * k) >= 0.62f) {
                val over = p.h * k - rh
                val (best, all) = if (over < 2f) 0.5f to true else highest(p, k, rh, over)
                val travel = if (stage.look.still || over < 2f) 0f else min(1f, 110f * s / over)
                // (somebody's head would be cut off: it hangs whole instead)
                if (all) return Page(listOf(Piece(want(p.also { take(it) }, p.w * k, p.h * k), AlbumStage.rect(floatArrayOf(short, short, w - short, h - short)))), Kind.Fill, (if (best > 0.5f) best - travel else best + travel).coerceIn(0f, 1f), best, 1f, 1f)
            }
        }
        // One with pixels to spare stands whole beside what it is of, seen close; every other time, where it has company
        if (held == null && p.aspect < 0.9f && upright++ % 2 == 0) near(p)?.let { return it }
        // Two or three side by side, each whole or nearly, none larger than it is
        (if (held != null) null else row(p, near) ?: (if (thread != null) row(p, stage.deck.ahead(14)) else null))?.let { (photos, layout) ->
            return Page(photos.mapIndexed { i, q ->
                take(q)
                val r = AlbumStage.rect(layout.rects[i])
                Piece(want(q, max(r.width(), r.height() * q.aspect), max(r.height(), r.width() / q.aspect)), r)
            }, Kind.Row, 0f, 0f, 1f, 1f)
        }
        // Those that wouldn't fill half the screen hang together on one line, none larger than it is: one alone left three
        // quarters of it to its light (critic 6, 7). Any larger hangs by itself (whole-OS critic, round 71)
        if (held == null) (group(p, near) ?: near(p))?.let { return it }
        take(p)
        // (an upright one as high as leaves the words under it their room)
        // (beside the clock there is room for it to hang higher than over it)
        val fit = min(1f, max(min(w * (if (p.aspect > 2.4f) 0.9f else 0.72f) / p.w, h * (if (p.upright) 0.82f else 0.76f) / p.h), if (stage.look.clock) min((w - 940f * s) / p.w, h * 0.86f / p.h) else min(w * 0.86f / p.w, h * 0.86f / p.h)))
        val pw = p.w * fit
        val ph = p.h * fit
        // (a wide one steps aside for the clock in the corner rather than hang over it)
        val left = if (stage.look.clock) max((w - pw) / 2, min(780f * s, w - pw - 160f * s)) else (w - pw) / 2
        // (a little over the middle, where pictures hang)
        val top = (h * 0.465f - ph / 2).coerceIn(90f * s, max(90f * s, h - ph - 200f * s))
        return Page(listOf(Piece(want(p, pw, ph), AlbumStage.rect(floatArrayOf(left, top, left + pw, top + ph)))), Kind.Hung, 0f, 0f, 1f, 1f)
    }

    /**
     * [p], an upright one of somebody, as high as the screen and whole, and in the rest of it they themselves, seen nearly
     * twice as large or more: none of it larger than it is. Null where it hasn't the pixels for that, where they don't
     * fit, or where there is nobody in it: a street or a vase beside itself was the same picture twice (critic 8).
     */
    private fun near(p: Photo): Page? {
        val gap = 14f * s
        val wide = Math.round(h * p.aspect).toFloat()
        val rest = w - wide - gap
        if (p.h < h || rest < w * 0.42f) return null
        val whole = h / p.h
        val heads = p.heads?.takeIf { it.size >= 3 } ?: return null
        val least = max(whole * 1.8f, max(rest / p.w, h / p.h))
        if (least > 1f) return null
        // (all of them with their hair and their chins)
        val n = heads.size / 3
        fun d(i: Int) = heads[i * 3 + 2] * p.w
        val box = RectF((0 until n).minOf { heads[it * 3] * p.w - d(it) * 1.7f }, (0 until n).minOf { heads[it * 3 + 1] * p.h - d(it) * 2.4f }, (0 until n).maxOf { heads[it * 3] * p.w + d(it) * 1.7f }, (0 until n).maxOf { heads[it * 3 + 1] * p.h + d(it) * 2.4f })
        if (box.width() * least > rest * 0.94f || box.height() * least > h * 0.86f) return null
        val k = min(rest * 0.6f / box.width(), h * 0.5f / box.height()).coerceIn(least, min(1f, max(least, whole * 2.8f)))
        val pw = p.w * k
        val ph = p.h * k
        fun left(x: Float) = Math.round((x * k - rest / 2).coerceIn(0f, max(0f, pw - rest - 1f))).toFloat()
        fun top(y: Float, at: Float) = Math.round((y * k - h * at).coerceIn(0f, max(0f, ph - h - 1f))).toFloat()
        val x = left(box.centerX())
        val y = top(box.centerY(), 0.44f)
        // (it comes from a little under or over, and ends on them)
        val travel = if (stage.look.still) 0f else 130f * s
        val from = if (y >= travel) y - travel else min(y + travel, max(y, ph - h - 1f))
        // (the whole one to the left or to the right: wherever the clock finds a corner of the screen with nobody in it, and a quiet one)
        val (one, two) = listOf(true, false).map { onLeft ->
            val a = if (onLeft) RectF(0f, 0f, wide, h) else RectF(w - wide, 0f, w, h)
            val b = if (onLeft) RectF(wide + gap, 0f, w, h) else RectF(0f, 0f, rest, h)
            stage.quietest(listOf(AlbumStage.Seen(p, a, a), AlbumStage.Seen(p, RectF(b.left - x, -y, b.left - x + pw, ph - y), b)))
        }
        val first = one.cost <= two.cost + 0.05f
        val corner = (if (first) one else two).let { it.corner to it.dark }
        take(p); take(p)
        val a = if (first) RectF(0f, 0f, wide, h) else RectF(w - wide, 0f, w, h)
        val b = if (first) RectF(wide + gap, 0f, w, h) else RectF(0f, 0f, rest, h)
        return Page(listOf(Piece(want(p, wide, h), a), Piece(want(p, pw, ph), b, android.graphics.PointF(x, from), android.graphics.PointF(x, y))), Kind.Near, 0f, 0f, 1f, 1f, corner)
    }

    /**
     * Which part of [p], [k] times its own size, stands on a screen [high] where [over] of it doesn't fit: what it is of a
     * little over the middle, and everybody with their hair on; and whether they all have room.
     */
    private fun highest(p: Photo, k: Float, high: Float, over: Float): Pair<Float, Boolean> {
        var top = p.fy * p.h * k - high * 0.42f
        val heads = p.heads?.takeIf { it.size >= 3 }
        var all = true
        if (heads != null) {
            val n = heads.size / 3
            val first = (0 until n).minOf { (heads[it * 3 + 1] * p.h - heads[it * 3 + 2] * p.w * 2.6f) * k }.coerceAtLeast(0f)
            val last = (0 until n).maxOf { (heads[it * 3 + 1] * p.h + heads[it * 3 + 2] * p.w * 1.8f) * k }.coerceAtMost(p.h * k)
            all = last - first <= high
            top = top.coerceAtLeast(last - high).coerceAtMost(first)
        }
        return (top / over).coerceIn(0f, 1f) to all
    }

    /** Whether [p] wouldn't fill half of the screen by itself. */
    private fun small(p: Photo) = p.w < w * 0.5f && p.h < h
    /** As large as it hangs among others: its own size, or as high as the wall has room for. */
    private fun high(p: Photo) = min(1f, h * 0.68f / p.h)

    private fun group(p: Photo, near: List<Photo>): Page? {
        if (!small(p)) return null
        val between = 190f * s
        val most = w - 2 * 170f * s
        val all = arrayListOf(p)
        // (they make room for each other, a fifth at the most)
        fun room(l: List<Photo>) = (most - between * (l.size - 1)) / l.sumOf { (it.w * high(it)).toDouble() }.toFloat()
        for (q in near) if (q != p && all.size < 3 && small(q) && room(all + q) >= 0.8f) all.add(q)
        if (all.size < 2) return null
        val k = min(1f, room(all))
        // (the one it is of in the middle of three)
        if (all.size == 3) { all.add(1, all.removeAt(0)) }
        var x = (w - all.sumOf { (it.w * high(it) * k).toDouble() }.toFloat() - between * (all.size - 1)) / 2
        return Page(all.map { q ->
            take(q)
            // (a little over the middle, where pictures hang, and clear of the clock under them)
            val qw = q.w * high(q) * k
            val qh = q.h * high(q) * k
            val top = h * 0.445f - qh / 2
            Piece(want(q, qw, qh), AlbumStage.rect(floatArrayOf(x, top, x + qw, top + qh))).also { x += qw + between }
        }, Kind.Hung, 0f, 0f, 1f, 1f)
    }

    private fun row(p: Photo, near: List<Photo>): Pair<List<Photo>, AlbumCollage.Layout>? {
        // (only upright ones, and the square: a wide one is never half of a pair)
        if (p.aspect >= 1.2f) return null
        val others = near.filter { it != p && it.aspect < 1.2f }
        val gap = 14f * s
        fun of(photos: List<Photo>): AlbumCollage.Layout? = AlbumCollage.solve(
            AlbumCollage.Cut.Split(true, photos.indices.map { AlbumCollage.Cut.Leaf(it) }),
            FloatArray(photos.size) { photos[it].aspect }, IntArray(photos.size) { photos[it].w }, w, h, gap, crop = 0.14f, smallest = 0.1f
        )
        var best: Pair<List<Photo>, AlbumCollage.Layout>? = null
        var least = Float.MAX_VALUE
        fun weigh(photos: List<Photo>, late: Int) {
            val l = of(photos) ?: return
            val sc = l.score + late * 0.02f
            if (sc < least) { least = sc; best = photos to l }
        }
        for (i in others.indices) {
            weigh(listOf(p, others[i]), i)
            for (j in i + 1 until others.size) weigh(listOf(p, others[i], others[j]), i + j)
        }
        return best
    }

    override fun draw(c: Canvas, now: Double) {
        val p = page
        if (p == null) { c.drawColor(Color.BLACK); return }
        val k = AlbumStage.ease(p.k)
        val b = before
        // (two that hang in their own light never through each other: the one is gone as the other comes, the light goes over)
        val hang = b != null && b.kind in HANGS && p.kind in HANGS
        if (b != null && k < 1f) paint(c, b, now, 1f, if (hang) 1f - AlbumStage.ease(p.k * 2f) else 1f) else if (k < 1f) c.drawColor(Color.BLACK)
        paint(c, p, now, k, if (hang && k < 1f) AlbumStage.ease(p.k * 2f - 1f) else k)
        // The clock moves with the picture: gone from one corner as it comes in another
        val same = b != null && b.spot == p.spot && b.caption == p.caption && b.own == p.own && margin(b) == margin(p)
        if (b != null && k < 1f && !same) stage.clock(c, b.spot.first, 1f - AlbumStage.ease(p.k * 2f), b.spot.second, shade = shade(b), caption = b.caption, margin = margin(b), own = b.own)
        stage.clock(c, p.spot.first, if (same || b == null) (if (b == null) k else 1f) else AlbumStage.ease(p.k * 2f - 1f), p.spot.second, shade = shade(p), caption = p.caption, margin = margin(p), own = p.own)
    }
    /** (inside its paper, where it stands on a picture that has some) */
    private fun margin(p: Page) = 172f * s + (if (p.inset) p.pieces[0].r.left else 0f)
    /** (round one that hangs the night lies in its own ground, under the paper: over it, it greyed the corner of the print) */
    private fun shade(p: Page) = if (p.kind == Kind.Hung) 0f else 0.5f

    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    private val HANGS = setOf(Kind.Hung)

    /** [there]: how much of the pictures themselves is seen, apart from what is round them. */
    private fun paint(c: Canvas, p: Page, now: Double, alpha: Float, there: Float = alpha) {
        val u = ((now - p.since) / p.life).toFloat().coerceIn(0f, 1.2f)
        when (p.kind) {
            Kind.Fill -> {
                val z = AlbumStage.lerp(p.zoomFrom, p.zoomTo, u.coerceAtMost(1f))
                val piece = p.pieces[0]
                val most = max(p.zoomFrom, p.zoomTo)
                // (the picture was read at its nearest: farther away is drawn smaller, nearest pixel for pixel)
                if (p.walked) { walk(c, p, AlbumStage.ease((u.coerceAtMost(1f) - 0.06f).coerceAtLeast(0f) / 0.88f), alpha); return }
                val fx = piece.pic.photo.fx.coerceIn(0.3f, 0.7f) * w
                val fy = piece.pic.photo.fy.coerceIn(0.3f, 0.7f) * h
                if (p.inset) {
                    ground(c, p, alpha)
                    r.set(piece.r)
                    val edge = min(28f * s, piece.r.left * 0.5f)
                    r.inset(-edge, -edge)
                    stage.shadow(c, r, 70f * s, 0f, 20f * s, 0.5f * there)
                    border.color = 0xFFF4F1EA.toInt()
                    border.alpha = (there * 255).toInt().coerceIn(0, 255)
                    c.save()
                    if (there < 1f) c.clipOutRect(piece.r)
                    c.drawRect(r, border)
                    c.restore()
                }
                c.save()
                if (most > 1f) c.scale(z, z, fx, fy)
                stage.picture(c, piece.pic, piece.r, alpha, AlbumStage.lerp(p.from, p.to, u.coerceAtMost(1f)))
                c.restore()
            }
            Kind.Row -> {
                if (alpha >= 1f) c.drawColor(0xFF05070C.toInt()) else c.drawColor(Color.argb((alpha * 255).toInt(), 5, 7, 12))
                p.pieces.forEach { stage.picture(c, it.pic, it.r, alpha) }
            }
            Kind.Near -> {
                if (alpha >= 1f) c.drawColor(0xFF05070C.toInt()) else c.drawColor(Color.argb((alpha * 255).toInt(), 5, 7, 12))
                stage.picture(c, p.pieces[0].pic, p.pieces[0].r, alpha)
                close(c, p.pieces[1], AlbumStage.ease(u.coerceAtMost(1f) / 0.8f), alpha)
            }
            // (a page on its way in: each part drawn that much through, none of them on another. A
            // layer of the whole 4K screen was made and laid down in every frame; speed critic, 29)
            Kind.Hung -> {
                ground(c, p, alpha)
                if (stage.look.clock) stage.dusk(c, p.spot.first, 0.5f * alpha)
                for (piece in p.pieces) {
                r.set(piece.r)
                val t = now - p.since
                // The picture hangs still; it is its light that breathes
                val breath = if (stage.look.still) 0f else sin(t * 2 * PI / 11).toFloat()
                stage.glow(c, r.centerX(), r.centerY() - 60 * s, r.width() * (0.95f + 0.05f * breath), r.height() * (1.15f + 0.05f * breath), piece.pic.photo.tone, (0.38f + 0.06f * breath) * there)
                val edge = 30f * s
                r.inset(-edge, -edge)
                // (somebody has written on this one: the paper is wider at its foot, as an instant picture's)
                val said = piece.pic.photo.words
                if (said != null) r.bottom += FOOT * s
                stage.shadow(c, r, 150f * s, 0f, 46f * s, 0.6f * there)
                border.color = 0xFFF4F1EA.toInt()
                border.alpha = (there * 255).toInt().coerceIn(0, 255)
                c.save()
                if (there < 1f) c.clipOutRect(piece.r)
                c.drawRect(r, border)
                c.restore()
                if (said != null) stage.hand(c, said, r.centerX(), r.bottom - 34f * s, r.width() - 100f * s, 84f * s, INK, there, middle = true)
                r.set(piece.r)
                if (there > 0f) stage.picture(c, piece.pic, r, there)
                }
            }
        }
    }

    private val soft = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val all = RectF(0f, 0f, w, h)
    private fun ground(c: Canvas, p: Page, alpha: Float) {
        val light = p.light?.value
        if (light == null) { stage.night(c, p.lead.tone, alpha = alpha); return }
        soft.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        c.drawBitmap(light, null, all, soft)
        stage.grain(c, all, alpha = alpha)
    }

    private val laid = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    /** The panorama of [p], [u] (0..1) of the way from the end it began at to the other. */
    private fun walk(c: Canvas, p: Page, u: Float, alpha: Float) {
        var x = -(p.pieces.sumOf { it.pic.w } - w) * AlbumStage.lerp(p.from, p.to, u)
        laid.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        for (piece in p.pieces) {
            val b = piece.pic.bitmap
            if (b != null && !b.isRecycled && x < w && x + piece.pic.w > 0f) c.drawBitmap(b, x, 0f, laid)
            x += piece.pic.w
        }
    }

    /** [piece], a part of its picture seen close, [u] (0..1) of the way it goes over it. */
    private fun close(c: Canvas, piece: Piece, u: Float, alpha: Float) {
        val b = piece.pic.bitmap ?: return
        if (alpha <= 0.004f || b.isRecycled) return
        val a = piece.from!!
        val z = piece.to!!
        laid.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        c.save()
        c.clipRect(piece.r)
        c.drawBitmap(b, piece.r.left - AlbumStage.lerp(a.x, z.x, u), piece.r.top - AlbumStage.lerp(a.y, z.y, u), laid)
        c.restore()
    }

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        val on = page ?: return false
        val piece = on.pieces.firstOrNull { it.pic.photo == p } ?: return false
        if (on.walked) return false
        if (on.kind != Kind.Fill) return out.set(piece.pic, piece.r)
        val u = ((now - on.since) / on.life).toFloat().coerceIn(0f, 1f)
        if (!out.set(piece.pic, piece.r, AlbumStage.lerp(on.from, on.to, u))) return false
        if (max(on.zoomFrom, on.zoomTo) > 1f) {
            val z = AlbumStage.lerp(on.zoomFrom, on.zoomTo, u)
            val fx = p.fx.coerceIn(0.3f, 0.7f) * w
            val fy = p.fy.coerceIn(0.3f, 0.7f) * h
            out.whole.apply { set(fx + (left - fx) * z, fy + (top - fy) * z, fx + (right - fx) * z, fy + (bottom - fy) * z) }
        }
        return true
    }

    override fun turn(by: Int, now: Double) {
        // (what the page before was, once this one was held by itself: no way back from it to the others)
        held = null
        // (nothing before the first: it stays)
        if (by < 0 && behind == null && history.isEmpty()) return
        owed = if (by * owed < 0) by else (owed + by).coerceIn(-2, 2)
    }

    override fun leave() {
        listOfNotNull(page, ahead, behind).forEach { let(it) }
        page = null; ahead = null; behind = null; before = null
        history.clear(); onward.clear()
    }

    companion object {
        private const val HOLD = 14f
        private const val FADE = 1.3f
        private const val FOOT = 84f
        /** A fountain pen's. */
        const val INK = 0xFF25304E.toInt()
        /** The widest that is walked along, in screens. */
        private const val PANORAMA = 3f
        /** How much of one goes by in a second. */
        private const val STROLL = 230f
        /** How bright the light round a picture is, of the picture's own. */
        private const val LIGHT = 0.62f
    }
}
