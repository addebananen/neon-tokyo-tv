package com.lumera.app.youtube.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtSettings
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

/** How long a card is rested on before it moves. */
private const val PREVIEW_AFTER = 1_100L
/** YouTube's own previews are a few hundred kB; anything far larger is not one. */
private const val PREVIEW_MOST = 4 * 1024 * 1024

/** Whether a card of [v] may move: YouTube sent a preview with it, and nothing it would compete with is on. */
internal fun mayPreview(preview: String?, on: Boolean, still: Boolean, filmPlays: Boolean): Boolean =
    on && !still && !filmPlays && preview != null && preview.startsWith("https://") && preview.contains("ytimg.com/")

/** Whether a card may move just now: chosen, motion not reduced, and no film playing in the corner. */
private fun mayMove(context: android.content.Context): Boolean {
    val s = YtPlayback.state.value
    val filmPlays = s.video != null && !s.music && s.problem == null && YtPlayback.playerOrNull?.playWhenReady == true
    return YtSettings.get(context).movingPreviews && !com.lumera.app.os.OsAccess.reduceMotion && !filmPlays
}

/**
 * Neon Tokyo OS: a video's card rested on plays YouTube's own few seconds of it, silently, in the
 * card's picture, as YouTube's TV app does (gap critic, 25 Dec: a wall of stills told nothing of
 * what a video is like); where it sends none, three moments of it. Never while a film plays in the corner, with motion reduced, or with it
 * turned off in the account's Playback. Drawn only: its frames never recompose the card.
 */
@Composable
internal fun BoxScope.MovingStill(v: YtVideo, focused: Boolean) {
    val url = v.raw?.videoPreviewUrl
    var none by remember(v.id, url) { mutableStateOf(url == null) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && url != null && !none) Moving(v.id, url, focused) { none = true }
    // (none sent with it, as for every card signed out: three moments of it instead; run 748)
    else if (!v.isLive && !v.isUpcoming && v.id.length == 11) Moments(v.id, focused)
}

/** How long each of a video's three moments stands. */
private const val MOMENT = 1_700L

/** The three stills YouTube takes out of every video, a quarter, a half and three quarters in, melting into each other. */
@Composable
private fun BoxScope.Moments(id: String, focused: Boolean) {
    val context = LocalContext.current
    var stills by remember(id) { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var at by remember(id) { mutableIntStateOf(-1) }
    LaunchedEffect(id, focused) {
        if (!focused) {
            // (back to its own picture as softly as they came, then let go)
            at = -1
            if (stills.isNotEmpty()) { delay(600); stills = emptyList() }
            return@LaunchedEffect
        }
        delay(PREVIEW_AFTER)
        if (!mayMove(context)) return@LaunchedEffect
        val got = moments(context.applicationContext, id)
        Log.i("NeonYouTube", if (got.size > 1) "preview: $id moves, ${got.size} moments of it" else "preview: $id has none to show")
        if (got.size < 2) return@LaunchedEffect
        stills = got
        while (true) { at = (at + 1) % got.size; com.lumera.app.youtube.delayInFront(MOMENT) }
    }
    if (stills.isEmpty()) return
    Crossfade(at, Modifier.matchParentSize(), animationSpec = tween(450), label = "moments") { i ->
        val still = stills.getOrNull(i)
        if (still != null) {
            // (each drawn slowly nearer, so a still picture is not a stop)
            val near = remember { Animatable(1.02f) }
            LaunchedEffect(Unit) { near.animateTo(1.08f, tween(MOMENT.toInt() + 450, easing = LinearEasing)) }
            Image(still, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = near.value; scaleY = near.value })
        }
    }
}

/**
 * The black bars of a still of [w] x [h] pixels, beside it and over it ([light]: how light a pixel
 * is, 0 to 255); null for one with nothing on it: a series' card stood as an empty green plate, a
 * moment of its chalkboard before anything was drawn (run 765, m-108).
 */
internal fun stillBars(w: Int, h: Int, light: (Int, Int) -> Int): Pair<Int, Int>? {
    if (w < 40 || h < 24) return null
    fun column(x: Int) = (0 until 14).all { light(x, (2 * it + 1) * h / 28) < 22 }
    fun line(y: Int) = (0 until 24).all { light((2 * it + 1) * w / 48, y) < 22 }
    var side = 0
    while (side < w / 5 && column(side) && column(w - 1 - side)) side++
    var over = 0
    while (over < h / 5 && line(over) && line(h - 1 - over)) over++
    val inner = w - 2 * side
    val tall = h - 2 * over
    val seen = (0 until 14).flatMap { y -> (0 until 24).map { x -> light(side + (2 * x + 1) * inner / 48, over + (2 * y + 1) * tall / 28).toDouble() } }
    val mean = seen.average()
    if (kotlin.math.sqrt(seen.sumOf { (it - mean) * (it - mean) } / seen.size) < 12.0) return null
    return (if (side * 50 < w) 0 else side) to (if (over * 50 < h) 0 else over)
}

/** [b] without its black bars, as its card's own picture fills the card; null when it shows nothing. */
private fun tidy(b: android.graphics.Bitmap): ImageBitmap? {
    val (side, over) = stillBars(b.width, b.height) { x, y -> lightOf(b.getPixel(x, y)) } ?: return null
    // (a pixel more than the bar, whose edge is soft)
    val x = if (side == 0) 0 else side + 2
    val y = if (over == 0) 0 else over + 2
    return (if (x == 0 && y == 0) b else android.graphics.Bitmap.createBitmap(b, x, y, b.width - 2 * x, b.height - 2 * y)).asImageBitmap()
}

/**
 * A large still without the black bars drawn into it: an old video's stood as two black posts beside
 * its picture on Home's lead card, on the end page and round a Short (looks critic round 48).
 */
internal object NoBars : coil.transform.Transformation {
    override val cacheKey = "no-bars-v1"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        val (side, over) = stillBars(input.width, input.height) { x, y -> lightOf(input.getPixel(x, y)) } ?: return input
        // (dark all the way in to the most a bar can be: a face against the night, not a bar)
        val x = if (side == 0 || side >= input.width / 5) 0 else side + 2
        val y = if (over == 0 || over >= input.height / 5) 0 else over + 2
        if (x == 0 && y == 0) return input
        return android.graphics.Bitmap.createBitmap(input, x, y, input.width - 2 * x, input.height - 2 * y)
    }
}

/** ... asked for with a picture's own request, in the OS. */
internal fun coil.request.ImageRequest.Builder.noBars() = apply { if (com.lumera.app.os.NeonOs.active) transformations(NoBars) }

private fun lightOf(p: Int) = ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10

/** Those stills, large where the video has them large (none of a video too new or taken away). */
private suspend fun moments(context: android.content.Context, id: String): List<ImageBitmap> = withContext(Dispatchers.Default) {
    val loader = coil.Coil.imageLoader(context)
    suspend fun one(name: String): android.graphics.Bitmap? = runCatching {
        val r = loader.execute(coil.request.ImageRequest.Builder(context).data("https://i.ytimg.com/vi/$id/$name.jpg").size(640, 360).precision(coil.size.Precision.INEXACT).allowHardware(false).build())
        ((r as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.takeIf { it.width > 120 }
    }.getOrNull()
    val large = one("maxres1")
    (if (large != null) listOfNotNull(large, one("maxres2"), one("maxres3")) else listOfNotNull(one("mq1"), one("mq2"), one("mq3"))).mapNotNull { tidy(it) }
}

/** Which frame of each video words can stand over, once looked for ("": none of it). */
private val frames = object : LinkedHashMap<String, String>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 300
}

/**
 * A frame out of the video [id] itself, for words to stand over ("": there is none to show). Its card's
 * picture has words of its own drawn into it, a hand high, and Home's lead card said its title twice, one
 * over the other (looks critic round 69). [large]: only one as large as its largest still.
 */
internal suspend fun frameOf(context: android.content.Context, id: String, large: Boolean = false): String {
    if (id.length != 11) return ""
    val key = if (large) "$id|large" else id
    knownFrame(key)?.let { return it }
    val found = withContext(Dispatchers.Default) {
        val loader = coil.Coil.imageLoader(context)
        var answered = false
        // (some videos' "frames" are their card's own picture: its lettering stood, faint, behind the title
        // read out over it; run 851)
        val own = runCatching { loader.execute(coil.request.ImageRequest.Builder(context).data("https://i.ytimg.com/vi/$id/mqdefault.jpg").size(320, 180).allowHardware(false).build()) }.getOrNull()
            .let { ((it as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap }?.let { b -> lightsOf(b.width, b.height) { x, y -> lightOf(b.getPixel(x, y)) } }
        // (half way in first: a video's first quarter is often its title still)
        for (name in listOf("maxres2", "maxres1", "maxres3") + if (large) emptyList() else listOf("hq2", "hq1")) {
            val url = "https://i.ytimg.com/vi/$id/$name.jpg"
            val r = runCatching { loader.execute(coil.request.ImageRequest.Builder(context).data(url).size(640, 360).precision(coil.size.Precision.INEXACT).allowHardware(false).build()) }.getOrNull()
            // (one that was never made is an answer too, a line that is down is none)
            if (r is coil.request.SuccessResult || (r as? coil.request.ErrorResult)?.throwable is coil.network.HttpException) answered = true
            val b = ((r as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.takeIf { it.width > 120 } ?: continue
            if (stillBars(b.width, b.height) { x, y -> lightOf(b.getPixel(x, y)) } == null || !litEnough(b.width, b.height) { x, y -> lightOf(b.getPixel(x, y)) }) continue
            if (own != null && samePicture(own, lightsOf(b.width, b.height) { x, y -> lightOf(b.getPixel(x, y)) })) continue
            return@withContext url
        }
        if (answered) "" else null
    } ?: return ""
    synchronized(frames) { frames[key] = found }
    if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtSmall.noteFrame(key, found)
    return found
}

/** ... known already, in this process or from the one before (kept with Home's small pictures). */
private fun knownFrame(key: String): String? = synchronized(frames) { frames[key] } ?: if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtSmall.frame(key) else null

/** Whether a picture has light enough in it to be seen at all behind words: never the black between two scenes. */
internal fun litEnough(w: Int, h: Int, light: (Int, Int) -> Int): Boolean =
    (0 until 12).sumOf { y -> (0 until 20).sumOf { x -> light((2 * x + 1) * w / 40, (2 * y + 1) * h / 24) } } / 240 >= 24

/** A picture's light, twenty across and twelve down, of its middle sixteen by nine: enough to know it again by. */
internal fun lightsOf(w: Int, h: Int, light: (Int, Int) -> Int): IntArray {
    val high = minOf(h, w * 9 / 16)
    val top = (h - high) / 2
    return IntArray(240) { i -> light((2 * (i % 20) + 1) * w / 40, (top + (2 * (i / 20) + 1) * high / 24).coerceAtMost(h - 1)) }
}

/** Whether the two are one picture in two sizes: hardly any of it further off than the packing makes it. */
internal fun samePicture(a: IntArray, b: IntArray): Boolean = a.size == b.size && a.indices.count { kotlin.math.abs(a[it] - b[it]) > 24 } < a.size / 6

/** [frameOf] for a page: null until it is known. */
@Composable
internal fun frameFor(id: String, large: Boolean = false): String? {
    val context = LocalContext.current.applicationContext
    var got by remember(id, large) { mutableStateOf(knownFrame(if (large) "$id|large" else id)) }
    LaunchedEffect(id, large) { if (got == null) got = frameOf(context, id, large) }
    return got
}

@RequiresApi(Build.VERSION_CODES.P)
@Composable
private fun BoxScope.Moving(id: String, url: String, focused: Boolean, onNone: () -> Unit) {
    val context = LocalContext.current
    var film by remember(url) { mutableStateOf<AnimatedImageDrawable?>(null) }
    LaunchedEffect(url, focused) {
        if (!focused) { film = null; return@LaunchedEffect }
        delay(PREVIEW_AFTER)
        if (!mayPreview(url, on = mayMove(context), still = false, filmPlays = false)) return@LaunchedEffect
        film = moving(url)?.also { it.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE; it.start() }
        if (film == null) onNone() else Log.i("NeonYouTube", "preview: $id moves")
    }
    val d = film ?: return
    var frame by remember(d) { mutableIntStateOf(0) }
    val shown = remember(d) { Animatable(0f) }
    LaunchedEffect(d) { shown.animateTo(1f, tween(320)) }
    DisposableEffect(d) {
        val main = Handler(Looper.getMainLooper())
        d.callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) { frame++ }
            override fun scheduleDrawable(who: Drawable, what: Runnable, at: Long) { main.postAtTime(what, who, at) }
            override fun unscheduleDrawable(who: Drawable, what: Runnable) { main.removeCallbacks(what, who) }
        }
        onDispose { d.stop(); d.callback = null; main.removeCallbacksAndMessages(null) }
    }
    Box(Modifier.matchParentSize().drawBehind {
        @Suppress("UNUSED_EXPRESSION") frame
        val w = d.intrinsicWidth.coerceAtLeast(1)
        val h = d.intrinsicHeight.coerceAtLeast(1)
        // (as the still under it: filling the card, its middle kept)
        val k = maxOf(size.width / w, size.height / h)
        val x = ((size.width - w * k) / 2f)
        val y = ((size.height - h * k) / 2f)
        d.setBounds(x.toInt(), y.toInt(), (x + w * k).toInt() + 1, (y + h * k).toInt() + 1)
        d.alpha = (shown.value * 255f).toInt().coerceIn(0, 255)
        drawIntoCanvas { c ->
            c.save()
            c.clipRect(0f, 0f, size.width, size.height)
            d.draw(c.nativeCanvas)
            c.restore()
        }
    })
}

/** The preview at [url], read whole and ready to play; null when it is a plain picture or never came. */
@RequiresApi(Build.VERSION_CODES.P)
private suspend fun moving(url: String): AnimatedImageDrawable? = withContext(Dispatchers.IO) {
    val from = SystemClock.uptimeMillis()
    runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 5_000
        c.readTimeout = 8_000
        try {
            if (c.responseCode != 200) return@runCatching null
            val bytes = c.inputStream.use { s ->
                val out = java.io.ByteArrayOutputStream(256 * 1024)
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = s.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > PREVIEW_MOST) return@runCatching null
                }
                out.toByteArray()
            }
            val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
            Log.i("NeonYouTube", "preview: ${bytes.size / 1024} kB in ${SystemClock.uptimeMillis() - from} ms")
            d as? AnimatedImageDrawable
        } finally { c.disconnect() }
    }.getOrNull()
}
