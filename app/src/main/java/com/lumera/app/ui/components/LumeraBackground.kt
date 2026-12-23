package com.lumera.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.lumera.app.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.runtime.remember
import com.lumera.app.ui.theme.DefaultThemes
import com.lumera.app.ui.theme.LocalThemeId

@Composable
fun LumeraBackground(
    content: @Composable () -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val themeId = LocalThemeId.current
    val isNeonTokyo = themeId == DefaultThemes.NEON_TOKYO.id

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .then(if (isNeonTokyo) Modifier.neonTokyoBackdrop() else Modifier)
    ) {
        // (on Neon Tokyo OS every look is Deep Blue's glass in its own colours, backdrop and all)
        if (themeId == DefaultThemes.DEEP_BLUE.id || com.lumera.app.os.NeonOs.active) DeepBlueBackdrop()
        content()
    }
}

/**
 * The Deep Blue theme's backdrop: Neon Home's Deep Blue film, as if seen through frosted glass,
 * deep and still. One small picture the graphics chip scales up; it never moves, so it costs
 * nothing once drawn.
 */
@Composable
fun DeepBlueBackdrop(modifier: Modifier = Modifier) {
    // Neon Tokyo OS's other looks wear the same frosted picture in their own light: its dark
    // corners in the look's night, its bright heart towards the look's colour
    val themeId = LocalThemeId.current
    val night = MaterialTheme.colorScheme.background
    val light = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val tint = if (com.lumera.app.os.NeonOs.active && themeId != DefaultThemes.DEEP_BLUE.id) {
        remember(night, light, surface, themeId) { lookBackdropFilter(night, surface, light, lookLight(themeId)) }
    } else null
    Image(
        painter = painterResource(R.drawable.theme_deepblue_backdrop),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = tint,
        modifier = modifier.fillMaxSize().then(
            if (com.lumera.app.os.NeonOs.active && themeId == DefaultThemes.NEON_NIGHT.id) Modifier.secondTube() else Modifier
        )
    )
}

/**
 * Neon Night's cyan: the light of a second tube from the top right corner, over the magenta-lit
 * backdrop, so the look is the house neon's two colours on black (Neon Tokyo OS; its card too).
 */
fun Modifier.secondTube(): Modifier = drawWithCache {
    val cyan = Color(DefaultThemes.NEON_NIGHT_CYAN)
    // (low in the right corner, where the page's art never covers it: round 52 found the top
    // right one under the hero, the corner sampling 16,6,17)
    val glow = Brush.radialGradient(
        listOf(cyan.copy(alpha = 0.24f), cyan.copy(alpha = 0.08f), Color.Transparent),
        center = Offset(size.width * 0.96f, size.height * 0.98f),
        radius = size.width * 0.42f
    )
    // and the magenta tube's own light low in the opposite corner, so the magenta is a light on
    // black, never a wash over the page (round 51: plum behind the hero)
    val magenta = Color(DefaultThemes.NEON_NIGHT.primaryColor)
    val low = Brush.radialGradient(
        listOf(magenta.copy(alpha = 0.22f), magenta.copy(alpha = 0.07f), Color.Transparent),
        center = Offset(size.width * 0.06f, size.height * 0.98f),
        radius = size.width * 0.42f
    )
    onDrawWithContent {
        drawContent()
        drawRect(low)
        drawRect(glow)
    }
}

/** The Deep Blue backdrop in another look's light (Neon Tokyo OS; also drawn small on its picker card). */
fun lookBackdropFilter(night: Color, surface: Color, primary: Color, light: Float = 0.55f): ColorFilter =
    ColorFilter.colorMatrix(backdropTone(night, androidx.compose.ui.graphics.lerp(surface, primary, light)))

/**
 * How far a look's backdrop goes toward its colour in its brightest part: Neon Night's magenta
 * only as a glow on black (round 50: at the others' strength its page read as a magenta wash,
 * Sakura's family again; round 51: at 0.3 still a plum field behind the hero, so the backdrop is
 * night and the magenta comes as the tube's light from a corner, [secondTube]).
 */
fun lookLight(themeId: String?): Float = when (themeId) {
    // (Neon Night's backdrop night ink only: its colours are the tubes' light, [secondTube])
    DefaultThemes.NEON_NIGHT.id -> 0f
    // Midnight a darker graphite and Ice a brighter, colder light, so the two never read as one
    DefaultThemes.MIDNIGHT.id -> 0.3f
    DefaultThemes.ICE.id -> 0.68f
    else -> 0.55f
}

/**
 * Every pixel's brightness put on the way from [dark] to [light]: the backdrop's darkest (about
 * 0.07) lands on the night, its brightest (about 0.47) on the light.
 */
private fun backdropTone(dark: Color, light: Color): ColorMatrix {
    val from = 0.07f
    val span = 0.40f
    fun row(d: Float, l: Float): List<Float> {
        val k = (l - d) / span
        return listOf(k * 0.299f, k * 0.587f, k * 0.114f, 0f, (d - (l - d) * from / span) * 255f)
    }
    return ColorMatrix(
        (row(dark.red, light.red) + row(dark.green, light.green) + row(dark.blue, light.blue) + listOf(0f, 0f, 0f, 1f, 0f)).toFloatArray()
    )
}

/**
 * Static sunset glow and perspective grid for the Neon Tokyo theme.
 * Built once per size with drawWithCache, so it costs nothing per frame.
 */
private fun Modifier.neonTokyoBackdrop(): Modifier = drawWithCache {
    val magenta = Color(0xFFFF3D9A)
    val cyan = Color(0xFF3EF0FF)
    val horizonY = size.height * 0.68f

    val sunGlow = Brush.radialGradient(
        colors = listOf(Color(0x40FF7A45), Color(0x1AFF3D9A), Color.Transparent),
        center = Offset(size.width * 0.78f, horizonY),
        radius = size.width * 0.45f
    )
    val floorFade = Brush.verticalGradient(
        colors = listOf(Color(0x33FF3D9A), Color.Transparent),
        startY = horizonY,
        endY = size.height
    )

    // Horizontal grid lines get closer together towards the horizon
    val horizontalLines = (1..9).map { i ->
        val t = i / 9f
        horizonY + (size.height - horizonY) * t * t
    }
    // Vertical lines fan out from a vanishing point on the horizon
    val vanishX = size.width / 2f
    val verticalLines = (-12..12).map { i -> vanishX + i * size.width / 10f }

    onDrawBehind {
        drawRect(sunGlow)
        drawRect(floorFade, topLeft = Offset(0f, horizonY))
        drawLine(magenta.copy(alpha = 0.45f), Offset(0f, horizonY), Offset(size.width, horizonY), strokeWidth = 2f)
        horizontalLines.forEach { y ->
            drawLine(magenta.copy(alpha = 0.16f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
        }
        verticalLines.forEach { x ->
            drawLine(cyan.copy(alpha = 0.12f), Offset(vanishX, horizonY), Offset(x, size.height), strokeWidth = 1.5f)
        }
    }
}
