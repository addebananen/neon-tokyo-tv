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
    private data class Piece(val pic: Pic, val r: RectF)
    private inner class Page(val pieces: List<Piece>, val kind: Kind, val from: Float, val to: Float, val zoomFrom: Float, val zoomTo: Float) {
        /** What fills the screen round one that can't: the colours along its own edges, carried on. */
        val light = if (kind == Kind.Hung || kind == Kind.Tall) pieces[0].let { (pic, r) -> stage.loader.later { AlbumWall(pic.photo, stage.w, stage.h) { p, w, h -> stage.loader.now(p, w, h) }.let { if (kind == Kind.Tall) it.carried(r, 0.62f) else it.light(r, LIGHT) } } } else null
        var since = -1.0
        val lead get() = pieces.first().pic.photo
        val settled get() = pieces.all { it.pic.settled } && light?.done != false
        val spot = when (kind) { Kind.Fill -> stage.quietCorner(lead); Kind.Row -> stage.quietCorner(lead, pieces.last().pic.photo); else -> AlbumStage.Corner.BottomLeft to false }
        // (a row of several says when only if it is true of them all)
        val caption = stage.wordsFor(lead)?.takeIf { it == pieces.map { p -> stage.wordsFor(p.pic.photo) }.distinct().singleOrNull() }
        var fade = FADE
        /** 0..1 as it comes in over the one before. */
        var k = 0f
        val life = stage.hold(HOLD) + 2 * FADE
        /** What is round it, laid in over its two sides; made once. */
        var seams: List<Pair<RectF, android.graphics.Shader>>? = null
    }

    private enum class Kind { Fill, Row, Tall, Hung }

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
            return p.k < 1f || before != null || (p.kind == Kind.Hung && !stage.look.still) || ((p.from != p.to || p.zoomFrom != p.zoomTo) && now - p.since < p.life)
        }

    private fun let(p: Page?) { p?.pieces?.forEach { drop(it.pic) } }

    /** [p] laid as it was, its pictures read anew; null when one of them is no longer in the album. */
    private fun again(p: Page): Page? {
        if (p.pieces.any { !stage.deck.has(it.pic.photo) }) return null
        return Page(p.pieces.map { take(it.pic.photo); Piece(want(it.pic.photo, it.pic.w.toFloat(), it.pic.h.toFloat()), it.r) }, p.kind, p.from, p.to, p.zoomFrom, p.zoomTo)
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
            else ((p.fy * p.h * cover - h * 0.42f) / over).coerceIn(0f, 1f)
            val travel = if (stage.look.still || over < 2f) 0f else min(1f, 250f * s / over)
            val from = if (best > 0.5f) best - travel else best + travel
            turned++
            val nearer = turned % 2 == 0
            return Page(listOf(Piece(pic, RectF(0f, 0f, w, h))), Kind.Fill, from.coerceIn(0f, 1f), best, if (nearer) 1f else zoom, if (nearer) zoom else 1f)
        }
        // Two or three side by side, each whole or nearly, none larger than it is
        (if (held != null) null else row(p, near) ?: (if (thread != null) row(p, stage.deck.ahead(14)) else null))?.let { (photos, layout) ->
            return Page(photos.mapIndexed { i, q ->
                take(q)
                val r = AlbumStage.rect(layout.rects[i])
                Piece(want(q, max(r.width(), r.height() * q.aspect), max(r.height(), r.width() / q.aspect)), r)
            }, Kind.Row, 0f, 0f, 1f, 1f)
        }
        // Some with too few pixels for the screen hang together on one line, none larger than it is: one alone left three
        // quarters of it to its light (critic 6, 7)
        if (held == null) group(p, near)?.let { return it }
        take(p)
        // One with the lines for it stands as high as the screen, whole; one without hangs at its real size
        val tall = p.h >= h && p.w * h / p.h < w * 0.9f
        val fit = if (tall) h / p.h else min(1f, min(w * 0.72f / p.w, h * 0.76f / p.h))
        val pw = p.w * fit
        val ph = p.h * fit
        // (a wide one steps aside for the clock in the corner rather than hang over it)
        val left = if (stage.look.clock) max((w - pw) / 2, min(716f * s, w - pw - 120f * s)) else (w - pw) / 2
        return Page(listOf(Piece(want(p, pw, ph), AlbumStage.rect(floatArrayOf(left, (h - ph) / 2, left + pw, (h + ph) / 2)))), if (tall) Kind.Tall else Kind.Hung, 0f, 0f, 1f, 1f)
    }

    /** Whether [p] leaves much of the screen empty by itself. */
    private fun small(p: Photo) = p.w <= w * 0.62f && p.h < h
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
        val same = b != null && b.spot == p.spot && b.caption == p.caption
        if (b != null && k < 1f && !same) stage.clock(c, b.spot.first, 1f - AlbumStage.ease(p.k * 2f), b.spot.second, caption = b.caption)
        stage.clock(c, p.spot.first, if (same || b == null) (if (b == null) k else 1f) else AlbumStage.ease(p.k * 2f - 1f), p.spot.second, caption = p.caption)
    }

    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    private val HANGS = setOf(Kind.Tall, Kind.Hung)

    /** [there]: how much of the pictures themselves is seen, apart from what is round them. */
    private fun paint(c: Canvas, p: Page, now: Double, alpha: Float, there: Float = alpha) {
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
            // (a page on its way in: each part drawn that much through, none of them on another. A
            // layer of the whole 4K screen was made and laid down in every frame; speed critic, 29)
            Kind.Tall -> {
                val piece = p.pieces[0]
                ground(c, p, alpha)
                r.set(piece.r)
                if (there > 0f) stage.picture(c, piece.pic, r, there)
                // (and it goes on into what is round it with no edge to be seen)
                p.light?.value?.let { seam(c, p, it, r, there) }
            }
            Kind.Hung -> {
                ground(c, p, alpha)
                for (piece in p.pieces) {
                r.set(piece.r)
                val t = now - p.since
                // The picture hangs still; it is its light that breathes
                val breath = if (stage.look.still) 0f else sin(t * 2 * PI / 11).toFloat()
                stage.glow(c, r.centerX(), r.centerY() - 60 * s, r.width() * (0.95f + 0.05f * breath), r.height() * (1.15f + 0.05f * breath), piece.pic.photo.tone, (0.38f + 0.06f * breath) * there)
                val edge = 30f * s
                r.inset(-edge, -edge)
                stage.shadow(c, r, 150f * s, 0f, 46f * s, 0.6f * there)
                border.color = 0xFFF4F1EA.toInt()
                border.alpha = (there * 255).toInt().coerceIn(0, 255)
                c.save()
                if (there < 1f) c.clipOutRect(piece.r)
                c.drawRect(r, border)
                c.restore()
                r.inset(edge, edge)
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

    private val over = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    /** What is round the picture at [r], laid a little way in over its two sides, less and less. */
    private fun seam(c: Canvas, p: Page, light: android.graphics.Bitmap, r: RectF, alpha: Float) {
        val made = p.seams ?: run {
            val by = min(190f * s, r.width() * 0.14f)
            val m = android.graphics.Matrix().apply { setScale(w / light.width, h / light.height) }
            listOf(r.left to r.left + by, r.right to r.right - by).map { (edge, into) ->
                val round = android.graphics.BitmapShader(light, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
                val less = android.graphics.LinearGradient(edge, 0f, into, 0f, IntArray(9) { val u = 1f - it / 8f; Color.argb((255 * u * u * (3 - 2 * u)).toInt(), 0, 0, 0) }, null, android.graphics.Shader.TileMode.CLAMP)
                RectF(min(edge, into), r.top, max(edge, into), r.bottom) to (android.graphics.ComposeShader(round, less, android.graphics.PorterDuff.Mode.DST_IN) as android.graphics.Shader)
            }.also { p.seams = it }
        }
        over.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        made.forEach { (strip, shader) -> over.shader = shader; c.drawRect(strip, over) }
    }

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        val on = page ?: return false
        val piece = on.pieces.firstOrNull { it.pic.photo == p } ?: return false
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

    private companion object {
        const val HOLD = 14f
        const val FADE = 1.3f
        /** How bright the light round a picture is, of the picture's own. */
        const val LIGHT = 0.62f
    }
}
