package com.lumera.app.album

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
    private inner class Print(val pic: Pic, val place: Int, val cx: Float, val cy: Float, val lean: Float, val wide: Float, val tall: Float, val stamp: String?) {
        var landed = -1.0
        var leaving = -1.0
    }

    private val prints = ArrayList<Print>()
    private var coming: Print? = null
    private var last = -100.0
    private var dealt = 0
    private var now = 0.0
    private var hurry = 0
    // (the lower left corner is left to the clock when there is one: nobody lies under it)
    private val places = listOf(0.17f to 0.27f, 0.62f to 0.72f, 0.85f to 0.25f, 0.38f to 0.76f, 0.50f to 0.28f, 0.12f to 0.77f, 0.88f to 0.76f, 0.33f to 0.30f, 0.70f to 0.35f)
        .filter { !stage.look.clock || it.first > 0.15f || it.second < 0.5f }

    override val ready get() = prints.size >= min(places.size - 1, stage.deck.size)
    override val leading get() = prints.lastOrNull()?.pic?.photo

    private fun deal(): Print? {
        if (stage.deck.size == 0) return null
        val p = stage.deck.take()
        val place = dealt % places.size
        val (px, high) = places[place]
        // (an upright one lies whole on the table, its white edges too)
        val py = if (p.upright) high.coerceIn(0.315f, 0.685f) else high
        dealt++
        val r = stage.rnd
        // (its longest side about a third of the table, and never more than its own pixels)
        val side = (if (p.upright) 1080f else 1240f) * (0.94f + 0.12f * r.nextFloat()) * s
        val fit = min(side / max(p.w, p.h), 1f / ZOOM)
        val cx = (px + (r.nextFloat() - 0.5f) * 0.05f) * w
        val cy = (py + (r.nextFloat() - 0.5f) * 0.05f) * h
        val lean = (r.nextFloat() - 0.5f) * 13f
        val wide = p.w * fit
        val tall = p.h * fit
        return Print(want(p, wide * ZOOM, tall * ZOOM), place, cx, cy, lean, wide, tall, if (stage.look.dates && p.taken > 0) stampOf(p.taken) else null)
    }

    private fun stampOf(taken: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = taken }
        return "'%02d %2d %2d".format(java.util.Locale.ROOT, c.get(java.util.Calendar.YEAR) % 100, c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
    }

    override fun step(now: Double, dt: Float) {
        this.now = now
        // The table is laid before the curtain goes up
        val laying = !raised
        if (laying && ready) { raised = true; last = now }
        if (coming == null) coming = deal()
        val next = coming ?: return
        if (!next.pic.settled) return
        val due = laying || hurry > 0 || now - last > stage.hold(REST)
        if (!due) return
        coming = null
        if (next.pic.failed) { drop(next.pic); return }
        next.landed = if (laying) now - 60 else now
        prints.lastOrNull()?.let { }
        // the one that has lain longest in that place goes once this one covers it
        prints.filter { it.place == next.place && it.leaving < 0 }.forEach { it.leaving = now + LAND * 0.6 }
        prints.add(next)
        if (!laying) last = now
        if (hurry > 0) hurry--
        prints.removeAll { p -> (p.leaving >= 0 && now > p.leaving + FADE).also { if (it) drop(p.pic) } }
    }

    private var raised = false

    private val table = Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, w * 0.35f, h, 0xFF2A2C31.toInt(), 0xFF101216.toInt(), Shader.TileMode.CLAMP) }
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun draw(c: Canvas, now: Double) {
        c.drawRect(0f, 0f, w, h, table)
        stage.glow(c, w * 0.42f, h * 0.30f, w * 0.62f, h * 0.85f, 0xFFFFDDB0.toInt(), 0.20f)
        stage.grain(c)
        // One leans in over the table and back again, a breath of a minute and a half
        val z = if (stage.look.still) 1f else 1f + (ZOOM - 1f) * (0.5f - 0.5f * kotlin.math.cos(now * 2 * PI / 90).toFloat())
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

    private fun print(c: Canvas, p: Print, now: Double) {
        val u = ((now - p.landed) / LAND).toFloat().coerceIn(0f, 1f)
        val k = AlbumStage.land(u)
        val out = if (p.leaving < 0) 1f else 1f - AlbumStage.ease(((now - p.leaving) / FADE).toFloat())
        if (out <= 0f) return
        val up = 1f - k
        val edge = 30f * s
        // Let go a hand above the table: larger, turned a little more, its shadow wide and far off
        val scale = 1f + 0.16f * up
        c.save()
        c.translate(p.cx + up * 130f * s, p.cy - up * 210f * s)
        c.rotate(p.lean + 7f * up)
        c.scale(scale, scale)
        val a = AlbumStage.ease(u * 3.2f) * out
        r.set(-p.wide / 2 - edge, -p.tall / 2 - edge, p.wide / 2 + edge, p.tall / 2 + edge)
        stage.shadow(c, r, (56f + 230f * up) * s, (10f + 90f * up) * s, (20f + 190f * up) * s, (0.62f - 0.3f * up) * a)
        paper.color = Color.argb((a * 255).roundToInt(), 246, 244, 238)
        c.drawRect(r, paper)
        r.inset(edge, edge)
        stage.picture(c, p.pic, r, a)
        p.stamp?.let { stamp(c, it, r, a) }
        c.restore()
    }

    // ---- The date stamp, seven strokes to a figure ----
    private val led = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }

    private fun stamp(c: Canvas, text: String, r: RectF, alpha: Float) {
        val high = 34f * s
        val wide = 19f * s
        val pitch = 30f * s
        var x = r.right - 46f * s - text.length * pitch
        val y = r.bottom - 44f * s - high
        for (pass in 0..1) {
            led.strokeWidth = (if (pass == 0) 11f else 4.6f) * s
            led.color = if (pass == 0) Color.argb((70 * alpha).roundToInt(), 255, 80, 20) else Color.argb((235 * alpha).roundToInt(), 255, 158, 66)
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

    override fun turn(by: Int, now: Double) { if (raised) hurry = min(3, hurry + 1) }

    override fun leave() {
        prints.forEach { drop(it.pic) }
        prints.clear()
        coming?.let { drop(it.pic) }
        coming = null
    }

    private companion object {
        const val REST = 6f
        const val LAND = 1.15
        const val FADE = 1.4
        const val ZOOM = 1.05f
        val SEGMENTS = intArrayOf(63, 6, 91, 79, 102, 109, 125, 7, 127, 111)
    }
}
