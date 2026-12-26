package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtNowPlaying

/*
 * Neon Tokyo OS: a live video with its chat in a column of its own beside it: the picture steps back
 * to the left, whole, with what it is under it, and the chat runs the screen's height at the right,
 * never over the picture (gap critic, 25 Dec: the floating chat covered a third of every stream).
 * "Chat's place" in the player's More puts it over the picture again.
 */

/** Neon Tokyo OS: the chat stands beside the picture, not over it (kept: [com.lumera.app.youtube.YtSettings.chatBeside]). */
internal val chatBesideOn = androidx.compose.runtime.mutableStateOf(true)
/** Neon Tokyo OS: Shorts go on by themselves ([com.lumera.app.youtube.YtSettings.shortsFlow]). */
internal val shortsFlowOn = androidx.compose.runtime.mutableStateOf(false)

// (on the pages' own keylines at both sides: looks critic round 44, m-106; the picture's foot then
// clears the deck's large Pause, which stood 11 px into it, m-107)
internal val BESIDE_LEFT = 56.dp
internal val BESIDE_TOP = 36.dp
internal val BESIDE_RIGHT = 56.dp
internal val BESIDE_CHAT = 320.dp
private val BESIDE_GAP = 22.dp
/** The picture beside its chat, on the OS's 960 dp screen. */
internal val BESIDE_WIDTH = 506.dp
internal val BESIDE_HEIGHT = 285.dp
/** With the controls away the picture and its words stand this much lower, in the middle of the chat's height (looks critic round 46, m-106: a third of the screen lay empty under them). */
internal val BESIDE_LOWER = 40.dp
private val BESIDE_CORNER = 16.dp
/** From the screen's foot to the picture's: the chat ends there too while the deck is up. */
internal val BESIDE_FOOT = 540.dp - BESIDE_TOP - BESIDE_HEIGHT

/** How large the picture stands beside its chat, of the screen's width. */
internal fun besideScale(w: Float, density: Float): Float =
    if (w <= 0f) 1f else ((w - (BESIDE_LEFT + BESIDE_GAP + BESIDE_CHAT + BESIDE_RIGHT).value * density) / w).coerceIn(0.4f, 1f)

/**
 * The player's picture where it stands: beside its chat ([aside] 0 to 1), or in the frame of the page
 * to browse ([shown], [deep]), gliding from one straight to the other. [low]: the controls are away, 0 to 1 ([BESIDE_LOWER]).
 */
internal fun GraphicsLayerScope.intoPlace(aside: Float, shown: Float, deep: Float, low: Float = 0f) {
    if (aside <= 0f) { intoWatchFrame(shown, deep); return }
    val f = watchFrame(size.width, size.height, density, 1f, deep)
    fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    val s = mix(mix(1f, besideScale(size.width, density), aside), f.scale, shown)
    scaleX = s
    scaleY = s
    transformOrigin = TransformOrigin(0f, 0f)
    translationX = mix(BESIDE_LEFT.toPx() * aside, f.left, shown)
    translationY = mix((BESIDE_TOP.toPx() + BESIDE_LOWER.toPx() * low) * aside, f.top, shown)
    shape = RoundedCornerShape(BESIDE_CORNER.toPx() * maxOf(aside, shown) / s)
    clip = true
}

/** What plays, right under the picture beside its chat, while the controls are away. */
@Composable
internal fun BoxScope.BesideTitle(now: YtNowPlaying, shown: Boolean) {
    AnimatedVisibility(
        shown && now.title.isNotBlank(), enter = fadeIn(tween(260, delayMillis = 160)), exit = fadeOut(tween(120)),
        // (24 dp under the picture's foot: far below it the words read as someone else's; looks critic round 44, m-106)
        modifier = Modifier.align(Alignment.TopStart).padding(start = BESIDE_LEFT, top = BESIDE_TOP + BESIDE_LOWER + BESIDE_HEIGHT + 24.dp).width(BESIDE_WIDTH)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            val who = now.channel.trim()
            Box(Modifier.size(48.dp).clip(CircleShape).background(androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(who.ifBlank { "?" }), Color.Black, 0.3f)), contentAlignment = Alignment.Center) {
                Text(who.take(1).uppercase(), style = Yt.body(20.sp, Color.White, FontWeight.SemiBold))
                now.channelAvatar?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
            }
            Spacer(Modifier.width(16.dp))
            Column {
                CutText(playerTitle(now.title), style = YtType.headline(22.sp).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = listOf(who, now.views.trim(), osDate(now.published).trim()).filter { it.isNotEmpty() }.joinToString("  \u00B7  ")
                if (line.isNotEmpty()) CutText(line, style = Yt.body(14.sp, Yt.Muted, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
            }
        }
    }
}
