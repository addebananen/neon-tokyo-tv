package com.lumera.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation
import kotlin.math.sqrt

/**
 * A title's logo, cropped to its lettering so it lines up with the text under it however much
 * empty margin the image came with. Logos drawn for light backgrounds (black or navy lettering)
 * disappear on the night backdrop, so those are lit in the text colour instead. [fallback] shows
 * when the logo can't be loaded.
 */
/**
 * The request a title logo is drawn from. Neon Tokyo OS gives it a fixed size, so the hero can
 * load it ahead (the same request, the same memory cache entry) and show it with its picture.
 */
fun logoRequest(context: Context, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .transformations(LogoTransformation)
        .apply { if (com.lumera.app.os.NeonOs.active) size(1000, 360).precision(coil.size.Precision.INEXACT) }
        .build()

/**
 * Neon Tokyo OS: a logo sized by how it looks, not by its box: about [area] dp² of it (more for
 * thin lettering, less for a heavy slab), within [maxWidth] × [maxHeight]. A wide hairline, a
 * heavy slab and a three-line stack then stand as large as each other (critic film round 22:
 * PROXIES a 100 px slab, Dune a 75 px hairline, Pride and Prejudice a stack to the screen's top).
 */
class LogoFit(val maxWidth: androidx.compose.ui.unit.Dp, val maxHeight: androidx.compose.ui.unit.Dp, val area: Float)

/**
 * Neon Tokyo OS: a title's hero logo, about 300 × 64 dp to the eye, within 380 × 80 dp, on Home
 * and on its own page alike (critic film round 34: OK on Home's 495 px Dune logo opened a page
 * with it at 331 px, a shrink where the page should grow).
 */
val OsHeroLogoFit = LogoFit(androidx.compose.ui.unit.Dp(380f), androidx.compose.ui.unit.Dp(80f), 19_200f)

private fun logoFitSize(drawable: android.graphics.drawable.Drawable, fit: LogoFit): androidx.compose.ui.unit.DpSize? {
    val w = drawable.intrinsicWidth
    val h = drawable.intrinsicHeight
    if (w <= 0 || h <= 0) return null
    val aspect = w.toFloat() / h
    val ink = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.let { logoInkShare(it) } ?: 0.35f
    val weight = sqrt(0.35f / ink.coerceAtLeast(0.05f)).coerceIn(0.75f, 1.6f)
    var hh = sqrt(fit.area * weight / aspect)
    var ww = hh * aspect
    if (ww > fit.maxWidth.value) { ww = fit.maxWidth.value; hh = ww / aspect }
    if (hh > fit.maxHeight.value) { hh = fit.maxHeight.value; ww = hh * aspect }
    return androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(ww), androidx.compose.ui.unit.Dp(hh))
}

/** The share of a cropped logo its lettering covers (a hairline ~0.15, a slab ~0.5), or null. */
private fun logoInkShare(bitmap: Bitmap): Float? {
    if (bitmap.config == Bitmap.Config.HARDWARE || bitmap.isRecycled) return null
    val sx = (bitmap.width / 64).coerceAtLeast(1)
    val sy = (bitmap.height / 32).coerceAtLeast(1)
    var all = 0
    var ink = 0
    for (y in 0 until bitmap.height step sy) for (x in 0 until bitmap.width step sx) {
        all++
        if ((bitmap.getPixel(x, y) ushr 24) > 96) ink++
    }
    return if (all == 0) null else ink.toFloat() / all
}

@Composable
fun TitleLogo(
    url: String,
    name: String,
    modifier: Modifier = Modifier,
    /** Neon Tokyo OS: size it by its look (see [LogoFit]) instead of filling [modifier]'s box. */
    fit: LogoFit? = null,
    /** Neon Tokyo OS: the name stands in at once, not after a moment (a page with nothing else on it yet). */
    named: Boolean = false,
    fallback: @Composable () -> Unit
) {
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) {
        fallback()
        return
    }
    val context = LocalContext.current
    // The logo arrives cropped and lit, so it never shows first as it was and then changes
    val request = remember(url) { logoRequest(context, url) }
    if (com.lumera.app.os.NeonOs.active) {
        // Neon Tokyo OS: a logo slow to come leaves no hole where the title goes: after a moment
        // the name stands in, and the logo fades in over it once it is here (round 19: a hero with
        // its words and no title above them)
        var loaded by remember(url) { mutableStateOf(false) }
        var fitted by remember(url) { mutableStateOf<androidx.compose.ui.unit.DpSize?>(null) }
        var slow by remember(url) { mutableStateOf(named) }
        androidx.compose.runtime.LaunchedEffect(url) { kotlinx.coroutines.delay(260); if (!loaded) slow = true }
        val shown by androidx.compose.animation.core.animateFloatAsState(if (loaded) 1f else 0f, androidx.compose.animation.core.tween(280), label = "logoIn")
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.BottomStart) {
            if (slow && shown < 1f) androidx.compose.foundation.layout.Box(Modifier.graphicsLayer { alpha = 1f - shown }) { fallback() }
            AsyncImage(
                model = request,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                onSuccess = { ok ->
                    if (fit != null) fitted = runCatching { logoFitSize(ok.result.drawable, fit) }.getOrNull()
                    loaded = true
                },
                onError = { failed = true },
                modifier = (fitted?.let { Modifier.size(it) } ?: modifier).graphicsLayer {
                    // (sized by its look, it shows only once it has its size)
                    alpha = if (fit != null && fitted == null && !loaded) 0f else if (slow) shown else 1f
                }
            )
        }
        return
    }
    AsyncImage(
        model = request,
        contentDescription = name,
        contentScale = ContentScale.Fit,
        alignment = Alignment.BottomStart,
        onError = { failed = true },
        modifier = modifier
    )
}

/** Crops a logo to its visible pixels, and lights it in the text colour when its lettering is dark. */
internal object LogoTransformation : Transformation {
    private val lit = NeonPalette.Text.toArgb()

    // (Neon Tokyo OS judges dim, colourless logos dark too: its own key so the two never share)
    override val cacheKey: String get() = if (com.lumera.app.os.NeonOs.active) "neon-logo-os-5" else "neon-logo-1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        val box = visibleBounds(pixels, width, height) ?: return input
        val sampled = sample(pixels, width, box)
        val os = com.lumera.app.os.NeonOs.active
        // Neon Tokyo OS: lettering drawn half clear and without colour of its own is lit and made
        // whole whatever its shade, as the backdrop behind it is never the night it was judged on
        // (round 39: The Odyssey still half clear in the film home's hero over a teal sky)
        val halfClear = os && halfClearLettering(sampled) && colourless(sampled)
        val dark = isDarkLogo(sampled, os = os) || halfClear
        if (os) android.util.Log.i("TitleLogo", "${width}x$height: dark $dark, half clear $halfClear, gain ${"%.2f".format(logoAlphaGain(sampled))}")
        if (!dark && box.width == width && box.height == height) return input
        val output = Bitmap.createBitmap(box.width, box.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val gain = if (dark && os) logoAlphaGain(sampled) else 1f
        if (dark && gain > 1f) {
            // (lit, and its half-clear lettering made nearly whole: Neon Tokyo OS)
            val r = (lit shr 16 and 0xFF).toFloat()
            val g = (lit shr 8 and 0xFF).toFloat()
            val b = (lit and 0xFF).toFloat()
            paint.colorFilter = android.graphics.ColorMatrixColorFilter(
                android.graphics.ColorMatrix(
                    floatArrayOf(
                        0f, 0f, 0f, 0f, r,
                        0f, 0f, 0f, 0f, g,
                        0f, 0f, 0f, 0f, b,
                        0f, 0f, 0f, gain, 0f
                    )
                )
            )
        } else if (dark) paint.colorFilter = PorterDuffColorFilter(lit, PorterDuff.Mode.SRC_IN)
        Canvas(output).drawBitmap(input, -box.left.toFloat(), -box.top.toFloat(), paint)
        return output
    }

    /** About 4000 pixels spread evenly over [box], plenty to judge the colours by. */
    private fun sample(pixels: IntArray, width: Int, box: PixelBounds): IntArray {
        val step = sqrt(box.width * box.height / 4096.0).toInt().coerceAtLeast(1)
        val out = IntArray(((box.width + step - 1) / step) * ((box.height + step - 1) / step))
        var i = 0
        for (y in box.top until box.bottom step step) {
            for (x in box.left until box.right step step) out[i++] = pixels[y * width + x]
        }
        return if (i == out.size) out else out.copyOf(i)
    }
}

/** A box of pixels, [right] and [bottom] exclusive. */
internal data class PixelBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

/** The smallest box holding every pixel that is more than faintly visible, or null if none is. */
internal fun visibleBounds(argb: IntArray, width: Int, height: Int, minAlpha: Int = 16): PixelBounds? {
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (y in 0 until height) {
        val row = y * width
        for (x in 0 until width) {
            if ((argb[row + x] ushr 24) < minAlpha) continue
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            bottom = y
        }
    }
    return if (right < 0) null else PixelBounds(left, top, right + 1, bottom + 1)
}

/**
 * Dark when the visible pixels are dark on average and even the bright ones stay dim. With [os]
 * (Neon Tokyo OS) a dim logo without colour of its own counts too: slate or grey lettering stands
 * at about 1.3:1 on the deep blue (round 37: The Odyssey), while a coloured one keeps its colour.
 */
internal fun isDarkLogo(argb: IntArray, os: Boolean = false): Boolean {
    val luminance = FloatArray(argb.size)
    var chroma = 0f
    var count = 0
    for (pixel in argb) {
        if ((pixel ushr 24) < 128) continue
        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        chroma += (maxOf(r, g, b) - minOf(r, g, b)) / 255f
        luminance[count++] = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
    }
    // Too little to judge, or a solid block (a logo on its own background) a tint would flatten
    if (count < 24 || count > argb.size * 0.95f) return os && seenDim(argb)
    val values = luminance.copyOf(count).also { it.sort() }
    val mean = values.average()
    val bright = values[(count * 0.9f).toInt().coerceAtMost(count - 1)]
    if (mean < 0.3 && bright < 0.5f) return true
    if (os && mean < 0.42 && bright < 0.62f && chroma / count < 0.18f) return true
    // (and a muted one, steel blue or slate with a little colour: round 40 still saw The Odyssey
    // at about 1.5:1 in the hero, its blue-grey judged a colour of its own)
    if (os && bright < 0.62f && chroma / count < 0.32f) return true
    return os && seenDim(argb)
}

/** The night the hero's logo stands on, as a luminance (about #0B1A30). */
private const val NIGHT_LUMA = 0.06f

/**
 * Neon Tokyo OS: the logo as it is seen over the night, each pixel at its own opacity: lettering
 * drawn half clear (a light grey at 40 %) reads as dim slate there although its colour is light
 * (round 38: The Odyssey still stood at about 1.6:1 in the film home's hero). Dim and without
 * colour of its own, it is lit.
 */
private fun seenDim(argb: IntArray): Boolean {
    val seen = FloatArray(argb.size)
    var n = 0
    var chroma = 0f
    var cover = 0f
    for (pixel in argb) {
        val a = (pixel ushr 24) / 255f
        if (a < 16f / 255f) continue
        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        val l = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
        seen[n++] = a * l + (1f - a) * NIGHT_LUMA
        chroma += a * (maxOf(r, g, b) - minOf(r, g, b)) / 255f
        cover += a
    }
    if (n < 24 || n > argb.size * 0.95f || cover <= 0f) return false
    val values = seen.copyOf(n).also { it.sort() }
    val mean = values.average()
    val bright = values[(n * 0.9f).toInt().coerceAtMost(n - 1)]
    return bright < 0.62f && chroma / cover < (if (mean < 0.42) 0.32f else 0.2f)
}

/**
 * Lettering drawn half clear: even its most solid pixels (the 90th of a hundred) are under 80 %
 * opaque. A solid logo's soft edges alone never count, its body being whole.
 */
internal fun halfClearLettering(argb: IntArray): Boolean {
    val alphas = FloatArray(argb.size)
    var n = 0
    for (pixel in argb) {
        val a = (pixel ushr 24) / 255f
        if (a >= 16f / 255f) alphas[n++] = a
    }
    if (n < 24) return false
    val sorted = alphas.copyOf(n).also { it.sort() }
    return sorted[(n * 0.9f).toInt().coerceAtMost(n - 1)] < 0.8f
}

/** No colour of its own to speak of: its pixels' chroma, by their opacity, under a fifth. */
internal fun colourless(argb: IntArray): Boolean {
    var chroma = 0f
    var cover = 0f
    for (pixel in argb) {
        val a = (pixel ushr 24) / 255f
        if (a < 16f / 255f) continue
        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        chroma += a * (maxOf(r, g, b) - minOf(r, g, b)) / 255f
        cover += a
    }
    return cover > 0f && chroma / cover < 0.2f
}

/**
 * How much a lit logo's opacity is raised: lettering drawn half clear is brought up to nearly
 * whole, so the light it is lit in reads as the other titles' words do (1 for a solid logo).
 */
internal fun logoAlphaGain(argb: IntArray): Float {
    var n = 0
    var cover = 0f
    for (pixel in argb) {
        val a = (pixel ushr 24) / 255f
        if (a < 16f / 255f) continue
        n++
        cover += a
    }
    if (n == 0) return 1f
    val mean = cover / n
    return if (mean >= 0.85f) 1f else (0.95f / mean).coerceIn(1f, 3f)
}

/**
 * Image request for a hero backdrop. Without a real backdrop the poster stands in: it is
 * decoded tiny, so scaled up it becomes a soft wash of its colours instead of a crop through
 * its title text. [Backdrop.wash] tells the caller to dim it a little.
 */
fun backdropRequest(context: Context, background: String?, poster: String?): Backdrop? {
    val url = background ?: poster ?: return null
    val wash = background == null
    val request = ImageRequest.Builder(context)
        .data(url)
        .crossfade(false)
        // Its own memory cache key: the sharp poster a card already holds would otherwise be
        // handed back for the tiny decode
        // A backdrop at most as big as the screen, never blown up to it: TMDB's are 1280 wide, and
        // made exactly 1920 x 1080 each was 8 MB instead of 3.7 MB in memory and on its way to the
        // graphics chip, which scales it up just as well as it is drawn
        // (Neon Tokyo OS: its colours alone: 36 points across a screen were blocks, and a face among
        // them a broken one, whole-OS critic round 68)
        .apply { if (wash) size(36, 54).memoryCacheKey("$url#wash").apply { if (com.lumera.app.os.NeonOs.active) transformations(ColoursAlone).allowHardware(false) } else size(1920, 1080).precision(coil.size.Precision.INEXACT) }
        .build()
    return Backdrop(request, wash)
}

class Backdrop(val request: ImageRequest, val wash: Boolean)

/** A picture's colours where they are in it, and nothing of what it shows: down to 5 x 7, and softly up again. */
internal object ColoursAlone : coil.transform.Transformation {
    override val cacheKey = "colours-alone"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        fun android.graphics.Bitmap.to(w: Int, h: Int) = android.graphics.Bitmap.createScaledBitmap(this, w, h, true)
        // (by halves: one step from 36 to 5 reads only some of the points)
        var b = input.to(18, 27).to(9, 14).to(5, 7)
        for ((w, h) in STEPS) b = b.to(w, h)
        return b
    }
    // (each step no more than twice the one before: the scaling's own straight lines round off)
    private val STEPS = listOf(8 to 11, 13 to 18, 22 to 31, 40 to 56, 76 to 106, 148 to 206, 290 to 404)
}


/**
 * Neon Tokyo OS: the artwork the hero showed for each title, so its details page opens on the
 * same picture at once instead of a dark page while the details load.
 */
object DetailsHint {
    private val art = java.util.concurrent.ConcurrentHashMap<String, Pair<String?, String?>>()
    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun put(key: String, background: String?, poster: String?, name: String? = null) {
        if (!name.isNullOrBlank()) { if (names.size > 64) names.clear(); names[key] = name }
        if (background == null && poster == null) return
        if (art.size > 64) art.clear()
        art[key] = background to poster
    }
    fun get(key: String): Pair<String?, String?>? = art[key]
    private val cards = java.util.concurrent.ConcurrentHashMap<String, com.lumera.app.data.model.stremio.MetaItem>()
    /**
     * Neon Tokyo OS: what the pressed card knew of its title (name, logo, story, facts), so the page
     * stands with its words and its Play from its first frame. [better] says it over what is there
     * (the hero's, with TMDB's words laid over it); a bare card never takes that one's place.
     */
    fun card(key: String, item: com.lumera.app.data.model.stremio.MetaItem, better: Boolean = false) {
        if (item.name.isBlank()) return
        if (cards.size > 64) cards.clear()
        if (better) cards[key] = item else cards.putIfAbsent(key, item)
    }
    fun card(key: String): com.lumera.app.data.model.stremio.MetaItem? = cards[key]
    /** Neon Tokyo OS: the title's name, when what opened the page knew it (a page opened from outside). */
    fun name(key: String): String? = names[key]
    /** Neon Tokyo OS: Play pressed on a title's page while nobody was signed in yet to play it ([OsPageOnItsWay]). */
    @Volatile var playAsked: String? = null
    fun takePlayAsked(key: String): Boolean = (playAsked == key).also { if (it) playAsked = null }
}
