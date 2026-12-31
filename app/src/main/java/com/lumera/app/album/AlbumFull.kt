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
 * looked over slowly toward what it is of; upright ones stand two or three side by side, as the
 * screen is wide; one with too few pixels for either hangs at its real size in its own light.
 */
internal class FullScene(stage: AlbumStage) : AlbumScene(stage) {
    private class Piece(val pic: Pic, val r: RectF)
    private inner class Page(val pieces: List<Piece>, val kind: Kind, val from: Float, val to: Float, val zoomFrom: Float, val zoomTo: Float) {
        var since = -1.0
        val lead get() = pieces.first().pic.photo
        val settled get() = pieces.all { it.pic.settled }
        val spot = if (kind == Kind.Fill) stage.quietCorner(lead) else AlbumStage.Corner.BottomLeft to false
        // (a row of several says when only if it is true of them all)
        val caption = stage.wordsFor(lead)?.takeIf { it == pieces.map { p -> stage.wordsFor(p.pic.photo) }.distinct().singleOrNull() }
        var fade = FADE
        /** 0..1 as it comes in over the one before. */
        var k = 0f
        val life = stage.hold(HOLD) + 2 * FADE
    }

    private enum class Kind { Fill, Row, Hung }

    private var now = 0.0
    private var page: Page? = null
    private var coming: Page? = null
    /** Presses of the remote not yet answered. */
    private var hurry = 0
    private val past = ArrayDeque<Photo>()
    private var wayBack: Photo? = null
    private var turned = 0
    private var held: Photo? = null

    /** [photo] at once, by itself, and nothing after it until another is asked for: what the album page looks at. */
    fun hold(photo: Photo) {
        if (held == photo) return
        held = photo
        wayBack = photo
        coming?.pieces?.forEach { drop(it.pic) }
        coming = null
        hurry = 1
    }

    override val ready get() = page != null
    override val leading get() = (page ?: coming)?.lead
    override val moving: Boolean
        get() {
            val p = page ?: return true
            return p.k < 1f || before != null || (p.kind == Kind.Hung && !stage.look.still) || ((p.from != p.to || p.zoomFrom != p.zoomTo) && now - p.since < p.life)
        }

    override fun step(now: Double, dt: Float) {
        this.now = now
        if (coming == null && (held == null || wayBack != null)) coming = compose()
        val next = coming
        val p = page
        // (someone going through them quickly: the one on its way in gets there sooner, and never jumps)
        if (p != null && p.k < 1f) p.k = (p.k + dt / (if (hurry > 0) 0.22f else p.fade)).coerceAtMost(1f)
        val due = p == null || hurry > 0 || now - p.since > p.life - FADE
        if (next != null && next.settled && due && (p == null || p.k >= 1f)) {
            // (a picture that can't be read is passed over)
            if (next.pieces.all { it.pic.failed }) { next.pieces.forEach { drop(it.pic) }; coming = null; return }
            before?.let { b -> b.pieces.forEach { drop(it.pic) } }
            before = p
            page = next
            next.since = now
            next.fade = if (held != null || hurry > 0) 0.45f else FADE
            // (the first there is stands there as the show opens on it)
            if (p == null) next.k = 1f
            hurry = max(0, hurry - 1)
            coming = null
            next.pieces.reversed().forEach { past.addLast(it.pic.photo) }
            while (past.size > 60) past.removeFirst()
        }
        before?.let { b -> if ((page?.k ?: 0f) >= 1f) { b.pieces.forEach { drop(it.pic) }; before = null } }
    }

    private var before: Page? = null

    private fun compose(): Page? {
        if (stage.deck.size == 0) return null
        val near = stage.deck.ahead(14)
        val p = wayBack?.also { wayBack = null } ?: near.first()
        val cover = max(w / p.w, h / p.h)
        val shown = (w * h) / (p.w * cover * p.h * cover)
        if (cover <= 1.004f && shown >= 0.62f) {
            stage.deck.take(p)
            // Looked over along the side that doesn't fit, a hand's breadth at most, ending on what it is
            // of; with pixels to spare it also comes a little nearer, never past its own
            val zoom = min(1f / cover, 1.06f).let { if (it < 1.02f || stage.look.still) 1f else it }
            val pic = want(p, p.w * cover * zoom, p.h * cover * zoom)
            val over = max(p.w * cover - w, p.h * cover - h)
            val wide = p.w * cover - w > p.h * cover - h
            val best = if (over < 2f) 0.5f
            else if (wide) ((p.fx * p.w * cover - w / 2) / over).coerceIn(0f, 1f)
            else ((p.fy * p.h * cover - h * 0.42f) / over).coerceIn(0f, 1f)
            val travel = if (stage.look.still || over < 2f) 0f else min(1f, 250f * s / over)
            val from = if (best > 0.5f) best - travel else best + travel
            turned++
            val nearer = turned % 2 == 0
            return Page(listOf(Piece(pic, RectF(0f, 0f, w, h))), Kind.Fill, from.coerceIn(0f, 1f), best, if (nearer) 1f else zoom, if (nearer) zoom else 1f)
        }
        // Two or three side by side, each whole or nearly, none larger than it is
        (if (held != null) null else row(p, near))?.let { (photos, layout) ->
            return Page(photos.mapIndexed { i, q ->
                stage.deck.take(q)
                val r = AlbumStage.rect(layout.rects[i])
                Piece(want(q, max(r.width(), r.height() * q.aspect), max(r.height(), r.width() / q.aspect)), r)
            }, Kind.Row, 0f, 0f, 1f, 1f)
        }
        stage.deck.take(p)
        val fit = min(1f, min(w * 0.72f / p.w, h * 0.76f / p.h))
        val pw = p.w * fit
        val ph = p.h * fit
        // (a wide one steps aside for the clock in the corner rather than hang over it)
        val left = if (stage.look.clock) max((w - pw) / 2, min(660f * s, w - pw - 120f * s)) else (w - pw) / 2
        return Page(listOf(Piece(want(p, pw, ph), AlbumStage.rect(floatArrayOf(left, (h - ph) / 2, left + pw, (h + ph) / 2)))), Kind.Hung, 0f, 0f, 1f, 1f)
    }

    private fun row(p: Photo, near: List<Photo>): Pair<List<Photo>, AlbumCollage.Layout>? {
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
        if (b != null && k < 1f) paint(c, b, now, 1f) else if (k < 1f) c.drawColor(Color.BLACK)
        paint(c, p, now, k)
        // The clock moves with the picture: gone from one corner as it comes in another
        val same = b != null && b.spot == p.spot && b.caption == p.caption
        if (b != null && k < 1f && !same) stage.clock(c, b.spot.first, 1f - AlbumStage.ease(p.k * 2f), b.spot.second, caption = b.caption)
        stage.clock(c, p.spot.first, if (same || b == null) (if (b == null) k else 1f) else AlbumStage.ease(p.k * 2f - 1f), p.spot.second, caption = p.caption)
    }

    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    private fun paint(c: Canvas, p: Page, now: Double, alpha: Float) {
        val u = ((now - p.since) / p.life).toFloat().coerceIn(0f, 1.2f)
        when (p.kind) {
            Kind.Fill -> {
                val z = AlbumStage.lerp(p.zoomFrom, p.zoomTo, u.coerceAtMost(1f))
                val piece = p.pieces[0]
                val most = max(p.zoomFrom, p.zoomTo)
                // (the picture was read at its nearest: farther away is drawn smaller, nearest pixel for pixel)
                val fx = piece.pic.photo.fx.coerceIn(0.3f, 0.7f) * w
                val fy = piece.pic.photo.fy.coerceIn(0.3f, 0.7f) * h
                c.save()
                if (most > 1f) c.scale(z, z, fx, fy)
                stage.picture(c, piece.pic, piece.r, alpha, AlbumStage.lerp(p.from, p.to, u.coerceAtMost(1f)))
                c.restore()
            }
            Kind.Row -> {
                if (alpha >= 1f) c.drawColor(0xFF05070C.toInt()) else c.drawColor(Color.argb((alpha * 255).toInt(), 5, 7, 12))
                p.pieces.forEach { stage.picture(c, it.pic, it.r, alpha) }
            }
            Kind.Hung -> {
                val piece = p.pieces[0]
                val a = if (alpha >= 1f) -1 else c.saveLayerAlpha(null, (alpha * 255).toInt())
                stage.night(c, piece.pic.photo.tone)
                r.set(piece.r)
                val t = now - p.since
                // (beside the words while the album's page lies over it; always on whole pixels, so it is as sharp as it is)
                val aside = (w * 0.66f - r.width() / 2).coerceIn(120f * s, max(120f * s, w - r.width() - 120f * s))
                r.offsetTo(Math.round(AlbumStage.lerp(aside, r.left, stage.voiced)).toFloat(), r.top)
                // The picture hangs still; it is its light that breathes
                val breath = if (stage.look.still) 0f else sin(t * 2 * PI / 11).toFloat()
                stage.glow(c, r.centerX(), r.centerY() - 60 * s, r.width() * (0.95f + 0.05f * breath), r.height() * (1.15f + 0.05f * breath), piece.pic.photo.tone, 0.55f + 0.06f * breath)
                val edge = 26f * s
                r.inset(-edge, -edge)
                stage.shadow(c, r, 150f * s, 0f, 46f * s, 0.6f)
                border.color = 0xFFF4F1EA.toInt()
                c.drawRect(r, border)
                r.inset(edge, edge)
                stage.picture(c, piece.pic, r)
                if (a >= 0) c.restoreToCount(a)
            }
        }
    }

    override fun turn(by: Int, now: Double) {
        held = null
        if (by < 0) {
            // (nothing before the first: it stays)
            val here = page?.pieces?.map { it.pic.photo }.orEmpty()
            if (past.none { it !in here }) return
            // the one before this one: those on the screen now are left out of the way back
            page?.pieces?.forEach { q -> past.remove(q.pic.photo) }
            wayBack = past.removeLastOrNull()
            coming?.pieces?.forEach { drop(it.pic) }
            coming = null
        }
        hurry = min(2, hurry + 1)
    }

    override fun leave() {
        listOfNotNull(page, coming, before).forEach { p -> p.pieces.forEach { drop(it.pic) } }
        page = null; coming = null; before = null
    }

    private companion object {
        const val HOLD = 14f
        const val FADE = 2.2f
    }
}
