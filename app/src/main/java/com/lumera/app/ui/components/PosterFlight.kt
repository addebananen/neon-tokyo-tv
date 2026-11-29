package com.lumera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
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

/**
 * The poster you pick flies into its page: it lifts off the row, grows towards where the
 * artwork sits on the details page and melts into it as the page comes in. Drawn above
 * everything for half a second; the picture is the one already in memory from the row.
 */
object PosterFlight {
    internal data class Flight(val url: String, val from: Rect, val id: Long)

    internal var flight by mutableStateOf<Flight?>(null)
        private set

    /** Where a card sits on screen, kept without recomposing anything. */
    class Anchor { var coordinates: LayoutCoordinates? = null }

    fun launch(url: String?, anchor: Anchor) {
        val coords = anchor.coordinates?.takeIf { it.isAttached } ?: return
        if (url.isNullOrBlank()) return
        val bounds = runCatching { coords.boundsInRoot() }.getOrNull() ?: return
        if (bounds.width <= 0f || bounds.height <= 0f) return
        flight = Flight(url, bounds, System.nanoTime())
    }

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
        progress.animateTo(1f, tween(durationMillis = 560, easing = FastOutSlowInEasing))
        PosterFlight.land(current.id)
    }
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
        // The details page's artwork lives on the right: land there, tall
        val toH = screenH * 0.86f
        val toW = toH * current.from.width / current.from.height
        val to = Rect(screenW * 0.70f - toW / 2f, (screenH - toH) / 2f, screenW * 0.70f + toW / 2f, (screenH + toH) / 2f)
        val from = current.from
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .graphicsLayer {
                    val p = progress.value
                    val left = lerp(from.left, to.left, p)
                    val top = lerp(from.top, to.top, p)
                    val w = lerp(from.width, to.width, p)
                    val h = lerp(from.height, to.height, p)
                    // Laid out full screen, scaled down to the flying rectangle from its corner
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    scaleX = w / screenW
                    scaleY = h / screenH
                    translationX = left
                    translationY = top
                    alpha = if (p < 0.4f) 1f else (1f - (p - 0.4f) / 0.6f).coerceIn(0f, 1f)
                }
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
        )
    }
}
