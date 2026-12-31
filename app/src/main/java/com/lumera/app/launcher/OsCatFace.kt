package com.lumera.app.launcher

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.sin

/**
 * The coats the cat in the room can have. [base] is its fur, [mark] its stripes or patches,
 * [second] a calico's other patch, [pale] its chest and muzzle; [takes]: how much of the room's
 * night its fur takes on (a white cat still shines a little in the dark).
 */
enum class CatCoat(
    val key: String, val title: String, val blurb: String,
    val base: Int, val mark: Int, val second: Int, val pale: Int, val eyes: Int, val takes: Float
) {
    Midnight("midnight", "Midnight", "Black as the sea at night, seen by the light along its back", 0x0B0F2A, 0x161C42, 0x161C42, 0x1B2350, 0xFFD36B, 0f),
    Smoke("smoke", "Smoke", "A grey tabby, dark stripes down its back and rings on its tail", 0x7C88A6, 0x434D69, 0x434D69, 0xC4CDE0, 0xB9F06B, 1f),
    Ginger("ginger", "Ginger", "Red striped with amber, as a street lamp in the rain", 0xE08A45, 0xAB5527, 0xAB5527, 0xFFE2C4, 0xF2C84B, 0.62f),
    Snow("snow", "Snow", "White all over, a breath of blue on the side away from the light", 0xE4EAF7, 0xA3B2D3, 0xA3B2D3, 0xFFFFFF, 0x7CCBFF, 0.8f),
    Calico("calico", "Calico", "White with patches of amber and night, the cat of good luck", 0xEDEBF2, 0xDD8A48, 0x35334E, 0xFFFFFF, 0xA8E07A, 0.85f);

    companion object {
        fun of(key: String?): CatCoat = entries.firstOrNull { it.key == key } ?: Midnight
        /** The coat drawn now: the one being tried, or the cat's own. */
        val now: CatCoat get() = OsCat.trying ?: OsCat.coat
    }
}

/**
 * The cat's own portrait, face on, for the room's TV as it is named and given its coat: drawn on
 * 300 x 168.75 units, its ears, eyes and tail alive. Pure Canvas, as the room is.
 */
internal class CatFace {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val path = Path()
    private val head = Path()
    private val body = Path()

    private fun rgb(k: Int) = 0xFF000000.toInt() or k
    private fun a(k: Int, al: Float) = (k and 0xFFFFFF) or ((al.coerceIn(0f, 1f) * 255).toInt() shl 24)
    private fun mix(x: Int, y: Int, q: Float): Int {
        fun ch(s: Int) = (((x shr s) and 255) + (((y shr s) and 255) - ((x shr s) and 255)) * q).toInt() shl s
        return 0xFF000000.toInt() or ch(16) or ch(8) or ch(0)
    }
    private fun fill(k: Int) = p.apply { shader = null; style = Paint.Style.FILL; color = k }
    private fun fill(s: Shader) = p.apply { color = -1; style = Paint.Style.FILL; shader = s }
    private fun line(k: Int, w: Float) = p.apply { shader = null; style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = k }
    private fun rad(x: Float, y: Float, r: Float, from: Int, to: Int) = RadialGradient(x, y, r, from, to, Shader.TileMode.CLAMP)

    /** A soft round of light or shade, [rx] by [ry]. */
    private fun glow(c: Canvas, x: Float, y: Float, rx: Float, ry: Float, k: Int, al: Float) {
        c.save(); c.translate(x, y); c.scale(1f, ry / rx); c.drawCircle(0f, 0f, rx, fill(rad(0f, 0f, rx, a(k, al), a(k, 0f)))); c.restore()
    }

    /** [coat] in a picture [w] x [h] pixels, [t] seconds in; [glow]: the light behind it. */
    fun draw(c: Canvas, w: Float, h: Float, coat: CatCoat, t: Float, glow: Int = 0xFF3E6BE0.toInt()) {
        c.save()
        c.scale(w / 300f, h / 168.75f)
        // the evening behind it: a round of light, as from a window out of focus, and a few lamps of the city
        c.drawRect(0f, 0f, 300f, 169f, fill(LinearGradient(0f, 0f, 0f, 169f, mix(rgb(0x070C26), glow, 0.18f), rgb(0x060A1E), Shader.TileMode.CLAMP)))
        c.drawCircle(150f, 74f, 150f, fill(rad(150f, 74f, 150f, a(mix(glow, -1, 0.15f), 0.62f), a(glow, 0f))))
        for (i in 0..8) {
            val x = floatArrayOf(18f, 47f, 71f, 229f, 254f, 283f, 34f, 268f, 92f)[i]; val y = floatArrayOf(58f, 29f, 74f, 26f, 66f, 40f, 104f, 104f, 22f)[i]
            val k = intArrayOf(0xFF7AC0, 0x7FE3FF, 0xFFC27A, 0x7FE3FF, 0xFF7AC0, 0xFFC27A, 0xB9A2FF, 0x7FE3FF, 0xB9A2FF)[i]
            val r = 5f + (i * 37 % 5) * 1.1f
            c.drawCircle(x, y, r, fill(a(k, 0.2f + 0.05f * sin(t * 0.7f + i))))
        }
        val base = rgb(coat.base); val mark = rgb(coat.mark); val pale = rgb(coat.pale); val second = rgb(coat.second)
        val night = coat == CatCoat.Midnight; val tabby = coat == CatCoat.Smoke || coat == CatCoat.Ginger
        val lit = mix(base, -1, if (night) 0.2f else 0.22f); val deep = mix(base, rgb(0x0A1034), if (night) 0.35f else 0.42f)
        val rim = mix(glow, -1, 0.55f)
        c.save()
        c.translate(150f, 84f); c.scale(1.12f, 1.12f); c.translate(-150f, -84f)
        // the tail, behind it, its tip going slowly to and fro
        val wag = sin(t * 1.1f) * 5f
        path.rewind(); path.moveTo(186f, 160f); path.cubicTo(228f, 158f, 232f, 122f, 216f + wag * 0.5f, 104f); path.cubicTo(210f + wag, 96f, 220f + wag, 86f, 227f + wag, 92f)
        c.drawPath(path, line(mix(deep, base, 0.4f), 13f))
        if (!night) {
            val m = android.graphics.PathMeasure(path, false)
            head.rewind(); m.getSegment(m.length * 0.76f, m.length, head, true); c.drawPath(head, line(mix(if (coat == CatCoat.Calico) second else mark, rgb(0x0A1034), 0.18f), 13f))
            if (tabby) for (q in listOf(0.3f, 0.45f, 0.6f)) { head.rewind(); m.getSegment(m.length * q, m.length * (q + 0.045f), head, true); val l = line(mix(mark, rgb(0x0A1034), 0.18f), 13f); l.strokeCap = Paint.Cap.BUTT; c.drawPath(head, l) }
        }
        // the shoulders and chest
        body.rewind(); body.moveTo(96f, 176f); body.cubicTo(98f, 146f, 112f, 124f, 126f, 108f); body.lineTo(174f, 108f); body.cubicTo(188f, 124f, 202f, 146f, 204f, 176f); body.close()
        c.drawPath(body, fill(LinearGradient(96f, 110f, 204f, 170f, mix(lit, base, 0.5f), deep, Shader.TileMode.CLAMP)))
        c.save(); c.clipPath(body)
        when {
            tabby -> for (i in 0..2) {
                val y = 134f + i * 14f
                path.rewind(); path.moveTo(92f, y + 6f); path.quadTo(110f, y - 2f, 124f, y + 2f); path.moveTo(208f, y + 6f); path.quadTo(190f, y - 2f, 176f, y + 2f); c.drawPath(path, line(a(mark, 0.85f), 5f))
            }
            coat == CatCoat.Calico -> { c.drawOval(166f, 118f, 226f, 190f, fill(mix(mark, deep, 0.2f))); c.drawOval(78f, 138f, 122f, 192f, fill(second)) }
        }
        // its chest lighter, the head's shadow on it
        glow(c, 150f, 142f, 30f, 46f, pale, if (night) 0.35f else 0.95f)
        glow(c, 150f, 108f, 52f, 24f, 0x050818, 0.7f)
        c.restore()
        c.drawPath(body, line(a(rim, 0.28f), 1.1f))
        // the ears, one turning now and then
        val flick = if (t % 4.3f < 0.16f) 4f else 0f
        ear(c, -1f, 0f, mix(lit, base, 0.6f), if (coat == CatCoat.Calico) second else base, coat, rim)
        ear(c, 1f, flick, mix(base, deep, 0.5f), if (coat == CatCoat.Calico) mark else base, coat, rim)
        // the head: broad at the cheeks, a little flat on top
        head.rewind(); head.moveTo(150f, 40f); head.cubicTo(170f, 39f, 186f, 48f, 190f, 64f); head.cubicTo(192f, 72f, 196f, 78f, 194f, 86f); head.cubicTo(190f, 102f, 172f, 112f, 150f, 112f); head.cubicTo(128f, 112f, 110f, 102f, 106f, 86f); head.cubicTo(104f, 78f, 108f, 72f, 110f, 64f); head.cubicTo(114f, 48f, 130f, 39f, 150f, 40f); head.close()
        c.drawPath(head, fill(rad(136f, 58f, 78f, lit, deep)))
        c.save(); c.clipPath(head)
        when {
            tabby -> {
                val l = line(a(mark, 0.92f), 4f)
                // the M on every tabby's brow, and two lines back over each cheek
                path.rewind(); path.moveTo(150f, 36f); path.lineTo(150f, 53f); path.moveTo(141f, 36f); path.quadTo(141f, 47f, 137f, 55f); path.moveTo(159f, 36f); path.quadTo(159f, 47f, 163f, 55f)
                path.moveTo(130f, 40f); path.quadTo(127f, 49f, 121f, 55f); path.moveTo(170f, 40f); path.quadTo(173f, 49f, 179f, 55f); c.drawPath(path, l)
                path.rewind(); path.moveTo(106f, 77f); path.quadTo(114f, 79f, 121f, 77f); path.moveTo(109f, 89f); path.quadTo(117f, 89f, 123f, 85f); path.moveTo(194f, 77f); path.quadTo(186f, 79f, 179f, 77f); path.moveTo(191f, 89f); path.quadTo(183f, 89f, 177f, 85f); c.drawPath(path, line(a(mark, 0.85f), 3.2f))
            }
            coat == CatCoat.Calico -> {
                path.rewind(); path.moveTo(153f, 34f); path.cubicTo(154f, 52f, 158f, 74f, 176f, 80f); path.cubicTo(188f, 84f, 198f, 76f, 200f, 60f); path.lineTo(196f, 30f); path.close(); c.drawPath(path, fill(mix(mark, deep, 0.12f)))
                path.rewind(); path.moveTo(143f, 34f); path.cubicTo(142f, 46f, 130f, 56f, 120f, 62f); path.cubicTo(112f, 66f, 104f, 64f, 102f, 56f); path.lineTo(110f, 30f); path.close(); c.drawPath(path, fill(second))
            }
            coat == CatCoat.Snow -> c.drawOval(160f, 44f, 214f, 124f, fill(rad(196f, 84f, 42f, a(mark, 0.7f), a(mark, 0f))))
            else -> {}
        }
        // the muzzle
        val soft = if (night) 0.4f else 0.95f
        glow(c, 141.5f, 93f, 16f, 13f, pale, soft); glow(c, 158.5f, 93f, 16f, 13f, pale, soft)
        glow(c, 150f, 78f, 11f, 24f, pale, soft * 0.6f)
        c.restore()
        // the light from the left along its cheek and brow
        c.save(); c.clipRect(90f, 30f, 150f, 112f); c.drawPath(head, line(-1, 1.4f).apply { shader = LinearGradient(112f, 0f, 146f, 0f, a(rim, if (night) 0.85f else 0.5f), a(rim, 0f), Shader.TileMode.CLAMP) }); c.restore()
        // the eyes, looking a little about, and closing slowly now and then: a cat's own hello
        val q = t % 6.4f
        val shut = if (q < 1.1f) sin(q / 1.1f * Math.PI.toFloat()).coerceIn(0f, 1f) else 0f
        val lookX = sin(t * 0.43f) * 1.5f
        for (side in intArrayOf(-1, 1)) eye(c, 150f + side * 19.5f, 73f, side.toFloat(), 1f - shut, lookX, coat, base)
        // nose and mouth
        path.rewind(); path.moveTo(145.4f, 85.4f); path.quadTo(150f, 83.6f, 154.6f, 85.4f); path.quadTo(153.6f, 89.6f, 150f, 91f); path.quadTo(146.4f, 89.6f, 145.4f, 85.4f); path.close()
        c.drawPath(path, fill(rgb(if (night) 0x6E4A72 else 0xE08F98)))
        path.rewind(); path.moveTo(150f, 91f); path.lineTo(150f, 94f); path.quadTo(145.5f, 99f, 140.6f, 95.6f); path.moveTo(150f, 94f); path.quadTo(154.5f, 99f, 159.4f, 95.6f)
        c.drawPath(path, line(a(if (night) rgb(0x7D88C8) else rgb(0x3A2A3E), 0.75f), 1.3f))
        // whiskers
        path.rewind()
        for (i in 0..2) { val y = 89f + i * 3.2f; val up = -7f + i * 6f; path.moveTo(133f, y); path.quadTo(112f, y + up * 0.5f, 94f, y + up + 2f); path.moveTo(167f, y); path.quadTo(188f, y + up * 0.5f, 206f, y + up + 2f) }
        c.drawPath(path, line(a(-1, if (night) 0.4f else 0.62f), 0.8f))
        c.restore()
        c.restore()
    }

    private fun ear(c: Canvas, side: Float, flick: Float, light: Int, k: Int, coat: CatCoat, rim: Int) {
        fun x(v: Float) = 150f + side * v
        path.rewind(); path.moveTo(x(40f), 68f); path.cubicTo(x(43f), 50f, x(42f + flick), 34f, x(39f + flick), 22f + flick * 0.5f); path.cubicTo(x(37.4f + flick), 17.5f + flick * 0.5f, x(34f), 17.4f, x(31f), 20f); path.cubicTo(x(23f), 27f, x(13f), 35f, x(6f), 46f); path.close()
        c.drawPath(path, fill(if (coat == CatCoat.Calico) k else mix(light, k, 0.5f)))
        c.drawPath(path, line(a(rim, if (side < 0) (if (coat == CatCoat.Midnight) 0.8f else 0.45f) else 0.14f), 1.3f))
        path.rewind(); path.moveTo(x(35.6f), 58f); path.cubicTo(x(38f), 46f, x(37.4f + flick), 36f, x(35.6f + flick), 27f + flick * 0.5f); path.cubicTo(x(29f), 32f, x(22f), 38f, x(16f), 48f); path.close()
        c.drawPath(path, fill(mix(rgb(if (coat == CatCoat.Midnight) 0x3A2C58 else 0xD98E9C), k, if (coat == CatCoat.Midnight) 0.1f else 0.3f)))
    }

    private fun eye(c: Canvas, x: Float, y: Float, side: Float, open: Float, look: Float, coat: CatCoat, base: Int) {
        val o = open.coerceIn(0f, 1f)
        // an almond a little higher at its outer corner
        fun lid(up: Float, down: Float) { path.rewind(); path.moveTo(x - side * 10.4f, y + 2.6f); path.cubicTo(x - side * 7f, y - up, x + side * 5f, y - up - 1f, x + side * 10.4f, y - 0.6f); path.cubicTo(x + side * 7f, y + down, x - side * 5f, y + down + 1f, x - side * 10.4f, y + 2.6f); path.close() }
        val ink = if (coat == CatCoat.Midnight) rgb(0x04061A) else rgb(0x241B30)
        if (o < 0.12f) { path.rewind(); path.moveTo(x - side * 10f, y + 3f); path.cubicTo(x - side * 4f, y + 6f, x + side * 6f, y + 5f, x + side * 10.4f, y - 1f); c.drawPath(path, line(if (coat == CatCoat.Midnight) a(rgb(0x7D88C8), 0.9f) else ink, 1.8f)); return }
        lid(11f * o, 9.4f * (0.35f + 0.65f * o))
        c.drawPath(path, line(ink, 2.6f))
        c.drawPath(path, fill(rad(x + look, y + 1f, 12f, mix(rgb(coat.eyes), -1, 0.28f), mix(rgb(coat.eyes), rgb(0x20302A), 0.42f))))
        c.save(); c.clipPath(path)
        c.drawOval(x + look - 4.7f, y - 8f, x + look + 4.7f, y + 8.2f, fill(rgb(0x070914)))
        // the lid's shade on the eye, and the light in it
        c.drawRect(x - 12f, y - 11f, x + 12f, y - 3.2f, fill(LinearGradient(0f, y - 9f, 0f, y - 3f, a(ink, 0.45f), a(ink, 0f), Shader.TileMode.CLAMP)))
        c.drawCircle(x + look - 3f, y - 2.8f, 2.3f, fill(-1)); c.drawCircle(x + look + 3f, y + 3f, 1.1f, fill(a(-1, 0.7f)))
        c.restore()
    }
}
