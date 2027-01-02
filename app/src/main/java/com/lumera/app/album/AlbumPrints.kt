package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Prints: photographs with white edges laid out on a dark table one after another under a lamp, the
 * date stamped in the corner in orange as cameras did in the eighties. A new one lands where the
 * oldest lies, and the table is never cleared.
 */
internal class PrintsScene(stage: AlbumStage) : AlbumScene(stage) {
    /** How a photograph lies on the table: what is kept of one taken away, so it can be laid back just there. */
    private class Lie(val photo: Photo, val place: Int, val cx: Float, val cy: Float, val lean: Float, val wide: Float, val tall: Float, val stamp: String?)

    private inner class Print(val pic: Pic, val lie: Lie) {
        /** Its date, burnt in. */
        var date: Bitmap? = null
        var landed = -1.0
        var leaving = -1.0
        /** Since when it is on its way up off the table again. */
        var lifting = -1.0
        /** How much of it was still there as it was called back from fading. */
        var seen = 0f
        /** Since when it is seen again, for one that was covered and gone. */
        var again = -1.0
        /** The higher the later it was laid. */
        var order = 0
        /** What lay in its place before it, and how high. */
        var under: Pair<Lie, Int>? = null
    }

    private val prints = ArrayList<Print>()
    private var coming: Print? = null
    private var last = -100.0
    private var dealt = 0
    private var now = 0.0
    /** Presses not yet answered: more photographs (more than 0) or the last ones taken up again (less). */
    private var owed = 0
    private var orders = 0
    private var lifted = -100.0
    /** Those taken up again, the next to be laid first. */
    private val onward = ArrayDeque<Lie>()
    // (the lower left corner is left to the clock when there is one: nobody lies under it)
    private val places = (if (stage.look.many < 0) listOf(0.23f to 0.32f, 0.77f to 0.68f, 0.72f to 0.28f, 0.44f to 0.70f)
        else if (stage.look.many > 0) listOf(0.12f to 0.20f, 0.60f to 0.80f, 0.88f to 0.20f, 0.34f to 0.80f, 0.50f to 0.20f, 0.90f to 0.80f, 0.31f to 0.24f, 0.70f to 0.24f, 0.46f to 0.52f, 0.76f to 0.56f, 0.20f to 0.52f, 0.10f to 0.80f, 0.92f to 0.50f, 0.60f to 0.46f)
        else listOf(0.17f to 0.27f, 0.62f to 0.72f, 0.85f to 0.25f, 0.38f to 0.76f, 0.50f to 0.28f, 0.12f to 0.77f, 0.88f to 0.76f, 0.33f to 0.30f, 0.70f to 0.35f))
        .filter { !stage.look.clock || it.first > 0.15f || it.second < 0.5f }

    /** The places in the order they are laid in, the one that has waited longest first. */
    private val turns = ArrayList(places.indices.toList())

    override val ready get() = table.done && prints.size >= min(places.size - 1, stage.deck.size)
    override val leading get() = prints.lastOrNull { it.lifting < 0 }?.pic?.photo

    override val calm get() = prints.none { it.lifting >= 0 || it.leaving >= 0 || now - it.landed < LAND }
    override fun shown(each: (Photo) -> Unit) = prints.forEach { each(it.lie.photo) }

    private fun deal(): Print? {
        if (stage.deck.size == 0) return null
        // (the one handed over from the view before lies on top of the first of them)
        val led = lead?.takeIf { dealt >= min(places.size - 1, stage.deck.size) - 1 }
        val p = led ?: ahead(2).let { l -> l.firstOrNull { it != lead } ?: l.first() }
        take(p)
        dealt++
        val r = stage.rnd
        // (its longest side about a third of the table, and never more than its own pixels)
        val side = (if (stage.look.many < 0) 1780f else if (stage.look.many > 0) 900f else if (p.upright) 1080f else 1240f) * (0.94f + 0.12f * r.nextFloat()) * s
        val fit = min(side / max(p.w, p.h), 1f / ZOOM)
        val lean = (r.nextFloat() - 0.5f) * 13f
        val wide = p.w * fit
        val tall = p.h * fit
        // (a hand looks where it lays it: of eight places beside each other the one that hides least of what is in the others)
        // (a face under it, or one of its own off the table, is worse than anything; if there is one wherever it is laid, it is a smaller print)
        var cx = 0f
        var cy = 0f
        var size = 1f
        var least = Float.MAX_VALUE
        var place = turns.first()
        // (the next place in turn; if somebody is hidden wherever it lies there, the ones after it, before it is a smaller print)
        for (k in SIZES) {
            for (t in 0 until (if (prints.size < places.size - 1) 1 else 3)) { val there = turns[t]
            val (px, high) = places[there]
            // (an upright one lies whole on the table, its white edges too)
            val py = if (p.upright) (if (stage.look.many < 0) 0.5f else high.coerceIn(0.315f, 0.685f)) else high
            for (i in 0 until 24) {
                val far = 0.11f + 0.14f * (i / 24f)
                val x = (px + (r.nextFloat() - 0.5f) * far) * w
                val y = (py + (r.nextFloat() - 0.5f) * (if (p.upright) far * 0.6f else far * 1.2f)) * h
                val hides = hides(x, y, wide * k, tall * k, there) + lost(p, x, y, wide * k, tall * k, lean) + i * 0.003f + (1f - k) * 0.6f + t * 0.1f
                if (hides < least) { least = hides; cx = x; cy = y; size = k; place = there }
            }
            if (least < 0.5f) break }
            if (least < 0.5f) break
        }
        turns.remove(place); turns.add(place)
        return print(Lie(p, place, cx, cy, lean, wide * size, tall * size, if (stage.look.dates && p.taken > 0 && p.from == null) stampOf(p.taken) else null))
    }

    /** How much of what there is to see in the ones that lie there one laid at [x], [y] would cover. */
    private fun hides(x: Float, y: Float, wide: Float, tall: Float, place: Int): Float {
        val n = Photo.EYES
        var sum = 0f
        for (p in prints) {
            val l = p.lie
            if (l.place == place || p.lifting >= 0 || p.leaving >= 0) continue
            if (kotlin.math.abs(l.cx - x) > (l.wide + wide) / 2 || kotlin.math.abs(l.cy - y) > (l.tall + tall) / 2) continue
            // (a good third of it seen no more, whoever is or isn't in it: two of five were only a corner, critic 8)
            val over = (min(l.cx + l.wide / 2, x + wide / 2) - kotlin.math.max(l.cx - l.wide / 2, x - wide / 2)) * (min(l.cy + l.tall / 2, y + tall / 2) - kotlin.math.max(l.cy - l.tall / 2, y - tall / 2)) / (l.wide * l.tall)
            sum += (over - 0.35f).coerceAtLeast(0f) * 2f
            l.photo.heads?.let { f ->
                for (i in 0 until f.size / 3) {
                    val (fx, fy) = stands(f, i, l.cx, l.cy, l.wide, l.tall, l.lean)
                    val room = f[i * 3 + 2] * l.wide
                    // (a whole head: more over the eyes than under them, and a little to the sides)
                    if (kotlin.math.abs(fx - x) < wide / 2 + room * 1.3f && fy - y < tall / 2 + room * 2.4f && y - fy < tall / 2 + room * 1.8f) sum += 1f
                }
            }
            // (and the day in its corner whole or not at all)
            if (l.stamp != null && covers(l, x, y, wide, tall)) sum += 0.4f
            val busy = l.photo.busy ?: continue
            for (i in busy.indices) {
                val bx = l.cx + ((i % n + 0.5f) / n - 0.5f) * l.wide
                val by = l.cy + ((i / n + 0.5f) / n - 0.5f) * l.tall
                if (kotlin.math.abs(bx - x) < wide / 2 && kotlin.math.abs(by - y) < tall / 2) sum += busy[i]
            }
        }
        return sum
    }

    /** Whether one laid at [x], [y] lies on the date burnt into [l]'s lower right corner. */
    private fun covers(l: Lie, x: Float, y: Float, wide: Float, tall: Float): Boolean {
        for (k in 0..2) { val (sx, sy) = corner(l.cx, l.cy, l.wide, l.tall, l.lean, k / 2f); if (kotlin.math.abs(sx - x) < wide / 2 + 50f * s && kotlin.math.abs(sy - y) < tall / 2 + 50f * s) return true }
        return false
    }

    /** A point of the date on a print that lies so, from its first figure (0) to its last (1). */
    private fun corner(cx: Float, cy: Float, wide: Float, tall: Float, lean: Float, u: Float): Pair<Float, Float> {
        val a = lean * PI.toFloat() / 180f
        val x = wide / 2 - (316f - 270f * u) * s
        val y = tall / 2 - 61f * s
        return cx + x * kotlin.math.cos(a) - y * sin(a) to cy + x * sin(a) + y * kotlin.math.cos(a)
    }

    /** Where head [i] of [f] is on the table, in one that lies there so large and leaning so. */
    private fun stands(f: FloatArray, i: Int, cx: Float, cy: Float, wide: Float, tall: Float, lean: Float): Pair<Float, Float> {
        val a = lean * PI.toFloat() / 180f
        val x = (f[i * 3] - 0.5f) * wide
        val y = (f[i * 3 + 1] - 0.5f) * tall
        return cx + x * kotlin.math.cos(a) - y * sin(a) to cy + x * sin(a) + y * kotlin.math.cos(a)
    }

    /** How many of [p]'s own faces would lie outside the screen, or that it would lie on the clock. */
    private fun lost(p: Photo, x: Float, y: Float, wide: Float, tall: Float, lean: Float): Float {
        // (and nothing is laid over the clock in its corner; what is written at its foot is on the table too)
        var n = if (stage.look.clock && x - wide / 2 < w * 0.205f && y + tall / 2 > h * 0.80f) 1f else 0f
        if (p.words != null && y + tall / 2 + (30f + FOOT) * s > h - 20f * s) n += 0.5f
        // (and it is read from its first letter)
        if (p.words != null && x - wide / 2 < 20f * s) n += 0.5f
        if (stage.look.dates && p.taken > 0 && p.from == null) for (k in 0..1) { val (sx, sy) = corner(x, y, wide, tall, lean, k.toFloat()); if (sx < 40f * s || sx > w - 40f * s || sy < 40f * s || sy > h - 40f * s) { n += 0.4f; break } }
        val f = p.heads ?: return n
        for (i in 0 until f.size / 3) {
            val d = f[i * 3 + 2] * wide
            val (fx, fy) = stands(f, i, x, y, wide, tall, lean)
            // (the hair too: a crown was off the screen, critic 6)
            if (fx < d * 1.5f || fx > w - d * 1.5f || fy < d * 2.4f || fy > h - d * 1.8f) n += 1f
        }
        return n
    }

    private fun print(l: Lie) = Print(want(l.photo, l.wide * ZOOM, l.tall * ZOOM), l)

    private fun stampOf(taken: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = taken }
        return "'%02d %2d %2d".format(java.util.Locale.ROOT, c.get(java.util.Calendar.YEAR) % 100, c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
    }

    override fun step(now: Double, dt: Float) {
        this.now = now
        // The table is laid before the curtain goes up
        val laying = !raised
        if (laying && ready) { raised = true; last = now }
        prints.forEach { if (it.again == PENDING && it.pic.settled) it.again = now }
        if (owed < 0 && now - lifted > 0.2) lift()
        if (coming == null) {
            while (coming == null && onward.isNotEmpty()) onward.removeFirst().takeIf { stage.deck.has(it.photo) }?.let { take(it.photo); coming = print(it) }
            if (coming == null) coming = deal()
        }
        prints.removeAll { p ->
            val gone = (p.leaving >= 0 && now > p.leaving + FADE) || (p.lifting >= 0 && now > p.lifting + LIFT)
            if (gone) drop(p.pic)
            gone
        }
        val next = coming ?: return
        if (!next.pic.settled) return
        val due = laying || owed > 0 || (!closing && now - last > stage.hold(REST))
        if (!due) return
        coming = null
        if (next.pic.failed) { drop(next.pic); return }
        next.landed = if (laying) now - 60 else now
        next.order = ++orders
        // the one that has lain longest in that place goes once this one covers it
        prints.filter { it.lie.place == next.lie.place && it.leaving < 0 && it.lifting < 0 }.forEach { it.leaving = now + LAND * 0.6; next.under = it.lie to it.order }
        prints.add(next)
        if (!laying) last = now
        if (owed > 0) owed--
    }

    /** The photograph laid last taken up off the table, and what it covered there again. */
    private fun lift() {
        owed++
        lifted = now
        val p = prints.lastOrNull { it.lifting < 0 && it.leaving < 0 && it.under != null } ?: run { owed = 0; return }
        p.lifting = now
        last = now
        coming?.let { onward.addFirst(it.lie); drop(it.pic) }
        coming = null
        onward.addFirst(p.lie)
        while (onward.size > 30) onward.removeLast()
        val (lie, order) = p.under ?: return
        val still = prints.firstOrNull { it.order == order }
        if (still != null) {
            // (from as far as it had faded, not all at once)
            if (now > still.leaving) { still.seen = 1f - AlbumStage.ease(((now - still.leaving) / FADE).toFloat()); still.again = now }
            still.leaving = -1.0
            return
        }
        if (!stage.deck.has(lie.photo)) return
        stage.deck.take(lie.photo)
        val back = print(lie).also { it.landed = now - 60; it.order = order; it.again = PENDING }
        prints.add(prints.indexOfFirst { it.order > order }.let { if (it < 0) prints.size else it }, back)
    }

    private var raised = false

    private val whole = RectF(0f, 0f, w, h)
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    /** An old table of walnut with the lamp on it, painted once beside the show: one flat grey it was no table at all (critic 7). */
    private val table = stage.loader.later { walnut(stage.w / 3, stage.h / 3) }

    private fun walnut(tw: Int, th: Int): android.graphics.Bitmap {
        val rnd = java.util.Random(12)
        val grid = Array(3) { FloatArray(64 * 512) { rnd.nextFloat() } }
        // (long across and narrow up and down, as wood grows)
        fun noise(g: FloatArray, x: Float, y: Float): Float {
            val xi = Math.floor(x.toDouble()).toInt(); val yi = Math.floor(y.toDouble()).toInt()
            val u = AlbumStage.ease(x - xi); val v = AlbumStage.ease(y - yi)
            fun at(i: Int, j: Int) = g[Math.floorMod(j, 512) * 64 + Math.floorMod(i, 64)]
            return AlbumStage.lerp(AlbumStage.lerp(at(xi, yi), at(xi + 1, yi), u), AlbumStage.lerp(at(xi, yi + 1), at(xi + 1, yi + 1), u), v)
        }
        val px = IntArray(tw * th)
        val boards = 4
        for (y in 0 until th) {
            val v = y / th.toFloat()
            val b = min((v * boards).toInt(), boards - 1)
            // (a hair of dark where two boards meet)
            val near = kotlin.math.abs(v * boards - Math.round(v * boards)) / boards * 2160f
            val joint = if (b in 0 until boards && v > 0.02f && v < 0.98f) 1f - 0.55f * (1f - near / 7f).coerceIn(0f, 1f) else 1f
            for (x in 0 until tw) {
                val a = x / tw.toFloat()
                val bend = noise(grid[0], a * 3.1f + b * 7, v * 5f + b * 3) * 10f
                val ring = noise(grid[1], a * 2.2f + b * 11, v * 46f + bend + b * 37)
                val fibre = noise(grid[2], a * 15f + b * 5, v * 300f + b * 61)
                val wood = (0.80f + 0.30f * ring + 0.13f * (fibre - 0.5f) + 0.05f * (b % 2)) * joint
                // (the lamp hangs a little left of the middle; its light is warm and ends softly)
                val dx = (a - 0.43f) / 0.74f
                val dy = (v - 0.36f) / 0.86f
                val lamp = 0.30f + 0.86f * AlbumStage.ease(1f - kotlin.math.sqrt(dx * dx + dy * dy))
                val k = wood * lamp
                px[y * tw + x] = Color.rgb((92 * k).roundToInt().coerceIn(0, 255), (61 * k).roundToInt().coerceIn(0, 255), (42 * k).roundToInt().coerceIn(0, 255))
            }
        }
        return android.graphics.Bitmap.createBitmap(px, tw, th, android.graphics.Bitmap.Config.ARGB_8888)
    }
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun draw(c: Canvas, now: Double) {
        val t = table.value
        if (t != null) c.drawBitmap(t, null, whole, smooth) else c.drawColor(0xFF1E1611.toInt())
        stage.grain(c)
        // One leans in over the table and back again, a breath of a minute and a half
        val z = near(now)
        c.save()
        c.scale(z, z, w * 0.5f, h * 0.5f)
        for (p in prints) print(c, p, now)
        c.restore()
        // the lamp's fall-off towards the corners, over the prints too
        c.drawRect(0f, 0f, w, h, falloff)
        stage.clock(c, AlbumStage.Corner.BottomLeft, 1f, shade = 0.78f)
    }

    private val falloff = Paint(Paint.DITHER_FLAG).apply {
        shader = android.graphics.RadialGradient(w * 0.45f, h * 0.38f, w * 0.72f, intArrayOf(0x00000000, 0x00000000, 0x8C05060A.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    }

    private fun near(now: Double) = if (stage.look.still) 1f else 1f + (ZOOM - 1f) * (0.5f - 0.5f * kotlin.math.cos(now * 2 * PI / 90).toFloat())

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        val on = prints.lastOrNull { it.lie.photo == p && it.lifting < 0 && it.leaving < 0 } ?: return false
        val z = near(now)
        val cx = w / 2 + (on.lie.cx - w / 2) * z
        val cy = h / 2 + (on.lie.cy - h / 2) * z
        r.set(cx - on.lie.wide * z / 2, cy - on.lie.tall * z / 2, cx + on.lie.wide * z / 2, cy + on.lie.tall * z / 2)
        return out.set(on.pic, r, lean = on.lie.lean)
    }

    private fun print(c: Canvas, p: Print, now: Double) {
        val rising = p.lifting >= 0
        val u = if (rising) 1f - ((now - p.lifting) / LIFT).toFloat().coerceIn(0f, 1f) else ((now - p.landed) / LAND).toFloat().coerceIn(0f, 1f)
        val k = if (rising) 1f - (1f - u) * (1f - u) else AlbumStage.land(u)
        val out = (if (p.leaving < 0) 1f else 1f - AlbumStage.ease(((now - p.leaving) / FADE).toFloat())) * (if (p.again == PENDING) 0f else if (p.again > 0) AlbumStage.lerp(p.seen, 1f, AlbumStage.ease(((now - p.again) / 0.35).toFloat())) else 1f)
        if (out <= 0f) return
        val up = 1f - k
        // A hand lays it there from beyond the nearest edge of the table, and draws the one it covers away over it the same
        // way: paper is never seen through (it came and went as a ghost, critic 6). Nothing travels where nothing is to move
        val still = stage.look.still
        val reach = (if (p.lie.wide > p.lie.tall) p.lie.wide else p.lie.tall) * 0.72f + 260f * s
        val left = p.lie.cx
        val right = w - p.lie.cx
        val top = p.lie.cy
        val foot = h - p.lie.cy
        val near = minOf(left, right, min(top, foot))
        val (ex, ey) = when (near) { left -> -(left + reach) to 0f; right -> right + reach to 0f; top -> 0f to -(top + reach); else -> 0f to foot + reach }
        val away = if (still) 0f else 1f - out
        val edge = 30f * s
        // Let go a hand above the table: larger, turned a little more, its shadow wide and far off
        val scale = 1f + 0.16f * up
        c.save()
        if (still) c.translate(p.lie.cx, p.lie.cy) else c.translate(p.lie.cx + (up + away) * ex + (if (ex == 0f) up * 90f * s else 0f), p.lie.cy + (up + away) * ey - (if (ey == 0f) up * 120f * s else 0f))
        c.rotate(p.lie.lean + 9f * up - 5f * away)
        c.scale(scale, scale)
        val a = if (still) AlbumStage.ease(u * 3.2f) * out else 1f
        r.set(-p.lie.wide / 2 - edge, -p.lie.tall / 2 - edge, p.lie.wide / 2 + edge, p.lie.tall / 2 + edge)
        // (written on by hand: wider paper at its foot)
        val said = p.lie.photo.words
        if (said != null) r.bottom += FOOT * s
        stage.shadow(c, r, (56f + 230f * up) * s, (10f + 90f * up) * s, (20f + 190f * up) * s, (0.62f - 0.3f * up) * a)
        // (as thick as photographic paper is: its edge in shadow at the right and the foot)
        paper.color = Color.argb((a * 255).roundToInt(), 176, 171, 160)
        c.drawRect(r.left + 2f * s, r.top + 2f * s, r.right + 3f * s, r.bottom + 3.4f * s, paper)
        paper.color = Color.argb((a * 255).roundToInt(), 246, 244, 238)
        c.drawRect(r, paper)
        if (said != null) stage.hand(c, said, r.left + 54f * s, r.bottom - 30f * s, r.width() - 108f * s, 82f * s, FullScene.INK, a)
        r.set(-p.lie.wide / 2, -p.lie.tall / 2, p.lie.wide / 2, p.lie.tall / 2)
        if (stage.flying == p.lie.photo) { paper.color = 0xFF1A1C22.toInt(); c.drawRect(r, paper) }
        stage.picture(c, p.pic, r, a, askew = true)
        p.lie.stamp?.let {
            // (some two hundred strokes for a table of them in every frame: each date is drawn once)
            val b = p.date ?: Bitmap.createBitmap((it.length * 30f * s + 24f * s).roundToInt(), (58f * s).roundToInt(), Bitmap.Config.ARGB_8888).also { m -> stamp(Canvas(m), it, 12f * s, 12f * s); p.date = m }
            dated.alpha = (255 * a).roundToInt()
            c.drawBitmap(b, r.right - 46f * s - it.length * 30f * s - 12f * s, r.bottom - 78f * s - 12f * s, dated)
        }
        // The lamp goes over its gloss as it turns on its way down, and is gone as it lies
        if (up > 0.01f && a > 0f && !stage.look.still) {
            sheenAt.setScale(r.width() * 0.8f, r.width() * 0.8f)
            sheenAt.postRotate(18f)
            sheenAt.postTranslate(r.left + r.width() * (1.15f - 1.9f * up), r.top)
            sheen.shader.setLocalMatrix(sheenAt)
            sheen.alpha = (255 * a * sin(PI.toFloat() * min(1f, up * 1.15f)).coerceAtLeast(0f)).roundToInt().coerceIn(0, 255)
            c.drawRect(r, sheen)
        }
        c.restore()
    }

    private val sheenAt = android.graphics.Matrix()
    private val sheen = Paint().apply { shader = LinearGradient(0f, 0f, 1f, 0f, intArrayOf(0x00FFF4E0, 0x1AFFF4E0, 0x66FFF8EC, 0x1AFFF4E0, 0x00FFF4E0), floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f), Shader.TileMode.CLAMP) }

    // ---- The date stamp, seven strokes to a figure ----
    private val led = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }

    private val dated = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private fun stamp(c: Canvas, text: String, x: Float, y: Float) {
        val high = 34f * s
        val wide = 19f * s
        val pitch = 30f * s
        for (pass in 0..1) {
            led.strokeWidth = (if (pass == 0) 11f else 4.6f) * s
            led.color = if (pass == 0) Color.argb(70, 255, 80, 20) else Color.argb(235, 255, 158, 66)
            var at = x
            for (ch in text) { figure(c, ch, at, y, wide, high); at += pitch }
        }
    }

    private fun figure(c: Canvas, ch: Char, x: Float, y: Float, w: Float, h: Float) {
        if (ch == '\'') { c.drawLine(x + w, y, x + w * 0.8f, y + h * 0.26f, led); return }
        val on = SEGMENTS[ch.digitToIntOrNull() ?: return]
        val m = y + h / 2
        val b = y + h
        val g = 2.4f * s
        if (on and 1 != 0) c.drawLine(x + g, y, x + w - g, y, led)
        if (on and 2 != 0) c.drawLine(x + w, y + g, x + w, m - g, led)
        if (on and 4 != 0) c.drawLine(x + w, m + g, x + w, b - g, led)
        if (on and 8 != 0) c.drawLine(x + g, b, x + w - g, b, led)
        if (on and 16 != 0) c.drawLine(x, m + g, x, b - g, led)
        if (on and 32 != 0) c.drawLine(x, y + g, x, m - g, led)
        if (on and 64 != 0) c.drawLine(x + g, m, x + w - g, m, led)
    }

    /** Right lays another, Left takes the last one up again. */
    override fun turn(by: Int, now: Double) { if (raised) owed = if (by * owed < 0) by else (owed + by).coerceIn(-3, 3) }

    override fun leave() {
        prints.forEach { drop(it.pic) }
        prints.clear()
        coming?.let { drop(it.pic) }
        coming = null
    }

    private companion object {
        const val REST = 6f
        const val FOOT = 78f
        const val LAND = 1.15
        const val FADE = 1.4
        const val LIFT = 0.55
        /** Waiting for its picture to be read before it is seen again. */
        const val PENDING = 1e12
        const val ZOOM = 1.05f
        val SIZES = floatArrayOf(1f, 0.86f, 0.74f)
        val SEGMENTS = intArrayOf(63, 6, 91, 79, 102, 109, 125, 7, 127, 111)
    }
}
