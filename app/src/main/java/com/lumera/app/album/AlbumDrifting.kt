package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Rivers: a street of pictures. The wide column in the middle brings one at a time to rest before you,
 * lets you look, and flows on; the four beside it stream the other ways, narrower and further into the
 * dark, slower and dimmer while there is something to look at. A picture is as wide as its column and
 * as tall as it wants to be, so none is cut.
 */
internal class RiversScene(stage: AlbumStage) : AlbumScene(stage) {
    private inner class Sign(val pic: Pic, val tall: Float, length: Float) : Strand.Thing(length) {
        override val settled get() = pic.settled
    }

    private inner class River(val left: Float, val wide: Float, val speed: Float, val dark: Float) {
        val strand = Strand(h, h * 0.2f, { _ -> sign(this) }, { t: Sign -> drop(t.pic) })
    }

    private val gap = 18f * s
    private val rivers: List<River> = run {
        // (one and its neighbours, or a whole street of them)
        // (a whole street needs an album of some size: with few the same one stood twice beside itself)
        val many = if (stage.look.many > 0 && stage.deck.size < 48) 0 else stage.look.many
        val wides = if (many < 0) floatArrayOf(716f, 2372f, 716f) else if (many > 0) floatArrayOf(470f, 440f, 480f, 952f, 480f, 440f, 470f) else floatArrayOf(500f, 644f, 1480f, 644f, 500f)
        val speeds = if (many < 0) floatArrayOf(-25f, 0f, -28f) else if (many > 0) floatArrayOf(40f, -32f, 25f, 0f, 28f, -34f, 38f) else floatArrayOf(34f, -25f, 0f, -28f, 38f)
        val darks = if (many < 0) floatArrayOf(0.16f, 0f, 0.16f) else if (many > 0) floatArrayOf(0.32f, 0.22f, 0.12f, 0f, 0.12f, 0.22f, 0.32f) else floatArrayOf(0.26f, 0.12f, 0f, 0.12f, 0.26f)
        var x = 0f
        wides.indices.map { i -> River(x, wides[i] * s, speeds[i] * s, darks[i]).also { x += wides[i] * s + gap } }
    }
    private val centre = rivers[rivers.size / 2]

    private fun sign(r: River): Sign? {
        // (the one handed over from the view before stands in the middle of the wide one)
        val led = lead?.takeIf { r === centre && r.strand.things.isEmpty() }
        // (a thread is of those that come to rest: the streets beside them take from all the rest while it is a short one)
        val t = thread?.takeIf { it.photos.size < 60 }
        val near = (if (r === centre || t == null) ahead(stage.deck.size, 6) else stage.deck.ahead(stage.deck.size).let { l -> l.filter { it !in t } + l.filter { it in t } }).filter { it != lead }
        // (none that is on the screen in another column already, as long as there is any that isn't)
        fun seen(p: Photo): Boolean { var on = false; rivers.forEach { v -> v.strand.things.forEach { if (it.pic.photo == p) on = true } }; return on }
        // (lying ones in the middle, where there is width for them, standing ones at the sides)
        fun fits(p: Photo) = p.w >= r.wide && !seen(p) && (if (r === centre) p.aspect > 0.74f else p.aspect < 1.1f)
        val p = led ?: near.take(12).firstOrNull { fits(it) } ?: near.take(10).firstOrNull { it.w >= r.wide && !seen(it) } ?: near.firstOrNull { !seen(it) } ?: near.firstOrNull() ?: return null
        take(p)
        val pw = min(r.wide, p.w.toFloat())
        val tall = pw / p.aspect
        return Sign(want(p, pw, tall), tall, tall + gap)
    }

    override val ready get() = rivers.all { it.strand.ready }
    override fun shown(each: (Photo) -> Unit) { middle()?.let { each(it.pic.photo) } }
    override val calm get() = way >= 1f
    override val leading: Photo? get() = middle()?.pic?.photo

    /** The one nearest the middle of the wide column. */
    private fun middle(): Sign? {
        var best: Sign? = null
        var near = Float.MAX_VALUE
        centre.strand.visible { t, y -> val d = kotlin.math.abs(y + t.tall / 2 - h / 2); if (d < near) { near = d; best = t } }
        return best
    }

    // ---- The rhythm: to rest, a while to look, and on ----
    private var from = 0f
    private var to = 0f
    /** 0..1 of the way to the next, or 1 while one rests. */
    private var way = 1f
    private var wayFor = FLOW
    private var rested = 0.0
    private var owed = 0
    private var begun = false
    /** How fast all of it runs now: 0 at rest, 1 in the middle of the way. */
    private var rush = 0f

    /** Where the wide column stands with [t] in the middle, on whole pixels. */
    private fun home(t: Sign) = t.at - Math.round((h - t.tall) / 2)

    override fun step(now: Double, dt: Float) {
        val was = way
        if (way < 1f) way = (way + dt / (if (owed != 0) QUICK * 0.6f else wayFor)).coerceAtMost(1f)
        if (was < 1f && way >= 1f) rested = now
        val col = centre.strand
        val goal = AlbumStage.lerp(from, to, AlbumStage.ease(way))
        col.step(if (begun) (goal - col.offset) / dt.coerceAtLeast(0.001f) else 0f, dt)
        if (!begun) col.things.firstOrNull()?.let {
            // (the first of them stands there as the view opens)
            begun = true; from = home(it); to = from; rested = now
            col.step(to / dt.coerceAtLeast(0.001f), dt)
        }
        if (way >= 1f && ready) {
            val by = if (owed != 0) Integer.signum(owed) else if (goes && now - rested > stage.hold(REST)) 1 else 0
            val i = col.things.indexOf(middle())
            val next = if (by == 0 || i < 0) null else col.things.getOrNull(i + by)
            if (next != null) {
                wayFor = if (owed != 0) QUICK else FLOW * (if (stage.look.still) 1.6f else 1f)
                if (owed != 0) owed -= by
                from = col.offset; to = home(next); way = 0f
            }
        }
        val pulse = if (way < 1f) sin(way * Math.PI).toFloat() else 0f
        rush = AlbumStage.lerp(rush, pulse, 1f - kotlin.math.exp(-3f * dt))
        rivers.forEachIndexed { i, r -> if (r !== centre) r.strand.step(r.speed * -1f * stage.drift * (0.55f + 1.7f * rush), dt, start = -h * (0.12f + 0.17f * i)) }
        if (now < 0.05) rivers.forEach { it.strand.lightAll() }
    }

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        for (v in rivers) for (t in v.strand.things) if (t.pic.photo == p) {
            val y = v.strand.at(t)
            if (y > h * 0.8f || y + t.tall < h * 0.2f) continue
            lay(v, t, y)
            return out.set(t.pic, r, dim = if (v === centre) 0f else v.dark + HUSH * (1f - AlbumStage.ease(rush)))
        }
        return false
    }

    private fun lay(v: River, t: Sign, y: Float) {
        // (at rest on whole pixels, where a picture is itself)
        val top = if (v === centre && way >= 1f) Math.round(y).toFloat() else y
        r.set(v.left, top, v.left + v.wide, top + t.tall)
        if (t.pic.w < v.wide - 1f) r.inset(((v.wide - t.pic.w) / 2f).roundToInt().toFloat(), 0f)
    }

    private val r = RectF()
    private val veil = Paint()
    private val ends = Paint(Paint.DITHER_FLAG).apply {
        shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x99020409.toInt(), 0x00020409, 0x00020409, 0x99020409.toInt()), floatArrayOf(0f, 0.11f, 0.89f, 1f), Shader.TileMode.CLAMP)
    }

    private val under = Paint(Paint.DITHER_FLAG).apply {
        shader = LinearGradient(0f, h * 0.40f, 0f, h * 0.65f, IntArray(9) { val u = it / 8f; Color.argb((247 * u * u * (3 - 2 * u)).roundToInt(), 3, 5, 10) }, null, Shader.TileMode.CLAMP)
    }

    override fun draw(c: Canvas, now: Double) {
        c.drawColor(0xFF03050A.toInt())
        val calm = 1f - AlbumStage.ease(rush)
        for (v in rivers) {
            v.strand.visible { t, y ->
                lay(v, t, y)
                stage.picture(c, t.pic, r, AlbumStage.ease(t.lit))
                // (above and below the one that rests it is dusk too)
                if (v === centre) {
                    val off = (kotlin.math.abs(r.centerY() - h / 2) / (t.tall * 0.5f + h * 0.18f)).coerceIn(0f, 1f)
                    veil.color = Color.argb((off * calm * 0.42f * 255).roundToInt(), 3, 5, 10)
                    if (Color.alpha(veil.color) > 0) c.drawRect(r, veil)
                }
            }
            if (v.dark > 0f) {
                veil.color = Color.argb(((v.dark + HUSH * calm) * 255).roundToInt(), 3, 5, 10)
                c.drawRect(v.left, 0f, v.left + v.wide, h, veil)
            }
        }
        c.drawRect(0f, 0f, w, h, ends)
        // (the time stands still and the pictures don't: the first river runs out into the dark before it gets there)
        if (stage.look.clock) rivers.minByOrNull { it.left }?.let { v -> c.drawRect(0f, h * 0.40f, v.left + v.wide, h, under) }
        // (within the first column: its words crossed over to the next, critic round 64)
        c.save()
        // (close to the side, where the column is narrow, but as far up from the foot as in any other view)
        c.translate(0f, (if (rivers.size == 3) -22f else -96f) * s)
        if (rivers.size == 3) stage.clock(c, AlbumStage.Corner.BottomLeft, 1f, shade = 0f, margin = 150f * s)
        else if (rivers.size == 5) stage.clock(c, AlbumStage.Corner.BottomLeft, 1f, shade = 0f, margin = 76f * s, narrow = true)
        else { c.save(); c.scale(0.92f, 0.92f, 0f, h); stage.clock(c, AlbumStage.Corner.BottomLeft, 1f, shade = 0f, margin = 72f * s, narrow = true); c.restore() }
        c.restore()
    }

    override fun turn(by: Int, now: Double) {
        owed = if (by * owed < 0) by else (owed + by).coerceIn(-3, 3)
        rivers.forEach { if (it !== centre) it.strand.shove(by * h * 0.35f * (if (it.speed < 0) 1f else -1f)) }
    }

    override fun leave() = rivers.forEach { it.strand.clear() }

    private companion object {
        /** Seconds one rests in the middle, and how long it takes to the next. */
        const val REST = 6.5f
        const val FLOW = 4.2f
        /** How much the streets beside it dim while there is something to look at. */
        const val HUSH = 0.17f
        const val QUICK = 0.8f
    }
}

/**
 * Lanterns: pictures floating down a dark river at night, each the face of a paper lantern on its own
 * small raft, a flame at its foot, mirrored in the water under it; hundreds more far off, and a city's
 * lights along the shore. After the lanterns set on the water at the end of summer.
 */
internal class LanternsScene(stage: AlbumStage) : AlbumScene(stage) {
    private inner class Lantern(val pic: Pic, val wide: Float, val tall: Float, length: Float, val before: Float, val phase: Float) : Strand.Thing(length) {
        override val settled get() = pic.settled
        /** The paper round the picture and at the lantern's side, brightest at the foot where the flame is. */
        val paper = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val mat = max(3f, 0.044f * tall)
        val post = max(2f, 0.010f * tall)
        val board = max(3f, 0.030f * tall)
        val high = tall + 2 * mat
        init {
            val tone = pic.photo.tone
            fun lit(c: Int) = AlbumStage.mix(c, tone, 0.10f)
            paper.shader = LinearGradient(0f, 0f, 0f, -high, intArrayOf(0xFFFFF6DF.toInt(), lit(0xFFFFDD9E.toInt()), lit(0xFFFFB765.toInt()), lit(0xFFD97F3C.toInt())), floatArrayOf(0f, 0.2f, 0.6f, 1f), Shader.TileMode.CLAMP)
        }
    }

    private inner class Water(val line: Float, val tall: Float, val speed: Float, val apart: ClosedFloatingPointRange<Float>, val mist: Float) {
        val strand = Strand(w, w * 0.45f, { _ -> lantern(this) }, { t: Lantern -> drop(t.pic) })
    }

    // (their feet further down the nearer they are)
    private val sparse = if (stage.look.many < 0) 1.2f else if (stage.look.many > 0) 0.62f else 1f
    private val waters = listOf(
        Water(h * 0.605f, 460f * s, 8f * s, 520f..1050f, 0.2f),
        Water(h * 0.69f, (if (stage.look.many < 0) 800f else 720f) * s, 17f * s, 850f..1500f, 0.07f),
        if (stage.look.many < 0) Water(h * 0.865f, 1360f * s, 30f * s, 1300f..1900f, 0f) else Water(h * 0.815f, 1060f * s, 30f * s, 1350f..2050f, 0f)
    )

    private fun lantern(v: Water): Lantern? {
        val led = lead?.takeIf { v === waters[2] && v.strand.things.isEmpty() }
        // (those far off are too small to be told of: a short thread is kept for the nearer ones)
        val t = thread?.takeIf { v === waters[0] && it.photos.size < 40 }
        val near = (if (t == null) ahead(9, 3) else stage.deck.ahead(stage.deck.size).filter { it !in t }.take(9).ifEmpty { ahead(9, 3) }).filter { it != lead }
        // (one that can stand as tall as its place wants, if there is one)
        val p = led ?: near.firstOrNull { it.h >= v.tall && it.aspect < 1.1f && stage.rnd.nextInt(3) > 0 } ?: near.firstOrNull { it.h >= v.tall && it.aspect < 1.6f } ?: near.firstOrNull() ?: return null
        take(p)
        val tall = min(v.tall * (0.9f + 0.1f * stage.rnd.nextFloat()), p.h.toFloat()).let { min(it, v.tall * 1.42f / p.aspect) }
        val wide = tall * p.aspect
        val space = AlbumStage.lerp(v.apart.start, v.apart.endInclusive, stage.rnd.nextFloat()) * s * sparse
        return Lantern(want(p, wide, tall), wide, tall, wide + space, space * 0.5f, stage.rnd.nextFloat() * 6f)
    }

    override val ready get() = night.done && waters.all { it.strand.ready }
    override val leading: Photo?
        get() {
            var best: Photo? = null
            var near = Float.MAX_VALUE
            for (v in waters.asReversed()) v.strand.visible { t, x -> val d = kotlin.math.abs(x + t.before + t.wide / 2 - w / 2) + (h - v.line) ; if (d < near) { near = d; best = t.pic.photo } }
            return best
        }

    override fun shown(each: (Photo) -> Unit) = waters.drop(1).forEach { it.strand.visible { t, _ -> each(t.pic.photo) } }

    private var begun = false
    override fun step(now: Double, dt: Float) {
        waters.forEachIndexed { i, v -> v.strand.step(v.speed * stage.drift, dt, start = if (i == 2) w * 0.04f else -w * (0.05f + 0.11f * i)) }
        if (!begun && ready) { begun = true; waters.forEach { it.strand.lightAll() } }
    }

    // ---- The night: sky, the far shore's lights, water ----
    private val horizon = h * 0.545f
    private val sky = Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, horizon, intArrayOf(0xFF04070F.toInt(), 0xFF0A1430.toInt(), 0xFF1B2750.toInt()), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP) }
    private val sea = Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, horizon, 0f, h, intArrayOf(0xFF141F44.toInt(), 0xFF080E22.toInt(), 0xFF03050C.toInt()), floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP) }
    /** All of the night that never moves, painted once beside the show and laid down whole: soft, so half the panel's size does. */
    private val night = stage.loader.later { backdrop() }

    /** The far shore as a camera sees it that looks at the pictures: a city out of focus, each light a disc, drawn out in the water. */
    private fun backdrop(): Bitmap {
        val b = Bitmap.createBitmap((stage.w / 2).coerceAtLeast(2), (stage.h / 2).coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(b.width / w, b.height / h)
        c.drawRect(0f, 0f, w, horizon, sky)
        c.drawRect(0f, horizon, w, h, sea)
        val r = java.util.Random(4)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        p.color = Color.WHITE
        repeat(130) {
            p.alpha = (255 * (0.10f + r.nextFloat() * 0.38f)).roundToInt()
            c.drawCircle(r.nextFloat() * w, r.nextFloat().pow(1.5f) * horizon * 0.82f, (1.6f + r.nextFloat() * 1.4f) * s, p)
        }
        fun pool(cx: Float, cy: Float, rx: Float, ry: Float, colour: Int, alpha: Float) {
            p.shader = android.graphics.RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb((alpha * 255).roundToInt(), Color.red(colour), Color.green(colour), Color.blue(colour)), Color.argb((alpha * 90).roundToInt(), Color.red(colour), Color.green(colour), Color.blue(colour)), 0x00FFFFFF and colour), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            p.alpha = 255
            c.save(); c.translate(cx, cy); c.scale(rx, ry); c.drawCircle(0f, 0f, 1f, p); c.restore()
            p.shader = null
        }
        pool(w * 0.66f, horizon, w * 0.46f, h * 0.24f, 0xFFB45AC0.toInt(), 0.42f)
        pool(w * 0.2f, horizon, w * 0.38f, h * 0.16f, 0xFF3F78D8.toInt(), 0.36f)
        // (the centre of the city to the right, a lower one to the left)
        fun swell(u: Float) = 0.14f + 0.86f * kotlin.math.exp(-((u - 0.7f) * (u - 0.7f)) / 0.02f) + 0.42f * kotlin.math.exp(-((u - 0.2f) * (u - 0.2f)) / 0.012f)
        // Its towers: drawn tiny and brought up again, so nothing of them has an edge
        val tiny = Bitmap.createBitmap(160, 20, Bitmap.Config.ARGB_8888)
        Canvas(tiny).let { t ->
            val q = Paint()
            var x = 0f
            while (x < 160f) {
                val bw = 1.6f + r.nextFloat() * 3.4f
                val bh = 17f * swell(x / 160f) * (0.4f + 0.6f * r.nextFloat())
                q.color = AlbumStage.mix(0xFF141D42.toInt(), 0xFF2C2F66.toInt(), r.nextFloat())
                q.alpha = 215
                t.drawRect(x, 20f - bh, x + bw, 20f, q)
                x += bw
            }
        }
        val shoreTall = 330f * s
        p.alpha = 255
        c.drawBitmap(tiny, null, RectF(0f, horizon - shoreTall, w, horizon), p)
        c.save(); c.scale(1f, -1f, 0f, horizon); p.alpha = 120; c.drawBitmap(tiny, null, RectF(0f, horizon - shoreTall * 0.8f, w, horizon), p); c.restore()
        tiny.recycle()
        val hues = intArrayOf(0xFFFFC27A.toInt(), 0xFFFFC27A.toInt(), 0xFFFFDDAE.toInt(), 0xFFFF9A5A.toInt(), 0xFFFF5FB0.toInt(), 0xFF5AD8FF.toInt(), 0xFFFFFFFF.toInt())
        repeat(210) {
            val u = r.nextFloat()
            val high = swell(u)
            if (r.nextFloat() > 0.25f + high) return@repeat
            val x = u * w
            val up = r.nextFloat().pow(1.4f) * shoreTall * 0.86f * high.coerceAtMost(1f)
            val big = (7f + r.nextFloat() * r.nextFloat() * 30f) * s
            val a = (0.16f + 0.4f * r.nextFloat()) * (1f - big / (60f * s))
            p.color = hues[r.nextInt(hues.size)]
            p.alpha = (a * 255).roundToInt()
            c.drawCircle(x, horizon - 8f * s - up, big, p)
            // a lens leaves the rim a little brighter
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * s
            p.alpha = (a * 120).roundToInt()
            c.drawCircle(x, horizon - 8f * s - up, big - s, p)
            p.style = Paint.Style.FILL
            pool(x, horizon + 30f * s + up * 0.5f + big * 2, big * 0.8f, (70f * s + up * 0.7f) + big * 2, p.color, a * 0.5f)
        }
        return b
    }

    private val stars = FloatArray(12 * 3).also { a -> val r = java.util.Random(9); for (i in 0 until 12) { a[i * 3] = r.nextFloat() * w; a[i * 3 + 1] = r.nextFloat() * horizon * 0.5f; a[i * 3 + 2] = 0.4f + r.nextFloat() * 0.4f } }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private val r = RectF()
    private val wood = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mist = Paint()
    private val water = Paint(Paint.FILTER_BITMAP_FLAG)
    private val back = RectF()
    private val side = android.graphics.Path()

    // Far out, too far to see what is on them: where each is (0..1 across), how near (0..1), when it flickers
    private val far = FloatArray(FAR * 3).also { a -> val q = java.util.Random(21); for (i in 0 until FAR) { a[i * 3] = q.nextFloat(); a[i * 3 + 1] = (i / (FAR - 1f)).pow(1.6f); a[i * 3 + 2] = q.nextFloat() * 6.3f } }
    private val flame = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(c: Canvas, now: Double) {
        night.value?.let { back.set(0f, 0f, w, h); c.drawBitmap(it, null, back, water.apply { alpha = 255 }) } ?: c.drawColor(0xFF070C1E.toInt())
        for (i in 0 until 12) { dot.alpha = (stars[i * 3 + 2] * 255 * (0.6f + 0.4f * sin(now * 0.7 + i * 2).toFloat())).roundToInt(); c.drawCircle(stars[i * 3], stars[i * 3 + 1], 2.2f * s, dot) }
        stage.grain(c)
        for (i in 0 until FAR) distant(c, far[i * 3], far[i * 3 + 1], far[i * 3 + 2], now)
        for (v in waters) v.strand.visible { t, x -> lantern(c, v, t, x, now) }
        stage.clock(c, AlbumStage.Corner.TopLeft, 1f, shade = 0f)
    }

    private fun distant(c: Canvas, at: Float, near: Float, phase: Float, now: Double) {
        val wide = (7f + 34f * near) * s
        val tall = wide * 1.25f
        val x = ((at * 1.1 + now * stage.drift * (1.2 + 5.5 * near) / 3840 * -1) % 1.1).let { if (it < 0) it + 1.1 else it }.toFloat() * w - w * 0.05f
        val y = horizon + (16f + 150f * near) * s
        val a = (0.5f + 0.35f * near) * (0.86f + 0.14f * sin(now * 1.9 + phase * 3).toFloat())
        water.alpha = (a * 255).roundToInt()
        back.set(x - wide * 2.6f, y - wide * 3.3f, x + wide * 2.6f, y + wide * 4.3f)
        c.drawBitmap(one, null, back, water)
        water.alpha = 255
    }

    /** One of those far out, painted once: its air, its paper, its flame and its light on the water drawn out towards us. */
    private val one: Bitmap by lazy {
        val wide = 41f * s
        val tall = wide * 1.25f
        Bitmap.createBitmap((wide * 5.2f).roundToInt().coerceAtLeast(8), (wide * 7.6f).roundToInt().coerceAtLeast(8), Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            val x = b.width / 2f
            val y = b.height * 3.3f / 7.6f
            stage.glow(c, x, y - tall / 2, wide * 2.6f, wide * 2.6f, FLAME, 0.34f)
            flame.color = FLAME
            c.drawRect(x - wide / 2, y - tall, x + wide / 2, y, flame)
            stage.glow(c, x, y - tall * 0.12f, wide * 0.6f, tall * 0.5f, 0xFFFFF0D2.toInt(), 0.8f)
            stage.glow(c, x, y + tall * 1.5f, wide * 0.8f, tall * 1.9f, FLAME, 0.42f)
        }
    }

    private fun bob(v: Water, t: Lantern, now: Double) = if (stage.look.still) 0f else (sin(now * 0.75 + t.phase) * 7 * v.tall / 1180f).toFloat()

    /** It rides the water: a hair to the one side and to the other. */
    private fun lean(v: Water, t: Lantern, now: Double) = if (stage.look.still) 0f else (sin(now * 0.43 + t.phase * 1.7) * 0.9 * (0.5 + 0.5 * v.tall / (1190f * s))).toFloat()

    /** The picture of [t], the lantern's foot on the raft under it. */
    private fun place(v: Water, t: Lantern, x: Float, now: Double, out: RectF) {
        val foot = v.line - t.board * 0.8f - t.mat + bob(v, t, now)
        out.set(x + t.before, foot - t.tall, x + t.before + t.wide, foot)
    }

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        for (v in waters.asReversed()) for (t in v.strand.things) if (t.pic.photo == p) {
            place(v, t, v.strand.at(t), now, r)
            if (r.left < w * 0.85f && r.right > w * 0.15f) return out.set(t.pic, r, lean = lean(v, t, now), dim = v.mist)
        }
        return false
    }

    private fun lantern(c: Canvas, v: Water, t: Lantern, x: Float, now: Double) {
        val b = t.pic.bitmap ?: return
        val lit = AlbumStage.ease(t.lit)
        if (lit <= 0f) return
        val depth = v.tall / (1180f * s)
        place(v, t, x, now, r)
        if (r.right < -w * 0.1f || r.left > w * 1.1f) return
        // (a flame is never quite still, and never flickers like a lamp that is broken)
        val burn = if (stage.look.still) 1f else 0.94f + 0.06f * (sin(now * 2.3 + t.phase * 5) * 0.6 + sin(now * 5.1 + t.phase * 9) * 0.4).toFloat()
        val warm = AlbumStage.mix(t.pic.photo.tone, 0xFFFFB468.toInt(), 0.66f)
        val clear = 1f - v.mist
        // its light: in the air round it, and lying on the water
        stage.glow(c, r.centerX(), AlbumStage.lerp(r.top, r.bottom, 0.62f), r.width() * 0.5f + 360f * depth * s, r.height() * 0.5f + 340f * depth * s, warm, 0.44f * lit * burn)
        stage.glow(c, r.centerX(), v.line + 60f * depth * s, r.width() * 0.95f, 200f * depth * s, warm, 0.52f * lit * burn)
        val lean = lean(v, t, now)
        val cx = r.centerX()
        val foot = r.bottom + t.mat
        val half = t.wide / 2 + t.mat
        c.save()
        c.rotate(-lean, cx, v.line)
        reflected(c, t, cx, half, v, lit * clear * burn, depth)
        if (stage.flying != t.pic.photo) mirror(c, t.pic, b, v, 2 * (v.line - r.bottom) - t.board, now, lit, depth)
        c.restore()

        c.save()
        c.rotate(lean, cx, v.line)
        c.translate(cx, foot)
        val a = (lit * 255).roundToInt()
        val hue = AlbumStage.mix(0xFF2B1A12.toInt(), 0xFF141B38.toInt(), v.mist * 2f)
        // The side one sees of it: it is a box, and all its lines run to the one point far off over the water
        val vx = w / 2 - cx
        val vy = horizon - foot
        // (the raft it stands on first, seen from a little above: the side wall stood out over the water, critic 6)
        val deck = half + t.board * 1.9f
        if (vy < 0) {
            side.rewind(); side.moveTo(-deck, 0f); side.lineTo(deck, 0f)
            side.lineTo(AlbumStage.lerp(deck, vx, BACK), AlbumStage.lerp(0f, vy, BACK)); side.lineTo(AlbumStage.lerp(-deck, vx, BACK), AlbumStage.lerp(0f, vy, BACK)); side.close()
            wood.color = AlbumStage.mix(hue, 0xFF7A4A26.toInt(), 0.45f * clear); wood.alpha = a
            c.drawPath(side, wood)
        }
        val edge = if (vx > 0) half else -half
        val bx = AlbumStage.lerp(edge, vx, BACK)
        if ((bx - edge) * vx > 0 && kotlin.math.abs(bx - edge) > 1.5f) {
            val by0 = AlbumStage.lerp(0f, vy, BACK)
            val by1 = AlbumStage.lerp(-t.high, vy, BACK)
            side.rewind(); side.moveTo(edge, 0f); side.lineTo(bx, by0); side.lineTo(bx, by1); side.lineTo(edge, -t.high); side.close()
            t.paper.alpha = a
            c.drawPath(side, t.paper)
            // (turned from us, it is a little the darker one, and the ribs under the paper show)
            wood.color = 0xFF5A2A12.toInt(); wood.alpha = (a * 0.36f).roundToInt()
            c.drawPath(side, wood)
            wood.strokeWidth = max(1f, t.post * 0.34f)
            wood.alpha = (a * 0.30f).roundToInt()
            for (i in 1 until RIBS) { val y = -t.high * i / RIBS; c.drawLine(edge, y, bx, AlbumStage.lerp(y, vy, BACK), wood) }
            // (the flame shines through it at the foot here too)
            c.save(); c.clipPath(side)
            stage.glow(c, (edge + bx) / 2, by0 - t.tall * 0.04f, kotlin.math.abs(bx - edge) * 1.5f, t.tall * 0.34f, 0xFFFFE7B8.toInt(), 0.75f * lit * burn)
            c.restore()
            wood.color = hue; wood.alpha = a
            wood.strokeWidth = t.post * 0.9f
            c.drawLine(bx, by0, bx, by1, wood)
            wood.strokeWidth = t.post * 1.5f
            c.drawLine(edge, -t.high, bx, by1, wood)
            c.drawLine(edge, 0f, bx, by0, wood)
        }
        // The front of it: paper in a wooden frame, the picture on the paper
        t.paper.alpha = a
        c.drawRect(-half, -t.high, half, 0f, t.paper)
        r.offset(-cx, -foot)
        stage.picture(c, t.pic, r, lit, askew = true)
        if (stage.flying != t.pic.photo) {
            // (lit from within: the flame at its foot shines through)
            c.save(); c.clipRect(r)
            stage.glow(c, 0f, r.bottom + t.tall * 0.05f, t.wide * 0.66f, t.tall * 0.36f, 0xFFFFCF8E.toInt(), 0.36f * lit * burn)
            c.restore()
        }
        if (v.mist > 0f) { mist.color = Color.argb((v.mist * lit * 255).roundToInt(), 9, 15, 38); c.drawRect(-half, -t.high, half, 0f, mist) }
        r.offset(cx, foot)
        wood.color = hue; wood.alpha = a
        c.drawRect(-half - t.post, -t.high, -half, 0f, wood)
        c.drawRect(half, -t.high, half + t.post, 0f, wood)
        // its lid a little wider than it, and the raft it stands on wider still
        val cap = half + t.post * 2.4f
        c.drawRect(-cap, -t.high - t.board * 0.62f, cap, -t.high, wood)
        val raft = half + t.board * 1.9f
        c.drawRect(-raft, 0f, raft, t.board, wood)
        // (the flame on their edges)
        wood.color = 0xFFFFC27C.toInt()
        wood.alpha = (a * 0.55f * clear * burn).roundToInt()
        c.drawRect(-raft, 0f, raft, max(1f, t.board * 0.10f), wood)
        c.drawRect(-cap, -t.high - max(1f, t.board * 0.09f), cap, -t.high, wood)
        c.restore()
        // where it meets the water its light gathers
        stage.glow(c, cx, v.line + t.board * 0.25f, raft * 1.05f, 26f * depth * s, 0xFFFFD9A8.toInt(), 0.5f * lit * clear * burn)
    }

    /** The lantern itself in the water: its raft, its paper and its posts, sinking into the dark. */
    private fun reflected(c: Canvas, t: Lantern, cx: Float, half: Float, v: Water, lit: Float, depth: Float) {
        c.save()
        c.translate(cx, v.line + t.board * 0.2f)
        wood.color = 0xFF070508.toInt(); wood.alpha = (150 * lit).roundToInt()
        c.drawRect(-half - t.board * 1.8f, 0f, half + t.board * 1.8f, t.board * 1.1f, wood)
        stage.glow(c, 0f, t.board, half * 1.12f, t.high * 0.62f, 0xFFFFBE78.toInt(), 0.62f * lit)
        c.restore()
    }

    private val verts = FloatArray((ROWS + 1) * 4)
    private val inks = IntArray((ROWS + 1) * 2)

    /** The picture upside down in the water, [under] the picture's own foot, one soft sheet of it that sways the more the further down it is, and sinks into the dark. */
    private fun mirror(c: Canvas, pic: Pic, b: Bitmap, v: Water, under: Float, now: Double, lit: Float, depth: Float) {
        val top = r.bottom + under
        val high = r.height() * 0.86f
        val deep = min(r.height() * 0.62f, h - top)
        if (deep <= 0f) return
        val t0 = pic.photo.id.hashCode() % 7
        for (j in 0..ROWS) {
            // (the picture's foot at the water's edge, its head furthest down)
            val down = high * (1f - j / ROWS.toFloat())
            val u = down / deep
            val sway = (sin(u * 7.5 - now * 1.25 + t0) * (1.5f + 17f * u.coerceAtMost(1f)) * depth * s).toFloat()
            verts[j * 4] = r.left + sway; verts[j * 4 + 1] = top + down
            verts[j * 4 + 2] = r.right + sway; verts[j * 4 + 3] = top + down
            val a = if (u >= 1f) 0 else ((1f - u).pow(1.6f) * 0.5f * lit * (1f - v.mist * 0.6f) * 255).roundToInt()
            // (its light goes with it: the sheet is multiplied by these)
            inks[j * 2] = Color.argb(a, 255, 255, 255); inks[j * 2 + 1] = inks[j * 2]
        }
        water.alpha = 255
        c.drawBitmapMesh(b, 1, ROWS, verts, 0, inks, 0, water)
    }

    /** The next of the nearest ones to the middle; those further out as much less far as they are away. */
    override fun turn(by: Int, now: Double) {
        val near = waters.last()
        val far = near.strand.shoveTo(by) { it.before + it.wide / 2 }
        waters.forEach { if (it !== near) it.strand.shove(far * it.speed / near.speed) }
    }

    override fun leave() = waters.forEach { it.strand.clear() }

    private companion object {
        const val ROWS = 28
        /** So many lanterns too far off to tell what is on them. */
        const val FAR = 44
        const val RIBS = 9
        const val FLAME = 0xFFFFB05E.toInt()
        /** How far back a lantern goes, of the way to where all lines meet. */
        const val BACK = 0.085f
    }
}

/**
 * Gallery wall: framed pictures on an endless wall, each at its real size or smaller, under its own
 * lamp. One walks slowly along it; the step is never quite the same and never quite stops.
 */
internal class GalleryScene(stage: AlbumStage) : AlbumScene(stage) {
    private inner class Framed(val pic: Pic, val x: Float, val y: Float, val wide: Float, val tall: Float, val wood: Int, val mat: Float, val caption: String?)
    private inner class Hanging(val frames: List<Framed>, length: Float) : Strand.Thing(length) {
        override val settled get() = frames.all { it.pic.settled }
    }

    private val DAY = java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH)
    private val wall = Strand(w, w * 0.5f, { _ -> hang() }, { t: Hanging -> t.frames.forEach { drop(it.pic) } })
    private val middle = h * 0.44f
    private var hung = 0
    private val bar = 24f * s

    private fun framed(p: Photo, mostW: Float, mostH: Float, x: Float, y: (Float) -> Float): Framed {
        take(p)
        val fit = minOf(mostW * s / p.w, mostH * s / p.h, 1f)
        val pw = p.w * fit
        val ph = p.h * fit
        val mat = Math.round((0.085f * min(pw, ph)).coerceIn(44f * s, 120f * s)).toFloat()
        // (on a wall of one month or one summer the plates say the day, and on one day's nothing: the same month stood there four times, critic 6)
        val caption = stage.whenFor(p)?.let { if (p.from != null || AlbumDeck.isMemory(it) || thread?.dated != true || p !in thread!!) it else if (thread!!.key.startsWith("d")) null else DAY.format(java.util.Date(p.taken)) }
        val wood = hung++
        return Framed(want(p, pw, ph), x, Math.round(y(ph + 2 * (mat + bar))).toFloat(), pw, ph, wood, mat, caption)
    }

    private fun Framed.outer() = wide + 2 * (mat + bar)
    private fun Framed.outerTall() = tall + 2 * (mat + bar)

    /** The next group on the wall: a large one alone, or two smaller, one over the other. */
    private fun hang(): Hanging? {
        val near = nextUp(10, 3)
        val p = near.firstOrNull() ?: return null
        val space = SPACE * s
        val second = near.drop(1).firstOrNull { it.aspect > 1.15f }
        if ((if (stage.look.many < 0) false else if (stage.look.many > 0) hung % 7 != 0 else hung % 5 in 2..3) && p.aspect > 1.15f && second != null) {
            val between = 150f * s
            val a = framed(p, 900f, 520f, 0f) { t -> middle - t - between / 2 }
            val b = framed(second, 900f, 520f, 0f) { between / 2 + middle }
            val wide = max(a.outer(), b.outer())
            // (their middles on one line down)
            val fa = Framed(a.pic, (wide - a.outer()) / 2, a.y, a.wide, a.tall, a.wood, a.mat, a.caption.takeIf { it != b.caption || p.words != null })
            val fb = Framed(b.pic, (wide - b.outer()) / 2, b.y, b.wide, b.tall, a.wood, b.mat, b.caption)
            return Hanging(listOf(fa, fb), wide + space)
        }
        val few = stage.look.many < 0
        val f = if (p.aspect >= 1f) framed(p, if (few) 2060f else 1720f, if (few) 1300f else 1160f, 0f) { t -> middle - t / 2 } else framed(p, if (few) 1180f else 1080f, if (few) 1320f else 1230f, 0f) { t -> middle - t / 2 }
        return Hanging(listOf(f), f.outer() + space)
    }

    override val ready get() = wall.ready
    override fun shown(each: (Photo) -> Unit) = wall.visible { t, _ -> t.frames.forEach { each(it.pic.photo) } }
    override val leading: Photo?
        get() {
            var best: Photo? = null
            var near = Float.MAX_VALUE
            wall.visible { t, x -> t.frames.forEach { f -> val d = kotlin.math.abs(x + f.x + f.outer() / 2 - w / 2); if (d < near) { near = d; best = f.pic.photo } } }
            return best
        }

    private var begun = false
    override fun step(now: Double, dt: Float) {
        // Walking as one does along a wall: on to the next, and a while before it. Always on its way, no picture on it was
        // ever pixel for pixel (critic 9)
        val asked = !wall.settledDown
        if (asked) { stood = -1.0; before = null; pace = 0f }
        var next: Hanging? = null
        var left = Float.MAX_VALUE
        if (!asked && begun) for (t in wall.things) {
            val d = wall.at(t) + (t.length - SPACE * s) / 2 - w / 2
            if (t !== before && d > -3f && d < left) { left = d; next = t }
        }
        if (stood >= 0) { if (goes && now - stood > stage.hold(LOOK)) { stood = -1.0; before = at; at = null; pace = 0f } }
        var go = 0f
        if (!asked && stood < 0) {
            if (next == null || !begun) go = WALK * s * stage.drift * dt
            else {
                pace = min(pace + 90f * s * dt, min(WALK * s * stage.drift, left * 1.1f + 10f * s))
                go = pace * dt
                if (go >= left) { go = left; stood = now; at = next }
            }
        }
        wall.step(go / dt.coerceAtLeast(0.001f), dt, start = if (lead != null) w * 0.3f else 260f * s)
        if (!begun && ready) { begun = true; wall.lightAll() }
    }

    /** Since when one stands before [at], or -1 on the way; [before]: the one just left. */
    private var stood = -1.0
    private var at: Hanging? = null
    private var before: Hanging? = null
    private var pace = 0f
    override val moving get() = stood < 0 || !wall.settledDown || wall.things.any { it.lit < 1f && it.settled }
    override val calm get() = stood >= 0

    private val plaster = Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF3A3D47.toInt(), 0xFF2B2E38.toInt(), 0xFF15171E.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r = RectF()
    private val q = RectF()

    override fun draw(c: Canvas, now: Double) {
        c.drawRect(0f, 0f, w, h, plaster)
        stage.grain(c, dx = -wall.offset)
        // The lamps first, all of them, so no light falls over a neighbour's frame
        wall.visible { t, x ->
            val f = t.frames.first()
            val ow = t.frames.maxOf { it.outer() }
            val top = f.y
            val foot = t.frames.last().let { it.y + it.outerTall() }
            stage.glow(c, x + ow / 2, AlbumStage.lerp(top, foot, 0.36f), ow * 0.5f + 460f * s, (foot - top) * 0.5f + 560f * s, 0xFFFFE3BC.toInt(), 0.42f * (0.35f + 0.65f * AlbumStage.ease(t.lit)))
        }
        // (on whole pixels while one stands there, each picture itself)
        wall.visible { t, x -> t.frames.forEach { frame(c, it, if (stood >= 0) Math.round(x + it.x).toFloat() else x + it.x, t.lit) } }
        stage.clock(c, AlbumStage.Corner.BottomLeft, 1f, shade = 0f)
    }

    private fun frame(c: Canvas, f: Framed, x: Float, lit: Float) {
        r.set(x, f.y, x + f.outer(), f.y + f.outerTall())
        // the lamp is above: the shadow falls below, a close dark one and a wide soft one
        stage.shadow(c, r, 190f * s, 0f, 78f * s, 0.55f)
        stage.shadow(c, r, 44f * s, 0f, 14f * s, 0.6f)
        // (asked for anew each time: another kind is there as it is chosen)
        val kind = stage.look.frames
        fill.color = kind.woods[f.wood % kind.woods.size]
        c.drawRect(r, fill)
        // the wood's edges, lit from above
        line.strokeWidth = 3f * s
        line.color = Color.argb(70, 255, 255, 255)
        c.drawLine(r.left, r.top + 1.5f * s, r.right, r.top + 1.5f * s, line)
        line.color = Color.argb(90, 0, 0, 0)
        c.drawLine(r.left, r.bottom - 1.5f * s, r.right, r.bottom - 1.5f * s, line)
        wood(c, fill.color)
        q.set(r); q.inset(bar, bar)
        fill.color = kind.card
        c.drawRect(q, fill)
        // the frame's shadow on the mat, then the cut in the card round the picture
        fill.color = Color.argb(46, 20, 18, 14)
        c.drawRect(q.left, q.top, q.right, q.top + 12f * s, fill)
        fill.color = Color.argb(22, 20, 18, 14)
        c.drawRect(q.left, q.top + 12f * s, q.right, q.top + 24f * s, fill)
        q.inset(f.mat, f.mat)
        fill.color = AlbumStage.shade(kind.card, if (kind == AlbumFrames.Brass) 2.2f else 0.86f)
        c.drawRect(q.left - 7f * s, q.top - 7f * s, q.right + 7f * s, q.bottom + 7f * s, fill)
        fill.color = 0xFF1A1C22.toInt()
        c.drawRect(q, fill)
        stage.picture(c, f.pic, q, AlbumStage.ease(lit))
        val own = f.pic.photo.words
        (f.caption ?: own?.let { "" })?.let {
            // Its own small brass plate under the middle of the frame, as in a museum: nobody takes it for today's date
            val ink = stage.ink
            ink.textAlign = Paint.Align.CENTER
            ink.textSize = 46f * s
            val half = max(ink.measureText(it), own?.let { o -> ink.textSize = 54f * s; ink.measureText(o).also { ink.textSize = 46f * s } } ?: 0f) / 2 + 34f * s
            val tall = (if (own != null && it.isNotEmpty()) 140f else if (own != null) 82f else 72f) * s
            val x0 = r.centerX()
            // (gone before it comes over the clock in the corner, where it hangs low enough to)
            val a = if (stage.look.clock && r.bottom + 120f * s > h - (if (thread != null) 530f else 460f) * s) ((x0 - half - 696f * s) / (260f * s)).coerceIn(0f, 1f) else 1f
            if (a > 0f) {
                val top = r.bottom + 34f * s
                q.set(x0 - half, top, x0 + half, top + tall)
                stage.shadow(c, q, 26f * s, 0f, 8f * s, 0.5f * a)
                fill.color = BRASS
                fill.alpha = (255 * a).roundToInt()
                c.drawRoundRect(q, 6f * s, 6f * s, fill)
                line.strokeWidth = 2f * s
                line.color = Color.argb((90 * a).roundToInt(), 255, 244, 214)
                c.drawLine(q.left + 6f * s, q.top + 1f * s, q.right - 6f * s, q.top + 1f * s, line)
                ink.color = 0xFF2A2013.toInt()
                ink.alpha = (235 * a).roundToInt()
                if (own != null) {
                    // (engraved over when it was, which is the smaller line)
                    ink.textSize = 54f * s
                    c.drawText(own, x0, top + 60f * s, ink)
                    ink.textSize = 42f * s
                    ink.alpha = (190 * a).roundToInt()
                }
                c.drawText(it.removePrefix("Taken in "), x0, top + (if (own != null) 118f else 52f) * s, ink)
                fill.alpha = 255
            }
        }
    }

    /** The frame round [r] is four pieces of wood: a faint grain along each, their joints at the corners, and a lip of light towards the picture. */
    private fun wood(c: Canvas, colour: Int) {
        val pale = Color.red(colour) + Color.green(colour) + Color.blue(colour) > 180
        line.strokeWidth = 1.6f * s
        line.color = if (pale) Color.argb(34, 40, 22, 8) else Color.argb(20, 255, 255, 255)
        for (i in 1..3) {
            val u = bar * (0.14f + 0.23f * i)
            c.drawLine(r.left + u, r.top + u, r.right - u, r.top + u, line)
            c.drawLine(r.left + u, r.bottom - u, r.right - u, r.bottom - u, line)
            c.drawLine(r.left + u, r.top + u, r.left + u, r.bottom - u, line)
            c.drawLine(r.right - u, r.top + u, r.right - u, r.bottom - u, line)
        }
        line.strokeWidth = 2f * s
        line.color = Color.argb(if (pale) 74 else 120, 0, 0, 0)
        c.drawLine(r.left, r.top, r.left + bar, r.top + bar, line)
        c.drawLine(r.right, r.top, r.right - bar, r.top + bar, line)
        c.drawLine(r.left, r.bottom, r.left + bar, r.bottom - bar, line)
        c.drawLine(r.right, r.bottom, r.right - bar, r.bottom - bar, line)
        line.strokeWidth = 3f * s
        line.color = Color.argb(if (pale) 96 else 46, 255, 255, 255)
        c.drawLine(r.left + bar, r.bottom - bar + 1.5f * s, r.right - bar, r.bottom - bar + 1.5f * s, line)
        line.color = Color.argb(60, 0, 0, 0)
        c.drawLine(r.left + bar, r.top + bar - 1.5f * s, r.right - bar, r.top + bar - 1.5f * s, line)
    }

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        for (t in wall.things) for (f in t.frames) if (f.pic.photo == p) {
            val x = wall.at(t) + f.x
            if (x > w * 0.85f || x + f.outer() < w * 0.15f) return false
            r.set(x, f.y, x + f.outer(), f.y + f.outerTall())
            r.inset(bar + f.mat, bar + f.mat)
            return out.set(f.pic, r)
        }
        return false
    }

    /** On to the next frame, in the middle of the wall one stands before. */
    override fun turn(by: Int, now: Double) { wall.shoveTo(by) { (it.length - SPACE * s) / 2 } }

    override fun leave() = wall.clear()

    private companion object {
        const val BRASS = 0xFFB49A66.toInt()
        /** Between two frames. */
        const val SPACE = 250f
        /** As fast as one walks on, and how long one stands there. */
        const val WALK = 240f
        const val LOOK = 7f
    }
}
