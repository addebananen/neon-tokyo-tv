package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * On this day: these very days, year after year. The year stands large at the left and turns like a
 * counter as the show walks on, its pictures whole beside it, and along the foot runs a line of all
 * the years with a light on the one it is in. The way goes from the oldest towards now.
 */
internal class DayScene(stage: AlbumStage) : AlbumScene(stage) {
    /** One stop on the way: a year, and as many of its pictures as stand together. */
    private inner class Stop(val then: AlbumDeck.Companion.Then, val photos: List<Photo>, val week: Boolean = then.week, val month: Boolean = false) {
        val rects: List<RectF> = lay(photos)
        var pics: List<Pic>? = null
        var light: AlbumLoader.Later<Bitmap?>? = null
        val settled get() = pics?.all { it.settled } == true && light?.done == true
        /** Over the turn of the year the years between and the years on the calendar are not the same: said as what it was. */
        val told = when {
            then.ago == 0 -> "This year"
            !week && !month -> AlbumStage.spelt(then.ago) + " ago"
            // (the year stands over it: "three years ago" beside 2024 in December of 2026 was a riddle)
            week && then.year + then.ago != last -> if (then.year + then.ago > last) "Its first days" else "Its last days"
            else -> AlbumStage.spelt(then.ago) + if (week) " ago this week" else " ago this month"
        }
        val day = days(photos)
        fun open() {
            if (pics != null) return
            pics = photos.mapIndexed { i, p -> take(p); val r = rects[i]; want(p, max(r.width(), r.height() * p.aspect), max(r.height(), r.width() / p.aspect)) }
            val lead = photos[0]
            val at = rects[0]
            light = stage.loader.later { AlbumWall(lead, stage.w, stage.h) { p, pw, ph -> stage.loader.now(p, pw, ph) }.light(at, 0.34f) }
        }
        fun close() { pics?.forEach { drop(it) }; pics = null; light = null }
    }

    private val last = java.util.Calendar.getInstance().apply { timeInMillis = stage.today() }.get(java.util.Calendar.YEAR)
    private val today = dayOf(stage.today())
    private var looked = 0
    /** Past midnight these days are other days. */
    var stale = false
        private set
    private fun dayOf(t: Long): Int { val c = java.util.Calendar.getInstance(); c.timeInMillis = t; return c.get(java.util.Calendar.DAY_OF_YEAR) }

    /** These very days year by year, and then, where they are few, the rest of the month in the same years: an evening is long. */
    private val stops: List<Stop> = AlbumDeck.thisDay(stage.deck.all(), stage.today()).let { near ->
        val first = near.flatMap { t -> t.photos.chunked(3).take(3).map { Stop(t, it) } }
        if (near.none { it.week } || first.size >= 9) first
        else first + AlbumDeck.thisMonth(stage.deck.all(), stage.today()).mapNotNull { t ->
            val rest = t.photos.filter { p -> first.none { p in it.photos } }
            if (rest.isEmpty()) null else AlbumDeck.Companion.Then(t.year, t.ago, false, rest)
        }.flatMap { t -> t.photos.chunked(3).take(2).map { Stop(t, it, week = false, month = true) } }
    }
    val any get() = stops.isNotEmpty()

    /** The stop it is at, or on its way to, counted on and on: past the last comes the first again. */
    private var to = 0
    private var from = 0
    /** 0..1 of the way from the one to the other. */
    private var way = 1f
    private var wayFor = SLOW
    private var since = 0.0
    private var owed = 0

    private fun stop(i: Int) = stops[Math.floorMod(i, stops.size)]

    override fun holds() = stops.flatMap { it.photos }
    override val ready get() = stop(to).settled
    override val leading: Photo? get() = stop(to).photos.firstOrNull()
    override val moving get() = way < 1f
    override val calm get() = way >= 1f

    override fun step(now: Double, dt: Float) {
        if (stops.isEmpty()) return
        // (it goes on from where it was last time; or it opens on the year of the picture that is handed to it)
        if (looked == 0) { to = stage.dayAt % stops.size; from = to }
        lead?.let { l -> stops.indexOfFirst { l in it.photos }.takeIf { it >= 0 }?.let { to = it; from = it }; lead = null }
        if (++looked % 600 == 0 && dayOf(stage.today()) != today) stale = true
        val here = stop(to)
        here.open()
        if (way < 1f) { way = (way + dt / wayFor).coerceAtMost(1f); if (way >= 1f) since = now; return }
        if (!here.settled) { since = now; return }
        if (stops.size == 1) return
        // (the ones beside it read and waiting, the rest let go)
        val next = stop(to + 1)
        val before = stop(to - 1)
        next.open()
        if (next.settled) before.open()
        stops.forEach { if (it !== here && it !== next && it !== before) it.close() }
        stage.dayAt = Math.floorMod(to + 1, stops.size)
        val by = if (owed != 0) Integer.signum(owed) else if (goes && now - since > stage.hold(HOLD)) 1 else 0
        if (by == 0 || !stop(to + by).settled) return
        wayFor = if (owed != 0) QUICK else SLOW
        owed -= if (owed != 0) by else 0
        from = to
        to += by
        way = 0f
    }

    override fun turn(by: Int, now: Double) { if (stops.size > 1) owed = if (by * owed < 0) by else (owed + by).coerceIn(-2, 2) }

    // ---- How they stand ----

    /** Up to three pictures, each whole and none larger than it is, as large together as the room beside the year allows. */
    private fun lay(photos: List<Photo>): List<RectF> {
        val room = RectF(ROOM[0] * w, ROOM[1] * h, ROOM[2] * w, ROOM[3] * h)
        val gap = 26f * s
        var best: List<RectF> = emptyList()
        var most = -1f
        // each way: how wide each stands for a height of one, side by side or over each other
        fun weigh(shape: Float, cells: List<RectF>) {
            var k = min(room.width() / shape, room.height())
            photos.forEachIndexed { i, p -> k = min(k, p.w / cells[i].width()) }
            val area = k * k * shape
            if (area <= most) return
            most = area
            val left = room.left + (room.width() - shape * k) / 2
            val top = room.top + (room.height() - k) / 2
            best = cells.map { r ->
                AlbumStage.rect(floatArrayOf(
                    left + r.left * k + if (r.left > 0.001f) gap / 2 else 0f, top + r.top * k + if (r.top > 0.001f) gap / 2 else 0f,
                    left + r.right * k - if (r.right < shape - 0.001f) gap / 2 else 0f, top + r.bottom * k - if (r.bottom < 0.999f) gap / 2 else 0f
                ))
            }
        }
        val a = photos.map { it.aspect }
        run { var x = 0f; weigh(a.sum(), a.map { v -> RectF(x, 0f, x + v, 1f).also { x += v } }) }
        if (photos.size > 1) {
            val inv = a.sumOf { 1.0 / it }.toFloat()
            var y = 0f
            weigh(1f / inv, a.map { v -> RectF(0f, y, 1f / inv, y + 1f / v / inv).also { y += 1f / v / inv } })
        }
        if (photos.size == 3) {
            // (the first large, the two others one over the other beside it)
            val side = 1f / (1f / a[1] + 1f / a[2])
            val cut = side / a[1]
            weigh(a[0] + side, listOf(RectF(0f, 0f, a[0], 1f), RectF(a[0], 0f, a[0] + side, cut), RectF(a[0], cut, a[0] + side, 1f)))
            // (or it over the two)
            val low = 1f / (a[1] + a[2])
            val shape = 1f / (1f / a[0] + low)
            val foot = shape / a[0]
            weigh(shape, listOf(RectF(0f, 0f, shape, foot), RectF(0f, foot, shape * a[1] * low, 1f), RectF(shape * a[1] * low, foot, shape, 1f)))
        }
        return best
    }

    // ---- Drawing ----
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val all = RectF(0f, 0f, w, h)
    private val r = RectF()

    override fun draw(c: Canvas, now: Double) {
        if (stops.isEmpty()) { c.drawColor(Color.BLACK); return }
        val k = AlbumStage.ease(way)
        val a = stop(from)
        val b = stop(to)
        val going = way < 1f && a !== b
        if (going) ground(c, a, 1f)
        ground(c, b, if (going) k else 1f)
        stage.grain(c, all)
        // (moved a hair every minute, with the clock: the same year may stand here all night)
        c.save()
        c.translate(stage.nudgeX, stage.nudgeY)
        val by = if (to >= from) 1f else -1f
        // (what goes leaves ahead of what comes, and those further in lag a little behind: a street, not a slide)
        if (going) pictures(c, a, -by, k, leaves = true)
        pictures(c, b, by, if (going) 1f - k else 0f)
        years(c, a, b, if (going) k else 1f)
        c.restore()
        stage.clock(c, AlbumStage.Corner.TopLeft, 1f, shade = 0f, margin = LEFT * s)
    }

    private fun ground(c: Canvas, x: Stop, alpha: Float) {
        val light = x.light?.value
        if (light == null) { c.drawColor(AlbumStage.mix(0xFF05070C.toInt(), AlbumStage.shade(x.photos[0].tone, 0.2f), alpha)); return }
        soft.alpha = (alpha * 255).roundToInt()
        c.drawBitmap(light, null, all, soft)
    }

    /** [x]'s pictures, [off] (0..1) of the way out at the right ([side] 1) or the left. */
    private fun pictures(c: Canvas, x: Stop, side: Float, off: Float, leaves: Boolean = false) {
        x.pics?.forEachIndexed { i, pic ->
            r.set(x.rects[i])
            val u = (off * (1f + 0.22f * i)).coerceIn(0f, 1f)
            if (u > 0f) r.offset(side * u * w * (if (leaves) 0.06f else 0.22f), 0f)
            // (gone before the ones that come are really there: two pictures half seen through each other are neither)
            val alpha = (if (leaves) 1f - u * 3.4f else (0.68f - u) / 0.5f).coerceIn(0f, 1f)
            if (alpha <= 0f) return@forEachIndexed
            stage.shadow(c, r, 150f * s, 0f, 40f * s, 0.55f * alpha, over = r.takeIf { alpha < 1f })
            stage.picture(c, pic, r, alpha)
        }
    }

    private val wide = FloatArray(10)
    private val first = min(last, stops.minOfOrNull { it.then.year } ?: last)

    /** The year, turning as it goes from [a]'s to [b]'s, what it was, and the line of them all. */
    private fun years(c: Canvas, a: Stop, b: Stop, k: Float) {
        val ink = stage.ink
        val small = stage.small
        ink.textAlign = Paint.Align.CENTER
        ink.textSize = 430f * s
        ink.color = Color.WHITE
        for (n in 0..9) wide[n] = ink.measureText(DIGITS[n])
        // (each as wide as it is, between two of them on its way from the one's width to the other's)
        var pen = LEFT * s - 22f * s
        val base = h * 0.575f
        // (each figure that is another goes straight from the one to the other: rolled through the years between, those
        // with nothing in them stood there by halves, critic 9)
        val on = if (b.then.year >= a.then.year) 1f else -1f
        // (each goes round behind a window as high as it is: one over the other they were no figure at all, critic 7)
        c.save()
        c.clipRect(0f, base - 336f * s, w, base + 22f * s)
        for (i in 0..3) {
            val one = a.then.year / TENS[3 - i] % 10
            val two = b.then.year / TENS[3 - i] % 10
            // (the last of them first, as a counter's wheels)
            val u = if (one == two) 1f else AlbumStage.ease((k - 0.07f * (3 - i)) / 0.79f)
            val cell = AlbumStage.lerp(wide[one], wide[two], u) + 6f * s
            for (n in 0..1) {
                val off = if (n == 0) -u * on else (1f - u) * on
                val alpha = (1f - abs(off) * 1.15f).coerceIn(0f, 1f)
                if (alpha <= 0f) continue
                ink.alpha = (alpha * 245 * stage.saidBy).roundToInt()
                c.drawText(DIGITS[if (n == 0) one else two], pen + cell / 2, base + off * 350f * s, ink)
            }
            pen += cell
        }
        c.restore()
        ink.textAlign = Paint.Align.LEFT
        small.textAlign = Paint.Align.LEFT
        fun told(x: Stop, alpha: Float) {
            if (alpha <= 0f) return
            ink.textSize = 72f * s
            ink.alpha = (alpha * 255 * stage.saidBy).roundToInt()
            c.drawText(x.told, LEFT * s, base + 128f * s, ink)
            small.textSize = 50f * s
            small.color = Color.WHITE
            small.alpha = (alpha * 200 * stage.fine * stage.saidBy).roundToInt()
            c.drawText(x.day, LEFT * s, base + 208f * s, small)
        }
        if (a.told == b.told && a.day == b.day) told(b, 1f) else { told(a, if (k < 1f) (1f - k * 7f).coerceIn(0f, 1f) else 0f); told(b, (k * 7f - 6f).coerceIn(0f, 1f)) }

        // The line: every year from the first there is to this one, lit where there is something, and where it is now
        val y = h * 0.915f
        val x0 = LEFT * s
        val x1 = w - LEFT * s
        val span = max(1, last - first)
        fun x(year: Float) = if (last == first) x1 else x0 + (x1 - x0) * (year - first) / span
        line.color = Color.argb(60, 255, 255, 255)
        c.drawRect(x0, y - 1.5f * s, x1, y + 1.5f * s, line)
        val here = x(AlbumStage.lerp(a.then.year.toFloat(), b.then.year.toFloat(), k))
        line.color = Color.argb(170, 255, 255, 255)
        c.drawRect(x0, y - 1.5f * s, here, y + 1.5f * s, line)
        small.textSize = 46f * s
        val each = max(1, (span + 13) / 14)
        val had = stops.map { it.then.year }.toHashSet()
        for (year in first..last) {
            val has = year in had
            val px = x(year.toFloat())
            line.color = Color.argb(if (has) 255 else 110, 255, 255, 255)
            c.drawCircle(px, y, (if (has) 10f else 5f) * s, line)
            if (!has && year != last && (last - year) % each != 0) continue
            val near = (1f - abs(px - here) / (150f * s)).coerceIn(0f, 1f)
            small.textAlign = if (year == first && last != first) Paint.Align.LEFT else if (year == last) Paint.Align.RIGHT else Paint.Align.CENTER
            small.alpha = (((if (has) 170 else 95) + 85 * near) * stage.fine).roundToInt().coerceIn(0, 255)
            c.drawText(if (year == last) "Now" else year.toString(), px, y + 74f * s, small)
        }
        stage.glow(c, here, y, 120f * s, 120f * s, AlbumStage.mix(a.photos[0].tone, b.photos[0].tone, k), 0.9f)
        line.color = Color.WHITE
        c.drawCircle(here, y, 17f * s, line)
        small.textAlign = Paint.Align.LEFT
    }

    private fun days(photos: List<Photo>): String {
        val f = java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH)
        val all = photos.map { f.format(java.util.Date(it.taken)) }.distinct()
        if (all.size == 1) return all[0]
        val (d0, m0) = all.first().split(' ')
        val (_, m1) = all.last().split(' ')
        return if (m0 == m1) "$d0\u2013${all.last()}" else "${all.first()} \u2013 ${all.last()}"
    }

    override fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean {
        if (stops.isEmpty() || way < 1f) return false
        val x = stop(to)
        val i = x.photos.indexOf(p)
        return i >= 0 && x.pics?.getOrNull(i)?.let { r.set(x.rects[i]); r.offset(stage.nudgeX, stage.nudgeY); out.set(it, r) } == true
    }

    override fun leave() = stops.forEach { it.close() }

    private companion object {
        const val HOLD = 13f
        const val SLOW = 2.4f
        const val QUICK = 0.85f
        const val LEFT = 172f
        val DIGITS = Array(10) { it.toString() }
        val TENS = intArrayOf(1, 10, 100, 1000)
        /** Where the pictures stand, of the screen. */
        val ROOM = floatArrayOf(0.365f, 0.085f, 0.962f, 0.845f)
    }
}
