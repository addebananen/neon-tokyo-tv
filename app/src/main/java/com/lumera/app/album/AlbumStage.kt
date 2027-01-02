package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * What every view of the album is drawn with. The show runs on a thread and a surface of its own at
 * the panel's real pixels, so a picture can be shown pixel for pixel; a picture is read to exactly
 * the size it will stand in, and that size is never more than its own.
 */

/** A picture on its way to, or in, the size it will stand in. */
internal class Pic(val photo: Photo, val w: Int, val h: Int) {
    @Volatile var bitmap: Bitmap? = null
    @Volatile var failed = false
    @Volatile var gone = false
    private var inked: Pair<Bitmap, BitmapShader>? = null
    /** [bitmap] as a paint: a picture that lies askew is drawn with it, its edges as smooth as any other's. */
    fun ink(b: Bitmap): BitmapShader = inked?.takeIf { it.first === b }?.second ?: BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { inked = b to it }
    /** Ready to be shown, or never going to be: nothing waits for a picture that can't be read. */
    val settled: Boolean get() = bitmap != null || failed
}

/** Reads pictures on [lane] (a few at a time on the box, at once in the tests), begun in the order they were asked for. */
internal class AlbumLoader(private val lane: Executor, private val read: (Photo, Int, Int) -> Bitmap?) {
    // (let go of a few frames after the last time it was drawn: the frame before may still be on its way out)
    private val leaving = ArrayDeque<Pair<Long, Bitmap>>()

    fun want(photo: Photo, w: Float, h: Float): Pic {
        val pic = Pic(photo, min(w.roundToInt(), photo.w).coerceAtLeast(1), min(h.roundToInt(), photo.h).coerceAtLeast(1))
        lane.execute {
            if (pic.gone) return@execute
            val b = runCatching { read(photo, pic.w, pic.h) }.getOrNull()
            if (pic.gone) { b?.recycle(); return@execute }
            pic.bitmap = b
            if (b == null) pic.failed = true
        }
        return pic
    }

    /** A reading for whoever is on one of the readers' threads already. */
    fun now(photo: Photo, w: Int, h: Int): Bitmap? = runCatching { read(photo, w, h) }.getOrNull()

    fun drop(pic: Pic?, frame: Long) {
        if (pic == null || pic.gone) return
        pic.gone = true
        pic.bitmap?.let { leaving.add(frame to it) }
        pic.bitmap = null
    }

    fun sweep(frame: Long) {
        while (leaving.isNotEmpty() && frame - leaving.first().first > 4) leaving.removeFirst().second.recycle()
    }

    /** Something worked out beside the show (a collage), not on its frames. */
    fun <T> later(work: () -> T): Later<T> = Later<T>().also { l -> lane.execute { l.value = runCatching(work).getOrNull(); l.done = true } }

    class Later<T> {
        @Volatile var value: T? = null
        @Volatile var done = false
    }
}

/** What the show is asked to be. */
internal data class AlbumLook(
    val clock: Boolean = true,
    val dates: Boolean = true,
    /** How long a picture stays, 1 = as made; larger is slower. */
    val pace: Float = 1f,
    /** Reduce motion: everything drifts far slower, and nothing is thrown or turned. */
    val still: Boolean = false,
    /** How many pictures stand together: -1 a few large, 0 as made, 1 many small. */
    val many: Int = 0,
    /** What the gallery's frames are of. */
    val frames: AlbumFrames = AlbumFrames.Mixed,
    /** The views A Little of Each goes through. */
    val mix: AlbumMix = AlbumMix.All
)

internal class AlbumStage(
    val w: Int,
    val h: Int,
    /** Changed only between two scenes (see [AlbumShow.again]). */
    @Volatile var deck: AlbumDeck,
    val loader: AlbumLoader,
    var look: AlbumLook,
    private val medium: Typeface,
    private val regular: Typeface,
    val rnd: java.util.Random = java.util.Random(),
    /** The time and the date in the OS's own words. */
    private val clockWords: () -> Pair<String, String>,
    private val dateWords: (Long) -> String,
    private val now: () -> Long = System::currentTimeMillis,
    /** What somebody has written on a picture themselves is in this. */
    hand: Typeface? = null
) {
    /** Pixels for one pixel of a 3840 wide screen: every measure in the views is in those. */
    val s = w / 3840f
    val wf = w.toFloat()
    val hf = h.toFloat()
    var frame = 0L
    /** Where On This Day goes on the next time it comes. */
    var dayAt = 0
    /** The evening has not opened on these very days yet. */
    var opensOnDay = true

    /** The album's page stands round the show, which plays whole on a screen in it ([SCREEN]); else it has the panel to itself. */
    var paged = false
    private var page = -1f
    /** 0 = the whole panel, 1 = the screen in the page, on its way between them as the page comes and goes. */
    val inPage: Float get() = if (page <= 0f) 0f else ease(page)
    private var light = 0

    /** The show on its way into its page or out of it, and the page's light on its way to [tone]; true while either is. */
    fun breathe(dt: Float, tone: Int?): Boolean {
        val to = if (paged) 1f else 0f
        if (page < 0f) page = to
        val was = page
        page = if (to > page) (page + dt / 0.46f).coerceAtMost(to) else (page - dt / 0.46f).coerceAtLeast(to)
        if (page <= 0f) { light = 0; return was != page }
        val next = tone ?: light
        if (light == 0) { light = next; return true }
        if (light == next) return was != page
        val near = abs(Color.red(light) - Color.red(next)) + abs(Color.green(light) - Color.green(next)) + abs(Color.blue(light) - Color.blue(next)) < 9
        light = if (near) next else mix(light, next, (1f - kotlin.math.exp(-dt * 3.2f)).coerceAtLeast(0.08f))
        return true
    }

    private val full = RectF(0f, 0f, wf, hf)
    private val framed = RectF(SCREEN[0] * wf, SCREEN[1] * hf, SCREEN[2] * wf, SCREEN[3] * hf)
    private val at = RectF()
    private val bent = android.graphics.Path()
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** [play] on the screen in the album's page, a dark room round it that takes the light of what is on. */
    fun inRoom(c: Canvas, play: (Canvas) -> Unit) {
        val k = inPage
        if (k <= 0f) { play(c); return }
        lerp(full, framed, k, at)
        c.drawColor(0xFF060914.toInt())
        glow(c, framed.centerX(), framed.centerY(), wf * 0.66f, hf * 0.92f, light, 0.40f)
        glow(c, wf * 0.42f, hf * 1.04f, wf * 0.72f, hf * 0.42f, light, 0.14f)
        grain(c, full)
        shadow(c, at, 260f * s, 0f, 60f * s, 0.62f * k)
        val round = 56f * s * k
        bent.rewind()
        bent.addRoundRect(at, round, round, android.graphics.Path.Direction.CW)
        c.save()
        c.clipPath(bent)
        c.translate(at.left, at.top)
        val z = at.width() / wf
        c.scale(z, z)
        play(c)
        c.restore()
        rim.strokeWidth = 4f * s
        rim.color = Color.argb((46 * k).roundToInt(), 255, 255, 255)
        c.drawRoundRect(at, round, round, rim)
    }

    fun today(): Long = now()

    /** How far what stands still all night is moved this minute, in whole pixels: nothing burns in. */
    // (there and back again a hair at a time: from the one end straight to the other, all of a view hopped, critic 5)
    val nudgeX: Float get() = Math.round(sway(now() / 60_000L) * 3f * s).toFloat()
    val nudgeY: Float get() = Math.round(sway(now() / 60_000L / 5) * 3f * s).toFloat()
    private fun sway(t: Long): Int = (t % 24).toInt().let { if (it <= 12) it - 6 else 18 - it }

    /** The small words are gone on the page's screen, where nobody could read them. */
    val fine: Float get() = 1f - inPage

    fun hold(seconds: Float) = seconds * look.pace
    val drift: Float get() = (if (look.still) 0.3f else 1f) / look.pace.coerceAtLeast(0.5f)

    // ---- Pictures ----
    val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val askewPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val lay = android.graphics.Matrix()
    private val src = Rect()
    private val dst = RectF()

    /**
     * [pic] filling [r], what doesn't fit its shape cut evenly about what it is of. Nothing is ever
     * stretched; [pan] slides the part shown, 0..1 along the side that is cut, null for its own place.
     */
    fun picture(c: Canvas, pic: Pic, r: RectF, alpha: Float = 1f, pan: Float? = null, askew: Boolean = false) {
        // (on its way from one view to the next: its place stands empty until it is there)
        if (pic.photo == flying) return
        val b = pic.bitmap ?: return
        if (alpha <= 0.004f || b.isRecycled) return
        // (read for this very place it is drawn pixel for pixel: a rounding's thousandth would soften all of it)
        val near = max(r.width() / b.width, r.height() / b.height)
        val exact = pan == null && abs(near - 1f) < 0.004f && b.width + 0.01f >= r.width() && b.height + 0.01f >= r.height()
        val scale = if (exact) 1f else near
        val vw = r.width() / scale
        val vh = r.height() / scale
        var x = (b.width - vw) * (pan ?: ((pic.photo.fx * b.width - vw / 2) / max(1f, b.width - vw)).coerceIn(0f, 1f))
        var y = (b.height - vh) * (pan ?: ((pic.photo.fy * b.height - vh * 0.42f) / max(1f, b.height - vh)).coerceIn(0f, 1f))
        if (exact) { x = Math.round(x).toFloat(); y = Math.round(y).toFloat() }
        if (askew) {
            // (a canvas that leans cuts in steps: painted, its edges are smooth)
            val ink = pic.ink(b)
            lay.setScale(scale, scale)
            lay.postTranslate(r.left - x * scale, r.top - y * scale)
            ink.setLocalMatrix(lay)
            askewPaint.shader = ink
            askewPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
            c.drawRect(r, askewPaint)
            return
        }
        photoPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        // (moved by a matrix, not whole source pixels: a slow drift would step a pixel at a time)
        c.save()
        c.clipRect(r)
        c.translate(r.left - x * scale, r.top - y * scale)
        c.scale(scale, scale)
        c.drawBitmap(b, 0f, 0f, photoPaint)
        c.restore()
        photoPaint.alpha = 255
    }

    /** The whole of [pic] as [picture] would lay it for [r], what falls outside of it too. */
    fun whole(pic: Pic, r: RectF, pan: Float?, out: RectF) {
        val scale = max(r.width() / pic.w, r.height() / pic.h)
        val vw = r.width() / scale
        val vh = r.height() / scale
        val x = (pic.w - vw) * (pan ?: ((pic.photo.fx * pic.w - vw / 2) / max(1f, pic.w - vw)).coerceIn(0f, 1f))
        val y = (pic.h - vh) * (pan ?: ((pic.photo.fy * pic.h - vh * 0.42f) / max(1f, pic.h - vh)).coerceIn(0f, 1f))
        out.set(r.left - x * scale, r.top - y * scale, r.left + (pic.w - x) * scale, r.top + (pic.h - y) * scale)
    }

    // ---- One picture from view to view ----

    /** How a picture stands in a view: the place it is seen through, the whole of it, and how it leans. */
    class Stand { var pic: Pic? = null; val place = RectF(); val whole = RectF(); var lean = 0f; /** The dusk it stands in there. */ var dim = 0f }

    /** The picture on its way from one view to the next now; neither of them draws it. */
    var flying: Photo? = null
    private val flight = Stand()

    /** The picture that stands as [a] in one view and as [b] in the next, [k] (0..1) of the way there. */
    fun fly(c: Canvas, a: Stand, b: Stand, k: Float) {
        val from = a.pic?.takeIf { it.bitmap?.isRecycled == false }
        val to = b.pic?.takeIf { it.bitmap?.isRecycled == false }
        val best = (if (from == null) to else if (to == null || from.w > to.w) from else to) ?: return
        lerp(a.place, b.place, k, flight.place)
        lerp(a.whole, b.whole, k, flight.whole)
        c.save()
        c.rotate(lerp(a.lean, b.lean, k), flight.place.centerX(), flight.place.centerY())
        // (lifted off the one, set down in the other)
        val up = 4f * k * (1f - k)
        shadow(c, flight.place, 260f * s, 0f, 90f * s, 0.6f * up)
        // (painted, not cut: it may lean, and its edges are smooth then too)
        flown(c, best, 1f)
        // (and it lands as the reading made for that very place)
        if (to != null && to !== best && k > 0.8f) flown(c, to, (k - 0.8f) / 0.2f)
        val dim = lerp(a.dim, b.dim, k)
        if (dim > 0.004f) { dusk.color = Color.argb((dim * 255).roundToInt().coerceIn(0, 255), 3, 5, 10); c.drawRect(flight.place, dusk) }
        c.restore()
    }

    private val dusk = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun flown(c: Canvas, pic: Pic, alpha: Float) {
        val b = pic.bitmap ?: return
        lay.setScale(flight.whole.width() / b.width, flight.whole.height() / b.height)
        lay.postTranslate(flight.whole.left, flight.whole.top)
        askewPaint.shader = pic.ink(b).also { it.setLocalMatrix(lay) }
        askewPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        c.drawRect(flight.place, askewPaint)
    }

    // ---- Shadow ----
    private val shadowSide = 192
    private val shadowEdge = 64
    private val shadowBitmap: Bitmap = Bitmap.createBitmap(shadowSide, shadowSide, Bitmap.Config.ARGB_8888).also { b ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; maskFilter = BlurMaskFilter(shadowEdge * 0.46f, BlurMaskFilter.Blur.NORMAL) }
        val e = shadowEdge / 2f
        Canvas(b).drawRect(e, e, shadowSide - e, shadowSide - e, p)
    }
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** The soft shadow of something the size of [r], [spread] wide; only its rim is drawn, the middle is covered anyway. */
    fun shadow(c: Canvas, r: RectF, spread: Float, dx: Float, dy: Float, alpha: Float, over: RectF? = null) {
        if (alpha <= 0.01f) return
        // ([over]: what lies on it is seen through on its way in or out, and none of it shows there)
        if (over != null) { c.save(); c.clipOutRect(over); shadow(c, r, spread, dx, dy, alpha); c.restore(); return }
        shadowPaint.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
        val e = shadowEdge
        val n = shadowSide
        val xs = floatArrayOf(r.left - spread / 2 + dx, r.left + spread / 2 + dx, r.right - spread / 2 + dx, r.right + spread / 2 + dx)
        val ys = floatArrayOf(r.top - spread / 2 + dy, r.top + spread / 2 + dy, r.bottom - spread / 2 + dy, r.bottom + spread / 2 + dy)
        val us = intArrayOf(0, e, n - e, n)
        for (i in 0..2) for (j in 0..2) {
            if (i == 1 && j == 1) continue
            src.set(us[i], us[j], us[i + 1], us[j + 1])
            dst.set(xs[i], ys[j], xs[i + 1], ys[j + 1])
            if (dst.width() > 0 && dst.height() > 0) c.drawBitmap(shadowBitmap, src, dst, shadowPaint)
        }
    }

    // ---- Light ----
    private val glowBitmap: Bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { b ->
        val stops = FloatArray(9) { it / 8f }
        val colours = IntArray(9) { val u = 1f - stops[it]; Color.argb((255 * u * u * (3 - 2 * u)).roundToInt(), 255, 255, 255) }
        Canvas(b).drawRect(0f, 0f, 256f, 256f, Paint(Paint.DITHER_FLAG).apply { shader = RadialGradient(128f, 128f, 127f, colours, stops, Shader.TileMode.CLAMP) })
    }
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private var glowTint = 0
    private val tints = object : LinkedHashMap<Int, android.graphics.ColorFilter>(48, 0.75f, true) { override fun removeEldestEntry(eldest: Map.Entry<Int, android.graphics.ColorFilter>) = size > 40 }

    /** A pool of light of [colour], an ellipse about [cx], [cy]. */
    fun glow(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, colour: Int, alpha: Float) {
        if (alpha <= 0.004f) return
        val opaque = colour or 0xFF000000.toInt()
        if (opaque != glowTint) {
            glowTint = opaque
            glowPaint.colorFilter = tints.getOrPut(opaque) { android.graphics.PorterDuffColorFilter(opaque, android.graphics.PorterDuff.Mode.SRC_IN) }
        }
        glowPaint.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
        dst.set(cx - rx, cy - ry, cx + rx, cy + ry)
        c.drawBitmap(glowBitmap, null, dst, glowPaint)
    }

    // A fine grain over large dark fields, so their gradients never show as bands on the panel
    private val grain: BitmapShader = run {
        val g = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val r = java.util.Random(11)
        val px = IntArray(256 * 256) { val v = r.nextInt(256); Color.argb(if (v > 127) 7 else 9, if (v > 127) 255 else 0, if (v > 127) 255 else 0, if (v > 127) 255 else 0) }
        g.setPixels(px, 0, 256, 0, 0, 256, 256)
        BitmapShader(g, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    private val grainPaint = Paint().apply { shader = grain }
    private val grainMatrix = Matrix()
    fun grain(c: Canvas, r: RectF = RectF(0f, 0f, wf, hf), dx: Float = 0f, alpha: Float = 1f) {
        grainMatrix.setTranslate(dx, 0f)
        grain.setLocalMatrix(grainMatrix)
        val full = grainPaint.alpha
        if (alpha < 1f) grainPaint.alpha = (full * alpha).toInt()
        c.drawRect(r, grainPaint)
        grainPaint.alpha = full
    }

    // ---- Words ----
    val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = medium }
    val small = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = regular }
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = hand ?: medium }

    /** [words] by hand, no wider than [room], from [x] or about it ([middle]), at [y]. */
    fun hand(c: Canvas, words: String, x: Float, y: Float, room: Float, size: Float, colour: Int, alpha: Float, middle: Boolean = false, right: Boolean = false) {
        if (alpha <= 0.004f) return
        pen.textSize = size
        val wide = pen.measureText(words)
        if (wide > room) pen.textSize = size * room / wide
        pen.textAlign = if (middle) Paint.Align.CENTER else if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        pen.color = colour
        pen.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
        c.drawText(words, x, y, pen)
    }
    private var words = "" to ""
    private var wordsAt = -1L

    fun clockWords(): Pair<String, String> {
        val minute = now() / 10_000L
        if (minute != wordsAt) { wordsAt = minute; words = clockWords.invoke() }
        return words
    }

    /** When it was, or what it was kept out of; what somebody has written on it ([Photo.words]) stands by itself. */
    fun whenFor(p: Photo): String? {
        if (!look.dates) return null
        p.from?.let { return "From $it" }
        if (p.taken <= 0L) return null
        return AlbumDeck.memory(p.taken, now()) ?: dateWords(p.taken).let { if (p.shot) "Taken in $it" else it }
    }

    /** The thread of the view being drawn, and how much of its words is there (0..1). */
    var told: AlbumThread? = null
    var toldBy = 1f
    /** How much is there of what the view says of its pictures: gone before the view itself goes, so no words lie half seen over the next. */
    var saidBy = 1f
    /** Where the view just drawn had its clock; and how much of it is shown, as one view gives way to another whose clock stands elsewhere. */
    var clockAt: String? = null
    var clockBy = 1f

    /** Where in a screen the clock stands. */
    enum class Corner { TopLeft, TopRight, BottomLeft, BottomRight }

    /** The breath of night a clock in [corner] stands in. */
    fun dusk(c: Canvas, corner: Corner, alpha: Float) {
        val right = corner == Corner.TopRight || corner == Corner.BottomRight
        val top = corner == Corner.TopLeft || corner == Corner.TopRight
        glow(c, if (right) wf * 0.96f else wf * 0.04f, if (top) hf * 0.02f else hf * 0.98f, wf * 0.4f, hf * 0.42f, 0xFF02060F.toInt(), alpha)
    }

    /**
     * The time and the date in a corner, white over a breath of night or, on a calm bright sky, night
     * on the sky itself; [caption]: when the picture was taken, under the date.
     */
    fun clock(c: Canvas, corner: Corner, shown: Float, dark: Boolean = false, shade: Float = 0.5f, caption: String? = null, margin: Float = 172f * s, /** In a narrow place: the weekday over the date. */ narrow: Boolean = false, /** What somebody has written on the picture: by hand, over when it was. */ own: String? = null) {
        // (the thread the view is on, and the month beside it where the thread doesn't say when; the years since say more than either)
        val thread = told?.takeIf { look.dates && !AlbumDeck.isMemory(caption) }
        // (how much of a line there is under the date: the clock over it moves as that comes and goes, never in one step)
        val said = if (caption != null) 1f else if (thread != null) toldBy else 0f
        val alpha = shown * clockBy
        clockAt = corner.name
        if (alpha <= 0.01f || (!look.clock && said <= 0f && own == null)) return
        val (time, date) = clockWords()
        val right = corner == Corner.TopRight || corner == Corner.BottomRight
        val top = corner == Corner.TopLeft || corner == Corner.TopRight
        // (a few pixels further each minute, so nothing stands on the panel all night)
        if (!dark && shade > 0f) dusk(c, corner, shade * alpha)
        val colour = if (dark) 0xFF0C1626.toInt() else Color.WHITE
        ink.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        small.textAlign = ink.textAlign
        ink.color = colour
        small.color = colour
        val x = (if (right) wf - margin else margin) + nudgeX
        val day = if (narrow && look.clock) date.indexOf(' ') else -1
        val lines = (if (look.clock) 1f else 0f) + said + (if (day > 0) 0.82f else 0f) + (if (own != null) 1.3f else 0f)
        var y = if (top) margin + (if (look.clock) 118f * s else 30f * s) else hf - margin + 8f * s - (lines - 1f) * 68f * s
        y += nudgeY
        if (look.clock) {
            ink.textSize = 164f * s
            ink.alpha = (alpha * 255).roundToInt()
            val timeY = if (top) y else y - 62f * s
            c.drawText(time, x + (if (right) 0f else -8f * s), timeY, ink)
            y = timeY + 74f * s
            small.textSize = 46f * s
            small.alpha = (alpha * 225 * fine).roundToInt()
            if (day > 0) { c.drawText(date, 0, day, x, y, small); y += 56f * s; c.drawText(date, day + 1, date.length, x, y, small) } else c.drawText(date, x, y, small)
            y += 68f * s
        }
        if (own != null) {
            hand(c, own, x, y + 16f * s, 800f * s, 84f * s, colour, 0.96f * alpha * fine * saidBy, right = right)
            y += 88f * s
        }
        if (thread != null) {
            val a = alpha * fine * saidBy
            ink.textSize = 52f * s
            ink.alpha = (a * toldBy * 245).roundToInt()
            val name = ink.measureText(thread.title)
            // (the month beside it; where the thread says when it was, only of one that isn't of it)
            val beside = caption?.removePrefix("Taken in ")
            small.textSize = 46f * s
            small.alpha = (a * 200 * (if (thread.dated) 1f - toldBy else 1f)).roundToInt()
            // (alone where the thread has run out: it moves in to where that stood)
            val gap = if (thread.dated) 0f else (name + 30f * s) * toldBy
            if (right) {
                val wide = if (beside != null && !thread.dated) small.measureText(beside) + 30f * s else 0f
                c.drawText(thread.title, x - wide, y + 4f * s, ink)
                if (beside != null) c.drawText(beside, x, y + 4f * s, small)
            } else {
                c.drawText(thread.title, x, y + 4f * s, ink)
                if (beside != null) c.drawText(beside, x + gap, y + 4f * s, small)
            }
        } else if (caption != null) {
            // (the years since, on the very days: the line worth reading aloud)
            val told = if (AlbumDeck.isMemory(caption)) ink else small
            told.textSize = (if (told === ink) 54f else 46f) * s
            told.alpha = (alpha * fine * saidBy * (if (told === ink) 245 else 215)).roundToInt()
            c.drawText(caption, x, y + (if (told === ink) 6f * s else 0f), told)
        }
    }

    /** [photo] on the screen: all of it would lie at [whole], and it is seen through [part]. */
    class Seen(val photo: Photo, val whole: RectF, val part: RectF)
    /** Where a clock troubles what is on the screen least, and how much even so; [dark]: a bright calm place, for dark figures. */
    class Quiet(val corner: Corner, val dark: Boolean, val cost: Float)

    fun quietCorner(seen: List<Seen>, before: List<Seen>? = null, inset: RectF? = null): Pair<Corner, Boolean> = quietest(seen, before, inset).let { it.corner to it.dark }

    /**
     * The corner where the clock and its words lie over the least there is to see: all the place they take, in the pictures
     * as they lie ([seen], and [before] where they come from there), not only the corner itself. They were written over the
     * cakes on a table and a dog's nose, with the sky free above (critic 8). [inset]: how far in from each edge of the
     * screen the picture begins, and the clock with it.
     */
    fun quietest(seen: List<Seen>, before: List<Seen>? = null, inset: RectF? = null): Quiet {
        val inX = inset?.left ?: 0f
        val inY = inset?.top ?: 0f
        val n = Photo.EYES
        var best = Quiet(Corner.BottomLeft, false, Float.MAX_VALUE)
        for ((turn, i) in intArrayOf(2, 0, 1, 3).withIndex()) {
            val left = i % 2 == 0
            val top = i < 2
            val x0 = if (left) inX else wf - inX - 980f * s
            val x1 = if (left) inX + 980f * s else wf - inX
            val y0 = if (top) inY else hf - inY - 500f * s
            val y1 = if (top) inY + 480f * s else hf - inY
            var see = 0f
            var head = false
            for (at in listOfNotNull(seen, before)) for (p in at) {
                if (p.part.right < x0 || p.part.left > x1 || p.part.bottom < y0 || p.part.top > y1) continue
                val cell = p.whole.width() * p.whole.height() / (n * n)
                p.photo.busy?.let { busy ->
                    for (k in busy.indices) {
                        val x = p.whole.left + (k % n + 0.5f) / n * p.whole.width()
                        val y = p.whole.top + (k / n + 0.5f) / n * p.whole.height()
                        // (as much as is there, of what there would be if all of it were the same)
                        if (x in x0..x1 && y in y0..y1 && p.part.contains(x, y)) see += min(busy[k] * n * n, 4f) * cell / ((x1 - x0) * (y1 - y0)) * (if (before == null) 1f else 0.5f)
                    }
                }
                // (never over anybody's face, nor their hair)
                p.photo.heads?.let { f ->
                    for (k in 0 until f.size / 3) {
                        val d = f[k * 3 + 2] * p.whole.width()
                        val x = p.whole.left + f[k * 3] * p.whole.width()
                        val y = p.whole.top + f[k * 3 + 1] * p.whole.height()
                        if (p.part.contains(x, y) && x + 1.3f * d > x0 && x - 1.3f * d < x1 && y + 1.7f * d > y0 && y - 2.1f * d < y1) head = true
                    }
                }
            }
            // (and how even the very corner is, where it is the picture's own)
            val own = seen.firstOrNull { (if (left) it.part.left <= inX + 1f else it.part.right >= wf - inX - 1f) && (if (top) it.part.top <= inY + 1f else it.part.bottom >= hf - inY - 1f) }
            val near = own != null && kotlin.math.abs(if (left) own.whole.left else own.whole.right - wf) < wf * 0.15f && kotlin.math.abs(if (top) own.whole.top else own.whole.bottom - hf) < hf * 0.15f
            val rough = if (near) own!!.photo.corners[i] else 0.5f
            val cost = rough + 0.35f * see + 0.025f * turn + (if (head) 2f else 0f)
            if (cost < best.cost) best = Quiet(Corner.entries[i], near && own!!.photo.corners[i + 4] > 0.74f && rough < 0.2f && see < 0.5f, cost)
        }
        return best
    }

    // ---- A backdrop of a picture's own light ----
    private val veil = Paint(Paint.DITHER_FLAG)
    private var veilKey = 0
    /** The whole screen in [tone], darker towards the foot. */
    fun night(c: Canvas, tone: Int, top: Float = 0.34f, foot: Float = 0.10f, alpha: Float = 1f) {
        val key = tone * 31 + (top * 1000).toInt() * 7 + (foot * 1000).toInt()
        if (key != veilKey) {
            veilKey = key
            veil.shader = LinearGradient(0f, 0f, 0f, hf, shade(tone, top), shade(tone, foot), Shader.TileMode.CLAMP)
        }
        veil.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        c.drawRect(0f, 0f, wf, hf, veil)
        veil.alpha = 255
        grain(c, alpha = alpha)
    }

    companion object {
        private val SPELT = listOf("", "A year", "Two years", "Three years", "Four years", "Five years", "Six years", "Seven years", "Eight years", "Nine years", "Ten years", "Eleven years", "Twelve years")
        /** So many years, as one says it. */
        fun spelt(years: Int): String = SPELT.getOrNull(years) ?: "$years years"

        /** The screen in the album's page: left, top, right, bottom of the panel. The page's words stand to its left, its shelf under it. */
        val SCREEN = floatArrayOf(384f / 960f, 28f / 540f, 904f / 960f, 320.5f / 540f)

        fun shade(colour: Int, k: Float): Int = Color.rgb((Color.red(colour) * k).roundToInt().coerceIn(0, 255), (Color.green(colour) * k).roundToInt().coerceIn(0, 255), (Color.blue(colour) * k).roundToInt().coerceIn(0, 255))

        fun mix(a: Int, b: Int, k: Float): Int = Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * k).roundToInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).roundToInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).roundToInt()
        )

        /** Out of rest and into rest, with no corner anywhere. */
        fun ease(u: Float): Float { val t = u.coerceIn(0f, 1f); return t * t * t * (t * (t * 6 - 15) + 10) }

        /** Quick away, long to settle. */
        fun land(u: Float): Float { val t = 1f - u.coerceIn(0f, 1f); return 1f - t * t * t * t }

        fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
        fun lerp(a: RectF, b: RectF, k: Float, out: RectF = RectF()) = out.apply { set(lerp(a.left, b.left, k), lerp(a.top, b.top, k), lerp(a.right, b.right, k), lerp(a.bottom, b.bottom, k)) }
        /** On whole pixels, where a picture is itself. */
        fun rect(r: FloatArray) = RectF(Math.round(r[0]).toFloat(), Math.round(r[1]).toFloat(), Math.round(r[2]).toFloat(), Math.round(r[3]).toFloat())
    }
}

/** One way to show the album. Times are seconds on the show's own clock. */
internal abstract class AlbumScene(protected val stage: AlbumStage) {
    protected val s get() = stage.s
    protected val w get() = stage.wf
    protected val h get() = stage.hf

    /** The world moved on to [now], [dt] after the last time. */
    abstract fun step(now: Double, dt: Float)
    abstract fun draw(c: Canvas, now: Double)

    /** Whether there is enough here to raise the curtain on. */
    abstract val ready: Boolean

    /** The remote's arrows: on (1) or back (-1). */
    abstract fun turn(by: Int, now: Double)

    /** The picture that leads now, for what is done with "this one". */
    open val leading: Photo? get() = null

    /** Whether anything on the screen is in motion now; a still picture isn't drawn over and over. */
    open val moving: Boolean get() = true

    /** The picture this view is to have among its first, handed over from the one before; null once it is dealt. */
    var lead: Photo? = null
    /** The picture that is about to go on to the next view: it stays where it is until then. */
    var keep: Photo? = null
    /** The only pictures this view has a place for, or null: any of the album's. */
    open fun holds(): List<Photo>? = null
    /** Whether [p] is on the screen here, and how it stands ([out]). */
    open fun stands(p: Photo, now: Double, out: AlbumStage.Stand): Boolean = false

    /** What the pictures here have in common, in the mix: shown before any others, and told for as long as it is true of all there is on the screen. */
    var thread: AlbumThread? = null
    private val dealt = HashSet<String>()
    private var told = -1f
    /** Every picture on the screen now. */
    open fun shown(each: (Photo) -> Unit) {}

    /** The words of [thread] on their way in or out; true while they are. */
    fun tell(dt: Float): Boolean {
        val t = thread ?: return false
        var all = true
        shown { if (it !in t) all = false }
        val was = told
        told = if (told < 0f) (if (all) 1f else 0f) else if (all) (told + dt / 1.2f).coerceAtMost(1f) else (told - dt / 1.2f).coerceAtLeast(0f)
        return was != told
    }

    /** Drawn with its thread told under the clock. */
    fun show(c: Canvas, now: Double) {
        stage.told = thread
        stage.toldBy = AlbumStage.ease(told)
        draw(c, now)
        clockAt = stage.clockAt
        stage.told = null
    }

    /** Where its clock stood as it was drawn last. */
    var clockAt: String? = null
        private set

    /** The next view comes in a moment: what is on its way here gets there, and nothing new begins. */
    var closing = false
    /** Nothing here is half way to anywhere. */
    open val calm: Boolean get() = true
    /** Whether it may go on to its next picture by itself. */
    protected val goes get() = keep == null && !closing

    /** The next [n] of the album for this view, those of its thread first; with fewer than [least] of them left, others too. */
    protected fun ahead(n: Int, least: Int = 1): List<Photo> = stage.deck.ahead(n, thread, dealt, least)
    protected fun nextUp(n: Int, least: Int = 1): List<Photo> = lead?.let { l -> listOf(l) + ahead(n, least).filter { it != l } } ?: ahead(n, least)
    protected fun take(p: Photo) { if (p == lead) lead = null; dealt.add(p.id); stage.deck.take(p) }
    protected fun AlbumStage.Stand.set(pic: Pic, r: RectF, pan: Float? = null, lean: Float = 0f, dim: Float = 0f): Boolean {
        if (pic.bitmap == null) return false
        this.pic = pic
        place.set(r)
        stage.whole(pic, r, pan, whole)
        this.lean = lean
        this.dim = dim
        return true
    }

    /** Every picture let go. */
    abstract fun leave()

    protected fun want(p: Photo, w: Float, h: Float) = stage.loader.want(p, w, h)
    protected fun drop(p: Pic?) { if (p != null && !p.gone) { stage.loader.drop(p, stage.frame); stage.deck.leave(p.photo) } }
}
