package com.lumera.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import com.lumera.app.ui.home.osRestHeightInView
import com.lumera.app.ui.motion.neonFocus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Glow
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.compose.material3.Text
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import coil.compose.AsyncImage
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Scale
import com.lumera.app.ui.theme.LocalRoundCorners
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.theme.glassLift
import com.lumera.app.ui.theme.isGlass

/**
 * ============================================================================
 * LUMERA CARD - Netflix-Grade Optimized Media Card
 * ============================================================================
 * 
 * Optimizations applied:
 * 1. AsyncImage instead of SubcomposeAsyncImage (reduces recomposition)
 * 2. Simple zIndex switch instead of per-card animation (reduces CPU overhead)
 * 3. Hardware layer only when focused (GPU acceleration where needed)
 * 4. Fixed poster size for consistent cache hits
 * 5. Minimal crossfade for smooth transitions without jank
 * ============================================================================
 */
@OptIn(ExperimentalTvMaterial3Api::class)
val LocalWatchedIds = compositionLocalOf { emptySet<String>() }

/**
 * Neon Tokyo OS: the cards inside grow to the right only, their left edge where it stood (a top
 * list's poster beside its numeral: grown from its middle it covered the "1", critic film round 11).
 */
/** What a title is and its year, for a poster set in type: "Series  ·  2026", "Film  ·  1999". */
internal fun osArtCaption(type: String?, releaseInfo: String?): String? {
    val what = when (type?.lowercase()) { "movie" -> "Film"; "series" -> "Series"; "tv" -> "Channel"; else -> null }
    val year = releaseInfo?.let { Regex("(19|20)\\d{2}").find(it)?.value }
    return listOfNotNull(what, year).joinToString("  ·  ").ifEmpty { null }
}

internal val LocalCardPinLeft = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun LumeraCard(
    title: String,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    isWatched: Boolean = false,
    hasNewEpisode: Boolean = false,
    badge: String? = null,
    onFocused: (() -> Unit)? = null,
    /** What the title is, for a poster set in type when it has no art: "Series  ·  2026". */
    artCaption: String? = null,
    /** Neon Tokyo OS: the title's id, for the corner someone at home folded on it ([OsFolds]). */
    foldId: String? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    // Where the card sits, so a pick can fly the poster into its page
    val flightAnchor = remember { com.lumera.app.ui.components.PosterFlight.Anchor() }
    val glowColor = MaterialTheme.colorScheme.primary
    val roundCorners = LocalRoundCorners.current
    val glass = isGlass

    // Shape based on user preference
    val cardShape = if (!roundCorners) RectangleShape else if (glass) RoundedCornerShape(Glass.CardCorner) else RoundedCornerShape(12.dp)
    val focusedCardShape = if (!roundCorners) RectangleShape else if (glass) cardShape else RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .width(140.dp)
            .aspectRatio(2f / 3f)
            .zIndex(if (isFocused) 10f else 0f)
            // (lists scroll by the poster's own height, not its lifted, tipped layer's)
            .then(if (com.lumera.app.ui.motion.NeonMotion.enabled) Modifier.osRestHeightInView(lift = 1.08f, pinLeft = LocalCardPinLeft.current) else Modifier)
            .then(
                when {
                    // Neon Tokyo OS: the poster tips, catches the light and breathes (NeonMotion)
                    // (a lift of 1.08 and a glow that keeps within a row's room: at 1.12 with a 26 dp
                    // shadow the poster in focus reached the next row's heading and its glow was cut
                    // square by the row, critic round 2)
                    // (8 dp: at 14 the glow under a poster reached past the next row's head, pink
                    // behind "Coming soon" in Neon Night, critic film rounds 62 to 64)
                    com.lumera.app.ui.motion.NeonMotion.enabled -> Modifier.neonFocus(isFocused, cardShape, lift = 1.08f, glow = MaterialTheme.colorScheme.primary, shadow = 8.dp, pinLeft = LocalCardPinLeft.current)
                    glass -> Modifier.glassLift(isFocused, cardShape)
                    else -> Modifier.graphicsLayer { clip = false }
                }
            )
            .onPlaced { flightAnchor.coordinates = it }
    ) {
        Surface(
            onClick = {
                com.lumera.app.ui.components.PosterFlight.launch(posterUrl, flightAnchor)
                onClick()
            },
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused?.invoke()
                },
            shape = ClickableSurfaceDefaults.shape(
                shape = cardShape,
                focusedShape = focusedCardShape
            ),
            // On glass the card lifts by itself (glassLift), with no ring and no bloom
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (glass || com.lumera.app.ui.motion.NeonMotion.enabled) 1f else 1.05f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                contentColor = Color.White
            ),
            border = if (glass) ClickableSurfaceDefaults.border() else ClickableSurfaceDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(2.dp, glowColor),
                    shape = focusedCardShape
                )
            ),
            // Neon bloom around the focused card only, one shadow on screen at a time
            glow = if (glass) ClickableSurfaceDefaults.glow() else ClickableSurfaceDefaults.glow(
                focusedGlow = Glow(elevationColor = glowColor.copy(alpha = 0.55f), elevation = 12.dp)
            )
        ) {
            val context = LocalContext.current
            
            // Remembered ImageRequest to prevent recreation during recomposition
            val imageRequest = remember(posterUrl) {
                ImageRequest.Builder(context)
                    .data(posterUrl)
                    .crossfade(false) // No crossfade - eliminates animation overhead during scroll
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .scale(Scale.FILL)
                    .size(280, 420) // Fixed size for consistent cache hits
                    .allowHardware(true) // GPU-accelerated bitmaps
                    .build()
            }
            
            Box(modifier = Modifier.fillMaxSize()) {
                // Neon title card until the poster arrives, and for titles that have no poster.
                // A poster already in memory shows at once, so its card skips the art.
                var posterLoaded by remember(posterUrl) {
                    mutableStateOf(posterUrl != null && context.imageLoader.memoryCache?.get(MemoryCache.Key(posterUrl)) != null)
                }
                // (a poster that will not come, its link dead, counts as none)
                var posterFailed by remember(posterUrl) { mutableStateOf(false) }
                if (!posterLoaded) {
                    NeonCardArt(
                        title = title,
                        focused = isFocused,
                        glow = false,
                        fontSize = 15,
                        maxLines = 4,
                        artless = posterUrl.isNullOrBlank() || posterFailed,
                        caption = artCaption,
                        modifier = Modifier.clip(cardShape)
                    )
                }
                // AsyncImage is lighter than SubcomposeAsyncImage - no subcomposition overhead
                AsyncImage(
                    model = imageRequest,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    onSuccess = { posterLoaded = true },
                    onError = { posterFailed = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(cardShape)
                )

                // Watched badge — corner triangle with checkmark
                if (isWatched && com.lumera.app.os.NeonOs.active) {
                    // Neon Tokyo OS: a round cyan badge with a dark tick, 8 dp in at the top
                    // right as the day chips are: a thin white tick on a pale folded corner hardly
                    // read and looked like no other mark, critic film round 32
                    Canvas(
                        modifier = Modifier
                            // (low on the right, off the poster's own title and the folded corner,
                            // critic film round 72; over the line of how far it has come)
                            .align(Alignment.BottomEnd)
                            .padding(bottom = if (progress > 0f) 14.dp else 8.dp, end = 8.dp)
                            .size(22.dp)
                    ) {
                        drawCircle(Color.Black.copy(alpha = 0.35f), radius = size.minDimension / 2f + 1.5.dp.toPx())
                        drawCircle(com.lumera.app.os.OsOn.lit)
                        val st = 2.2.dp.toPx()
                        val w = size.width
                        drawPath(
                            androidx.compose.ui.graphics.Path().apply {
                                moveTo(w * 0.28f, w * 0.52f); lineTo(w * 0.44f, w * 0.68f); lineTo(w * 0.73f, w * 0.36f)
                            },
                            Color(0xFF06101F),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(st, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                        )
                    }
                } else if (isWatched) {
                    val badgeColor = MaterialTheme.colorScheme.primary
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(28.dp)
                    ) {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(size.width, 0f)
                            lineTo(0f, 0f)
                            lineTo(size.width, size.height)
                            close()
                        }
                        drawPath(path, badgeColor)
                    }
                    Text(
                        "✓",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 1.dp, end = 2.dp)
                    )
                }

                if (foldId != null && com.lumera.app.os.NeonOs.box) com.lumera.app.ui.home.OsFolds.cornerOf(foldId)?.let { f ->
                    // (it folds as one looks, once the menu that did it has gone)
                    val at = remember(f.by, f.at) { System.currentTimeMillis() - f.at < 2_000L }
                    val open = remember(f.by, f.at) { androidx.compose.animation.core.Animatable(if (at && !com.lumera.app.os.OsAccess.reduceMotion) 0f else 1f) }
                    androidx.compose.runtime.LaunchedEffect(f.by, f.at) { open.animateTo(1f, androidx.compose.animation.core.tween(460, delayMillis = 260)) }
                    com.lumera.app.ui.home.OsFoldedCorner(f.colour, 34.dp, Modifier.align(Alignment.TopEnd)) { open.value }
                }

                // New episode badge for next-up items
                if (hasNewEpisode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "+1",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                    }
                }

                // Smart start page label: the episode that is new, or the title's place in a top list
                if (!badge.isNullOrBlank()) {
                    // Neon Tokyo OS: low on the left and a little see-through, off the poster's own title
                    val os = com.lumera.app.os.NeonOs.active
                    // (a day to come stands at the poster's top, its own night there: at the foot
                    // it covered the title art, "Golmaal 5", critic film round 29)
                    val atTop = os && badge.startsWith(com.lumera.app.os.OsComingSoon.TOP)
                    // The poster's foot goes to night under the chip, so the poster's own small
                    // print (dates, credits) never runs into it
                    if (os) Box(
                        Modifier
                            .align(if (atTop) Alignment.TopCenter else Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(if (atTop) 0.22f else 0.3f)
                            .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                                if (atTop) listOf(Color.Black.copy(alpha = 0.7f), Color.Black.copy(alpha = 0.35f), Color.Transparent)
                                else listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.85f))
                            ))
                    )
                    // Neon Tokyo OS: a place in a top list is its number, large, on the poster's
                    // night foot, as the TV apps' top charts write it (critic round 0: "#1" in a
                    // small outlined chip read weakly over the poster's own small print)
                    val rank = badge.removePrefix("#").takeIf { os && badge.startsWith("#") && it.isNotEmpty() && it.all { c -> c.isDigit() } }
                    if (rank != null) Text(
                        rank,
                        color = Color.White,
                        fontSize = 44.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        letterSpacing = (-2).sp,
                        lineHeight = 44.sp,
                        style = androidx.compose.ui.text.TextStyle(
                            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.7f), androidx.compose.ui.geometry.Offset(0f, 2f), 14f)
                        ),
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 8.dp, bottom = if (progress > 0f) 10.dp else 2.dp)
                    ) else Box(
                        modifier = Modifier
                            .align(if (os && !atTop) Alignment.BottomStart else Alignment.TopStart)
                            .padding(start = 5.dp, top = 5.dp, end = 5.dp, bottom = if (os && progress > 0f) 12.dp else 5.dp)
                                                        .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(7.dp))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (isFocused) 0.95f else 0.6f), RoundedCornerShape(7.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        // (on one line, a step smaller on a narrow poster: a search cell's "In
                        // cinemas" wrapped and showed "In" alone, critic film round 46)
                        var chipStep by remember(badge) { mutableStateOf(0) }
                        Text(
                            badge.removePrefix(com.lumera.app.os.OsComingSoon.TOP),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall.let { s -> if (chipStep > 0) s.copy(fontSize = s.fontSize * (1f - 0.08f * chipStep), letterSpacing = 0.sp) else s },
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            onTextLayout = { r -> if (r.hasVisualOverflow && chipStep < 3) chipStep++ }
                        )
                    }
                }

                // Progress bar overlay for Continue Watching items
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(Color.White.copy(0.3f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
    }
}