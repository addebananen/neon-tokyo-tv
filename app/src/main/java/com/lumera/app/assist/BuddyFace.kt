package com.lumera.app.assist

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Its face: two large dark eyes set low and far apart, with the room's light in them, warm cheeks
 * and a very small mouth. What makes it dear is in the measures (large eyes, low on a round head,
 * everything close together and small), so they stand together here.
 */
internal class BuddyFace(private val kin: Kin) {
    private val lookX = Spr(0f, 420f, 0.9f); private val lookY = Spr(0f, 420f, 0.9f)
    private val open = Spr(0f, 900f, 0.95f); private val happy = Spr(0f, 380f, 0.9f); private val wide = Spr(0f, 260f, 0.6f); private val odd = Spr(0f, 200f, 0.7f)
    private val mouth = Spr(0f, 520f, 0.8f); private val smile = Spr(0.5f, 240f, 0.8f); private val blush = Spr(0.5f, 60f, 1f); private val stars = Spr(0f, 200f, 0.7f); private val sleepy = Spr(0f, 160f, 1f)

    /** Where its eyes were drawn last: what it wears sits on them. */
    var left = Offset.Zero; var right = Offset.Zero
    private var tongue = 0f

    fun shut() { open.put(0f); mouth.put(0f) }

    fun step(g: Aim, dt: Float) {
        lookX.to(g.lookX, dt); lookY.to(g.lookY, dt); open.to(g.open, dt); happy.to(g.happy, dt); wide.to(g.wide, dt); odd.to(g.odd, dt)
        mouth.to(g.mouth, dt); smile.to(g.smile, dt); blush.to(g.blush, dt); stars.to(g.stars, dt); sleepy.to(g.sleepy, dt); tongue = g.tongue
    }

    /** At [c] in a body of radius [r]; [spin]: how far it has turned round itself; [night] 0..1: its own light is out. */
    fun draw(d: DrawScope, c: Offset, r: Float, spin: Float, lean: Float, tall: Float, night: Float, fade: Float) = with(d) {
        // (a whole turn carries the face round its back)
        val front = cos(spin); if (front < 0.04f) return@with
        val away = sin(spin)
        val lx = lookX.v.coerceIn(-1.2f, 1.2f); val ly = lookY.v.coerceIn(-1.2f, 1.2f)
        // the face goes a little the way it looks, as on a ball that turns
        fun at(x: Float, y: Float): Offset { val a = x * 0.95f + lx * 0.20f; return Offset(c.x + r * ((sin(a) * front + cos(a) * away) * kin.wide.coerceAtLeast(1f) + lean * (0.16f - y * 0.22f)), c.y + r * (y + kin.set + ly * 0.16f - (tall - 1f) * 0.10f)) }
        fun thin(x: Float): Float = cos(x * 0.95f + lx * 0.20f + spin).coerceIn(0.12f, 1f)
        val ink = lerp(lerp(kin.deep, Color(0xFF0A0A2A), 0.80f), Color(0xFFEAF3FF), night); val inkLow = lerp(lerp(kin.deep, Color(0xFF14103A), 0.42f), Color(0xFFBFD6FF), night)
        val seen = fade * smooth(0.04f, 0.35f, front)

        // warm cheeks, under the eyes and outside them
        val warm = blush.v.coerceIn(0f, 1.2f) * (1f - 0.75f * night)
        for (side in intArrayOf(-1, 1)) { val p = at(side * 0.70f, 0.33f); val k = thin(side * 0.70f); val w = r * 0.20f * k; val h = r * 0.112f
            drawOval(Brush.radialGradient(0f to kin.cheek.copy(alpha = (1.5f * warm * seen).coerceIn(0f, 1f)), 0.5f to kin.cheek.copy(alpha = (1.05f * warm * seen).coerceIn(0f, 0.9f)), 1f to kin.cheek.copy(alpha = 0f), center = p, radius = w * 1.08f), p - Offset(w, h), Size(w * 2f, h * 2f)) }

        for (side in intArrayOf(-1, 1)) {
            val p = at(side * EYES, 0.06f); val k = thin(side * EYES); if (side < 0) left = p else right = p
            val o = open.v.coerceIn(0f, 1.15f); val hp = happy.v.coerceIn(0f, 1f); val one = 1f + odd.v * side * 0.24f + wide.v * 0.13f
            val shut = (1f - smooth(0.06f, 0.40f, o)).coerceIn(0f, 1f); val lies = maxOf(shut, smooth(0.25f, 0.75f, hp))
            if (lies < 0.98f) {
                // open: a tall round eye, dark as deep water, lit from under and from the window
                val w = r * 0.190f * kin.eye * one * k * (1f + 0.22f * lies); val h = r * 0.255f * kin.eye * one * (o.coerceAtMost(1.1f) * (1f - lies)).coerceAtLeast(0.10f)
                val box = androidx.compose.ui.geometry.Rect(p.x - w, p.y - h, p.x + w, p.y + h)
                val eye = Path().apply { addOval(box) }
                drawPath(eye, ink, alpha = seen)
                clipPath(eye) {
                    // the colour in it: dark above under the lid, and lighter the lower one looks, as clear water is
                    drawRect(Brush.verticalGradient(0.30f to inkLow.copy(alpha = 0f), 0.62f to inkLow.copy(alpha = 0.95f * (1f - night) * seen), 1f to lerp(kin.deep, kin.light, 0.75f).copy(alpha = (1f - night) * seen), startY = box.top, endY = box.bottom), box.topLeft, box.size)
                    drawOval(ink.copy(alpha = 0.62f * seen), p - Offset(w * 0.56f - lx * w * 0.14f, h * 0.54f - ly * h * 0.10f), Size(w * 1.12f, h * 1.16f))
                    val lit = p + Offset(0f, h * 1.02f); drawCircle(Brush.radialGradient(listOf(lerp(kin.light, Color.White, 0.35f).copy(alpha = 0.95f * (1f - night) * seen), kin.light.copy(alpha = 0f)), lit, w * 0.95f), w * 0.95f, lit)
                    // (the lights in them stay where the window is, whatever it looks at)
                    val a = p + Offset(-w * 0.30f - lx * w * 0.08f, -h * 0.40f - ly * h * 0.08f); val s = stars.v.coerceIn(0f, 1.2f); val glint = lerp(Color.White, ink, night)
                    if (s > 0.04f) BuddyProps.star(this, p + Offset(0f, -h * 0.02f), w * 0.98f * s, Color(0xFFFFF3C4).copy(alpha = seen), 0f)
                    if (s < 0.96f) { val q = 1f - s; val g = minOf(w, h); drawCircle(glint.copy(alpha = seen), g * 0.44f * q, a); drawCircle(glint.copy(alpha = 0.95f * seen), g * 0.20f * q, p + Offset(w * 0.42f - lx * w * 0.06f, h * 0.30f)); drawCircle(glint.copy(alpha = 0.75f * seen), g * 0.10f * q, p + Offset(w * 0.02f, h * 0.60f)) }
                    // a heavy lid
                    if (sleepy.v > 0.02f) { val y = box.top + 2 * h * 0.50f * sleepy.v; val lid = Path().apply { moveTo(box.left - w, y + h * 0.10f); quadraticBezierTo(p.x, y - h * 0.16f, box.right + w, y + h * 0.10f); lineTo(box.right + w, box.top - h); lineTo(box.left - w, box.top - h); close() }; drawPath(lid, lerp(kin.light, kin.deep, 0.50f).copy(alpha = seen)); drawPath(lid, ink.copy(alpha = seen), style = Stroke(r * 0.045f)) }
                }
            }
            // a small brow: most of what it thinks is there
            run { val sm = smile.v; val b = at(side * (EYES + 0.01f), -0.30f - 0.07f * wide.v - 0.10f * odd.v * side - 0.05f * hp + 0.05f * (1f - o.coerceIn(0f, 1f)) - 0.03f * sm.coerceAtLeast(0f)); val w = r * 0.088f * k; val sad = (0.30f - sm).coerceIn(0f, 1.1f) * 0.065f * r
                drawPath(Path().apply { moveTo(b.x - side * w, b.y - sad); quadraticBezierTo(b.x, b.y - r * 0.038f - sad * 0.4f, b.x + side * w, b.y + r * 0.012f + sad * 0.5f) }, lerp(ink, kin.deep, 0.12f), alpha = 0.78f * seen, style = Stroke(r * 0.042f, cap = StrokeCap.Round)) }
            if (lies > 0.5f) {
                // glad: an arch; shut: the same line hanging the other way, lashes down
                val k2 = smooth(0.5f, 0.9f, lies); val glad = if (shut + hp > 0.01f) hp / (shut + hp) else 0f
                val w = r * 0.185f * kin.eye * k * k2; val rise = r * lerpF(-0.055f, 0.13f, glad) * k2
                drawPath(Path().apply { moveTo(p.x - w, p.y + rise * 0.5f); cubicTo(p.x - w * 0.62f, p.y - rise * 0.84f, p.x + w * 0.62f, p.y - rise * 0.84f, p.x + w, p.y + rise * 0.5f) }, ink, alpha = seen * k2, style = Stroke(r * 0.082f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }

        // the mouth: a small curve, and when it says something a small round hole with a tongue in it
        val m = mouth.v.coerceIn(0f, 1.2f); val sm = smile.v.coerceIn(-1f, 1.2f); val p = at(0f, 0.315f); val k = thin(0f)
        if (tongue > 0.5f && m < 0.3f) drawOval(Color(0xFFFF8FA8).copy(alpha = seen), p + Offset(r * 0.005f, r * 0.005f), Size(r * 0.11f, r * 0.13f))
        if (m < 0.12f) { val w = r * (0.060f + 0.045f * abs(sm)) * k; val dip = r * 0.085f * sm
            drawPath(Path().apply { moveTo(p.x - w, p.y - dip * 0.3f); cubicTo(p.x - w * 0.5f, p.y + dip * 0.9f, p.x + w * 0.5f, p.y + dip * 0.9f, p.x + w, p.y - dip * 0.3f) }, ink, alpha = seen, style = Stroke(r * 0.050f, cap = StrokeCap.Round)) }
        else {
            val w = r * (0.075f + 0.055f * sm.coerceAtLeast(0f) + 0.02f * m) * k; val h = r * (0.03f + 0.17f * m); val top = p.y - r * 0.03f; val flat = (0.55f * sm.coerceIn(0f, 1f))
            val hole = Path().apply { moveTo(p.x - w, top + h * 0.45f * (1 - flat)); cubicTo(p.x - w, top - h * 0.25f * (1 - flat), p.x + w, top - h * 0.25f * (1 - flat), p.x + w, top + h * 0.45f * (1 - flat)); cubicTo(p.x + w, top + h * 1.25f, p.x - w, top + h * 1.25f, p.x - w, top + h * 0.45f * (1 - flat)); close() }
            drawPath(hole, lerp(Color(0xFF5A1236), ink, 0.35f), alpha = seen, style = Stroke(r * 0.035f, join = StrokeJoin.Round)); drawPath(hole, lerp(Color(0xFF5A1236), ink, 0.35f), alpha = seen)
            clipPath(hole) { drawCircle(Color(0xFFFF8FA8).copy(alpha = seen), w * 0.85f, Offset(p.x, top + h * 1.25f)) }
        }
    }

    private fun lerpF(a: Float, b: Float, k: Float) = a + (b - a) * k

    companion object { /** How far out the eyes stand, in its own radius. */ const val EYES = 0.41f }
}
