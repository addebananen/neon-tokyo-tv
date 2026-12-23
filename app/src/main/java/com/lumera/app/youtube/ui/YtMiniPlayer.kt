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
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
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
fun YtMiniPlayer(growing: Boolean, onGrown: () -> Unit, preferUp: Boolean = false) {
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
        // Neon Tokyo OS: the window steps out of the way of what you're looking at. Focus on a card
        // under it sends it up to the top corner; focus on one under the top corner brings it down
        // again (looks critic round 7: it sat over the last cards of a row and the search's results)
        val wPx = with(density) { w.toPx() }
        val hPx = with(density) { h.toPx() }
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val rise = (screenH - 2 * padPx - hPx).coerceAtLeast(0f)
        var up by remember { androidx.compose.runtime.mutableStateOf(preferUp) }
        // (Neon Tokyo OS: a channel's page has its head's empty top corner, and its rows fill the
        // foot: the window waits up there; whole-OS critic round 53 found it over the Videos row)
        LaunchedEffect(preferUp) { if (preferUp && !up) { up = true; android.util.Log.i("YtPlayer", "mini: up, a page with room at the top") } }
        if (com.lumera.app.os.NeonOs.active) LaunchedEffect(wPx, hPx, screenW, screenH) {
            val room = with(density) { 10.dp.toPx() }
            val low = androidx.compose.ui.geometry.Rect(screenW - padPx - wPx - room, screenH - padPx - hPx - room, screenW, screenH)
            val high = androidx.compose.ui.geometry.Rect(screenW - padPx - wPx - room, 0f, screenW, padPx + hPx + room)
            androidx.compose.runtime.snapshotFlow { YtFocusSpot.rect }.collect { r ->
                if (r == null) return@collect
                if (!up && r.overlaps(low)) { up = true; android.util.Log.i("YtPlayer", "mini: up, out of the focused card's way") }
                else if (up && r.overlaps(high)) { up = false; android.util.Log.i("YtPlayer", "mini: down, out of the focused card's way") }
            }
        }
        val hop by androidx.compose.animation.core.animateFloatAsState(if (up && !growing) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 320f), label = "miniHop")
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
                    translationY = padPx * (1f - v) - rise * hop * v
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
                // (the corner's own surface starts empty, and a paused video sends it no frame: the
                // video's still stands in until the first frame is drawn there, never a black slab
                // as it shrinks; looks critic round 8, shot m-88)
                // (each video its own: the next video in the corner showed black until its frame;
                // function critic round 8; a video already running when it came is taken as drawn)
                var framed by remember(v?.id) { androidx.compose.runtime.mutableStateOf(false) }
                LaunchedEffect(v?.id) { kotlinx.coroutines.delay(1_500); if (player.isPlaying) framed = true }
                androidx.compose.runtime.DisposableEffect(player, v?.id) {
                    val l = object : androidx.media3.common.Player.Listener {
                        override fun onRenderedFirstFrame() { framed = true }
                    }
                    player.addListener(l)
                    onDispose { player.removeListener(l) }
                }
                val still by androidx.compose.animation.core.animateFloatAsState(if (framed) 0f else 1f, tween(if (framed) 260 else 0), label = "miniStill")
                if (problem == null && v != null && still > 0.01f) coil.compose.AsyncImage(
                    v.thumb ?: "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg", null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = still }
                )
                // (what plays, and the way back to it, on a pool at the window's foot: the corner
                // had no name of its own; looks critic round 5. Only once it sits in the corner)
                if (problem == null && v != null) Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .graphicsLayer { alpha = ((p.value - 0.75f) / 0.25f).coerceIn(0f, 1f) }
                        .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f)))
                        .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 8.dp)
                ) {
                    Column {
                        // (the end's countdown shows here too, as it does over the whole player:
                        // function critic round 6 found the next video starting unannounced in the corner)
                        val cd = now.countdown
                        androidx.compose.foundation.text.BasicText(
                            if (cd != null) "Up next in ${countdownLeft(cd)} s  \u00B7  ${cd.next.title}" else now.title.ifBlank { v.title },
                            style = Yt.body(12.sp, if (cd != null) Yt.Sun else Color.White, androidx.compose.ui.text.font.FontWeight.Medium),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        // (the way back shown a while as the video settles in the corner, then the
                        // name alone: Up moves the focus in the page under it until it is at the
                        // top, and looks critic round 8 found the hint up while Up walked a grid)
                        var hint by remember { androidx.compose.runtime.mutableStateOf(true) }
                        LaunchedEffect(Unit) { kotlinx.coroutines.delay(6_500); hint = false }
                        androidx.compose.animation.AnimatedVisibility(
                            hint,
                            enter = androidx.compose.animation.fadeIn(tween(200)) + androidx.compose.animation.expandVertically(tween(240)),
                            exit = androidx.compose.animation.fadeOut(tween(260)) + androidx.compose.animation.shrinkVertically(tween(320))
                        ) {
                            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                                Box(Modifier.background(Color.White.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                    androidx.compose.foundation.text.BasicText("Up", style = Yt.body(10.sp, Color.White.copy(alpha = 0.9f), androidx.compose.ui.text.font.FontWeight.Medium))
                                }
                                androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                                androidx.compose.foundation.text.BasicText("Full screen", style = Yt.body(11.sp, Color.White.copy(alpha = 0.78f)), maxLines = 1)
                            }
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
/**
 * Neon Tokyo OS: where the card in focus stands on the screen (in the window's own pixels), so the
 * corner video can step out of its way. Set by [ytFocusSpot]; null when no card has the focus.
 */
internal object YtFocusSpot {
    var rect by androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    internal var owner: Any? = null
}

/** Neon Tokyo OS: tells [YtFocusSpot] where this item is while it has the focus. */
internal fun Modifier.ytFocusSpot(focused: Boolean): Modifier = if (!com.lumera.app.os.NeonOs.active) this else this.composed {
    val me = remember { Any() }
    val where = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    androidx.compose.runtime.DisposableEffect(focused) {
        if (focused) where[0]?.takeIf { it.isAttached }?.let { YtFocusSpot.owner = me; YtFocusSpot.rect = it.boundsInRoot() }
        onDispose { if (YtFocusSpot.owner === me) { YtFocusSpot.owner = null; YtFocusSpot.rect = null } }
    }
    this.then(Modifier.onGloballyPositioned { c ->
        where[0] = c
        if (focused) { YtFocusSpot.owner = me; YtFocusSpot.rect = c.boundsInRoot() }
    })
}

/** Neon Tokyo OS: whole seconds left of [cd], kept up to date while it shows. */
@Composable
private fun countdownLeft(cd: com.lumera.app.youtube.YtCountdown): Long {
    fun left() = ((cd.at - android.os.SystemClock.uptimeMillis() + 999) / 1000L).coerceAtLeast(0L)
    val left by androidx.compose.runtime.produceState(left(), cd) {
        while (true) { value = left(); kotlinx.coroutines.delay(250) }
    }
    return left
}

private const val WIDTH = 0.28f
private val PAD = 36.dp
private val CORNER = 18.dp
