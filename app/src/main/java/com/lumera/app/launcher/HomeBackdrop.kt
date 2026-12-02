package com.lumera.app.launcher

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * What the home screen shows under its floating glass, kept as a layer for that glass to blur, as
 * Apple's glass does. The home screen draws into the layer only while some glass is on screen.
 */
@Stable
internal class Backdrop(val layer: GraphicsLayer) {
    var users by mutableIntStateOf(0)
    var origin = Offset.Zero
}

internal val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
internal fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** The home screen under the glass: drawn as ever, and into [backdrop]'s layer while it has users. */
internal fun Modifier.backdropSource(backdrop: Backdrop): Modifier =
    onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            if (backdrop.users > 0) {
                backdrop.layer.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.layer)
            } else {
                drawContent()
            }
        }

/**
 * Frosted glass: what lies under [shape] on the home screen, blurred by [radius] and lifted by a
 * white [frost]. Only the glass's own area is blurred, on the GPU. Before Android 12, and outside
 * the home screen, nothing is drawn and the glass stays clear.
 */
@Composable
internal fun Modifier.backdropBlur(shape: Shape, radius: Dp = 30.dp, frost: Float = 0.10f): Modifier {
    val backdrop = LocalBackdrop.current
    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    val blur = rememberGraphicsLayer()
    // Where the glass sits over the home screen; read when drawing, never as state
    val at = remember { floatArrayOf(0f, 0f) }
    DisposableEffect(backdrop) {
        backdrop.users += 1
        onDispose { backdrop.users -= 1 }
    }
    return this
        .onGloballyPositioned {
            val p = it.positionInRoot()
            at[0] = p.x - backdrop.origin.x
            at[1] = p.y - backdrop.origin.y
        }
        .drawWithCache {
            val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            val r = radius.toPx()
            blur.renderEffect = BlurEffect(r, r, TileMode.Clamp)
            val white = Color.White.copy(alpha = frost)
            onDrawBehind {
                if (backdrop.users <= 0) return@onDrawBehind
                blur.record { translate(-at[0], -at[1]) { drawLayer(backdrop.layer) } }
                clipPath(path) {
                    drawLayer(blur)
                    drawPath(path, white)
                }
            }
        }
}
