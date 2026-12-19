package com.lumera.app.launcher

import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.lumera.app.launcher.glass.NeonGlass
import com.lumera.app.launcher.glass.neonGlassPane

/**
 * What the tiles, tabs, buttons and menus of the home screen are made of. There is no frosting on
 * the TV: the picture or film behind is shown by the video chip under the window, where nothing
 * can blur it, so the glass is smoked or clear and reads as glass by its light.
 */
enum class HomeGlass(val key: String, val title: String) {
    /** The style's own tiles, lit at their edges. */
    Off("off", "Off"),

    /** Smoked glass the picture shows through, white signs on it and a white plate behind the button in focus. */
    Frost("frost", "Frost"),

    /** Frost with a little of the liquid glass's lit rim and gloss. */
    Soft("soft", "Soft glass"),

    /** Clear glass lit at its rim with a gloss across the top, as Apple's liquid glass, with the apps' own icons on it. */
    Liquid("liquid", "Liquid glass");

    companion object {
        fun of(key: String?): HomeGlass? = entries.firstOrNull { it.key == key }
    }
}

// The rim of liquid glass as a sweep from three o'clock: bright where the light comes in at the
// bottom left and out at the top right, faint between
private val RimStops = arrayOf(
    0f to Color.White.copy(alpha = 0.2f),
    0.11f to Color.White.copy(alpha = 0.06f),
    0.28f to Color.White.copy(alpha = 0.5f),
    0.33f to Color.White.copy(alpha = 0.95f),
    0.44f to Color.White.copy(alpha = 0.35f),
    0.58f to Color.White.copy(alpha = 0.08f),
    0.75f to Color.White.copy(alpha = 0.12f),
    0.85f to Color.White.copy(alpha = 0.75f),
    0.96f to Color.White.copy(alpha = 0.25f),
    1f to Color.White.copy(alpha = 0.2f)
)

/** Behind a white button in focus on smoked glass: the ink on it. */
internal val GlassInk = Color(0xFF0B0D12)

/**
 * A soft shadow round a pane as it comes forward, [lift] from 0 to 1. It lies outside the pane
 * only: an elevation shadow would show through the glass as a dark box inside it.
 */
internal fun Modifier.glassShadow(shape: Shape, lift: () -> Float): Modifier = drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    // Neon Tokyo OS: a wide soft shadow that falls below the glass rather than a dark ring hugging it
    val os = com.lumera.app.os.NeonOs.active
    val rings = (if (os) listOf(5.dp, 11.dp, 19.dp, 28.dp) else listOf(3.dp, 7.dp, 12.dp, 18.dp)).map { Stroke(it.toPx() * 2f) }
    val drop = (if (os) 10.dp else 4.dp).toPx()
    val ringAlpha = if (os) 0.045f else 0.07f
    // Neon Tokyo OS: one truly soft shadow (the shape blurred on the graphics chip), no rings
    val soft = if (os) android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        maskFilter = android.graphics.BlurMaskFilter(16.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
    } else null
    val softPath = if (os) android.graphics.Path().apply {
        val o = shape.createOutline(size, layoutDirection, this@drawWithCache)
        when (o) {
            is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(
                android.graphics.RectF(0f, 0f, size.width, size.height),
                floatArrayOf(o.roundRect.topLeftCornerRadius.x, o.roundRect.topLeftCornerRadius.y, o.roundRect.topRightCornerRadius.x, o.roundRect.topRightCornerRadius.y,
                    o.roundRect.bottomRightCornerRadius.x, o.roundRect.bottomRightCornerRadius.y, o.roundRect.bottomLeftCornerRadius.x, o.roundRect.bottomLeftCornerRadius.y),
                android.graphics.Path.Direction.CW
            )
            else -> addRect(0f, 0f, size.width, size.height, android.graphics.Path.Direction.CW)
        }
    } else null
    val softDrop = 8.dp.toPx()
    onDrawBehind {
        val l = lift().coerceIn(0f, 1f)
        if (l <= 0f) return@onDrawBehind
        clipPath(path, ClipOp.Difference) {
            if (soft != null && softPath != null) {
                soft.alpha = (0.28f * 255 * l).toInt()
                drawContext.canvas.let { c ->
                    c.nativeCanvas.save()
                    c.nativeCanvas.translate(0f, softDrop * l)
                    c.nativeCanvas.drawPath(softPath, soft)
                    c.nativeCanvas.restore()
                }
            } else translate(top = drop * l) {
                rings.forEach { drawPath(path, Color.Black, style = it, alpha = ringAlpha * l) }
            }
        }
    }
}

/**
 * A pane of [glass] shaped [shape] behind what the modifier holds. [lit] runs from 0 at rest to 1
 * in focus: smoked glass brightens, or turns white with [white] as a button does, and liquid glass
 * lights up from inside, as brightly as [glow] says when given. [panel] is the darker glass of a menu, which text sits on.
 */
internal fun Modifier.glassPane(
    glass: HomeGlass,
    shape: Shape,
    lit: () -> Float,
    white: Boolean = false,
    panel: Boolean = false,
    dim: Boolean = false,
    glow: (() -> Float)? = null
): Modifier = (
    if (glass == HomeGlass.Off) this
    else neonGlassPane(shape, if (panel) NeonGlass.KIND_PANEL else if (glass == HomeGlass.Liquid) NeonGlass.KIND_LIQUID else NeonGlass.KIND_FROST)
).drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val hair = Stroke(2.dp.toPx())
    val rim = Stroke(1.8.dp.toPx())
    val rimBrush = Brush.sweepGradient(*RimStops, center = Offset(size.width / 2f, size.height / 2f))
    val gloss = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.24f),
        1f to Color.Transparent,
        center = Offset(size.width * 0.32f, -size.height * 0.06f),
        radius = maxOf(size.width * 0.62f, size.height * 0.9f)
    )
    // Smoked glass: lit along its top edge, faint round the rest
    // With NeonGlass the film behind is really blurred (and darkened for menus) under the pane,
    // so only a breath of smoke stays on top
    val real = NeonGlass.real
    val contrast = com.lumera.app.os.OsAccess.contrast
    val smoke = when {
        // Neon Tokyo OS, Increase contrast: menus of near-solid night, more body under the icons
        // (round 28: at 0xF2 it read the same as the panel without it)
        panel && contrast -> Color(0xFC050C1A)
        // (round 27: at 65 % the bright sea still came through the tiles)
        contrast -> Color(0xDB0A1A3A)
        // Neon Tokyo OS: opened panels are deep blue night, not grey-black, one tone across the OS
        panel && com.lumera.app.os.NeonOs.active -> if (real) Color(0x4D0B1A33) else Color(0xD90B1A33)
        panel && glass == HomeGlass.Liquid -> if (real) Color(0x33080A10) else Color(0xB3080A10)
        panel -> if (real) Color(0x590A0C12) else Color(0xCC0A0C12)
        // OS: a breath of the deep blue in the tiles too, so they belong to the panels over bright films
        glass == HomeGlass.Liquid && com.lumera.app.os.NeonOs.active -> Color(0x4D0A1A3A)
        glass == HomeGlass.Liquid -> Color.Transparent
        else -> if (real) Color(0x1A0C0E14) else Color(0x4D0C0E14)
    }
    val frost = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = if (panel) 0.03f else 0.04f)))
    val edge = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.14f), 0.25f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.06f))
    val edgeLit = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.25f to Color.White.copy(alpha = 0.1f), 1f to Color.White.copy(alpha = 0.06f))
    val focused = if (white) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = if (dim) 0.16f else 0.22f)
    // Liquid glass: clearer in the middle than at its ends, darker at its foot
    val start = Offset(size.width * 0.45f, 0f)
    val end = Offset(size.width * 0.55f, size.height)
    // Over real glass (NeonGlass lights its edges itself) the painted body is lighter, so text
    // keeps its contrast over a bright film
    val body = Brush.linearGradient(
        0f to Color.White.copy(alpha = if (panel) 0.16f else if (real) 0.10f else 0.22f), 0.42f to Color.White.copy(alpha = if (panel) 0.05f else 0.06f),
        0.7f to Color.White.copy(alpha = 0.03f), 1f to Color.White.copy(alpha = if (panel) 0.07f else 0.10f),
        start = start, end = end
    )
    val bodyLit = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.27f), 0.42f to Color.White.copy(alpha = 0.08f),
        0.7f to Color.White.copy(alpha = 0.05f), 1f to Color.White.copy(alpha = 0.16f),
        start = start, end = end
    )
    val foot = Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.14f))
    // Liquid glass in focus glows from inside, brightest a little above its middle, not at its rim
    val shine = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.22f),
        0.55f to Color.White.copy(alpha = 0.08f),
        1f to Color.Transparent,
        center = Offset(size.width * 0.5f, size.height * 0.38f),
        radius = maxOf(size.width, size.height) * 0.62f
    )
    // Neon Tokyo OS: one rim for every pane, light from the top left fading to a breath at the
    // bottom right, instead of an even outline all round (tvOS 26)
    val os = com.lumera.app.os.NeonOs.active
    // Over real glass in the OS, NeonGlass lights the rim from wherever the film is bright: the
    // painted rim stays an even hairline and the focus no longer whitens the glass to milk
    val osReal = os && real
    val osRim = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.5f), 0.35f to Color.White.copy(alpha = 0.16f), 1f to Color.White.copy(alpha = 0.05f),
        start = Offset.Zero, end = Offset(size.width, size.height)
    )
    val wide = Stroke(16.dp.toPx())
    val mid = Stroke(9.dp.toPx())
    val near = Stroke(4.dp.toPx())
    // Neon Tokyo OS, Increase contrast: the focus is a solid white ring round an opaque pane, with
    // no flare or shine (critic round 31: the focused card kept its glossy flare and a hairline)
    val bold = os && contrast
    val ring = Stroke(5.dp.toPx())
    onDrawBehind {
        val l = lit().coerceIn(0f, 1f)
        when (glass) {
            HomeGlass.Off -> Unit
            HomeGlass.Frost, HomeGlass.Soft -> {
                drawPath(path, smoke, alpha = 1f - l)
                drawPath(path, frost, alpha = 1f - l)
                if (l > 0f) drawPath(path, focused, alpha = l)
                clipPath(path) {
                    if (bold && l > 0f) drawPath(path, Color.White, style = ring, alpha = l)
                    drawPath(path, edge, style = hair, alpha = 1f - l)
                    if (l > 0f && !white) drawPath(path, edgeLit, style = hair, alpha = l)
                    if (glass == HomeGlass.Soft) drawPath(path, rimBrush, style = rim, alpha = 0.3f + 0.15f * l)
                }
                if (glass == HomeGlass.Soft) drawPath(path, gloss, alpha = 0.5f * (1f - if (white) l else 0f))
            }
            HomeGlass.Liquid -> {
                if (smoke.alpha > 0f) drawPath(path, smoke)
                if (bold && !panel && l > 0f) drawPath(path, Color(0xFF0A1A3A), alpha = l)
                // OS panels keep their deep blue: only a breath of the white body over it, not slate
                drawPath(path, body, alpha = (1f - l) * (if (os && panel) 0.35f else 1f))
                if (l > 0f && !bold) drawPath(path, bodyLit, alpha = l * (if (osReal) 0.15f else 1f))
                clipPath(path) {
                    // The glass's thickness glowing at its edges, the same in focus as at rest
                    // (real glass draws its own, lit from one side, under this)
                    if (!real) {
                        drawPath(path, Color.White, style = wide, alpha = 0.07f / 3f)
                        drawPath(path, Color.White, style = mid, alpha = 0.07f / 3f)
                        drawPath(path, Color.White, style = near, alpha = 0.07f / 3f)
                    }
                    drawRect(foot)
                    val g = glow?.invoke()?.coerceIn(0f, 1f) ?: l
                    if (g > 0f && !bold) drawRect(shine, alpha = g * (if (osReal) 0.3f else 1f))
                    if (bold) {
                        drawPath(path, Color.White, style = hair, alpha = 0.28f * (1f - l))
                        if (l > 0f) drawPath(path, Color.White, style = ring, alpha = l)
                    } else if (osReal) {
                        // The pane in focus says so with a clear white rim (critic: a lighter pane alone was too shy)
                        drawPath(path, Color.White, style = hair, alpha = 0.16f + 0.46f * l)
                    } else if (os) {
                        drawPath(path, osRim, style = hair, alpha = 0.8f + 0.2f * l)
                        if (l > 0f) drawPath(path, rimBrush, style = rim, alpha = 0.3f * l)
                    } else {
                        drawPath(path, Color.White, style = hair, alpha = 0.10f)
                        drawPath(path, rimBrush, style = rim, alpha = if (real) 0.22f + 0.12f * l else 0.55f)
                    }
                }
                if (!osReal && !bold) drawPath(path, gloss, alpha = if (os && panel) 0.5f else 1f)
                // Neon Tokyo OS: a button in focus is a white plate with dark writing, in liquid glass
                // too (critic round 17: the hockey panel's Live TV and Done read the same grey)
                if (os && white && l > 0f) drawPath(path, focused, alpha = l)
            }
        }
    }
}

/**
 * A button of the style's own when the glass is off: smoked in its colours with a rim running from
 * [rim1] to [rim2], white in focus.
 */
internal fun Modifier.flairPane(smoke: Color, rim1: Color, rim2: Color, shape: Shape, lit: () -> Float): Modifier = drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val frost = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f)))
    val rim = Brush.linearGradient(
        0f to rim1.copy(alpha = 0.9f), 0.45f to Color.White.copy(alpha = 0.08f), 1f to rim2.copy(alpha = 0.7f),
        start = Offset.Zero, end = Offset(size.width, size.height * 0.6f)
    )
    val gloss = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.16f),
        1f to Color.Transparent,
        center = Offset(size.width * 0.3f, -size.height * 0.1f),
        radius = maxOf(size.width * 0.6f, size.height)
    )
    val line = Stroke(2.dp.toPx())
    onDrawBehind {
        val l = lit().coerceIn(0f, 1f)
        drawPath(path, smoke, alpha = 1f - l)
        drawPath(path, frost, alpha = 1f - l)
        drawPath(path, gloss, alpha = 1f - l)
        clipPath(path) { drawPath(path, rim, style = line, alpha = 1f - l) }
        if (l > 0f) drawPath(path, Color.White.copy(alpha = 0.95f), alpha = l)
    }
}

/** The light that sweeps once across glass as the focus lands on it; [run] goes from 0 to 1. */
internal fun Modifier.glassSheen(shape: Shape, run: () -> Float): Modifier = drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val band = size.width * 0.45f
    onDrawWithContent {
        drawContent()
        val r = run()
        if (r <= 0f || r >= 1f) return@onDrawWithContent
        val x = -size.width * 0.6f + size.width * 1.8f * r
        clipPath(path) {
            drawRect(
                Brush.linearGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.28f),
                    1f to Color.Transparent,
                    start = Offset(x, 0f),
                    end = Offset(x + band, size.height * 0.25f)
                )
            )
        }
    }
}
