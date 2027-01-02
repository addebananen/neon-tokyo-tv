package com.lumera.app.ui.player.os

import android.content.Context
import android.graphics.BlendMode
import android.view.View
import android.view.PixelCopy
import android.graphics.RectF
import android.graphics.Path
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorMatrix
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.lumera.app.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Neon Tokyo OS: the film start. The screen is dark; a spark at the horizon draws itself out into a
 * neon tube, and its light brings up a rainy Tokyo (three depths of buildings, blade signs, a
 * lattice tower) while the film's title lights in neon glass letters over a wet street. It holds
 * there, alive, while the film loads. When the first picture is ready the tube overcharges, its
 * caps blow, and the city tears open along it: the halves fly apart and the film is underneath.
 *
 * Ported 1:1 from the HTML canvas prototype the critic scored 9/10 (1920x1080 scene units; canvas
 * shadowBlur B is a BlurMaskFilter of radius (B/2 - 0.5)/0.57735, additive is BlendMode.PLUS).
 * The film itself plays in its own surface under this overlay, so the opening is simply where
 * nothing is drawn.
 */
@Composable
fun NeonFilmStart(
    title: String,
    lifted: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    skip: Boolean = false,
    mood: String? = null,
    /** The Latin half of the line under the title, after ネオン東京. */
    tag: String = "NEON TOKYO",
    /**
     * The CI's picture: the scene held at this many seconds for a while, then done (the 4K
     * emulator draws this scene at a frame every second or more, so a moment of it played through
     * is never caught: round 30's wake shots were black, then Home).
     */
    held: Float? = null,
    /** A film: the start lit by the press on Play goes on from where it is ([NeonStartAhead]). */
    film: Boolean = false
) {
    val context = LocalContext.current
    val root = LocalView.current
    val ahead = remember { if (film && held == null) NeonStartAhead.take() else null }
    val scene = remember(title, mood, tag) {
        ahead?.scene?.takeIf { ahead.title == title && ahead.look == NeonStartScene.lookOf(mood) }
            ?: NeonStartScene(context, title.ifBlank { " " }, mood, tag)
    }
    val sound = remember { ahead?.sound ?: NeonStartSound(context.applicationContext) }
    DisposableEffect(sound) {
        // the tear's tail rings on after the start has gone, so the pool goes a little later
        onDispose { sound.quiet(); Handler(Looper.getMainLooper()).postDelayed({ sound.release() }, 2_600L) }
    }
    var t by remember { ahead?.clock ?: mutableFloatStateOf(0f) }
    var liftedAt by remember { mutableStateOf(Float.POSITIVE_INFINITY) }
    var done by remember { mutableStateOf(false) }
    val doneNow by rememberUpdatedState(onDone)
    LaunchedEffect(lifted) { if (lifted && liftedAt == Float.POSITIVE_INFINITY) liftedAt = t }
    // a key once the film is ready: tear now, the title has had its moment (never before it is lit)
    LaunchedEffect(skip) { if (skip) scene.skipAt(t) }
    LaunchedEffect(Unit) {
        if (held != null) {
            t = held
            kotlinx.coroutines.delay(HELD_MS)
            Log.i("NeonStart", "done held at %.2f s".format(held))
            done = true
            doneNow()
            return@LaunchedEffect
        }
        // scene time moves at most a 30 fps frame per drawn frame: a GPU too slow for the effects plays
        // the tear in slow motion instead of skipping it (the CI emulator drew ~4 fps and jumped straight to the film)
        ahead?.let { NeonStartAhead.here(it) }
        var last = withFrameNanos { it }
        val first = last
        var frames = 0
        var askedTint = false
        var askedFrame = false
        while (!done) {
            withFrameNanos { now ->
                t += min((now - last) / 1e9f, 1f / 30f)
                last = now
                frames++
                // the film's own colour for the overcharging tube, and its picture for the overexposed tear
                val rv = scene.revealAt(liftedAt)
                if (!askedTint && t >= rv - .05f) { askedTint = true; grabFilm(root, scene, frame = false) }
                if (!askedFrame && t >= rv + scene.pre - 2f / 30f) { askedFrame = true; grabFilm(root, scene, frame = true) }
                sound.tick(t, scene.revealAt(liftedAt), scene.pre)
                if (scene.finished(t, liftedAt)) done = true
                // never longer than this in real time, however slowly frames come: a chip held up
                // by something else played the wake's sign for minutes and Home never came (CI)
                else if (now - first > START_MOST_NANOS) done = true
            }
        }
        Log.i("NeonStart", "done scene %.2f s in %.2f s real, %d frames".format(t, (last - first) / 1e9f, frames))
        doneNow()
    }
    if (done) return
    Canvas(modifier.fillMaxSize()) {
        val time = t
        val ready = liftedAt
        drawIntoCanvas { scene.draw(it.nativeCanvas, size.width, size.height, time, ready) }
    }
}

/**
 * A copy of the film as it plays under the start: 32x18 for its colour, or 480x270 for the tear's
 * overexposed picture, placed where the film's surface sits. A protected picture can't be copied:
 * then the tube stays in the genre's colour and the tear lights the gap without the picture.
 */
private fun grabFilm(root: View, scene: NeonStartScene, frame: Boolean) {
    val sv = findSurface(root.rootView) ?: return
    val bmp = Bitmap.createBitmap(if (frame) 480 else 32, if (frame) 270 else 18, Bitmap.Config.ARGB_8888)
    val loc = IntArray(2)
    sv.getLocationInWindow(loc)
    val rw = root.rootView.width.toFloat().coerceAtLeast(1f)
    val rh = root.rootView.height.toFloat().coerceAtLeast(1f)
    runCatching {
        PixelCopy.request(sv, bmp, { result ->
            if (result != PixelCopy.SUCCESS) return@request
            if (frame) scene.setFilm(bmp, loc[0] / rw, loc[1] / rh, sv.width / rw, sv.height / rh)
            else scene.filmTint = strongest(bmp)?.toArgb()?.and(0xFFFFFF)
        }, Handler(Looper.getMainLooper()))
    }
}

/**
 * The start's own letters, read once and kept: Android reads a font out of the app's assets again
 * each time it is asked for one, also when it already has it, which was done on the main thread as
 * every film began (StrictMode, run 826). [warm] reads them ahead, away from it.
 */
internal object NeonStartFaces {
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

    fun of(context: Context, file: String): Typeface? =
        kept[file] ?: runCatching { Typeface.createFromAsset(context.assets, "fonts/$file") }.getOrNull()?.also { kept[file] = it }

    fun warm(context: Context) {
        of(context, "tiltneon.ttf")
        of(context, "monoton.ttf")
    }
}

internal class NeonStartScene(context: Context, private val title: String, mood: String? = null, private val tag: String = "NEON TOKYO") {
    // ---------- the genre's look: horror burns red and flickers, anime goes pink with a gold tag ----------
    private class Look(
        val key: String, val halo: Int, val thin: Int, val glow: Int, val deep: Int, val oc: Int, val core: Int,
        val tagGlow: Int, val tag: Int, val ambient: Float, val signs: Map<Int, Int>
    )
    private val look: Look = run {
        when (lookOf(mood)) {
            "horror" -> Look("horror", 0xFF2A3A, 0xFF96A0, 0xFF2A3A, 0x96102A, 0xFF7882, 0xFF3C46,
                0xFF2A3A, 0xFFBEBE, .7f, mapOf(0x3FE0FF to 0x8FA8FF, 0xFF3FA4 to 0xFF2D3A, 0xFFB347 to 0xFF5A2D))
            "anime" -> Look("anime", 0xFF5FC8, 0xFFAAE6, 0xFF5FC8, 0x783CFF, 0xFFAAE6, 0xFF96DC,
                0xFFC94A, 0xFFE8AA, 1f, mapOf(0xFF3FA4 to 0xFF5FC8, 0xFFB347 to 0xFFD24A))
            "scifi" -> Look("scifi", 0x39C6FF, 0x5FF4FF, 0x39C6FF, 0x2A6BFF, 0x7FD4FF, 0x7FD4FF,
                0xFF3FA4, 0xFFBEE1, 1f, mapOf(0xFF3FA4 to 0x9F7BFF, 0xFFB347 to 0xCFF6FF))
            "romance" -> Look("romance", 0x39C6FF, 0x5FF4FF, 0x39C6FF, 0x2A6BFF, 0x7FD4FF, 0x7FD4FF,
                0xFF3FA4, 0xFFBEE1, 1f, mapOf(0x3FE0FF to 0xFF9FD0))
            else -> Look("", 0x39C6FF, 0x5FF4FF, 0x39C6FF, 0x2A6BFF, 0x7FD4FF, 0x7FD4FF, 0xFF3FA4, 0xFFBEE1, 1f, emptyMap())
        }
    }
    private fun pal(c: Int) = look.signs[c] ?: c

    // the film under us, once copied (main thread only, like draw)
    var filmTint: Int? = null
    private var filmFrame: Bitmap? = null
    private val filmRect = RectF(0f, 0f, 1920f, 1080f)
    private val overexpose = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
        1.6f, 0f, 0f, 0f, 46f,
        0f, 1.6f, 0f, 0f, 58f,
        0f, 0f, 1.6f, 0f, 71f,
        0f, 0f, 0f, 1f, 0f
    )))
    fun setFilm(b: Bitmap, x: Float, y: Float, w: Float, h: Float) {
        filmFrame = b
        filmRect.set(x * 1920f, y * 1080f, (x + w) * 1920f, (y + h) * 1080f)
    }

    // ---------- timing (seconds) and layout (scene units) ----------
    private val W = 1920f
    private val H = 1080f
    private val HY = 690f
    private val CX = 960f
    private val MIN_HOLD = 1.85f
    private val PRE = 0.4f
    private val RUN = 2f / 30f
    private val MOVE = 10f / 30f
    private val IGN = 0.25f
    private val DRAW = 0.30f
    private val TUBE_HALF = 720f
    /** The title never runs past the tube under it (1440 units): 30 units in from each end. */
    private val MAX_W = 1380f
    private val HORROR_DROPS = listOf(1.22f to .07f, 1.58f to .1f, 1.94f to .07f, 2.38f to .1f)

    private val tilt: Typeface = NeonStartFaces.of(context, "tiltneon.ttf")
        ?: runCatching { ResourcesCompat.getFont(context, R.font.outfit_semibold) }.getOrNull() ?: Typeface.DEFAULT
    private val jp: Typeface = runCatching { ResourcesCompat.getFont(context, R.font.neon_jp) }.getOrNull() ?: Typeface.DEFAULT

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blurs = HashMap<Int, BlurMaskFilter>()

    val pre get() = PRE
    private var hold = MIN_HOLD
    /** A key during the hold brings the tear forward, but never before the title has lit (0.9 s). */
    fun skipAt(t: Float) { hold = min(hold, max(.9f, t)) }
    fun revealAt(ready: Float) = max(ready, hold)

    fun finished(t: Float, ready: Float): Boolean {
        val reveal = revealAt(ready)
        return t > reveal + PRE + 2f / 30f + MOVE / 1.1f + 0.1f
    }

    // ---------- small helpers ----------
    private fun clamp(v: Float, a: Float = 0f, b: Float = 1f) = max(a, min(b, v))
    private fun easeOut(x: Float) = 1f - (1f - clamp(x)).pow(3)
    private fun easeIn(x: Float) = clamp(x).pow(3)
    private fun rnd(i: Double): Float { val x = sin(i * 127.1 + 311.7) * 43758.5453; return (x - floor(x)).toFloat() }
    private fun rnd(i: Int) = rnd(i.toDouble())
    private fun rnd(i: Float) = rnd(i.toDouble())
    /** rgb a..b by f; a null b leaves a. */
    private fun mix(a: Int, b: Int?, f: Float): Int {
        if (b == null || f <= 0f) return a
        val k = clamp(f)
        fun ch(sh: Int) = (((a shr sh) and 255) + (((b shr sh) and 255) - ((a shr sh) and 255)) * k).toInt().coerceIn(0, 255) shl sh
        return ch(16) or ch(8) or ch(0)
    }
    private fun argb(rgb: Int, a: Float): Int = (clamp(a) * 255f + 0.5f).toInt().shl(24) or (rgb and 0xFFFFFF)

    private fun reset(add: Boolean = false) {
        p.reset(); p.isAntiAlias = true
        if (add) {
            if (Build.VERSION.SDK_INT >= 29) p.blendMode = BlendMode.PLUS else p.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        }
    }
    /** The canvas shadowBlur of the prototype as a mask blur (in scene units, so it scales with the screen). */
    private fun blur(b: Float): BlurMaskFilter? {
        val r = (b / 2f - 0.5f) / 0.57735f
        if (r < 0.5f) return null
        val k = (r * 4f).toInt()
        return blurs.getOrPut(k) { BlurMaskFilter(k / 4f, BlurMaskFilter.Blur.NORMAL) }
    }

    private fun strike(t: Float, t0: Float): Float {
        val s = t - t0
        if (s < 0f) return 0f
        return when {
            s < .035f -> 1f
            s < .09f -> .08f
            s < .12f -> .85f
            s < .17f -> .15f
            else -> 1f
        }
    }
    private fun dips(t: Float, id: Int): Float {
        if (t < 2.4f) return 1f
        var s = 2.4f + rnd(id * 31) * 3f
        var k = 0
        while (s + 0.2f < t) { k++; val next = s + 3f + rnd(id * 31 + k) * 4f; if (t < next) break; s = next }
        val d = t - s
        return if ((d > 0f && d < .06f) || (d > .12f && d < .18f)) .25f else 1f
    }
    /** One sign at a time buzzes out (80 ms off, 40 on, 60 off) every 0.9-1.3 s. */
    private fun buzz(t: Float, idx: Int): Float {
        if (t < 1.6f) return 1f
        var s = 1.6f
        var k = 0
        while (true) { k++; val n = s + .9f + rnd(900 + k) * .4f; if (t < n) break; s = n }
        if ((rnd(950 + k) * signs.size).toInt() != idx) return 1f
        val d = t - s
        return if (d < .08f) .1f else if (d < .12f) 1f else if (d < .18f) .1f else 1f
    }
    private fun tubeReach(t: Float): Float {
        val p0 = clamp((t - IGN) / DRAW)
        val q = when {
            p0 < .30f -> p0
            p0 < .38f -> .30f
            p0 < .62f -> .30f + (p0 - .38f)
            p0 < .68f -> .54f
            else -> .54f + (p0 - .68f) * (.46f / .32f)
        }
        return easeOut(q)
    }
    private fun tubeBright(t: Float): Float {
        if (t < IGN) return 0f
        val p0 = (t - IGN) / DRAW
        if (p0 > .30f && p0 < .38f) return .35f
        if (p0 > .62f && p0 < .68f) return .5f
        // horror: the tube drops out now and then, two or three frames at a time
        if (look.key == "horror") for ((a, d) in HORROR_DROPS) if (t > a && t < a + d) return .2f
        return 1f
    }

    // ---------- the city ----------
    private class Building(val x: Float, val w: Float, val h: Float, val i: Int, val tank: Boolean, val ant: Boolean)
    private fun buildLayer(seed: Int, minH: Float, maxH: Float, minW: Float, maxW: Float, gap: Float): List<Building> {
        val out = ArrayList<Building>()
        var x = -40f
        var i = 0
        while (x < W + 40f) {
            val w = minW + rnd(seed + i) * (maxW - minW)
            val d = abs(x + w / 2f - CX) / CX
            val h = (minH + rnd(seed + i + 500).pow(1.6f) * (maxH - minH)) * (1f - .25f * d)
            out.add(Building(x, w, h, seed + i, rnd(seed + i + 900) > .6f, rnd(seed + i + 1300) > .72f))
            x += w + rnd(seed + i + 90) * gap
            i++
        }
        return out
    }
    private val far = buildLayer(100, 120f, 330f, 70f, 150f, 6f)
    private val mid = buildLayer(300, 70f, 230f, 60f, 130f, 10f)
    private val near = buildLayer(600, 30f, 120f, 90f, 200f, 24f)

    private class Win(val x: Float, val y: Float, val warm: Boolean, val a: Float, val tw: Boolean)
    private fun cells(layer: List<Building>, share: Float, seed: Int): List<Win> {
        val out = ArrayList<Win>()
        for (b in layer) {
            var yy = HY - b.h + 10f
            while (yy < HY - 14f) {
                var xx = b.x + 5f
                while (xx < b.x + b.w - 8f) {
                    if (rnd(seed + xx * .37 + yy * 1.31) <= share) {
                        out.add(Win(xx, yy, rnd(seed + xx.toDouble() + yy) < .75f, .3f + rnd(seed + xx * 2.1 + yy) * .5f, rnd(seed + yy * 3.0 + xx) < .08f))
                    }
                    xx += 9f
                }
                yy += 14f
            }
        }
        return out
    }
    private val winFar = cells(far, .027f, 11)
    private val winMid = cells(mid, .024f, 23)
    private val winNear = cells(near, .012f, 37)

    // ---------- the title, laid out once ----------
    // Monoton (80s multi-tube capitals, +0.04 em, wider word spaces) while its letters stay at least
    // 125 units tall and the title is Latin; otherwise Tilt Neon (+0.06 em), tinted, on up to two lines
    private class Glyph(val ch: String, var x: Float, val y: Float, val ring: Boolean = false) { var k = 0; val path = Path() }
    private val mono: Typeface? = NeonStartFaces.of(context, "monoton.ttf")
    private val face: Typeface
    private val monoTitle: Boolean
    private val titleSize: Float
    private val glyphs = ArrayList<Glyph>()
    private val lines = ArrayList<Triple<String, Float, Float>>()   // text, x, y
    private val titleHalf: Float
    // (the tag line's placing said once, for the CI)
    private var tagTold = false
    private var tagInk: List<android.graphics.RectF>? = null
    // (48: at 40 the greeting under the sign was still very small from the sofa, round 66)
    private var tagSize = 48f
    private val TAG_WIDE = 1380f
    private val tagY: Float
    private val titleTop: Float
    private val titleBottom: Float
    private val stutter: IntArray

    private class Fit(val size: Float, val lines: List<String>)

    init {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        fun cps(s: String) = s.codePoints().toArray().map { String(Character.toChars(it)) }
        // the advance of one letter in the face being fitted, with the Monoton extras (word space, colon rings)
        fun adv(ch: String, sz: Float, isMono: Boolean): Float {
            tp.textSize = sz
            return when {
                isMono && ch == " " -> tp.measureText(ch) + .25f * sz
                isMono && (ch == ":" || ch == ";") -> .12f * sz + .26f * sz + .30f * sz
                else -> tp.measureText(ch)
            }
        }
        fun meas(s: String, sz: Float, isMono: Boolean, tr: Float): Float {
            val l = cps(s)
            return l.sumOf { adv(it, sz, isMono).toDouble() }.toFloat() + sz * tr * (l.size - 1)
        }
        fun fit(text: String, isMono: Boolean, tr: Float): Fit {
            var size = 170f
            var ls = listOf(text)
            val w0 = meas(text, size, isMono, tr)
            if (w0 > MAX_W) {
                val f = size * MAX_W / w0
                if (f >= 124f) size = f
                else {
                    val spaces = text.indices.filter { it > 0 && text[it] == ' ' }
                    val midI = text.length / 2f
                    val at = spaces.minByOrNull { abs(it - midI) } ?: (text.length / 2)
                    // (the line break says what the colon did: "DUNE:" with its neon colon over "PART TWO"
                    // hung out past the word, critic film round 73)
                    ls = listOf(text.substring(0, at).trim().removeSuffix(":").trim(), text.substring(at).trim())
                    size = min(140f, ls.minOf { 140f * MAX_W / max(1f, meas(it, 140f, isMono, tr)) })
                }
            }
            return Fit(size, ls)
        }
        val latin = title.codePoints().allMatch { it <= 0x24F || it in 0x2000..0x206F || it == 0x20AC || it == 0x2122 }
        var chosen: Fit? = null
        if (latin && mono != null) {
            tp.typeface = mono
            chosen = fit(title.uppercase(), true, .04f).takeIf { it.size >= 125f }
        }
        monoTitle = chosen != null
        face = if (monoTitle) mono!! else tilt
        tp.typeface = face
        val tr = if (monoTitle) .04f else .06f
        val fitted = chosen ?: fit(title, false, tr)
        val size = fitted.size
        titleSize = size
        tp.textSize = size
        // the last line always sits where a one-line title does; leading 1.15
        val y0 = 380f - (fitted.lines.size - 1) * size * 1.15f
        var half = 0f
        fitted.lines.forEachIndexed { li, l ->
            val chars = cps(l)
            val total = chars.sumOf { adv(it, size, monoTitle).toDouble() }.toFloat() + size * tr * (chars.size - 1)
            half = max(half, total / 2f)
            var x = CX - total / 2f
            val y = y0 + li * size * 1.15f
            val from = glyphs.size
            for (ch in chars) {
                val ring = monoTitle && (ch == ":" || ch == ";")
                if (ring) x += .12f * size
                if (ch != " ") glyphs.add(Glyph(ch, x, y, ring))
                x += (if (ring) .26f * size + .30f * size else adv(ch, size, monoTitle)) + size * tr
            }
            // Each letter becomes its outline here, once, and the line is centred on those outlines:
            // what is drawn is exactly what was measured (drawn as text, the CI emulator put the
            // wordmark ~80 units left of the tube's middle, whatever its advances and bounds said)
            var shift = 0f
            if (glyphs.size > from) {
                val rp = Paint(tp).apply { textSize = size * .3f }
                val ink = RectF(); val one = RectF(); var any = false
                for (i in from until glyphs.size) {
                    val g = glyphs[i]
                    if (!g.ring) tp.getTextPath(g.ch, 0, g.ch.length, g.x, g.y, g.path)
                    else {
                        // Monoton has no colon of its own style: two of its ringed O's, small, stacked
                        val o = Path()
                        rp.getTextPath("O", 0, 1, g.x, g.y, o); g.path.addPath(o)
                        rp.getTextPath("O", 0, 1, g.x, g.y - size * .36f, o); g.path.addPath(o)
                    }
                    if (g.path.isEmpty) continue
                    @Suppress("DEPRECATION") g.path.computeBounds(one, true)
                    if (!any) { ink.set(one); any = true } else ink.union(one)
                }
                if (any) {
                    shift = CX - ink.centerX()
                    for (i in from until glyphs.size) { glyphs[i].x += shift; glyphs[i].path.offset(shift, 0f) }
                }
                Log.i("NeonStart", "title line '%s' size %.0f total %.0f start %.0f ink %.0f..%.0f shift %.1f".format(l, size, total, CX - total / 2f, ink.left, ink.right, shift))
            }
            lines.add(Triple(l, CX - total / 2f + shift, y))
        }
        titleHalf = half
        // (a greeting is set larger than the film start's tag: a little further down)
        tagY = lines.last().third + if (tag == "NEON TOKYO") 64f else 72f
        titleTop = y0 - size * .8f
        titleBottom = tagY + 10f
        val order = glyphs.indices.sortedBy { rnd(it * 7.3 + 3) }
        order.forEachIndexed { k, gi -> glyphs[gi].k = k }
        stutter = if (order.isEmpty()) intArrayOf(-1, -1) else intArrayOf(order[(order.size * .35f).toInt()], order[(order.size * .8f).toInt().coerceAtMost(order.size - 1)])
    }
    private fun inTitle(x: Float, y: Float, pad: Float = 24f) =
        y > titleTop - pad && y < titleBottom + pad && abs(x - CX) < titleHalf + pad

    // ---------- signs, placed clear of the title, the tube and nearer roofs ----------
    private class Sign(val tier: Int, val x: Float, val s: String, val col: Int, val sc: Float, val br: Float, val id: Int, val vert: Boolean) {
        var y = 0f; var bw = 0f; var bh = 0f; var k = 0; var onNow = 0f
    }
    private val signs = ArrayList<Sign>()
    init {
        val defs = listOf(
            Triple(0, listOf(150f to "ホテル", 540f to "寿司", 905f to "夜", 1070f to "バー", 1380f to "新宿", 1660f to "ゲーム"),
                listOf(0x3FE0FF, 0xFF3FA4, 0xFF3FA4, 0xFFB347, 0x3FE0FF, 0xFFB347)),
            Triple(1, listOf(260f to "新宿", 640f to "喫茶", 1290f to "映画", 1560f to "渋谷"),
                listOf(0x3FE0FF, 0x3FE0FF, 0xFF3FA4, 0xFF3FA4)),
            Triple(2, listOf(430f to "カラオケ", 800f to "東京", 1150f to "ネオン", 1500f to "ラーメン"),
                listOf(0xFF3FA4, 0xFFB347, 0x3FE0FF, 0xFFB347))
        )
        val scales = floatArrayOf(.35f, .6f, 1f)
        val bright = floatArrayOf(.4f, .7f, 1f)
        var id = 0
        val all = ArrayList<Sign>()
        for ((tier, items, cols) in defs) items.forEachIndexed { i, (x, s) -> all.add(Sign(tier, x, s, pal(cols[i]), scales[tier], bright[tier], id++, true)) }
        all.add(Sign(1, 995f, "ホテル", pal(0xFF3FA4), .8f, .8f, id++, false))
        all.add(Sign(1, 300f, "ゲーム", pal(0x3FE0FF), .9f, .8f, id++, false))
        val layers = listOf(far, mid, near)
        for (s in all) {
            val n = s.s.length
            val ch = 34f * s.sc
            val pad = 22f * s.sc
            s.bw = if (s.vert) pad * 2f else n * ch + 18f * s.sc
            s.bh = if (s.vert) n * ch + 18f * s.sc else pad * 2f
            val b = layers[s.tier].firstOrNull { s.x >= it.x && s.x <= it.x + it.w }
            var y = if (s.tier == 2) HY - 34f - s.bh - rnd(s.id) * 40f else HY - (b?.h ?: 120f) + 10f * s.sc
            y = max(y, titleBottom + 24f)
            y = min(y, HY - 24f - s.bh)
            if (s.tier < 2) {
                var roof = HY
                for (L in layers.subList(s.tier + 1, 3)) for (bb in L) if (bb.x < s.x + s.bw / 2f && bb.x + bb.w > s.x - s.bw / 2f) roof = min(roof, HY - bb.h)
                y = min(y, roof - 6f - s.bh)
            }
            if (y < titleBottom + 24f) continue
            s.y = y
            signs.add(s)
        }
        signs.sortedBy { abs(it.x - CX) }.forEachIndexed { k, s -> s.k = k }
    }

    companion object {
        /** Which of the start's looks a film's [mood] (its genres, or its whole line of facts) has. */
        fun lookOf(mood: String?): String {
            val m = mood.orEmpty().lowercase()
            return when {
                "horror" in m || "skräck" in m -> "horror"
                "anime" in m || "animation" in m -> "anime"
                "sci-fi" in m || "science fiction" in m -> "scifi"
                "romance" in m -> "romance"
                else -> ""
            }
        }
    }

    /**
     * The start over the page it was pressed on: the street [night] of the way there (0 the page
     * alone, 1 the street alone), the spark and the tube lit from the first frame.
     */
    fun drawOver(c: Canvas, w: Float, h: Float, t: Float, night: Float, tube: Float = 1f) {
        if (night >= .996f) { draw(c, w, h, t, Float.POSITIVE_INFINITY); return }
        if (night > 0f) {
            val layer = c.saveLayerAlpha(0f, 0f, w, h, (night * 255f).toInt())
            draw(c, w, h, t, Float.POSITIVE_INFINITY)
            c.restoreToCount(layer)
        }
        val left = (1f - night) * tube
        val reach = tubeReach(t)
        val bright = tubeBright(t)
        val sp = if (t >= IGN) clamp(1f - (t - IGN) / .35f) else clamp((t - IGN + .012f) / .012f) * .6f
        c.save()
        c.scale(w / W, h / H)
        spark(c, CX, HY, sp * max(bright, .6f) * left, 40f + 90f * reach)
        if (t >= IGN) tube(c, CX - TUBE_HALF * reach, CX + TUBE_HALF * reach, HY, (.6f + .4f * reach * bright) * bright * left, true, 0f)
        streak(c, HY, .7f * sp * left)
        c.restore()
    }

    // ---------- per-frame state ----------
    private var pulseT = 0f
    private var post = -1f

    fun draw(c: Canvas, w: Float, h: Float, t: Float, ready: Float) {
        val reveal = revealAt(ready)
        val pre = if (reveal.isInfinite()) 0f else clamp((t - reveal) / PRE)
        val u = if (reveal.isInfinite()) -1f else t - reveal - PRE + 1e-4f
        val runP = clamp(u / RUN)
        val q = clamp((u - 1f / 30f) / MOVE)
        val qB = clamp((u - 2f / 30f) / (MOVE / 1.1f))
        val reach = tubeReach(t)
        val bright = tubeBright(t)
        val light = reach * bright
        val ambient = (.06f + .94f * easeOut(clamp((t - IGN) / .55f) * (.3f + .7f * reach))) * look.ambient
        val lit = clamp(reach)
        val pull = 1f - easeOut(t / 1.8f)
        val halfW = TUBE_HALF * reach
        val breathe = (.95f + .05f * sin(t * 2f * PI.toFloat() / 2.4f)) * (1f + .03f * sin(t * 44f) * sin(t * 17.3f))
        var charge = 1f + 1.2f * easeIn(pre)
        if (pre > 0f) { val left = PRE * (1f - pre); val f = if (left < .12f) 30f else 12f; charge *= 1f + .15f * abs(sin(PI.toFloat() * f * (t - reveal))) }
        pulseT = if (reveal.isInfinite()) 0f else t - reveal
        val tubeK = (if (t < IGN) 0f else (.6f + .4f * light) * bright) * breathe * charge
        val drain = if (u < 0f) 1f - .3f * clamp(pre / .6f) else if (u < 2f / 30f) 1.4f else 1f + .3f * (1f - easeOut((u - 2f / 30f) / (7f / 30f)))
        post = u
        val hold = .012f * clamp((t - 1.6f) / 2.5f)
        val cutAt = if (pre > 0f) t - reveal else -1f

        c.save()
        c.scale(w / W, h / H)
        val open = { x: Float -> (.35f * x + .65f * x * x) * (H / 2f + 300f) }
        val gapT = open(q)
        val gapB = open(qB)

        // the film comes in overexposed (about x1.6, lifted blacks, a cyan cast) and settles from 1.06 over
        // ten frames; strongest at the torn edges, whose light stays pinned to the frame's edge as it fades
        if (q > 0f) {
            val fu = u - 1f / 30f
            val st = easeOut(fu / (10f / 30f))
            val ex = 1f - st
            if (ex > 0f) {
                c.save(); c.clipRect(0f, HY - gapT - 2f, W, HY + gapB + 2f)
                val fr = filmFrame
                if (fr != null) {
                    reset(); p.isFilterBitmap = true; p.colorFilter = overexpose; p.alpha = (255f * ex).toInt()
                    val fs = 1.06f - .06f * st
                    val cx = filmRect.centerX(); val cy = filmRect.centerY()
                    val hw = filmRect.width() * fs / 2f; val hh = filmRect.height() * fs / 2f
                    c.drawBitmap(fr, null, RectF(cx - hw, cy - hh, cx + hw, cy + hh), p)
                } else {
                    reset(); p.color = argb(0xDCF2FF, .55f * ex)
                    c.drawRect(0f, HY - gapT - 2f, W, HY + gapB + 2f, p)
                }
                c.restore()
            }
            val ea = .7f * max(ex, 1f - clamp((fu - 10f / 30f) / .35f))
            if (ea > 0f) for ((y, dir) in listOf(max(0f, HY - gapT) to 1f, min(H, HY + gapB) to -1f)) {
                // (gone by the time the edge is off the frame: pinned there it lay as a white band over the clock)
                val far = clamp((if (dir > 0f) HY - gapT else H - HY - gapB) / 220f)
                if (far <= 0f) continue
                val cols = IntArray(5) { k -> val x = k / 4f; argb(0xE1F5FF, ea * far * (1f - x * x * (3f - 2f * x))) }
                reset(true)
                p.shader = LinearGradient(0f, y, 0f, y + dir * 100f, cols, null, Shader.TileMode.CLAMP)
                c.drawRect(0f, min(y, y + dir * 100f), W, max(y, y + dir * 100f), p)
            }
        }
        // the two halves, pushed and shaking with the charge
        val drift = min(.004f * max(0f, t - 1.8f), .012f)
        val push = 1f + drift + .02f * easeIn(pre) + .02f * clamp(u / (3f / 30f))
        val tremor = if (pre > .5f && u < 0f) sin(t * 157f) * clamp((pre - .5f) * 2f) else 0f
        c.save()
        c.translate(CX, HY + tremor); c.scale(push, push); c.translate(-CX, -HY)
        c.save(); c.translate(0f, -gapT); c.clipRect(0f, 0f, W, HY)
        drawTop(c, t, ambient, lit, pull, drain, hold, cutAt)
        c.restore()
        c.save(); c.translate(0f, gapB); c.clipRect(0f, HY, W, H)
        drawBot(c, t, ambient, if (u < 0f) tubeK else 1.4f, halfW, lit)
        c.restore()
        c.restore()

        // vignette, pulled in as it charges and gone by the time the halves move; a deep blue wash
        run {
            val r0 = 520f - 80f * pre
            val r1 = 1250f - 190f * pre
            val va = .5f * (if (u < 0f) 1f else 1f - clamp(u / .07f))
            if (va > 0.005f) {
                reset()
                p.shader = RadialGradient(CX, H / 2f, r1, intArrayOf(0, 0, argb(0, va)), floatArrayOf(0f, r0 / r1, 1f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, W, H, p)
            }
        }
        if (pre > 0f && u < 0f) { reset(true); p.color = argb(0x2A6BFF, .1f * easeIn(pre)); c.drawRect(0f, 0f, W, H, p) }

        if (u < 0f) {
            val sp = if (t >= IGN) clamp(1f - (t - IGN) / .35f) else 0f
            spark(c, CX, HY, sp * bright, 40f + 90f * reach)
            if (t >= IGN) tube(c, CX - halfW * push, CX + halfW * push, HY, max(if (pre > 0f) 1f else 0f, tubeK), true, easeOut(pre))
            streak(c, HY, .7f * sp + .5f * easeIn(pre))
        } else {
            c.save()
            if (q > 0f) c.clipOutRect(0f, HY - gapT, W, HY + gapB)
            capSparks(c, u)
            c.restore()
            val wRun = TUBE_HALF * push + (W / 2f + 40f - TUBE_HALF * push) * easeOut(runP)
            if (q <= 0f) {
                seam(c, HY, CX - wRun, CX + wRun, 1.9f)
                streak(c, HY, 1f)
            } else {
                val yT = HY - gapT
                val yB = HY + gapB
                val mv = u - 1f / 30f
                val k = .4f + .6f * (1f - easeOut(mv / .3f))
                val core = if (mv < 6f / 30f) 8f else 5f
                val ig = max(0f, 1f - mv / (8f / 30f))
                for ((y, dir) in listOf(yT to 1f, yB to -1f)) {
                    if (y < -60f || y > H + 60f) continue
                    // the edge's light dies away as it nears the frame's edge, so the last of the tear
                    // never leaves a line and a white band over the clock (round 19, the wake intro)
                    val far = clamp((if (dir > 0f) y else H - y) / 220f)
                    val kk = k * far
                    // light bleeding onto the film from the edge, hot at the edge and falling off fast
                    reset(true)
                    p.shader = LinearGradient(0f, y, 0f, y + dir * 140f,
                        intArrayOf(argb(0xCDEEFF, .38f * kk), argb(0xCDEEFF, .22f * kk), argb(0xCDEEFF, .1f * kk), argb(0xCDEEFF, .03f * kk), argb(0xCDEEFF, 0f)),
                        floatArrayOf(0f, .08f, .25f, .6f, 1f), Shader.TileMode.CLAMP)
                    c.drawRect(0f, min(y, y + dir * 140f), W, max(y, y + dir * 140f), p)
                    // the city's own torn edge glows
                    reset(true)
                    p.shader = LinearGradient(0f, y, 0f, y - dir * 36f, argb(0x7FD4FF, .7f * ig * far), argb(0x7FD4FF, 0f), Shader.TileMode.CLAMP)
                    c.drawRect(0f, min(y, y - dir * 36f), W, max(y, y - dir * 36f), p)
                    // magenta, 6 px behind the edge, feathered rather than a hard hairline
                    reset(true)
                    val my = y - dir * 6f
                    p.shader = LinearGradient(0f, my - 5f, 0f, my + 5f,
                        intArrayOf(argb(0xFF3FA4, 0f), argb(0xFF3FA4, .8f * far), argb(0xFF3FA4, 0f)), null, Shader.TileMode.CLAMP)
                    c.drawRect(0f, my - 5f, W, my + 5f, p)
                }
                for ((y, dir) in listOf(yT to 1f, yB to -1f)) if (y > -60f && y < H + 60f) {
                    val far = clamp((if (dir > 0f) y else H - y) / 220f)
                    if (far <= 0f) continue
                    glowLine(c, -40f, W + 40f, y, 48f, 0x7FD4FF, k * far, 16f)
                    glowLine(c, -40f, W + 40f, y, 14f, 0xCDEEFF, .8f * k * far, 6f)
                    reset(true)
                    p.style = Paint.Style.STROKE; p.strokeWidth = core * (.4f + .6f * far); p.strokeCap = Paint.Cap.ROUND
                    p.shader = alongGrad(0xFFFFFF, far, y * .01f, t)
                    c.drawLine(-40f, y, W + 40f, y, p)
                }
            }
        }
        // the flash as the caps blow: a steep cyan band (blacks stay black) and a white core, over eight frames
        if (u >= -1f / 30f && u < 7f / 30f) {
            val amps = floatArrayOf(1f, .95f, .75f, .55f, .38f, .24f, .12f, .05f)
            val amp = amps[min(7, floor((u + 1f / 30f) * 30f + 1e-4f).toInt())]
            val stops = floatArrayOf(0f, .2f, .35f, .43f, .48f, .5f)
            val alphas = floatArrayOf(0f, .03f, .1f, .3f, .7f, .9f)
            val pos = FloatArray(11); val cols = IntArray(11)
            for (i in 0..5) { pos[i] = stops[i]; cols[i] = argb(0x7FD4FF, alphas[i] * amp) }
            for (i in 0..4) { pos[10 - i] = 1f - stops[i]; cols[10 - i] = argb(0x7FD4FF, alphas[i] * amp) }
            reset(true)
            p.shader = LinearGradient(0f, HY - 320f, 0f, HY + 320f, cols, pos, Shader.TileMode.CLAMP)
            c.drawRect(0f, HY - 320f, W, HY + 320f, p)
            reset(true)
            p.shader = LinearGradient(0f, HY - 20f, 0f, HY + 20f, intArrayOf(argb(0xFFFFFF, 0f), argb(0xFFFFFF, amp), argb(0xFFFFFF, 0f)), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, HY - 20f, W, HY + 20f, p)
        }
        rain(c, t, 1f - clamp(q * 2f))
        c.restore()
    }

    // ---------- the upper half: sky, city, title ----------
    private fun about(c: Canvas, s: Float, block: () -> Unit) { c.save(); c.scale(s, s, CX, HY); block(); c.restore() }

    private fun drawTop(c: Canvas, t: Float, exposure: Float, lit: Float, pull: Float, drain: Float, hold: Float, cutAt: Float) {
        reset()
        p.shader = LinearGradient(0f, 0f, 0f, HY, intArrayOf(0xFF02030A.toInt(), 0xFF050B22.toInt(), 0xFF0B1340.toInt()), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, HY, p)
        reset()
        p.shader = LinearGradient(0f, HY - 40f, 0f, HY - 260f, intArrayOf(argb(pal(0xFF3FA4), .25f), argb(pal(0xFF3FA4), 0f), argb(pal(0xFF3FA4), 0f)), floatArrayOf(0f, .64f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, HY - 260f, W, HY - 40f, p)
        reset(true)
        p.shader = RadialGradient(CX, HY, 900f, argb(0x2864FF, .25f * lit), argb(0x2864FF, 0f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, HY, p)
        about(c, 1f + .03f * pull + .3f * hold) {
            drawTower(c, t, lit); drawLayer(c, far, 0xFF1B2254.toInt(), lit, 0f); haze(c)
            windows(c, winFar, t, lit * .6f); blinkers(c, far, t, lit); drawSigns(c, t, 0, .62f, drain)
        }
        about(c, 1f + .07f * pull + .6f * hold) {
            drawLayer(c, mid, 0xFF0F1436.toInt(), lit, .15f); windows(c, winMid, t, lit * .85f); blinkers(c, mid, t, lit); drawSigns(c, t, 1, .58f, drain)
        }
        about(c, 1f + .14f * pull + 1f * hold) {
            drawLayer(c, near, 0xFF060918.toInt(), lit, .25f); nearRim(c, lit); windows(c, winNear, t, lit); drawSigns(c, t, 2, .54f, drain)
        }
        if (exposure < 1f) { reset(); p.color = argb(0, 1f - exposure); c.drawRect(0f, 0f, W, HY, p) }
        about(c, 1f + .05f * pull + .3f * hold) { drawTitle(c, t, .55f, exposure, cutAt, mirror = false) }
    }

    private fun drawLayer(c: Canvas, layer: List<Building>, fill: Int, lit: Float, rim: Float) {
        reset(); p.color = fill
        for (b in layer) {
            c.drawRect(b.x, HY - b.h, b.x + b.w, HY, p)
            if (b.tank) { c.drawRect(b.x + b.w * .2f, HY - b.h - 14f, b.x + b.w * .2f + 22f, HY - b.h, p); c.drawRect(b.x + b.w * .2f + 4f, HY - b.h - 20f, b.x + b.w * .2f + 18f, HY - b.h - 14f, p) }
            if (b.ant) c.drawRect(b.x + b.w * .7f, HY - b.h - 48f, b.x + b.w * .7f + 2f, HY - b.h, p)
        }
        reset(true)
        for (b in layer) { val k = .3f * clamp(1f - b.h / 600f) * lit; if (k > .01f) { p.color = argb(0x2A6BFF, k); c.drawRect(b.x, HY - b.h, b.x + b.w, HY - b.h + 2f, p) } }
        if (rim > 0f) {
            p.shader = LinearGradient(0f, HY, 0f, HY - 80f, argb(0x2A6BFF, rim * lit), argb(0x2A6BFF, 0f), Shader.TileMode.CLAMP)
            for (b in layer) c.drawRect(b.x, max(HY - b.h, HY - 80f), b.x + b.w, HY, p)
        }
    }
    private fun haze(c: Canvas) {
        reset(); p.shader = LinearGradient(0f, HY - 340f, 0f, HY, argb(0x060C26, .3f), argb(0x060C26, 0f), Shader.TileMode.CLAMP)
        c.drawRect(0f, HY - 340f, W, HY, p)
    }
    private fun nearRim(c: Canvas, lit: Float) {
        reset(true); p.color = argb(0x39C6FF, .25f * lit)
        for (b in near) c.drawRect(b.x, HY - b.h, b.x + b.w, HY - b.h + 1f, p)
    }
    private fun drawTower(c: Canvas, t: Float, lit: Float) {
        val x = 1800f; val hh = 400f; val base = 92f
        val y0 = HY; val top = HY - hh; val legTop = y0 - hh * .82f
        fun half(y: Float): Float = base / 2f * (1f - clamp((y0 - y) / (hh * .82f))).pow(1.7f) + 3f
        reset(); p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0xFF1B2254.toInt()
        val path = android.graphics.Path()
        var y = y0
        path.moveTo(x - half(y), y)
        while (y >= legTop) { path.lineTo(x - half(y), y); y -= 4f }
        y = legTop
        while (y <= y0) { path.lineTo(x + half(y), y); y += 4f }
        c.drawPath(path, p)
        p.strokeWidth = 1.4f; p.color = 0xFF26307A.toInt()
        y = y0
        while (y > legTop + 10f) { val a = half(y); val b = half(y - 22f); c.drawLine(x - a, y, x + b, y - 22f, p); c.drawLine(x + a, y, x - b, y - 22f, p); y -= 22f }
        reset(); p.color = 0xFF1B2254.toInt()
        for ((f, wd) in listOf(.38f to 54f, .62f to 30f)) c.drawRect(x - wd / 2f, y0 - hh * f - 8f, x + wd / 2f, y0 - hh * f + 4f, p)
        c.drawRect(x - 1.5f, top, x + 1.5f, top + hh * .2f, p)
        reset(true); p.color = argb(0xFFBE78, .5f * lit)
        for ((f, wd) in listOf(.38f to 54f, .62f to 30f)) { var k = 3f; while (k < wd - 2f) { c.drawRect(x - wd / 2f + k, y0 - hh * f - 5f, x - wd / 2f + k + 2f, y0 - hh * f - 3f, p); k += 6f } }
        if (((t + .37f) % 1.4f) < .3f) {
            p.shader = RadialGradient(x, top, 14f, argb(0xFF2828, .95f * lit), argb(0xFF2828, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(x, top, 14f, p)
        }
    }
    private fun windows(c: Canvas, list: List<Win>, t: Float, lit: Float) {
        reset()
        for (wv in list) {
            var a = wv.a * lit
            if (wv.tw) a *= .5f + .5f * sin(t * .9f + wv.x)
            p.color = argb(if (wv.warm) 0xFFC98A else 0x8FD0FF, a)
            c.drawRect(wv.x, wv.y, wv.x + 3f, wv.y + 5f, p)
        }
    }
    private fun blinkers(c: Canvas, layer: List<Building>, t: Float, lit: Float) {
        for (b in layer) if (b.ant && b.x > 20f && b.x + b.w < W - 20f) {
            val x = b.x + b.w * .7f + 1f
            val y = HY - b.h - 50f
            if (inTitle(x, y)) continue
            if (((t + rnd(b.i)) % 1f) >= .18f) continue
            reset(); p.shader = RadialGradient(x, y, 12f, argb(0xFF2828, .9f * lit), argb(0xFF2828, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, 12f, p)
        }
    }
    private fun drawSigns(c: Canvas, t: Float, tier: Int, on0: Float, drain: Float) {
        for ((idx, s) in signs.withIndex()) {
            if (s.tier != tier) continue
            var on = strike(t, on0 + s.k * .05f) * dips(t, s.id) * s.br * buzz(t, idx)
            on *= if (drain < 1f) {
                // most give their power to the tube, a few are over-fed
                if (s.id % 5 == 0) (if (((t * 1000f).toInt() % 90) < 45) 1.6f else 1.1f)
                else if (drain < .8f && ((t * 1000f).toInt() % 120) < 40) .4f else drain
            } else drain
            s.onNow = on
            val chs = s.s.codePoints().toArray().map { String(Character.toChars(it)) }
            val ch = 34f * s.sc; val fs = 30f * s.sc; val pad = 22f * s.sc
            val bx = s.x - s.bw / 2f; val by = s.y
            reset(); p.color = argb(0x040612, .92f)
            c.drawRect(bx, by, bx + s.bw, by + s.bh, p)
            val haloMul = if (drain > 1f) 1.5f else 1f
            val frameA = clamp(.1f + .7f * on); val textA = clamp(.08f + .92f * on)
            // the glow, then the crisp tube on top
            reset(true); p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * max(.6f, s.sc)
            p.maskFilter = blur(18f * on * s.sc * haloMul); p.color = argb(s.col, frameA)
            if (p.maskFilter != null) c.drawRect(bx, by, bx + s.bw, by + s.bh, p)
            p.maskFilter = null; c.drawRect(bx, by, bx + s.bw, by + s.bh, p)
            reset(true); p.typeface = jp; p.textSize = fs; p.textAlign = Paint.Align.CENTER
            for (pass in 0..1) {
                p.maskFilter = if (pass == 0) blur(18f * on * s.sc * haloMul) else null
                if (pass == 0 && p.maskFilter == null) continue
                p.color = argb(s.col, textA)
                if (s.vert) chs.forEachIndexed { j, cc -> c.drawText(cc, s.x, by + 38f * s.sc + j * ch, p) }
                else chs.forEachIndexed { j, cc -> c.drawText(cc, bx + 9f * s.sc + ch / 2f + j * ch, by + pad + fs * .36f, p) }
            }
        }
    }

    // ---------- the title in neon glass ----------
    private fun drawTitle(c: Canvas, t: Float, startAt: Float, ambient: Float, cut: Float, mirror: Boolean, mirrorAlpha: Float = 1f) {
        val unlit = .4f * clamp((ambient - .3f) / .3f)
        val ons = FloatArray(glyphs.size)
        for (i in glyphs.indices) {
            var on = strike(t, startAt + glyphs[i].k * .045f)
            for ((j, at) in listOf(stutter[0] to 1.0f, stutter[1] to 1.35f)) if (i == j && t > startAt + at && t < startAt + at + .09f) on = if (t - startAt - at < .05f) .12f else .85f
            // cut dead as the tube eats the light, then climbing back over the last 0.1 s into the flare
            if (cut >= 0f) on = if (post >= 0f) (if (post < 1f / 30f) 1f else if (post < 2f / 30f) .3f else if (post < 3f / 30f) 1f else .55f)
                else if (cut < .04f) on else if (cut < .08f) .15f else if (cut < .12f) .8f else if (cut < .30f) 0f else .9f * easeIn((cut - .30f) / .10f)
            ons[i] = on
        }
        val halo = if (post >= 0f && post < 2f / 30f) 1.4f else 1f
        val glass = if (cut >= .12f && post < 0f) .45f else unlit
        // all letters equal (most frames): one colour per pass; else letter by letter
        val same = ons.isNotEmpty() && ons.all { it == ons[0] }
        fun glyph(g: Glyph, paint: Paint) = c.drawPath(g.path, paint)
        fun text(paint: Paint) { for (g in glyphs) glyph(g, paint) }
        fun textFor(i: Int, paint: Paint) = glyph(glyphs[i], paint)
        fun titlePaint(add: Boolean) { reset(add); p.typeface = face; p.textSize = titleSize; if (monoTitle) p.letterSpacing = 0f }
        val mA = if (mirror) mirrorAlpha else 1f
        // (the reflection takes the tube's colour, not its white core: white it read as a second title, round 18)
        val core = if (mirror) look.halo else if (monoTitle) 0xF4FBFF else look.thin
        if (!mirror && glass > .01f) { titlePaint(false); p.color = argb(0x141A2A, glass); text(p) }
        if (!mirror && cut >= .12f && post < 0f) { titlePaint(true); p.color = argb(look.halo, .07f); p.maskFilter = blur(6f); text(p) }
        val passes = if (mirror) listOf(24f to .6f) else listOf(90f to .22f, 24f to .6f, 6f to .9f)
        for ((b, a) in passes) {
            titlePaint(true); p.maskFilter = blur(b * halo)
            if (same) { if (ons[0] > .01f) { p.color = argb(look.halo, min(1f, a * ons[0] * halo) * mA); text(p) } }
            else for (i in glyphs.indices) if (ons[i] > .01f) { p.color = argb(look.halo, min(1f, a * ons[i] * halo) * mA); textFor(i, p) }
        }
        titlePaint(true)
        if (mirror) p.maskFilter = blur(18f)
        if (same) { if (ons[0] > .01f) { p.color = argb(core, ons[0] * mA); text(p) } }
        else for (i in glyphs.indices) if (ons[i] > .01f) { p.color = argb(core, ons[i] * mA); textFor(i, p) }
        if (mirror) return
        // the tag: Japanese close, Latin tracked, under the last line
        var on2 = strike(t, startAt + glyphs.size * .045f + .15f)
        if (cut >= 0f) on2 = if (post >= 0f) (if (post < 2f / 30f) 1f else .55f) else if (cut < .04f) on2 else if (cut < .08f) .15f else if (cut < .12f) .8f else 0f
        if (on2 <= .01f) return
        // A greeting in the tag's place (the neon-sign wake's "GOOD MORNING, ADRIAN") is read from
        // the sofa: larger, its Latin white; the film start keeps its small tag (themes thread's
        // critic: 13 px capitals under a 100 px sign)
        val greeting = tag != "NEON TOKYO"
        reset(true); p.typeface = jp; p.textSize = if (greeting) tagSize else 24f
        // Each part set whole with the font's own spacing and tracking, placed by its ink, and the
        // dot exactly halfway between them (round 31: set a letter at a time, the narrow I left
        // "MORN ING", and the dot sat 22 px from the Japanese but 15 from the Latin)
        // (by the drawn advance, letter spacing and all: the ink bounds Android gives leave the
        // tracking out, and round 32's sign set the Latin over the last kanji. Android adds half a
        // letter's spacing before the first letter and after the last: left out of the gaps)
        val parts = listOf("ネオン東京" to .15f, "\u00B7" to 0f, tag to if (greeting) .22f else .4f)
        val gap = 30f
        // (by the outlines of the glyphs as they are laid out to be drawn: round 33's sign still set
        // the Latin over the last kanji with widths from measureText, so neither Android's ink
        // bounds nor its advance can be taken for where the letters really fall here)
        // (laid out once: the line never changes while the sign burns)
        fun inks() = parts.map { (str, em) ->
            p.letterSpacing = em
            val path = android.graphics.Path()
            p.getTextPath(str, 0, str.length, 0f, 0f, path)
            android.graphics.RectF().also { path.computeBounds(it, true) }
        }
        val ink = tagInk ?: inks().let { first ->
            // (a long name draws the whole line in, never out over the sign's ends)
            val wide = first.sumOf { it.width().toDouble() }.toFloat() + gap * (parts.size - 1)
            if (greeting && wide > TAG_WIDE) { tagSize *= TAG_WIDE / wide; p.textSize = tagSize; inks() } else first
        }.also { tagInk = it }
        val tw = ink.sumOf { it.width().toDouble() }.toFloat() + gap * (parts.size - 1)
        if (!tagTold) {
            tagTold = true
            Log.i("NeonStart", "tag line ${parts.joinToString(" | ") { it.first }} ink ${ink.joinToString { "%.0f..%.0f".format(it.left, it.right) }} total %.0f".format(tw))
        }
        for (pass in 0..1) {
            p.maskFilter = if (pass == 0) blur(16f) else null
            p.color = if (pass == 0) argb(look.tagGlow, on2) else argb(look.tag, .95f * on2)
            var tx = CX - tw / 2f
            for ((i, part) in parts.withIndex()) {
                if (pass == 1 && greeting) p.color = if (i == 2) argb(0xF4FBFF, .97f * on2) else argb(look.tag, .95f * on2)
                p.letterSpacing = part.second
                c.drawText(part.first, tx - ink[i].left, tagY, p)
                tx += ink[i].width() + gap
            }
        }
        p.letterSpacing = 0f
    }

    // ---------- the lower half: the wet street ----------
    private fun drawBot(c: Canvas, t: Float, exposure: Float, tubeK: Float, tubeHalf: Float, lit: Float) {
        val mh = H - HY
        reset(); p.shader = LinearGradient(0f, HY, 0f, H, 0xFF060B22.toInt(), 0xFF020309.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, HY, W, H, p)
        // the signs in the wet: mirrored x1.3, smeared down and rippling
        val rh = 350f
        for (s in signs) {
            if (s.onNow <= .02f) continue
            val d0 = HY - (s.y + s.bh); val d1 = HY - s.y
            val y0 = d0 * 1.3f; val y1 = d1 * 1.3f
            var y = y0
            reset(true); p.maskFilter = blur(6f * s.sc + 2f)
            while (y < min(y1, rh)) {
                val a = .45f * (1f - y / rh).pow(1.1f) * min(1f, s.onNow) * s.br * (.6f + .4f * sin(y * .35f))
                val off = sin(y * .07f + t * 1.6f) * 3f
                p.color = argb(s.col, a * .55f)
                c.drawRect(s.x - s.bw / 2f + off, HY + y, s.x + s.bw / 2f + off, HY + y + 4f, p)
                y += 4f
            }
        }
        // the title's own reflection, mirrored about the water's edge as far lights are, so only the
        // feet of the letters reach the foot of the frame, broken into the wet street's bands
        // (critic round 17: mirrored about a line above the water, it floated as a second title)
        val feet = 2f * HY - (tagY - if (tag == "NEON TOKYO") 64f else 72f)
        if (feet - 60f < H) {
            val add = Paint().apply { if (Build.VERSION.SDK_INT >= 29) blendMode = BlendMode.PLUS else xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
            val top = max(HY, feet - 60f)
            val layer = c.saveLayer(0f, top, W, H, add)
            c.save()
            c.translate(0f, 2f * HY); c.scale(1f, -1f)
            drawTitle(c, t, .55f, exposure, -1f, mirror = true, mirrorAlpha = .22f)
            c.restore()
            // the bands: thin dark gaps eaten out of the reflection, drifting a little toward us
            reset(); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            var y = top - (t * 6f) % 9f
            var i = 0
            while (y < H) {
                val gap = 2f + 3f * rnd(i + 400)
                p.color = argb(0x000000, .75f)
                c.drawRect(0f, y, W, y + gap, p)
                y += gap + 4f + 4f * rnd(i + 420)
                i++
            }
            // and gone before the foot of the frame
            reset(); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            p.shader = LinearGradient(0f, feet, 0f, H - 30f, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, top, W, H, p)
            c.restoreToCount(layer)
        }
        // ripples in the wet asphalt, drifting toward us
        reset(true)
        for (i in 0 until 46) {
            val y = ((rnd(i + 200) * mh * .9f + t * 8f) % (mh * .92f)) + 8f
            val d = y / mh
            val len = 200f + rnd(i + 210) * 400f
            val x0 = rnd(i + 220) * (W + len) - len
            val nearK = if (abs(x0 + len / 2f - CX) < tubeHalf) 1f else .45f
            val a = (.06f + rnd(i + 230) * .06f) * (1f - d) * nearK * lit
            if (a < .004f) continue
            p.shader = LinearGradient(x0, 0f, x0 + len, 0f, intArrayOf(argb(0x6EAAFF, 0f), argb(0x6EAAFF, a), argb(0x6EAAFF, 0f)), null, Shader.TileMode.CLAMP)
            c.drawRect(x0, HY + y, x0 + len, HY + y + 2f, p)
        }
        for (i in 0 until 3) {
            val y = (i * 130f + t * 20f) % mh
            val a = .06f * (1f - y / mh) * lit
            p.shader = LinearGradient(0f, HY + y - 10f, 0f, HY + y + 10f, intArrayOf(argb(0x3C6EFF, 0f), argb(0x3C6EFF, a), argb(0x3C6EFF, 0f)), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, HY + y - 10f, W, HY + y + 10f, p)
        }
        // the tube's pool of light, soft on every side
        if (tubeK > .01f) {
            val k = min(1.6f, tubeK); val depth = mh * .6f; val bands = 30
            for (b in 0 until bands) {
                val f = b / bands.toFloat()
                val al = .26f * k * (1f - f).pow(1.6f)
                val hw = max(40f, tubeHalf * (1.1f + .3f * f))
                p.shader = LinearGradient(CX - hw, 0f, CX + hw, 0f,
                    intArrayOf(argb(0x2A6BFF, 0f), argb(0x2A6BFF, al), argb(0x2A6BFF, al), argb(0x2A6BFF, 0f)), floatArrayOf(0f, .22f, .78f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(CX - hw, HY + f * depth, CX + hw, HY + f * depth + depth / bands + .5f, p)
            }
        }
        if (exposure < 1f) { reset(); p.color = argb(0, 1f - exposure); c.drawRect(0f, HY, W, H, p) }
        traffic(c, t, exposure)
    }
    /** Cars on the road just past the tube: headlights one way, tail lights the other, always two or more. */
    private fun traffic(c: Canvas, t: Float, a: Float) {
        if (a <= 0f) return
        val lanes = listOf(Triple(-1f, 700f, 36f), Triple(1f, 900f, 46f), Triple(-1f, 1200f, 40f))
        lanes.forEachIndexed { lane, (dir, speed, yy) ->
            val y = HY + yy
            val period = (W + 600f) / speed + .15f + rnd(800 + lane) * .4f
            val ph = rnd(810 + lane) * period
            val pp = ((t + ph) % period) * speed - 300f
            val x = if (dir > 0f) pp else W - pp
            if (x < -300f || x > W + 300f) return@forEachIndexed
            for (dx in floatArrayOf(-7f, 7f)) {
                val hx = x + dx
                reset(true)
                if (dir < 0f) {
                    c.save(); c.translate(hx, y); c.scale(80f / 3f, 1f)
                    p.shader = RadialGradient(0f, 0f, 3f, argb(0xFFF4D6, .6f * a), argb(0xFFF4D6, 0f), Shader.TileMode.CLAMP)
                    c.drawCircle(0f, 0f, 3f, p); c.restore()
                    p.shader = RadialGradient(hx, y, 5f, intArrayOf(argb(0xFFFFFF, a), argb(0xFFF4D6, a), argb(0xFFF4D6, 0f)), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
                    c.drawCircle(hx, y, 5f, p)
                    p.shader = LinearGradient(0f, y + 4f, 0f, y + 34f, argb(0xFFF4D6, .22f * a), argb(0xFFF4D6, 0f), Shader.TileMode.CLAMP)
                    c.drawRect(hx - 2f, y + 4f, hx + 2f, y + 34f, p)
                } else {
                    p.shader = LinearGradient(hx - 90f, 0f, hx, 0f, argb(0xFF2A4A, 0f), argb(0xFF2A4A, .55f * a), Shader.TileMode.CLAMP)
                    c.drawRect(hx - 90f, y - 1.5f, hx, y + 1.5f, p)
                    p.shader = RadialGradient(hx, y, 4f, argb(0xFF5A6E, a), argb(0xFF2A4A, 0f), Shader.TileMode.CLAMP)
                    c.drawCircle(hx, y, 4f, p)
                    p.shader = LinearGradient(0f, y + 4f, 0f, y + 30f, argb(0xFF2A4A, .2f * a), argb(0xFF2A4A, 0f), Shader.TileMode.CLAMP)
                    c.drawRect(hx - 2f, y + 4f, hx + 2f, y + 30f, p)
                }
            }
        }
    }
    private fun rain(c: Canvas, t: Float, a: Float) {
        if (a <= 0f) return
        reset(true); p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = argb(0xAAC8FF, .06f * a)
        for (i in 0 until 90) {
            val x = rnd(i) * W; val sp = 900f + rnd(i + 7) * 500f
            val y = ((rnd(i + 3) * H + t * sp) % (H + 80f)) - 40f
            c.drawLine(x, y, x - 6f, y + 34f, p)
        }
    }

    // ---------- light ----------
    private fun glowLine(c: Canvas, x0: Float, x1: Float, y: Float, b: Float, rgb: Int, a: Float, lw: Float) {
        if (a <= .005f) return
        reset(true); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = lw
        p.color = argb(rgb, min(1f, a)); p.maskFilter = blur(b)
        c.drawLine(x0, y, x1, y, p)
    }
    private fun coreLine(c: Canvas, x0: Float, x1: Float, y: Float, rgb: Int, a: Float, lw: Float) {
        if (a <= .005f) return
        reset(true); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = lw
        p.color = argb(rgb, min(1f, a))
        c.drawLine(x0, y, x1, y, p)
    }
    private fun alongGrad(rgb: Int, a: Float, seed: Float, t: Float): Shader {
        val cols = IntArray(11) { i -> argb(rgb, a * (.6f + .4f * abs(sin(seed + i * 1.7f + t * 9f)))) }
        return LinearGradient(0f, 0f, W, 0f, cols, null, Shader.TileMode.CLAMP)
    }
    private fun seam(c: Canvas, y: Float, x0: Float, x1: Float, k: Float) {
        glowLine(c, x0, x1, y, 60f, 0x2A6BFF, .35f * k, 22f)
        glowLine(c, x0, x1, y, 14f, 0x7FD8FF, .8f * k, 8f)
        coreLine(c, x0, x1, y, 0xFFFFFF, k, 3f)
    }
    /** The tube: a real fitting at street level, between its posts; overcharged it whitens and swells. */
    private fun tube(c: Canvas, x0: Float, x1: Float, y: Float, k: Float, fitting: Boolean, oc: Float) {
        if (k <= .01f || x1 <= x0) return
        if (fitting) {
            reset(); p.color = 0xFF0B0F1C.toInt()
            var x = CX - TUBE_HALF + 60f
            while (x < CX + TUBE_HALF - 40f) { if (x > x0 && x < x1) c.drawRect(x - 2f, y + 4f, x + 2f, y + 30f, p); x += 240f }
        }
        val kk = max(1f, k)
        glowLine(c, x0, x1, y, 110f * kk, mix(look.deep, filmTint, .6f * oc), .5f * k, 30f * kk)
        glowLine(c, x0, x1, y, 28f * kk, mix(look.glow, filmTint, .6f * oc), .8f * k, 10f * kk)
        if (oc > 0f) {
            // the tube eats the city's light: a wide ellipse of its glow
            reset(true)
            c.save(); c.translate(CX, y); c.scale(1000f / 200f, 1f)
            val ocC = mix(look.oc, filmTint, .6f * oc)
            p.shader = RadialGradient(0f, 0f, 200f, argb(ocC, .5f * oc), argb(ocC, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(0f, 0f, 200f, p); c.restore()
            glowLine(c, x0, x1, y, 24f + 96f * oc, ocC, .6f + .4f * oc, 10f + 20f * oc)
        }
        val hot = clamp(oc / .8f)
        coreLine(c, x0, x1, y, look.core, .9f * k, 8f + 8f * oc)
        coreLine(c, x0, x1, y, mix(look.core, 0xFFFFFF, hot), max(k, oc), 4f + 12f * oc)
        if (oc > 0f) {
            // a bright pulse running back and forth along the tube
            val span = x1 - x0
            val ph = (pulseT * 4000f) % (2f * span)
            val px = x0 + (if (ph < span) ph else 2f * span - ph)
            glowLine(c, px - 80f, px + 80f, y, 40f, 0xFFFFFF, 1f, 16f)
            coreLine(c, px - 80f, px + 80f, y, 0xFFFFFF, 1f, 6f + 10f * oc)
        }
        if (fitting) {
            reset(true); p.style = Paint.Style.STROKE; p.strokeWidth = 7f
            for ((x, dir) in listOf(x0 to 1f, x1 to -1f)) {
                val len = min(90f, (x1 - x0) / 3f)
                p.shader = LinearGradient(x, 0f, x + dir * len, 0f, argb(0xFF3FA4, .5f * min(1f, k)), argb(0xFF3FA4, 0f), Shader.TileMode.CLAMP)
                c.drawLine(x, y, x + dir * len, y, p)
            }
            // (its end caps come with its length: on the spark's first frames the two met in the
            // middle, a dark brick in the brightest point, critic film round 67)
            val caps = (255 * clamp((x1 - x0 - 40f) / 260f)).toInt()
            if (caps <= 0) return
            reset(); p.color = 0xFF1A2030.toInt(); p.alpha = caps
            for (x in floatArrayOf(x0 - 14f, x1)) c.drawRect(x, y - 6f, x + 14f, y + 6f, p)
            p.color = 0xFF3A4458.toInt(); p.alpha = caps
            for (x in floatArrayOf(x0 - 14f, x1)) c.drawRect(x, y - 6f, x + 14f, y - 4f, p)
        }
    }
    /** The spark: a round core with an anamorphic streak, never a box. */
    private fun spark(c: Canvas, x: Float, y: Float, a: Float, r: Float) {
        if (a <= .01f) return
        reset(true)
        p.shader = RadialGradient(x, y, r, intArrayOf(argb(0xF4FBFF, a), argb(0x7FD8FF, .6f * a), argb(0x2A6BFF, 0f)), floatArrayOf(0f, .25f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p)
        c.save(); c.translate(x, y); c.scale(14f, 1f)
        p.shader = RadialGradient(0f, 0f, r * .9f, argb(0x8CD2FF, .5f * a), argb(0x8CD2FF, 0f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, r * .9f, p)
        c.restore()
    }
    private fun streak(c: Canvas, y: Float, a: Float) {
        if (a <= .01f) return
        reset(true)
        p.shader = LinearGradient(0f, 0f, W, 0f, intArrayOf(argb(0x8CD2FF, 0f), argb(0x8CD2FF, .35f * a), argb(0x8CD2FF, 0f)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, y - 1f, W, y + 1f, p)
        c.save(); c.translate(CX, y); c.scale(30f, 1f)
        p.shader = RadialGradient(0f, 0f, 40f, argb(0x6EBEFF, .4f * a), argb(0x6EBEFF, 0f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, 40f, p)
        c.restore()
    }
    /** The caps blow: a bloom at each end and forty tapered sparks, a few bouncing off the street. */
    private fun capSparks(c: Canvas, u: Float) {
        if (u < 0f || u > .8f) return
        val ground = HY + 40f; val G = 1400f
        val fade = 1f - clamp((u - 4f / 30f) / (2f / 30f))
        for ((x, dir) in listOf(CX - TUBE_HALF to -1f, CX + TUBE_HALF to 1f)) {
            val bk = 1f - clamp(u / .15f)
            if (bk > 0f) {
                reset(true)
                val sh = RadialGradient(x, HY, 220f, intArrayOf(argb(0xDCF5FF, .8f * bk), argb(0x7FD8FF, .35f * bk), argb(0x2A6BFF, 0f)), floatArrayOf(0f, .3f, 1f), Shader.TileMode.CLAMP)
                p.shader = sh; c.drawCircle(x, HY, 220f, p)
                // and its reflection in the street
                c.save(); c.clipRect(0f, HY, W, H); c.scale(1f, 1.6f, x, HY)
                p.alpha = (255 * .35f).toInt(); c.drawCircle(x, HY, 220f, p); c.restore()
            }
            if (fade <= 0f) continue
            for (i in 0 until 40) {
                val id = i * 7 + (if (dir > 0f) 1000 else 0)
                val isHot = rnd(id + 6) < .15f
                val ang = -1.25f + rnd(id + 1) * 1.9f
                val sp = 900f + rnd(id + 2) * 700f
                val life = if (isHot) .6f else (10f + rnd(id + 3) * 6f) / 30f
                val uu = u - rnd(id + 4) * .03f
                if (uu < 0f || uu > life) continue
                val vx = cos(ang) * sp * dir; val vy = sin(ang) * sp
                val px = x + vx * uu
                var py = HY + vy * uu + G / 2f * uu * uu
                var vyy = vy + G * uu
                var bounced = false
                if (rnd(id + 5) < .3f && py > ground) {
                    val tb = (-vy + sqrt(vy * vy + 2f * G * (ground - HY))) / G
                    val after = uu - tb
                    val vb = -(vy + G * tb) * .4f
                    py = min(ground, ground + vb * after + G / 2f * after * after); vyy = vb + G * after; bounced = true
                } else if (py > ground + 30f) continue
                val age = uu / life
                val a = (1f - age * age) * fade
                val pal = rnd(id + 8)
                val rgb = if (uu < .08f) 0xFFFFFF else if (pal < .2f) 0xFF3FA4 else if (pal < .3f) 0xFFC46B else if (age < .6f) 0x7FD8FF else 0x2A6BFF
                val len = (30f + rnd(id + 9) * 40f) / sp
                val w = (if (isHot) 2f else 1f) * 3.5f
                // glow, then a tapered streak: thin tail, hot head
                reset(true); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                p.maskFilter = blur(12f * (if (isHot) 1.6f else 1f)); p.strokeWidth = w; p.color = argb(0x7FD8FF, a)
                c.drawLine(px - vx * len, py - vyy * len, px, py, p)
                p.maskFilter = null; p.color = argb(rgb, a)
                p.strokeWidth = w * .35f; c.drawLine(px - vx * len, py - vyy * len, px - vx * len * .4f, py - vyy * len * .4f, p)
                p.strokeWidth = w * .7f; c.drawLine(px - vx * len * .4f, py - vyy * len * .4f, px - vx * len * .1f, py - vyy * len * .1f, p)
                p.color = argb(0xFFFFFF, a); p.strokeWidth = w; c.drawLine(px - vx * len * .1f, py - vyy * len * .1f, px, py, p)
                // its reflection in the wet street, smeared down
                val my = 2f * HY - py; val mty = 2f * HY - (py - vyy * len)
                if (my > HY + 2f) { p.color = argb(rgb, .35f * a); c.drawLine(px - vx * len, mty, px, my + 6f, p) }
                if (bounced && abs(py - ground) < 8f) { p.color = argb(rgb, .3f * a); p.strokeWidth = w * .6f; c.drawLine(px - vx * len, ground + 6f, px, ground + 14f, p) }
            }
        }
    }
}

/** The longest a start may take in real time, frames dropped or not. */
private const val START_MOST_NANOS = 25_000_000_000L
private const val HELD_MS = 12_000L
