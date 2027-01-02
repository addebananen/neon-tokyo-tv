package com.lumera.app.youtube.ui

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil.compose.AsyncImage
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.lumera.app.os.NeonOs
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * Neon Tokyo OS: the card picked grows into the video's screen. Its picture lifts off the page and
 * fills the screen in [GROW_MS], and the player waits behind it with the very same picture, so a
 * video begins with itself and never with a black screen or a panel of buttons (gap critic, 25 Dec).
 */
internal object YtFlight {
    /** The card's picture [url] ([key]: where it lies in memory), growing from [from] on the screen. */
    class Flight(val id: String, val url: String?, val key: MemoryCache.Key?, val from: Rect, val corner: Dp, val upright: Boolean)

    /** The picture on its way now; null when none flies. */
    var flight by mutableStateOf<Flight?>(null)
        private set

    /** How far it has come, 0 to 1: the page under it dims with it and the player's words come in as it lands. */
    val at = androidx.compose.runtime.mutableFloatStateOf(1f)

    /** The last one flown: its picture is in memory, so the waiting player shows it at once. */
    var last: Flight? = null
        private set

    /** CI hook: the picture stops this far on its way (1: all the way), so it can be pictured. */
    @Volatile var holdAt = 1f

    /** The card in focus grows into [video]'s screen, when it is that video's card and its picture is on the screen. */
    fun launch(video: YtVideo) {
        // (with Reduce motion the video opens in place)
        if (!NeonOs.active || com.lumera.app.os.OsAccess.still) return
        val spot = YtFocusSpot
        val rect = spot.picture ?: return
        if (spot.pictureId != video.id || rect.width < 40f || rect.height < 40f) return
        val ratio = rect.width / rect.height
        val upright = abs(ratio - 9f / 16f) < 0.04f
        // (a square sleeve, a round face or a card half off the screen has no way into a wide screen)
        if (!upright && abs(ratio - 16f / 9f) > 0.09f) return
        // (a Short on a wide card, or a video on a tall one, would land in the other's shape)
        if (video.isShorts != upright) return
        // (as large as the focus drew it)
        val lift = spot.pictureLift
        val from = Rect(rect.center.x - rect.width * lift / 2f, rect.center.y - rect.height * lift / 2f, rect.center.x + rect.width * lift / 2f, rect.center.y + rect.height * lift / 2f)
        val f = Flight(video.id, spot.pictureUrl, spot.pictureKey(), from, spot.pictureCorner, upright)
        last = f
        at.floatValue = 0f
        flight = f
        Log.i("NeonYouTube", "opening: ${video.id} grows from its card, ${from.width.toInt()}x${from.height.toInt()} at ${from.left.toInt()},${from.top.toInt()}")
    }

    fun land(f: Flight) { if (flight === f) { flight = null; at.floatValue = 1f } }
}

// (the house's own opening, 240 ms, a little more for a picture crossing the whole screen; answers critic round 74)
private const val GROW_MS = 260

/** The red thread: how thick, how wide under a card and how far under its picture, and how high over the screen's foot it lands. */
// (2 dp and 26 dp wide it was not seen across a room; whole-OS critic round 62)
internal val THREAD = 3.dp
private val THREAD_SHORT = 44.dp
// (clear of the name under the card: at 9 dp it lay on its letters)
private val THREAD_UNDER = 5.dp
internal val THREAD_FOOT = 46.dp
/** How strong it stands along the foot while the video waits. */
// (a full red line read as a video seen to its end: dim, the light that runs in it says it waits; whole-OS critic round 63)
private const val THREAD_REST = 0.26f

/** Neon Tokyo OS: the short red line under a video's card in focus, drawn out from its middle as the focus comes: YouTube's one mark in a calm page. */
internal fun Modifier.ytThread(/** the colour one gave its channel ([com.lumera.app.youtube.YtMine.tintOf]) */ ink: Color = LitRed, lit: () -> Float): Modifier = if (!NeonOs.active) this else drawBehind {
    val a = lit().coerceIn(0f, 1f)
    if (a < 0.02f) return@drawBehind
    val h = THREAD.toPx()
    val w = THREAD_SHORT.toPx() * a
    drawRoundRect(ink, Offset((size.width - w) / 2f, size.height + THREAD_UNDER.toPx()), Size(w, h), CornerRadius(h / 2f), alpha = a)
}

/** The picture on its way, over the page it leaves and the player it becomes. */
@Composable
internal fun YtFlightLayer() {
    val f = YtFlight.flight ?: return
    val p = remember(f) { Animatable(0f) }
    LaunchedEffect(f) {
        val stop = YtFlight.holdAt
        if (stop < 1f) {
            p.animateTo(stop, tween((GROW_MS * stop).toInt().coerceAtLeast(1), easing = LinearEasing)) { YtFlight.at.floatValue = value }
            Log.i("NeonYouTube", "opening: held at $stop")
            // (a hook left on never holds a video back for good)
            repeat(600) { if (YtFlight.holdAt < 1f) delay(50) }
        }
        p.animateTo(1f, tween(GROW_MS, easing = FastOutSlowInEasing)) { YtFlight.at.floatValue = value }
        YtFlight.land(f)
    }
    // (the screen gone in the middle of it: never flown again over the next one)
    androidx.compose.runtime.DisposableEffect(f) { onDispose { YtFlight.land(f) } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = constraints.maxWidth.toFloat()
        // Laid out once as large as it lands (an upright Short on its own frame in the middle, a
        // video on the whole screen); each frame only moves and scales the layer
        Box(
            Modifier
                .align(Alignment.Center)
                .then(if (f.upright) Modifier.fillMaxHeight().aspectRatio(9f / 16f, matchHeightConstraintsFirst = true) else Modifier.fillMaxSize())
                .graphicsLayer {
                    val at = p.value
                    val left = (screen - size.width) / 2f
                    val s = (lerp(f.from.width, size.width, at) / size.width).coerceAtLeast(0.02f)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = s
                    scaleY = s
                    translationX = lerp(f.from.left, left, at) - left
                    translationY = lerp(f.from.top, 0f, at)
                    // (in over its first few frames: Home's lead melts its picture into the card)
                    alpha = (at / 0.05f).coerceIn(0f, 1f)
                    // (the corners keep their size on the screen while it grows, and are gone as it lands)
                    shape = RoundedCornerShape(f.corner.toPx() * (1f - at) / s)
                    clip = true
                }
        ) { OpeningStill(f.id, f.upright) }
        // The red thread: the short line under the card in focus ([ytThread]) runs out to the video's
        // own line at the foot of the screen, while the picture grows (round 72: "one thin red line")
        if (!f.upright) Box(Modifier.fillMaxSize().drawBehind {
            val at = p.value
            val h = THREAD.toPx()
            val inset = 56.dp.toPx()
            val short = THREAD_SHORT.toPx()
            val left = lerp(f.from.center.x - short / 2f, inset, at)
            val right = lerp(f.from.center.x + short / 2f, size.width - inset, at)
            // (hung under the picture until that has come down to the video's line, where it stays: it never
            // runs across the picture on its way)
            val top = minOf(lerp(f.from.bottom, size.height, at) + THREAD_UNDER.toPx(), size.height - THREAD_FOOT.toPx() - h)
            // (gone while it is on its way: a line of its own in the middle of the screen belonged to nothing; whole-OS critic round 64)
            val a = if (at < 0.3f) 1f - at / 0.3f else THREAD_REST * ((at - 0.75f) / 0.25f).coerceIn(0f, 1f)
            if (a > 0.01f) drawRoundRect(LitRed, Offset(left, top), Size(right - left, h), CornerRadius(h / 2f), alpha = a)
        })
    }
}

/**
 * The video's own picture while it waits for its first frame: the card's picture at once, from
 * memory, and the large still over it as it comes. The same in flight and in the waiting player,
 * so one gives way to the other unseen.
 */
/** The waiting video has no picture yet: its words stand on plain night and need no shade of their own. */
internal val OpeningBare = mutableStateOf(false)
private val OPENING_NIGHT = Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF0E1118), androidx.compose.ui.graphics.Color(0xFF07090E)))
/** The still every video has, without its bars, as a Short wears it until its own is there. */
internal fun underStill(context: android.content.Context, id: String): ImageRequest = ImageRequest.Builder(context).data("https://i.ytimg.com/vi/$id/hqdefault.jpg").size(480, 360).noBars().build()

@Composable
internal fun OpeningStill(id: String, upright: Boolean, thumb: String? = null) {
    val context = LocalContext.current
    val card = YtFlight.last?.takeIf { it.id == id }
    // (a Short that came with no picture: the upright middle of the still every video has)
    // (nor does a wide one sent from a phone by its id alone: an empty page with a red line; whole-OS critic round 68)
    val small = card?.url ?: thumb?.takeIf { it.isNotBlank() } ?: if (upright) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else if (id.length == 11) "https://i.ytimg.com/vi/$id/mqdefault.jpg" else null
    // (one that no card grew into, the next one or one from a phone: a frame out of the film itself, which
    // its name can stand over at once. Its card's picture shouted across the whole screen, a hand-high
    // lettering of its own with nothing beside it; until the frame is found it stands far back; critic round 78)
    val quiet = !upright && card == null
    val frame = if (quiet) frameFor(id) else null
    val pictured = remember(id) { mutableStateOf(false) }
    // (only once the wait for a picture is a wait: its words came up on the night and then lay across the
    // picture's own lettering as that landed; looks critic round 77)
    androidx.compose.runtime.LaunchedEffect(id, pictured.value) {
        if (!pictured.value) kotlinx.coroutines.delay(900)
        val before = OpeningBare.value
        OpeningBare.value = !pictured.value
        if (before != OpeningBare.value) Log.i("NeonYouTube", "opening: $id ${if (pictured.value) "has its picture" else "waits on plain night"}")
    }
    androidx.compose.runtime.DisposableEffect(id) { onDispose { OpeningBare.value = false } }
    Box(Modifier.fillMaxSize()) {
        // (under everything a night lit faintly in the channel's own colour: a picture known but not here
        // yet stood black, two seconds on a slow line; looks critic round 73)
        // (the night alone: the channel's colour made it a brown wall with one red line; looks critic round 78)
        Box(Modifier.fillMaxSize().background(OPENING_NIGHT))
        // (a Short's upright still takes its time, or was never made: under it the one every video has, which
        // lies in memory from before Down was pressed; the band drew up an empty slab; looks critic round 78)
        if (upright && small?.contains("/hqdefault") != true) AsyncImage(remember(id) { underStill(context, id) }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onSuccess = { pictured.value = true })
        // (its colours from the first moment, and none of its lettering: twelve frames of black, then nine of
        // letters under the title; looks critic round 79)
        if (quiet) YtWash(small, 0.5f)
        else if (small != null) {
            // (a Short's own upright still isn't there for every one: then the one every video has,
            // where the band turned through black; run 766's m-115)
            var none by remember(id, small) { mutableStateOf(false) }
            val request = remember(id, small, none) {
                ImageRequest.Builder(context).data(if (none) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else small)
                    // (the wide still a Short falls back on carries its own black bars into the band)
                    .apply { if (upright && (none || "/hqdefault" in small)) noBars() }.apply {
                        // (a card on Home's own shelf left its picture in memory too: it stands there in the first frame; critic round 76)
                        (card?.key ?: coil.Coil.imageLoader(context).memoryCache?.keys?.firstOrNull { it.key == small })?.let { placeholderMemoryCacheKey(it) } ?: crossfade(160)
                    }.build()
            }
            AsyncImage(
                request, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                onError = { if (upright) none = true },
                onSuccess = { s -> if (upright && s.result.drawable.intrinsicWidth == 120) none = true else pictured.value = true }
            )
        }
        if (quiet) {
            if (!frame.isNullOrEmpty()) AsyncImage(remember(frame) { ImageRequest.Builder(context).data(frame).noBars().crossfade(220).build() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onSuccess = { pictured.value = true })
        }
        else if (!upright) {
            // (its large still, then the smaller one every video has; YouTube's grey "no picture" is 120 x 90)
            val stills = remember(id) { listOf("https://i.ytimg.com/vi/$id/hq720.jpg", "https://i.ytimg.com/vi/$id/hqdefault.jpg") }
            var tried by remember(id) { mutableIntStateOf(0) }
            var plate by remember(id, tried) { mutableStateOf(false) }
            val request = remember(id, tried) { ImageRequest.Builder(context).data(stills[tried]).crossfade(if (small != null) 140 else 0).build() }
            AsyncImage(
                request, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (plate) 0f else 1f },
                onError = { if (tried < stills.lastIndex) tried++ else plate = true },
                onSuccess = { s -> if (s.result.drawable.intrinsicWidth == 120) { if (tried < stills.lastIndex) tried++ else plate = true } else pictured.value = true }
            )
        }
    }
}

/**
 * Neon Tokyo OS: the picture is the door. An album's or a playlist's sleeve pressed travels to where the
 * page keeps it, a song's to Now Playing's: one picture all the way, not one that goes and another that
 * comes (looks critic round 73's first bold move). As [YtFlight] is for a video.
 */
internal object YtDoor {
    class Door(val id: String, val song: Boolean, val url: String?, val key: MemoryCache.Key?, val from: Rect, val corner: Dp)
    var door by mutableStateOf<Door?>(null)
        private set
    /** Where the page that opens keeps the picture, and its corner. */
    var to by mutableStateOf<Rect?>(null)
    var toCorner = 14.dp
    /** CI hook: as [YtFlight.holdAt]. */
    val holdAt: Float get() = YtFlight.holdAt

    fun open(id: String, song: Boolean) {
        if (!NeonOs.active || com.lumera.app.os.OsAccess.still) return
        val spot = YtFocusSpot
        val rect = spot.picture ?: return
        if (spot.pictureId != id || rect.width < 40f || abs(rect.width / rect.height.coerceAtLeast(1f) - 1f) > 0.04f) return
        val l = spot.pictureLift
        val from = Rect(rect.center.x - rect.width * l / 2f, rect.center.y - rect.height * l / 2f, rect.center.x + rect.width * l / 2f, rect.center.y + rect.height * l / 2f)
        to = null
        door = Door(id, song, spot.pictureUrl, spot.pictureKey(), from, spot.pictureCorner)
        Log.i("NeonYouTube", "door: $id from ${from.left.toInt()},${from.top.toInt()}")
    }
    fun shut(d: Door) { if (door === d) { door = null; to = null } }
}

/** Where a page keeps the picture its card came with ([YtDoor]): not drawn while that is on its way there. */
internal fun Modifier.ytDoorway(id: String?, corner: Dp, song: Boolean = false): Modifier = if (!NeonOs.active) this else this
    .onGloballyPositioned { c ->
        val d = YtDoor.door ?: return@onGloballyPositioned
        if (d.song == song && d.id == id) c.boundsInRoot().let { if (it.width > 1f) { YtDoor.toCorner = corner; YtDoor.to = it } }
    }
    .graphicsLayer { val d = YtDoor.door; alpha = if (d != null && d.song == song && d.id == id && YtDoor.to != null) 0f else 1f }

/** The sleeve on its way, over the page it leaves and the one it opens. */
@Composable
internal fun YtDoorLayer() {
    val d = YtDoor.door ?: return
    val p = remember(d) { Animatable(0f) }
    val a = remember(d) { Animatable(1f) }
    LaunchedEffect(d) {
        // (a page that has no such place, or a wider one: the picture goes with the page it was on)
        val there = kotlinx.coroutines.withTimeoutOrNull(260) { androidx.compose.runtime.snapshotFlow { YtDoor.to }.first { it != null } }
        if (there == null || abs(there.width / there.height.coerceAtLeast(1f) - 1f) > 0.04f) { YtDoor.to = null; a.animateTo(0f, tween(110)); YtDoor.shut(d); return@LaunchedEffect }
        val stop = YtDoor.holdAt
        if (stop < 1f) {
            p.animateTo(stop, tween((DOOR_MS * stop).toInt().coerceAtLeast(1), easing = LinearEasing))
            Log.i("NeonYouTube", "door: held at $stop")
            repeat(600) { if (YtDoor.holdAt < 1f) delay(50) }
        }
        p.animateTo(1f, tween(DOOR_MS, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 0.8f, 0.24f, 1f)))
        YtDoor.shut(d)
    }
    androidx.compose.runtime.DisposableEffect(d) { onDispose { YtDoor.shut(d) } }
    val context = LocalContext.current
    val request = remember(d) { ImageRequest.Builder(context).data(d.url).apply { d.key?.let { placeholderMemoryCacheKey(it) } }.build() }
    // (laid out once, as large as a page keeps it; each frame only moves and scales the layer)
    AsyncImage(
        request, null, contentScale = ContentScale.Crop,
        modifier = Modifier.size(DOOR).graphicsLayer {
            val at = p.value
            val to = YtDoor.to ?: d.from
            val w = lerp(d.from.width, to.width, at)
            val s = w / size.width
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = s
            scaleY = s
            translationX = lerp(d.from.left, to.left, at)
            translationY = lerp(d.from.top, to.top, at)
            alpha = a.value
            shape = RoundedCornerShape(lerp(d.corner.toPx(), YtDoor.toCorner.toPx(), at) / s)
            clip = true
        }
    )
}
private const val DOOR_MS = 260
private val DOOR = 300.dp

/**
 * The line a waiting video shows, where its own seek line will be: a light running along it. Drawn
 * only, from the frame's clock.
 */
@Composable
internal fun OpeningLine(modifier: Modifier, going: Boolean = true) {
    val still = com.lumera.app.os.OsAccess.still
    if (!going) { Box(modifier.drawBehind { drawRoundRect(LitRed, cornerRadius = CornerRadius(size.height / 2f), alpha = THREAD_REST) }); return }
    val run by rememberInfiniteTransition(label = "openingLine").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "openingRun")
    Box(modifier.drawBehind {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(LitRed, cornerRadius = r, alpha = THREAD_REST)
        // (with Reduce motion the line breathes where it is)
        if (still) { drawRoundRect(Color.White.copy(alpha = 0.6f * (1f - abs(run * 2f - 1f))), cornerRadius = r); return@drawBehind }
        val w = size.width * 0.24f
        val x = lerp(-w, size.width, run)
        val from = x.coerceAtLeast(0f)
        val to = (x + w).coerceAtMost(size.width)
        if (to > from) drawRoundRect(
            Brush.horizontalGradient(0f to Color.White.copy(alpha = 0f), 0.75f to Color.White, 1f to Color.White.copy(alpha = 0.9f), startX = x, endX = x + w),
            topLeft = Offset(from, 0f), size = Size(to - from, size.height), cornerRadius = r
        )
    })
}
