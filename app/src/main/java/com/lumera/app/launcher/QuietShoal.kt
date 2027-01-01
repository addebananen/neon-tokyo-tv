package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as Pad
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.res.ResourcesCompat
import com.lumera.app.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Neon Tokyo OS: at each full hour, on a quiet Home, the school of fish comes in from the side,
 * gathers into the hour's figure, holds it for a few seconds and scatters again. Under Sakura it is
 * petals, on the other wallpapers sparks of light. Nothing is drawn between the hours; while it
 * plays each fish is one small picture turned and moved, so the box draws a few hundred quads.
 */
internal object HourShow {
    private const val PREFS = "os_quiet_clock"
    /** How long it plays, from the first fish in to the last one out. */
    const val MS = 9_500L

    fun on(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("hour", true)
    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("hour", on).apply()
        android.util.Log.i("HourShow", if (on) "on" else "off")
    }

    /** Asked for now by the CI ("hold": it stays gathered for a while), standing in for the hour. */
    var ask by mutableStateOf<String?>(null)
    /** How much of the quiet clock gives way while the figure stands (0 none, 1 all it does). */
    val amount = mutableFloatStateOf(0f)
}

@Composable
internal fun BoxScope.HourSchool(time: String, shown: () -> Float) {
    val context = LocalContext.current
    if (com.lumera.app.os.OsAccess.still) return
    // What the school stands as; what it says under it (the days left to a day waited for); and what comes after
    var hour by remember { mutableStateOf<String?>(null) }
    var says by remember { mutableStateOf<String?>(null) }
    var then by remember { mutableStateOf<Countdown?>(null) }
    var stays by remember { mutableStateOf(false) }
    val q = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(time) {
        if (time.substringAfter(':').take(2) == "00" && HourShow.on(context) && shown() > 0.9f) {
            stays = false; says = null
            // (a day waited for, on this Home's board: the school comes by once more and writes it)
            then = OwnDays.next(context, 99)
            hour = time.substringBefore(':').trim()
        }
    }
    LaunchedEffect(HourShow.ask) {
        val a = HourShow.ask ?: return@LaunchedEffect
        HourShow.ask = null
        stays = a == "hold" || a == "days"
        val day = if (a == "days") OwnDays.next(context, 99) else null
        says = day?.let { OwnDays.says(it) }; then = null
        hour = day?.let { OwnDays.figure(it) } ?: time.substringBefore(':').trim()
    }
    val now = hour ?: return
    remember { QuietShoal.ready(context) }
    val school = remember { QuietShoal(260) }
    val kind = remember(now) { QuietShoal.kindFor(runCatching { roomWallpaper(HomeProfiles.get(context).active()) }.getOrDefault("deepblue")) }
    LaunchedEffect(now, says) {
        android.util.Log.i("HourShow", "gathers into $now${says?.let { ": $it" } ?: ""}")
        val said = says
        var more: Countdown? = null
        var from = withFrameNanos { it }
        var told = false
        try {
            while (true) {
                val t = withFrameNanos { it }
                var part = (t - from) / 1e6f / HourShow.MS
                if (part > 0.46f && !told) { told = true; android.util.Log.i("HourShow", "stands"); if (stays) from += 16_000_000_000L }
                part = if (told) part.coerceAtLeast(0.46f) else part
                q.floatValue = part.coerceIn(0f, 1f)
                HourShow.amount.floatValue = QuietShoal.stands(part)
                if (part >= 1f) break
            }
            more = then
        } finally {
            HourShow.amount.floatValue = 0f
            q.floatValue = 0f
            then = null
            // (another asked for meanwhile keeps its place)
            if (hour == now && says == said) {
                hour = more?.let { OwnDays.figure(it) }
                says = more?.let { OwnDays.says(it) }
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val a = shown()
        if (a > 0f) drawIntoCanvas { school.draw(it.nativeCanvas, size.width, size.height, q.floatValue, now, kind, 0.525f, if (says != null) 0.395f else 0.44f, 0.5f, a) }
    }
    says?.let { words ->
        androidx.compose.foundation.text.BasicText(
            words,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = OutfitFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, fontSize = 24.sp, color = Color.White,
                shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC030A26), blurRadius = 18f)
            ),
            maxLines = 1,
            // (under the figure's middle, a touch right of the screen's as the figure stands, and over where
            // every clock face at the film's foot begins: it lay across the flip clock's last tile, round 67)
            modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter).offset(x = 24.dp).padding(top = 352.dp)
                .graphicsLayer { alpha = shown() * HourShow.amount.floatValue; translationY = (1f - HourShow.amount.floatValue) * 8.dp.toPx() }
        )
    }
}

/** A school of at most about [most] that can stand as a figure (see [HourShow]). */
internal class QuietShoal(private val most: Int) {
    enum class Kind { Fish, Petals, Sparks }

    private var figure = ""
    private var n = 0
    /** Where each stands in the figure, in the figure's own height from its middle; and how large one is. */
    private var tx = FloatArray(0)
    private var ty = FloatArray(0)
    private var one = 0.1f
    /** What is each one's own: its hurry, its way in and out, its size. */
    private var own = FloatArray(0)
    private val m = Matrix()
    private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val pool = Paint()

    private fun gather(hour: String) {
        if (hour == figure) return
        figure = hour
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face ?: Typeface.DEFAULT_BOLD; textSize = 200f; letterSpacing = 0f }
        // (each figure drawn by itself, [apart] between the two: on the quiet clock wide enough for
        // Deep Blue's girl to float there, critic t10 saw the 5 swim across her)
        val cuts = hour.map { ch -> Rect().also { text.getTextBounds(ch.toString(), 0, 1, it) } }
        if (cuts.isEmpty() || cuts.any { it.isEmpty }) { n = 0; return }
        val apart = if (most > 150) 74 else 16
        val top = cuts.minOf { it.top }
        val bmp = Bitmap.createBitmap(cuts.sumOf { it.width() } + apart * (cuts.size - 1) + 2, cuts.maxOf { it.bottom } - top + 2, Bitmap.Config.ARGB_8888)
        val pad = Pad(bmp); var at = 1f; var mid = bmp.width / 2f
        cuts.forEachIndexed { i, r ->
            pad.drawText(hour[i].toString(), at - r.left, 1f - top, text)
            at += r.width()
            if (most > 150 && cuts.size == 2 && i == 0) mid = at + apart / 2f
            at += apart
        }
        val rnd = java.util.Random(hour.hashCode() * 31L + 7)
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        var step = 26f
        // (closer together until the figure has as many as may swim: a "1" and a "20" alike full)
        while (step > 8f) {
            xs.clear(); ys.clear()
            var row = 0; var y = step / 2
            while (y < bmp.height) {
                var x = if (row % 2 == 0) step / 2 else step
                while (x < bmp.width) {
                    if (bmp.getPixel(x.toInt(), y.toInt()) ushr 24 > 120) { xs.add(x + (rnd.nextFloat() - 0.5f) * step * 0.24f); ys.add(y + (rnd.nextFloat() - 0.5f) * step * 0.24f) }
                    x += step
                }
                y += step * 0.62f; row++
            }
            if (xs.size >= most * 0.86f) break
            step *= 0.94f
        }
        val h = bmp.height.toFloat()
        bmp.recycle()
        n = xs.size
        one = step / h
        tx = FloatArray(n) { (xs[it] - mid) / h }
        ty = FloatArray(n) { (ys[it] - h / 2) / h }
        own = FloatArray(n * 5) { rnd.nextFloat() }
    }

    private fun ease(t: Float): Float = if (t <= 0f) 0f else if (t >= 1f) 1f else t * t * (3f - 2f * t)
    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    private var ox = 0f
    private var oy = 0f

    /** Where number [i] is at [q], into [ox] and [oy]. */
    private fun place(i: Int, q: Float, w: Float, h: Float, cx: Float, cy: Float, high: Float, kind: Kind) {
        val a = own[i * 5]; val b = own[i * 5 + 1]; val c = own[i * 5 + 2]
        // (the far side of the figure first, so the school pours into it)
        val near = ((tx[i] + 1f) / 2f).coerceIn(0f, 1f)
        val come = ease((q - 0.12f * near - 0.05f * a) / 0.24f)
        val go = ((q - 0.7f - 0.09f * near - 0.04f * b) / 0.2f).coerceIn(0f, 1f).let { it * it }
        val gx = cx + tx[i] * high; val gy = cy + ty[i] * high
        val sx: Float; val sy: Float; val ex: Float; val ey: Float
        when (kind) {
            Kind.Fish -> { sx = w * (1.06f + 0.5f * a); sy = h * (0.34f + 0.5f * c); ex = -w * (0.08f + 0.4f * b); ey = h * (0.08f + 0.6f * c) }
            Kind.Petals -> { sx = gx + w * (0.16f + 0.3f * a); sy = -h * (0.06f + 0.6f * b); ex = gx - w * (0.1f + 0.24f * b); ey = h * (1.08f + 0.4f * a) }
            Kind.Sparks -> { sx = gx + (a - 0.5f) * w * 0.7f; sy = h * (1.05f + 0.4f * b); ex = gx + (b - 0.5f) * w * 0.5f; ey = -h * (0.06f + 0.4f * a) }
        }
        // the way in is a bend, not a line; once there it sways as the water does
        val bend = sin(come * PI.toFloat()) * h * (if (kind == Kind.Fish) 0.16f else 0.05f) * (0.6f + 0.8f * c)
        val sway = come * (1f - go)
        ox = mix(mix(sx, gx, come), ex, go) + sway * sin(q * 26f + a * 7f) * high * 0.006f
        oy = mix(mix(sy, gy, come) - bend, ey, go) + sway * cos(q * 31f + b * 7f + tx[i] * 5f) * high * 0.008f
    }

    /** The figure [hour] as it is at [q] (0 to 1) of its few seconds, its middle at [atX], [atY] and [tall] of [h] high. */
    fun draw(c: Pad, w: Float, h: Float, q: Float, hour: String = nowHour(), kind: Kind = Kind.Fish, atX: Float = 0.5f, atY: Float = 0.5f, tall: Float = 0.7f, alpha: Float = 1f) {
        gather(hour)
        if (n == 0) return
        val cx = w * atX; val cy = h * atY; val high = h * tall
        val stand = stands(q)
        if (stand > 0f) {
            // (a little night behind the figure, so it reads on a bright sea too)
            pool.shader = RadialGradient(cx, cy, high * 1.6f, intArrayOf(((0x86 * stand * alpha).toInt() shl 24) or 0x030A26, ((0x5C * stand * alpha).toInt() shl 24) or 0x030A26, 0x00030A26), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(cx - high * 1.6f, cy - high * 1.6f, cx + high * 1.6f, cy + high * 1.6f, pool)
        }
        val size = one * high * (if (kind == Kind.Sparks) 1.25f else 1.5f)
        for (i in 0 until n) {
            place(i, q, w, h, cx, cy, high, kind)
            val x = ox; val y = oy
            if (x < -size || x > w + size || y < -size || y > h + size) continue
            place(i, q + 0.004f, w, h, cx, cy, high, kind)
            val s5 = own[i * 5 + 3]; val phase = own[i * 5 + 4]
            val pics = sprites(kind)
            val pic = pics[if (pics.size == 1) 0 else ((q * 150f + phase * 4f).toInt() % 4).let { if (it == 3) 1 else it }]
            val turn = when (kind) {
                // (nose first, and all the same way while they stand)
                Kind.Fish -> atan2(oy - y, ox - x - high * 0.004f) * 57.29578f
                Kind.Petals -> phase * 360f + q * (300f + 200f * s5) * (1f - 0.8f * stand)
                Kind.Sparks -> 0f
            }
            val k = size * (if (kind == Kind.Fish) 0.76f + 0.5f * s5 else 0.84f + 0.36f * s5) / pic.width * (if (kind == Kind.Sparks) 0.75f + 0.35f * sin(q * 60f + phase * 40f) else 1f)
            m.setTranslate(-pic.width / 2f, -pic.height / 2f)
            m.postScale(k, k * (if (kind == Kind.Fish && turn > 90f || kind == Kind.Fish && turn < -90f) -1f else 1f))
            m.postRotate(turn)
            m.postTranslate(x, y)
            p.alpha = ((0.8f + 0.2f * s5) * alpha * 255f).toInt().coerceIn(0, 255)
            c.drawBitmap(pic, m, p)
        }
    }

    companion object {
        /** The small school on the room's TV in Settings. */
        val small by lazy { QuietShoal(120) }

        /** How much the figure stands at [q]. */
        fun stands(q: Float): Float {
            val i = ((q - 0.2f) / 0.18f).coerceIn(0f, 1f); val o = ((q - 0.72f) / 0.14f).coerceIn(0f, 1f)
            return i * i * (3f - 2f * i) * (1f - o * o * (3f - 2f * o))
        }

        fun kindFor(wallpaper: String): Kind = when {
            wallpaper.contains("sakura") -> Kind.Petals
            wallpaper.startsWith("deepblue") || wallpaper == "icelake" -> Kind.Fish
            else -> Kind.Sparks
        }

        private var face: Typeface? = null
        /** The figures' type, read once by whoever draws first. */
        fun ready(context: Context) { if (face == null) face = runCatching { ResourcesCompat.getFont(context, R.font.outfit_bold) }.getOrNull() }

        private fun nowHour() = java.text.SimpleDateFormat("HH", java.util.Locale.ROOT).format(java.util.Date())

        private val drawn = HashMap<Kind, List<Bitmap>>()
        private fun sprites(kind: Kind): List<Bitmap> = drawn.getOrPut(kind) {
            when (kind) {
                Kind.Fish -> listOf(-1f, 0f, 1f).map { fish(it) }
                Kind.Petals -> listOf(petal())
                Kind.Sparks -> listOf(spark())
            }
        }

        /** One fish, nose to the right, its tail swung [tail]: slim and silver, as the film's own are, lit from above. */
        private fun fish(tail: Float): Bitmap {
            val b = Bitmap.createBitmap(120, 52, Bitmap.Config.ARGB_8888); val c = Pad(b)
            val body = Path().apply {
                moveTo(112f, 26f); cubicTo(94f, 16f, 62f, 14.5f, 27f, 24.5f + tail * 3f)
                quadTo(16f, 20f + tail * 6f, 7f, 12.5f + tail * 8f); quadTo(14f, 26f + tail * 7f, 7f, 39.5f + tail * 8f); quadTo(16f, 32f + tail * 6f, 27f, 27.5f + tail * 3f)
                cubicTo(62f, 38.5f, 94f, 36f, 112f, 26f); close()
            }
            val fin = Path().apply { moveTo(74f, 17f); quadTo(62f, 8f, 50f, 9f); lineTo(56f, 18f); close(); moveTo(72f, 34f); quadTo(62f, 42f, 54f, 42f); lineTo(58f, 34f); close() }
            val q = Paint(Paint.ANTI_ALIAS_FLAG)
            q.color = 0xFF7FC4F2.toInt(); q.setShadowLayer(6f, 0f, 0f, 0x9A2F9CFF.toInt()); c.drawPath(body, q); q.clearShadowLayer()
            q.color = 0xB08CCBF2.toInt(); c.drawPath(fin, q)
            q.shader = LinearGradient(0f, 14f, 0f, 38f, intArrayOf(0xFFFFFFFF.toInt(), 0xFFDDF3FF.toInt(), 0xFF7DB9E6.toInt(), 0xFF3F7DBE.toInt()), floatArrayOf(0f, 0.38f, 0.66f, 1f), Shader.TileMode.CLAMP)
            c.drawPath(body, q)
            return b
        }

        private fun petal(): Bitmap {
            val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); val c = Pad(b)
            val leaf = Path().apply { moveTo(32f, 58f); cubicTo(6f, 40f, 10f, 12f, 26f, 8f); lineTo(32f, 15f); lineTo(38f, 8f); cubicTo(54f, 12f, 58f, 40f, 32f, 58f); close() }
            val q = Paint(Paint.ANTI_ALIAS_FLAG)
            q.color = 0xFFFFC9DD.toInt(); q.setShadowLayer(6f, 0f, 0f, 0x90FF7FB4.toInt()); c.drawPath(leaf, q); q.clearShadowLayer()
            q.shader = LinearGradient(0f, 8f, 0f, 58f, 0xFFFFF1F7.toInt(), 0xFFFF9DC4.toInt(), Shader.TileMode.CLAMP); c.drawPath(leaf, q)
            return b
        }

        private fun spark(): Bitmap {
            val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); val c = Pad(b)
            val q = Paint(Paint.ANTI_ALIAS_FLAG)
            q.shader = RadialGradient(32f, 32f, 30f, intArrayOf(0xFFFFFFFF.toInt(), 0xB3FFE2A8.toInt(), 0x00FFC26B), floatArrayOf(0f, 0.28f, 1f), Shader.TileMode.CLAMP); c.drawCircle(32f, 32f, 30f, q)
            q.shader = null; q.color = -1; c.drawCircle(32f, 32f, 6.5f, q)
            return b
        }
    }
}
