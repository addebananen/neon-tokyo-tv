package com.lumera.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * A cheaper Crossfade for big pictures. Crossfade fades both pictures as whole offscreen layers
 * (two extra screen-sized buffers on every frame of the fade, which the TCL's Mali GPU feels).
 * Here the new picture fades in over the one showing, the alpha is applied per draw
 * (ModulateAlpha, no offscreen buffer) and the alpha is read only while drawing, so a fade
 * never recomposes. [content] gets its alpha as a lambda to read in a draw or layer block, or
 * can use [Modifier.fadeLayer].
 *
 * Shades or masks that sit over the picture belong outside, drawn once for both pictures.
 */
@Composable
fun <T : Any> LayeredFade(
    target: T?,
    modifier: Modifier = Modifier,
    durationMs: Int = 600,
    content: @Composable BoxScope.(item: T, alpha: () -> Float) -> Unit
) {
    var below by remember { mutableStateOf<T?>(null) }
    var above by remember { mutableStateOf(target) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == above) return@LaunchedEffect
        // An unfinished fade leaves whichever picture shows most underneath
        below = if (fade.value >= 0.5f) above else below
        above = target
        fade.snapTo(0f)
        fade.animateTo(1f, tween(durationMs))
        below = null
    }
    Box(modifier) {
        below?.let { b ->
            key(b) { content(b) { if (above == null) 1f - fade.value else 1f } }
        }
        above?.let { a ->
            key(a) { content(a) { fade.value } }
        }
    }
}

/** How much a [LayeredFade] shows at all right now: for shades drawn once over both pictures. */
@Composable
fun rememberFadePresence(target: Any?): () -> Float {
    val presence = remember { Animatable(if (target != null) 1f else 0f) }
    LaunchedEffect(target != null) { presence.animateTo(if (target != null) 1f else 0f, tween(400)) }
    return { presence.value }
}

/** Fades this by [alpha], read while drawing and applied per draw (no offscreen buffer). */
fun Modifier.fadeLayer(alpha: () -> Float): Modifier = graphicsLayer {
    this.alpha = alpha()
    compositingStrategy = CompositingStrategy.ModulateAlpha
}
