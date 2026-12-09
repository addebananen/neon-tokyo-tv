package com.lumera.app.launcher

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.domain.ContinueEntry
import com.lumera.app.ui.motion.kenBurns
import com.lumera.app.ui.motion.lightLeak
import com.lumera.app.ui.motion.riseIn
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: the Top Shelf, as on Apple TV. With the Neon Tokyo tile in focus the whole
 * picture behind Home becomes what you were watching: its artwork drifting closer, its title
 * over the open sky above the tabs, how far you got, and every seven seconds the next one in a
 * slow dissolve. Leaving the tile brings the home film back. Drawn under the glass, which blurs
 * it like anything else behind the tiles; nothing here takes the focus.
 */
@Composable
internal fun TopShelf(entries: List<ContinueEntry>?, shown: Boolean, tabsTop: Dp, accent: Color, ignite: () -> Float) {
    // Artwork that would not load is left out, and the shelf waits for a picture before it shows
    var failed by remember { mutableStateOf(emptySet<String>()) }
    var loaded by remember { mutableStateOf(emptySet<String>()) }
    var noLogo by remember { mutableStateOf(emptySet<String>()) }
    val list = entries.orEmpty()
        .filter { (!it.background.isNullOrBlank() || !it.poster.isNullOrBlank()) && it.id !in failed }
        .take(MAX)
    val wanted = shown && list.isNotEmpty()
    val on by animateFloatAsState(if (wanted) 1f else 0f, tween(if (wanted) 650 else 420), label = "shelf")
    if (on == 0f && !wanted) return
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(wanted, list.size) {
        if (!wanted) return@LaunchedEffect
        index = 0
        while (list.size > 1) {
            delay(CYCLE_MS)
            index = (index + 1) % list.size
        }
    }
    val entry = list.getOrNull(index.coerceAtMost(list.lastIndex.coerceAtLeast(0))) ?: return
    val ready by animateFloatAsState(if (entry.id in loaded) 1f else 0f, tween(500), label = "shelfReady")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = on * ignite() }) {
        Crossfade(entry, animationSpec = tween(1_000), label = "shelfArt") { shown ->
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = shown.background?.takeIf { it.isNotBlank() } ?: shown.poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { loaded = loaded + shown.id },
                    onError = { failed = failed + shown.id },
                    modifier = Modifier.fillMaxSize().kenBurns().lightLeak(accent, durationMs = 6_500)
                )
            }
        }
        // The rows and the glass stay readable over any picture: clear sky on top, night below
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = ready }.drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.18f),
                        0.3f to Color.Black.copy(alpha = 0.12f),
                        0.42f to Color.Black.copy(alpha = 0.45f),
                        0.6f to Color.Black.copy(alpha = 0.72f),
                        1f to Color.Black.copy(alpha = 0.86f)
                    )
                )
                // Shade on the right, under the title (the clock keeps the left)
                drawRect(
                    Brush.horizontalGradient(
                        0.5f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.55f)
                    ),
                    size = Size(size.width, size.height * 0.45f)
                )
            }
        )
        // Title, where you are, and how far: over the sky on the right, just above the tabs
        Crossfade(entry, animationSpec = tween(500), label = "shelfText", modifier = Modifier.fillMaxSize().graphicsLayer { alpha = ready }) { shown ->
            Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = Side, top = (tabsTop - 132.dp).coerceAtLeast(96.dp))
                    .widthIn(max = 560.dp),
                horizontalAlignment = Alignment.End
            ) {
                Box(Modifier.height(72.dp).riseIn(80, shown.id), contentAlignment = Alignment.BottomEnd) {
                    if (!shown.logo.isNullOrBlank() && shown.id !in noLogo) {
                        AsyncImage(
                            model = shown.logo,
                            contentDescription = shown.name,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.BottomEnd,
                            onError = { noLogo = noLogo + shown.id },
                            modifier = Modifier.heightIn(max = 72.dp).widthIn(max = 340.dp)
                        )
                    } else {
                        BasicText(
                            shown.name,
                            style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.riseIn(200, shown.id), verticalAlignment = Alignment.CenterVertically) {
                    val where = episodeLabel(shown)
                    BasicText(
                        (if (shown.hasNewEpisode) "New episode" else "Continue watching") + (where?.let { "  ·  $it" } ?: ""),
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.92f))
                    )
                    if (shown.progress in 0.02f..0.98f) {
                        Spacer(Modifier.width(14.dp))
                        Box(
                            Modifier
                                .size(120.dp, 4.dp)
                                .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(2.dp))
                                .drawBehind {
                                    drawRoundRect(accent, size = Size(size.width * shown.progress, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                                }
                        )
                    }
                }
                if (list.size > 1) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        list.indices.forEach { i ->
                            val lit = i == index
                            Box(
                                Modifier
                                    .size(if (lit) 18.dp else 6.dp, 6.dp)
                                    .background(if (lit) Color.White else Color.White.copy(alpha = 0.35f), RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

/** The CI's preview: well-known films with Cinemeta's artwork, in place of a watch history. */
internal object TopShelfDemo {
    @Volatile var on = false
    val entries: List<ContinueEntry>
        get() = listOf(
            "tt0816692" to "Interstellar",
            "tt1375666" to "Inception",
            "tt0903747" to "Breaking Bad"
        ).mapIndexed { i, (id, name) ->
            ContinueEntry(
                id = id, type = if (i == 2) "series" else "movie", name = name,
                poster = "https://images.metahub.space/poster/medium/$id/img",
                background = "https://images.metahub.space/background/medium/$id/img",
                logo = "https://images.metahub.space/logo/medium/$id/img",
                progress = 0.25f + 0.2f * i, hasNewEpisode = false,
                season = if (i == 2) 3 else null, episode = if (i == 2) 7 else null,
                lastActivity = 0L
            )
        }
}

private const val MAX = 5
private const val CYCLE_MS = 7_000L
