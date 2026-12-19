package com.lumera.app.launcher

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * What lies under the floating glass, kept as a layer for that glass to blur and bend, as Apple's
 * glass does. On the home screen it is the home screen itself, drawn into the layer only while
 * some glass is on screen ([live]). Over another app, or in a window of its own, it is a still of
 * what lay there as the glass opened.
 */
@Stable
internal class Backdrop(val layer: GraphicsLayer, val live: Boolean = true) {
    var users by mutableIntStateOf(0)
    /** Where the source sits in its window, and how big it is. */
    var origin = Offset.Zero
    var size = IntSize.Zero
    /** Goes up each time a still is drawn into the layer, so the glass over it draws again. */
    var stamp by mutableIntStateOf(0)
    /** The still in the layer and the size it was drawn at. */
    internal var held: Any? = null
    internal var heldSize = IntSize.Zero
    val ready: Boolean get() = if (live) users > 0 else stamp > 0

    /** The still, very small (rgb per cell), for working out where the light on the glass comes from. */
    internal var grid: FloatArray? = null
    internal var gridW = 0
    internal var gridH = 0

    /**
     * Where the light falls on glass over [x], [y], [w], [h] (in the backdrop's pixels), from the
     * still round it, looked at in eight directions as NeonGlass does on the home screen:
     * [out] gets the side toward the light (x, y), how bright it is, and its colour (r, g, b),
     * mostly white. False with no still.
     */
    fun light(x: Float, y: Float, w: Float, h: Float, out: FloatArray): Boolean {
        val g = grid ?: return false
        val bw = size.width.toFloat()
        val bh = size.height.toFloat()
        if (bw <= 0f || bh <= 0f || gridW == 0) return false
        val hw = w / 2f
        val hh = h / 2f
        val cx = x + hw
        val cy = y + hh
        val reach = maxOf(hw, hh) * 0.4f + 40f
        var sx = 0f; var sy = 0f; var total = 0f; var top = 0f
        var tr = 0f; var tg = 0f; var tb = 0f
        for (i in 0 until 8) {
            val a = i * 0.7853982f
            val dx = kotlin.math.cos(a)
            val dy = kotlin.math.sin(a)
            val px = (cx + dx * (hw + reach)).coerceIn(0f, bw - 1f)
            val py = (cy + dy * (hh + reach)).coerceIn(0f, bh - 1f)
            val gi = ((py / bh * gridH).toInt().coerceIn(0, gridH - 1) * gridW + (px / bw * gridW).toInt().coerceIn(0, gridW - 1)) * 3
            val r = g[gi]; val gr = g[gi + 1]; val b = g[gi + 2]
            val l = 0.299f * r + 0.587f * gr + 0.114f * b
            val wgt = l * l
            sx += dx * wgt; sy += dy * wgt; total += wgt
            tr += r * wgt; tg += gr * wgt; tb += b * wgt
            top = maxOf(top, l)
        }
        var lx = -0.6f; var ly = -0.8f
        if (total > 1e-4f) {
            val sure = (kotlin.math.hypot(sx, sy) / total * 2.2f).coerceIn(0f, 1f)
            val len = kotlin.math.hypot(sx, sy).coerceAtLeast(1e-5f)
            lx += (sx / len - lx) * 0.75f * sure
            ly += (sy / len - ly) * 0.75f * sure
            val n = kotlin.math.hypot(lx, ly).coerceAtLeast(1e-5f)
            lx /= n; ly /= n
            val m = maxOf(tr, tg, tb).coerceAtLeast(1e-4f)
            out[3] = 1f + (tr / m - 1f) * 0.32f
            out[4] = 1f + (tg / m - 1f) * 0.32f
            out[5] = 1f + (tb / m - 1f) * 0.32f
        } else {
            out[3] = 1f; out[4] = 1f; out[5] = 1f
        }
        out[0] = lx; out[1] = ly; out[2] = top
        return true
    }
}

/** A still made very small, three floats a cell, for [Backdrop.light]. */
private fun lightGrid(image: ImageBitmap, w: Int, h: Int): FloatArray? = runCatching {
    var source = image.asAndroidBitmap()
    if (source.config == android.graphics.Bitmap.Config.HARDWARE) source = source.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
    val small = android.graphics.Bitmap.createScaledBitmap(source, w, h, true)
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    if (small !== source) small.recycle()
    FloatArray(w * h * 3).also { out ->
        for (i in px.indices) {
            val c = px[i]
            out[i * 3] = ((c shr 16) and 0xFF) / 255f
            out[i * 3 + 1] = ((c shr 8) and 0xFF) / 255f
            out[i * 3 + 2] = (c and 0xFF) / 255f
        }
    }
}.getOrNull()

internal val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
internal fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** A backdrop that holds a still picture, for glass over another app or in a window of its own. */
@Composable
internal fun rememberStillBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer, live = false) }
}

/** The home screen under the glass: drawn as ever, and into [backdrop]'s layer while it has users. */
internal fun Modifier.backdropSource(backdrop: Backdrop): Modifier =
    onGloballyPositioned {
        backdrop.origin = it.positionInRoot()
        backdrop.size = it.size
    }
        .drawWithContent {
            if (backdrop.users > 0) {
                backdrop.layer.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.layer)
            } else {
                drawContent()
            }
        }

/**
 * The still [image] as what lies under the glass: stretched over the whole of what this modifier
 * covers (the window), into [backdrop]'s layer only. Nothing of it is drawn on screen.
 */
internal fun Modifier.stillSource(backdrop: Backdrop, image: ImageBitmap?): Modifier =
    onGloballyPositioned {
        backdrop.origin = it.positionInRoot()
        backdrop.size = it.size
    }
        .drawBehind {
            val w = size.width.toInt()
            val h = size.height.toInt()
            val fits = IntSize(w, h)
            if (image == null || w <= 0 || h <= 0 || (backdrop.held === image && backdrop.heldSize == fits)) return@drawBehind
            backdrop.layer.record(fits) {
                drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset.Zero, fits, filterQuality = FilterQuality.Low)
            }
            backdrop.held = image
            backdrop.heldSize = fits
            backdrop.grid = lightGrid(image, 48, 27)
            backdrop.gridW = 48
            backdrop.gridH = 27
            backdrop.stamp += 1
        }

/**
 * Liquid glass: what lies under [shape], blurred by [radius], its colours deepened by
 * [saturation] and its light set by [tone], lifted by a white [frost]; near the rim it bends like
 * a lens and catches the light ([LiquidLens]). Only the glass's own area is drawn, on the GPU.
 * Before Android 12, and where there is no backdrop, nothing is drawn and the glass stays clear.
 */
@Composable
internal fun Modifier.backdropBlur(
    shape: Shape,
    radius: Dp = 22.dp,
    frost: Float = 0.06f,
    saturation: Float = 1.7f,
    tone: Float = 0.9f,
    sheen: Float = 1f
): Modifier {
    val backdrop = LocalBackdrop.current
    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    val glass = rememberGraphicsLayer()
    val lens = remember { runCatching { LiquidLens.shader() }.getOrNull() }
    // Where the glass sits over the backdrop; read when drawing, never as state
    val at = remember { floatArrayOf(0f, 0f) }
    // What the layer last held, so glass over a still records it only when it moves
    val held = remember { floatArrayOf(Float.NaN, 0f, 0f, 0f, 0f) }
    // Neon Tokyo OS: the light on this glass, from the still under it (worked out when either moves)
    val lit = remember { FloatArray(6) }
    val hasLight = remember { booleanArrayOf(false) }
    val os = com.lumera.app.os.NeonOs.active
    DisposableEffect(backdrop) {
        if (backdrop.live) backdrop.users += 1
        onDispose { if (backdrop.live) backdrop.users -= 1 }
    }
    return this
        .onGloballyPositioned {
            val p = it.positionInRoot()
            at[0] = p.x - backdrop.origin.x
            at[1] = p.y - backdrop.origin.y
        }
        .drawWithCache {
            val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            val corner = (shape as? CornerBasedShape)?.topStart?.toPx(size, this) ?: 0f
            val bevel = LiquidLens.BEVEL_DP.dp.toPx()
            val bend = LiquidLens.BEND_DP.dp.toPx()
            val blur = radius.toPx()
            // Room round the glass for the blur and the bend to reach past its rim
            val room = bend * 1.4f + blur
            val white = Color.White.copy(alpha = frost)
            val thin = Stroke(1.4.dp.toPx())
            val wideRim = Stroke(10.dp.toPx())
            onDrawBehind {
                if (!backdrop.ready) return@onDrawBehind
                val bw = backdrop.size.width.toFloat()
                val bh = backdrop.size.height.toFloat()
                // Never past the backdrop's own edges: the shader holds to the layer's edge there
                val left = if (bw > 0f) room.coerceAtMost(at[0].coerceAtLeast(0f)) else room
                val top = if (bh > 0f) room.coerceAtMost(at[1].coerceAtLeast(0f)) else room
                val right = if (bw > 0f) room.coerceAtMost((bw - at[0] - size.width).coerceAtLeast(0f)) else room
                val bottom = if (bh > 0f) room.coerceAtMost((bh - at[1] - size.height).coerceAtLeast(0f)) else room
                val lw = (size.width + left + right).toInt().coerceAtLeast(1)
                val lh = (size.height + top + bottom).toInt().coerceAtLeast(1)
                val stamp = backdrop.stamp.toFloat()
                val moved = held[0] != at[0] || held[1] != at[1] || held[2] != size.width || held[3] != size.height || held[4] != stamp
                if (moved && os && !backdrop.live) hasLight[0] = backdrop.light(at[0], at[1], size.width, size.height, lit)
                if (moved) {
                    glass.renderEffect = LiquidLens.effect(
                        blur, saturation, tone, lens,
                        left, top, size.width, size.height, lw.toFloat(), lh.toFloat(),
                        corner, bevel, bend, sheen
                    )
                }
                // The home screen moves under its glass, a still only when the glass does
                if (backdrop.live || moved) {
                    glass.record(IntSize(lw, lh)) {
                        translate(left - at[0], top - at[1]) { drawLayer(backdrop.layer) }
                    }
                    held[0] = at[0]; held[1] = at[1]; held[2] = size.width; held[3] = size.height; held[4] = stamp
                }
                clipPath(path) {
                    translate(-left, -top) { drawLayer(glass) }
                    drawPath(path, white)
                    // Dark glass over another app catches the light of what lies under it as a low
                    // glow along the rim on the bright side, in its colour, not as a gloss
                    if (hasLight[0]) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val reach = Offset(lit[0], lit[1]) * (kotlin.math.hypot(size.width, size.height) / 2f)
                        val bright = ((lit[2] - 0.08f) / 0.77f).coerceIn(0f, 1f)
                        val tint = Color(lit[3].coerceIn(0f, 1f), lit[4].coerceIn(0f, 1f), lit[5].coerceIn(0f, 1f))
                        val glow = Brush.linearGradient(
                            0f to tint.copy(alpha = 0.10f + 0.14f * bright), 0.4f to Color.Transparent, 1f to tint.copy(alpha = 0.03f),
                            start = c + reach, end = c - reach
                        )
                        val edge = Brush.linearGradient(
                            0f to tint.copy(alpha = 0.30f + 0.30f * bright), 0.45f to tint.copy(alpha = 0.06f), 1f to tint.copy(alpha = 0.10f),
                            start = c + reach, end = c - reach
                        )
                        val face = Brush.linearGradient(
                            0f to tint.copy(alpha = 0.035f * bright), 0.6f to Color.Transparent,
                            start = c + reach, end = c - reach
                        )
                        drawPath(path, glow, style = wideRim)
                        drawPath(path, edge, style = thin)
                        drawRect(face)
                    }
                }
            }
        }
}
