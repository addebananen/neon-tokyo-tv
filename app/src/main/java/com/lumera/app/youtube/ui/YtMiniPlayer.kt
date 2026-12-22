package com.lumera.app.youtube.ui

import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import com.lumera.app.youtube.YtPlayback

/**
 * Neon Tokyo OS: the video in the bottom-right corner while you browse for more (Back from a
 * playing video). The same player and the same kind of video surface as the full player, only
 * smaller: it shrinks there from the whole screen on a spring and grows back on [growing] before
 * the full player takes over. Never takes the focus; Play/Pause runs it, Up from the top of the
 * page brings it back to the whole screen, Back on the Home tab closes it.
 */
@Composable
fun YtMiniPlayer(growing: Boolean, onGrown: () -> Unit) {
    val context = LocalContext.current
    val player = remember { YtPlayback.player(context) }
    val grown by rememberUpdatedState(onGrown)
    // 0: the whole screen, 1: in the corner
    val p = remember { Animatable(0f) }
    LaunchedEffect(growing) {
        if (growing) {
            p.animateTo(0f, tween(260))
            grown()
        } else {
            p.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 260f))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = maxWidth * WIDTH
        val h = w * 9f / 16f
        val full = maxWidth / w
        val padPx = with(density) { PAD.toPx() }
        val shape = RoundedCornerShape(CORNER)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(PAD)
                .size(w, h)
                .graphicsLayer {
                    val v = p.value
                    val s = full + (1f - full) * v
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(1f, 1f)
                    // Pinned to the corner of the screen when whole, to the padded corner when small
                    translationX = padPx * (1f - v)
                    translationY = padPx * (1f - v)
                    this.shape = RoundedCornerShape(CORNER * v)
                    clip = true
                    shadowElevation = 24.dp.toPx() * v
                }
                .drawWithContent {
                    drawContent()
                    // A glass rim: light along the top edge, a thin bright line all around
                    val v = p.value
                    if (v > 0.05f) {
                        val r = CORNER.toPx()
                        val line = 1.5.dp.toPx()
                        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f * v), 0.3f to Color.Transparent))
                        drawRoundRect(
                            Brush.linearGradient(listOf(Color.White.copy(alpha = 0.6f * v), Color(0xFFFF3355).copy(alpha = 0.45f * v), Color.White.copy(alpha = 0.2f * v))),
                            topLeft = Offset(line / 2, line / 2),
                            size = Size(size.width - line, size.height - line),
                            cornerRadius = CornerRadius(r - line / 2),
                            style = Stroke(line)
                        )
                    }
                }
                // (an upright video leaves bars at its sides: black, not the cards showing through; critic round 4)
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    (android.view.LayoutInflater.from(ctx).inflate(com.lumera.app.R.layout.yt_player_view, null) as PlayerView).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        subtitleView?.visibility = android.view.View.GONE
                        this.player = player
                    }
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize()
            )
            // Neon Tokyo OS: a video that can't play keeps its picture in the corner, with what
            // happened on it, never a black slab (round 44); Up brings back the whole player,
            // where Try again is
            if (com.lumera.app.os.NeonOs.active) {
                val now by YtPlayback.state.collectAsState()
                val problem = now.problem
                val v = now.video
                // (what plays, and the way back to it, on a pool at the window's foot: the corner
                // had no name of its own; looks critic round 5. Only once it sits in the corner)
                if (problem == null && v != null) Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .graphicsLayer { alpha = ((p.value - 0.75f) / 0.25f).coerceIn(0f, 1f) }
                        .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f)))
                        .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 8.dp)
                ) {
                    Column {
                        androidx.compose.foundation.text.BasicText(
                            now.title.ifBlank { v.title },
                            style = Yt.body(12.sp, Color.White, androidx.compose.ui.text.font.FontWeight.Medium),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                            Box(Modifier.background(Color.White.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                androidx.compose.foundation.text.BasicText("Up", style = Yt.body(10.sp, Color.White.copy(alpha = 0.9f), androidx.compose.ui.text.font.FontWeight.Medium))
                            }
                            androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                            androidx.compose.foundation.text.BasicText("Full screen", style = Yt.body(11.sp, Color.White.copy(alpha = 0.78f)), maxLines = 1)
                        }
                    }
                }
                if (problem != null && v != null) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        coil.compose.AsyncImage(
                            v.thumb ?: "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg", null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 12.dp)) {
                            androidx.compose.foundation.text.BasicText(
                                "Can\u2019t play this video",
                                style = Yt.body(14.sp, Color.White, androidx.compose.ui.text.font.FontWeight.Medium),
                                maxLines = 1
                            )
                            // (the key in its chip, then the word, as every hint in the OS: round 46)
                            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                Box(Modifier.background(Color.White.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                    androidx.compose.foundation.text.BasicText("Up", style = Yt.body(10.sp, Color.White.copy(alpha = 0.9f), androidx.compose.ui.text.font.FontWeight.Medium))
                                }
                                androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                                androidx.compose.foundation.text.BasicText("Try again", style = Yt.body(12.sp, Color.White.copy(alpha = 0.78f)), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The corner window's width, of the screen's: about a thirteenth of the screen's area (looks
 * critic round 5: at 0.36 it covered two or three cards and their names).
 */
private const val WIDTH = 0.28f
private val PAD = 36.dp
private val CORNER = 18.dp
