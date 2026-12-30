package com.lumera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.lumera.app.ui.theme.KanitFamily

/**
 * Neon sign style art for hub cards without an image: a night sky tinted by the
 * card's accent colour, a glowing horizon and a perspective grid, with the title
 * lit like a neon tube. Everything is cached per size, so it is as cheap as a bitmap.
 *
 * On focus the sign flickers on like a real tube. The flicker only changes draw-phase
 * values, so it never recomposes or re-measures the text.
 */
@Composable
fun NeonCardArt(
    title: String,
    focused: Boolean,
    modifier: Modifier = Modifier,
    glow: Boolean = true,
    fontSize: Int = 19,
    maxLines: Int = 2,
    /** The title has no art at all (not merely loading): the OS sets it as a poster in type. */
    artless: Boolean = false,
    /** What it is under the name on such a poster, "Series  ·  2026". */
    caption: String? = null
) {
    if (com.lumera.app.ui.theme.isGlass) {
        if (artless && com.lumera.app.os.NeonOs.active) OsTypePoster(title, caption, modifier)
        else GlassCardArt(title, fontSize, maxLines, modifier)
        return
    }
    val accent = remember(title) { NeonAccents.forTitle(title) }
    val lit = rememberNeonLit(focused, enabled = glow)
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val night = Color(0xFF120826)
                val sky = Brush.verticalGradient(
                    0f to lerp(Color(0xFF2A0F4F), accent, 0.28f),
                    0.66f to night,
                    1f to Color(0xFF0D0721)
                )
                val horizonY = size.height * 0.72f
                val glow = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(size.width * 0.5f, horizonY),
                    radius = size.width * 0.55f
                )
                val vanishX = size.width / 2f
                val rays = (-6..6).map { i -> vanishX + i * size.width / 5f }
                val rows = (1..3).map { i -> horizonY + (size.height - horizonY) * (i / 3f) * (i / 3f) }
                val line = 1.dp.toPx()
                onDrawBehind {
                    val l = lit.value
                    drawRect(sky)
                    drawRect(glow, alpha = 0.7f + 0.3f * l)
                    drawLine(accent.copy(alpha = 0.25f + 0.3f * l), Offset(0f, horizonY), Offset(size.width, horizonY), strokeWidth = line * (3 + 3 * l))
                    drawLine(lerp(accent, Color.White, 0.35f * l), Offset(0f, horizonY), Offset(size.width, horizonY), strokeWidth = line * 1.5f)
                    rays.forEach { x ->
                        drawLine(NeonAccents.Cyan.copy(alpha = 0.28f), Offset(vanishX, horizonY), Offset(x, size.height), strokeWidth = line)
                    }
                    rows.forEach { y ->
                        drawLine(accent.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), strokeWidth = line)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val textStyle = TextStyle(
            fontFamily = KanitFamily,
            fontWeight = FontWeight.SemiBold,
            fontStyle = FontStyle.Italic,
            fontSize = fontSize.sp,
            letterSpacing = 0.3.sp,
            color = Color(0xFFF6EAFF)
        )
        val textModifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 18.dp)
        // Poster placeholders skip the glow: there can be many of them while a row loads
        if (glow) {
            NeonText(
                cacheGlow = false,
                text = title,
                modifier = textModifier,
                style = textStyle.copy(shadow = Shadow(color = accent, blurRadius = 22f)),
                textAlign = TextAlign.Center,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                glow = { 0.55f + 0.45f * lit.value }
            )
        } else {
            Text(
                text = title,
                modifier = textModifier,
                style = textStyle,
                textAlign = TextAlign.Center,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * How lit a neon sign is, from 0 (idle) to 1 (fully on). When [focused] turns true it
 * flickers on like a real tube. Read it in the draw phase so it never recomposes.
 */
@Composable
fun rememberNeonLit(focused: Boolean, enabled: Boolean = true): State<Float> {
    val lit = remember { Animatable(if (focused) 1f else 0f) }
    LaunchedEffect(focused, enabled) {
        if (!enabled) return@LaunchedEffect
        if (focused) {
            lit.animateTo(1f, keyframes {
                durationMillis = 340
                0.15f at 0
                1f at 50
                0.3f at 100
                1f at 160
                0.75f at 230
                1f at 340
            })
        } else {
            lit.animateTo(0f, tween(240))
        }
    }
    return lit.asState()
}

object NeonAccents {
    val Magenta = Color(0xFFFF3D9A)
    val Cyan = Color(0xFF3EF0FF)

    private val known = mapOf(
        "netflix" to Color(0xFFFF2B3A),
        "hbo max" to Color(0xFF9D6BFF),
        "max" to Color(0xFF9D6BFF),
        "disney+" to Color(0xFF3D8BFF),
        "prime video" to Color(0xFF2FC4FF),
        "apple tv+" to Color(0xFFE6E8F2),
        "skyshowtime" to Color(0xFFD45BFF),
        "paramount+" to Color(0xFF4D7CFF),
        "crunchyroll" to Color(0xFFFF8A3D),
        "viaplay" to Color(0xFFFF4D8D),
        "action" to Color(0xFFFF5A3D),
        "comedy" to Color(0xFFFFD36B),
        "sci-fi" to Color(0xFF3EF0FF),
        "horror" to Color(0xFFFF2E4D),
        "thriller" to Color(0xFFB24BFF),
        "drama" to Color(0xFFFF6FB5),
        "animation" to Color(0xFF86FF6A),
        "crime" to Color(0xFFFF8A3D),
        "adventure" to Color(0xFF3DFFB0),
        "fantasy" to Color(0xFFC38CFF),
        "romance" to Color(0xFFFF7AA8),
        "mystery" to Color(0xFF7B7BFF),
        "family" to Color(0xFF6AE3FF),
        "documentary" to Color(0xFFE8F6FF),
        "anime" to Color(0xFFFF6FB5)
    )
    private val palette = listOf(Magenta, Cyan, Color(0xFFFFD36B), Color(0xFFB58CFF), Color(0xFF86FF6A), Color(0xFFFF8A3D))

    fun forTitle(title: String): Color {
        val key = title.trim().lowercase()
        return known[key] ?: palette[(key.hashCode() and Int.MAX_VALUE) % palette.size]
    }
}

/**
 * The glass themes' card for a title without a picture: deep water lit faintly in the title's
 * colour from above, and the title set plainly in white.
 */
/**
 * Neon Tokyo OS: a title with no art is set as a poster in type, as a printed one-sheet would
 * be: the name large in the display face low on the card, over the look's own light, what it is
 * and its year under it, and a short rule above in the title's colour (the plain grey-violet tile
 * with the name in body type read as a card that had failed to load, critic film round 19).
 */
@Composable
private fun OsTypePoster(title: String, caption: String?, modifier: Modifier) {
    val accent = remember(title) { NeonAccents.forTitle(title) }
    val look = androidx.tv.material3.MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val ground = Brush.verticalGradient(
                    0f to lerp(Color(0xFF12304A), look, 0.34f),
                    0.55f to lerp(Color(0xFF0B1E33), accent, 0.12f),
                    1f to Color(0xFF060F1C)
                )
                val light = Brush.radialGradient(
                    colors = listOf(lerp(look, Color.White, 0.4f).copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.08f),
                    radius = size.width * 1.1f
                )
                onDrawBehind {
                    drawRect(ground)
                    drawRect(light)
                }
            }
            .padding(start = 12.dp, end = 10.dp, bottom = 14.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        androidx.compose.foundation.layout.Column {
            Box(
                Modifier
                    .padding(bottom = 8.dp)
                    .size(width = 22.dp, height = 2.dp)
                    // (OS: the one cyan dash every no-picture card has, Up next's and the windows':
                    // lavender here beside pale cyan there, critic film round 41)
                    .background(
                        if (com.lumera.app.os.NeonOs.active) NeonPalette.Cyan.copy(alpha = 0.9f) else lerp(accent, Color.White, 0.25f),
                        androidx.compose.foundation.shape.RoundedCornerShape(1.dp)
                    )
            )
            // (a word too long for the card steps the name down rather than breaking inside it)
            var size by remember(title) { androidx.compose.runtime.mutableFloatStateOf(21f) }
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = com.lumera.app.ui.theme.GlassFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = size.sp,
                    lineHeight = (size * 1.12f).sp,
                    letterSpacing = (-0.2).sp,
                    color = Color(0xFFF4F9FF)
                ),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { r ->
                    if (size > 14f && (r.hasVisualOverflow || (0 until r.lineCount - 1).any { line ->
                            val end = r.getLineEnd(line)
                            end in 1 until title.length && !title[end - 1].isWhitespace() && !title[end].isWhitespace() && title[end - 1] != '-'
                        })) size -= 1f
                }
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    caption,
                    modifier = Modifier.padding(top = 5.dp),
                    style = TextStyle(
                        fontFamily = com.lumera.app.ui.theme.GlassFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.66f)
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GlassCardArt(title: String, fontSize: Int, maxLines: Int, modifier: Modifier) {
    val accent = remember(title) { NeonAccents.forTitle(title) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val water = Brush.verticalGradient(
                    0f to lerp(Color(0xFF16344F), accent, 0.22f),
                    1f to Color(0xFF071726)
                )
                val light = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = size.width * 0.9f
                )
                onDrawBehind {
                    drawRect(water)
                    drawRect(light)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // A word too long for the card steps the title down a size or two rather than breaking
        // inside it ("Zenday" / "a:", critic film round 5), as the search's names do
        var size by androidx.compose.runtime.remember(title, fontSize) { androidx.compose.runtime.mutableFloatStateOf(fontSize.toFloat()) }
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = 12.dp),
            style = TextStyle(
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = size.sp,
                lineHeight = (size * 1.2f).sp,
                color = Color(0xFFF2F8FF)
            ),
            textAlign = TextAlign.Center,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { r ->
                if (size > fontSize * 0.68f && (0 until r.lineCount - 1).any { line ->
                        val end = r.getLineEnd(line)
                        end in 1 until title.length && !title[end - 1].isWhitespace() && !title[end].isWhitespace() && title[end - 1] != '-'
                    }) size -= 1f
            }
        )
    }
}
