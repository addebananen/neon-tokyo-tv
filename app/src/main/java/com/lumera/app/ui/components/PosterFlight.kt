package com.lumera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.os.NeonOs

/**
 * The poster you pick flies into its page: it lifts off the row, grows towards where the
 * artwork sits on the details page and melts into it as the page comes in. Drawn above
 * everything for half a second; the picture is the one already in memory from the row.
 *
 * Neon Tokyo OS: with it goes a curtain of light. The poster's own colours open out from the card to
 * the screen's edges in a sixth of a second, and thin away over the page's picture as it stands: the
 * room takes the film's colour before anything of the film is read ([OsCurtain]).
 */
object PosterFlight {
    internal data class Flight(val url: String, val from: Rect, val id: Long, val poster: Boolean = true)

    internal var flight by mutableStateOf<Flight?>(null)
        private set

    /** Where a card sits on screen, kept without recomposing anything. */
    class Anchor { var coordinates: LayoutCoordinates? = null }

    /** [poster] false: the curtain alone, from a card that is no poster (the search's top result). */
    fun launch(url: String?, anchor: Anchor, poster: Boolean = true) {
        val coords = anchor.coordinates?.takeIf { it.isAttached } ?: return
        if (url.isNullOrBlank()) return
        val bounds = runCatching { coords.boundsInRoot() }.getOrNull() ?: return
        if (bounds.width <= 0f || bounds.height <= 0f) return
        flight = Flight(url, bounds, System.nanoTime(), poster)
    }

    /**
     * The poster as six dots by nine: drawn over the whole screen its colours run into each other as
     * light does. Asked for as the focus rests on a card (TitleAhead), so it is there at the press.
     */
    fun lightRequest(context: android.content.Context, url: String): ImageRequest = ImageRequest.Builder(context)
        .data(url)
        .crossfade(false)
        .size(6, 9)
        .precision(coil.size.Precision.EXACT)
        .scale(coil.size.Scale.FILL)
        // (its own key, or the row's sharp poster would be handed back for it)
        .memoryCacheKey("$url#light")
        .build()

    internal fun land(id: Long) {
        if (flight?.id == id) flight = null
    }
}

@Composable
fun PosterFlightLayer() {
    val current = PosterFlight.flight ?: return
    val context = LocalContext.current
    val density = LocalDensity.current
    val progress = remember(current.id) { Animatable(0f) }
    LaunchedEffect(current.id) {
        // (OS: a page is there in a fifth of a second, and nothing flies over it for much longer)
        progress.animateTo(1f, tween(durationMillis = if (NeonOs.active) 420 else 560, easing = FastOutSlowInEasing))
        PosterFlight.land(current.id)
    }
    if (NeonOs.active && com.lumera.app.ui.motion.NeonMotion.enabled) OsCurtain(current)
    if (!current.poster) return
    val request = remember(current.url) {
        // The same request as the row's card, so the picture comes straight from memory
        ImageRequest.Builder(context)
            .data(current.url)
            .crossfade(false)
            .scale(coil.size.Scale.FILL)
            .size(280, 420)
            .allowHardware(true)
            .build()
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        // The details page's artwork lives on the right: land there, tall. The landing spot keeps
        // the card's own shape, so the poster only ever grows evenly and is never stretched.
        val from = current.from
        val toH = screenH * 0.86f
        val toW = toH * from.width / from.height
        val toLeft = screenW * 0.70f - toW / 2f
        val toTop = (screenH - toH) / 2f
        val corner = with(density) { 12.dp.toPx() }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                // Laid out once at the landing size; each frame only moves and scales the layer
                .size(with(density) { toW.toDp() }, with(density) { toH.toDp() })
                .graphicsLayer {
                    val p = progress.value
                    val s = lerp(from.width, toW, p) / toW
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    scaleX = s
                    scaleY = s
                    translationX = lerp(from.left, toLeft, p)
                    translationY = lerp(from.top, toTop, p)
                    // Corners stay the same size on screen while it grows
                    shape = RoundedCornerShape(corner / s.coerceAtLeast(0.05f))
                    clip = true
                    // (OS: it lifts and gives way to its own light, gone a third larger: flown on
                    // it lay half clear over the face in the page's picture, critic film round 66; and over
                    // the page's first words, round 72)
                    alpha = if (NeonOs.active) (1f - (p - 0.02f) / 0.12f).coerceIn(0f, 1f)
                        else if (p < 0.4f) 1f else (1f - (p - 0.4f) / 0.6f).coerceIn(0f, 1f)
                }
        )
    }
}

/** How far the curtain has opened (0 to 1) and how much of it is left, [ms] after the press. */
internal fun osCurtainAt(ms: Float): Pair<Float, Float> {
    // (well out from the card already in its first frame: the page under it is dark then, and the
    // poster stood on an empty screen until the light had passed, critic film round 66)
    val open = OPEN_FROM + (1f - OPEN_FROM) * (ms / OPEN_MS).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) }
    val left = if (ms <= HOLD_UNTIL_MS) 1f else 1f - ((ms - HOLD_UNTIL_MS) / (GONE_MS - HOLD_UNTIL_MS)).coerceIn(0f, 1f)
    return open to left * left
}

private const val OPEN_MS = 170f
private const val OPEN_FROM = 0.3f
private const val HOLD_UNTIL_MS = 150f
internal const val GONE_MS = 420f

@Composable
private fun OsCurtain(flight: PosterFlight.Flight) {
    val context = LocalContext.current
    val ms = remember(flight.id) { Animatable(0f) }
    LaunchedEffect(flight.id) { ms.animateTo(GONE_MS, tween(GONE_MS.toInt(), easing = androidx.compose.animation.core.LinearEasing)) }
    val light = remember(flight.url) { PosterFlight.lightRequest(context, flight.url) }
    // (a little fuller than printed: a poster's middle tones alone make a grey room)
    val fuller = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.25f) }) }
    AsyncImage(
        model = light,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = fuller,
        filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
        modifier = Modifier
            .fillMaxSize()
            // (its own layer only while it stands: some twenty-five frames)
            .graphicsLayer {
                // (a wash, not a wall: at nine tenths the page went orange from edge to edge between two dark
                // pictures, critic film round 73)
                alpha = 0.5f * osCurtainAt(ms.value).second
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                val open = osCurtainAt(ms.value).first
                if (open >= 1f) return@drawWithContent
                val from = flight.from.center
                val far = maxOf(
                    (from - Offset.Zero).getDistance(), (from - Offset(size.width, 0f)).getDistance(),
                    (from - Offset(0f, size.height)).getDistance(), (from - Offset(size.width, size.height)).getDistance()
                )
                // (a soft front: whole up to two thirds of the way out, nothing at its edge)
                val r = (flight.from.height / 2f + (far * 1.5f - flight.from.height / 2f) * open).coerceAtLeast(1f)
                drawRect(
                    Brush.radialGradient(0f to Color.Black, 0.66f to Color.Black, 1f to Color.Transparent, center = from, radius = r),
                    blendMode = BlendMode.DstIn
                )
            }
    )
}
