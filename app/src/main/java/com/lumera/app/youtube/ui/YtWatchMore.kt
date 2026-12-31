package com.lumera.app.youtube.ui

import com.lumera.app.os.wordPool
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.os.osEn
import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.motion.osTrailingFade
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Neon Tokyo OS: more videos while one plays (Adrian, 2026-12-19: "scroll down and look for more
 * videos while watching"). Down from the player's controls: the video glides up into a frame at the
 * top right and keeps playing there, what it is stands on the left, and under it the rows to browse:
 * Up next, more from the channel, then Home's own rows. Going down the rows the frame grows smaller
 * so more of them show; Up from the first row (or Back) and the video is the whole screen again.
 * Picking a card plays it there.
 */

/** The frame's width, of the screen's, on the first row and further down. */
private const val FRAME_BIG = 0.46f
private const val FRAME_SMALL = 0.30f
private val FRAME_RIGHT = 56.dp
private val FRAME_TOP_BIG = 36.dp
private val FRAME_TOP_SMALL = 28.dp
private val FRAME_CORNER = 16.dp
private val GUTTER = 56.dp

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Where the playing video stands while browsing, in px of the screen ([shown] 0: the whole screen). */
internal class WatchFrame(val left: Float, val top: Float, val width: Float, val height: Float, val scale: Float)

internal fun watchFrame(w: Float, h: Float, density: Float, shown: Float, deep: Float): WatchFrame {
    val target = mix(FRAME_BIG, FRAME_SMALL, deep)
    val s = 1f + (target - 1f) * shown
    val right = FRAME_RIGHT.value * density * shown
    val top = mix(FRAME_TOP_BIG.value, FRAME_TOP_SMALL.value, deep) * density * shown
    return WatchFrame(w - right - w * s, top, w * s, h * s, s)
}

/** The player's picture moved into the frame: scaled from the top right, rounded, still playing. */
internal fun GraphicsLayerScope.intoWatchFrame(shown: Float, deep: Float) {
    if (shown <= 0f) return
    val f = watchFrame(size.width, size.height, density, shown, deep)
    scaleX = f.scale
    scaleY = f.scale
    transformOrigin = TransformOrigin(1f, 0f)
    translationX = -FRAME_RIGHT.toPx() * shown
    translationY = f.top
    // (the layer is scaled after its shape is cut: the corner is drawn larger so it lands at 16 dp)
    shape = RoundedCornerShape(FRAME_CORNER.toPx() * shown / f.scale)
    clip = true
}

/**
 * Under the frame: the video's own picture, blurred into its colours, as YouTube's ambient light
 * (Adrian: never the dark of a black page behind it). Drawn under the player's surface.
 */
@Composable
internal fun BoxScope.WatchMoreBackdrop(video: YtVideo?, shown: () -> Float) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(Modifier.matchParentSize().graphicsLayer { alpha = shown() }) {
        Box(Modifier.matchParentSize().background(Yt.Deep))
        video?.let { v ->
            // Its light, not its picture: the video's strongest colour through the OS's one colour
            // floor (as YouTube's Ambient light and the game view take it), drawn as two soft
            // pools of that light, behind the frame and under the rows (round 47: the picture's
            // own colours, taken down and blurred, lit the page milk-chocolate brown, m-74)
            // (before round 47: its colours only, the still taken down to 8 x 5, no lettering)
            val light by produceState<Color?>(null, v.wideThumb) {
                value = runCatching { ambientOf(context, v.wideThumb) }.getOrNull() ?: Yt.GlowDeep
            }
            val shownLight by androidx.compose.animation.animateColorAsState(light ?: Yt.Deep, tween(600), label = "watchMoreLight")
            Box(
                Modifier.matchParentSize().drawBehind {
                    // (round 48: the light didn't show under the page's veils: deeper, its middle
                    // behind the frame where the veils are clear)
                    val c1 = Offset(size.width * 0.71f, size.height * 0.29f)
                    val r1 = size.width * 0.5f
                    drawCircle(Brush.radialGradient(0f to shownLight.copy(alpha = 0.82f), 0.5f to shownLight.copy(alpha = 0.36f), 1f to Color.Transparent, center = c1, radius = r1), r1, c1)
                    val c2 = Offset(size.width * 0.16f, size.height * 0.86f)
                    val r2 = size.width * 0.46f
                    scale(1.4f, 0.8f, pivot = c2) {
                        drawCircle(Brush.radialGradient(0f to shownLight.copy(alpha = 0.5f), 0.55f to shownLight.copy(alpha = 0.18f), 1f to Color.Transparent, center = c2, radius = r2), r2, c2)
                    }
                }
            )
        }
        // A light veil, deeper at the foot where the rows' words stand and on the left, behind
        // what plays
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.14f), 0.55f to Color.Black.copy(alpha = 0.3f), 1f to Color.Black.copy(alpha = 0.52f))
            )
        )
        Box(
            Modifier.matchParentSize().background(
                // (and a little from the right, so a pale picture doesn't leave that side washed
                // beside the frame: round 42)
                Brush.horizontalGradient(
                    0f to Yt.Deep.copy(alpha = 0.74f), 0.4f to Yt.Deep.copy(alpha = 0.46f), 0.62f to Color.Transparent,
                    0.78f to Color.Transparent, 1f to Yt.Deep.copy(alpha = 0.44f)
                )
            )
        )
    }
}

/** A picture's colours without its shapes: down to 16 x 9, then up again in steps, smoothly. */
internal object ColoursOnly : coil.transform.Transformation {
    // (8 x 5 since round 41: at 16 x 9 a thumbnail's big white lettering still left a pale patch
    // at the top left, over "Now playing")
    override val cacheKey = "colours-only-v2"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        var w = 8
        var h = 5
        var b = android.graphics.Bitmap.createScaledBitmap(input, w, h, true)
        while (w < 256) {
            w *= 2; h *= 2
            b = android.graphics.Bitmap.createScaledBitmap(b, w, h, true)
        }
        return b
    }
}

/**
 * Over the frame: its glass rim, what plays on the left, and the rows to browse under it.
 * [deep] is told when a row past the first has the focus (the frame then grows smaller).
 */
@Composable
internal fun BoxScope.WatchMore(
    now: YtNowPlaying,
    homeRows: () -> List<YtRow>,
    pos: () -> Long,
    dur: () -> Long,
    shown: () -> Float,
    deep: Animatable<Float, *>,
    onDeep: (Boolean) -> Unit,
    onPick: (YtVideo, List<YtVideo>) -> Unit
) {
    // A video that can't play keeps its picture in the frame, with what happened on it, never a
    // black pane (round 45, m-74/m-77); Up from the first row brings the whole player back, where
    // Try again is
    val failed = now.problem != null
    now.video?.takeIf { failed }?.let { v ->
        Box(
            Modifier
                .layout { m, c ->
                    val f = watchFrame(c.maxWidth.toFloat(), c.maxHeight.toFloat(), density, shown(), deep.value)
                    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(f.width.toInt().coerceAtLeast(1), f.height.toInt().coerceAtLeast(1)))
                    layout(c.maxWidth, c.maxHeight) { p.place(f.left.toInt(), f.top.toInt()) }
                }
                .graphicsLayer { alpha = shown(); shape = RoundedCornerShape(FRAME_CORNER); clip = true }
                .background(Color.Black)
        ) {
            AsyncImage(v.wideThumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Black.copy(alpha = 0.18f), 1f to Color.Black.copy(alpha = 0.8f))))
            // (and a pool of night right under the words, so the picture's own lettering, a "4K"
            // badge, never runs into them: round 46)
            Box(
                Modifier.fillMaxSize().drawBehind {
                    val c = Offset(size.width * 0.18f, size.height)
                    val r = size.width * 0.5f
                    scale(1f, 0.62f, pivot = c) {
                        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.62f), 0.6f to Color.Black.copy(alpha = 0.34f), 1f to Color.Transparent, center = c, radius = r), radius = r, center = c)
                    }
                }
            )
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 16.dp)) {
                // (round 48: its own "Up Try again" beside the page's "Up Full screen" gave Up two
                // meanings: the page's one hint now says Try again while the video can't play)
                // (round 51: still read on the picture's "4K": a tight pool right under the words too)
                Text("Can\u2019t play this video", maxLines = 1, style = Yt.body(17.sp, Color.White, androidx.compose.ui.text.font.FontWeight.Medium),
                    modifier = Modifier.wordPool(0.72f, padStart = 22.dp, padEnd = 44.dp, padY = 16.dp))
            }
        }
    }
    // The rim on the frame, light along its top as the OS's glass
    Canvas(Modifier.matchParentSize()) {
        val v = shown()
        if (v <= 0.02f) return@Canvas
        val f = watchFrame(size.width, size.height, this.density, v, deep.value)
        val r = FRAME_CORNER.toPx()
        val line = 1.5.dp.toPx()
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f * v), Color.White.copy(alpha = 0.16f * v)), startY = f.top, endY = f.top + f.height),
            topLeft = Offset(f.left + line / 2, f.top + line / 2),
            size = Size(f.width - line, f.height - line),
            cornerRadius = CornerRadius(r - line / 2),
            style = Stroke(line)
        )
    }
    BoxWithConstraints(Modifier.matchParentSize().graphicsLayer { alpha = shown() }) {
        val w = maxWidth
        val d = deep.value
        // What plays, left of the frame and as tall as it
        val frameW = w * mix(FRAME_BIG, FRAME_SMALL, d)
        val frameH = maxHeight * mix(FRAME_BIG, FRAME_SMALL, d)
        val top = mix(FRAME_TOP_BIG.value, FRAME_TOP_SMALL.value, d).dp
        // (what plays, until one walks among the cards: then the one in focus stands there, large,
        // and what plays is the line over it. The page is for choosing, and from a sofa the words
        // under the cards are small; critic of finding something to watch, 26 Dec, round 3)
        var card by remember { mutableStateOf<YtVideo?>(null) }
        var walked by remember { mutableStateOf(false) }
        CardReading(
            card, walked, { it.title.isNotBlank() },
            Modifier.padding(start = GUTTER, top = top).width(w - GUTTER - FRAME_RIGHT - frameW - 32.dp).height(frameH)
        ) { v ->
            if (v == null) NowPlayingInfo(
                now, pos, dur, compact = d > 0.5f, channelFade = (1f - d * 2f).coerceIn(0f, 1f), depth = d,
                modifier = Modifier.fillMaxSize()
            ) else CardInfo(v, playerTitle(now.title), pos, dur, bar = now.problem == null)
        }
        val rowsTop = top + frameH + 14.dp
        WatchRows(now, homeRows, onDeep, onPick, { v, f -> if (!f && card != null) walked = true; card = v }, Modifier.padding(top = rowsTop).fillMaxSize())
    }
}

/** The card in focus read out where what plays was: its title large, its facts under it, over them what plays now and how far it has come. */
@Composable
private fun CardInfo(v: YtVideo, playing: String, pos: () -> Long, dur: () -> Long, bar: Boolean) {
    val soft = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 12f)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        CutText(
            "Now playing  \u00B7  $playing", style = Yt.body(13.5.sp, Color.White.copy(alpha = 0.74f), androidx.compose.ui.text.font.FontWeight.Medium).copy(shadow = soft),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (bar) { Spacer(Modifier.height(8.dp)); WatchProgress(pos, dur) }
        Spacer(Modifier.weight(1f))
        Text(
            remember(v.title) { playerTitle(v.title) },
            style = YtType.headline(24.sp).copy(shadow = soft, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        val facts = remember(v) { com.lumera.app.youtube.HomeLead.facts(v) }
        if (facts.isNotBlank()) Text(facts, style = Yt.body(15.sp, Color.White.copy(alpha = 0.84f)).copy(shadow = soft), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun NowPlayingInfo(now: YtNowPlaying, pos: () -> Long, dur: () -> Long, compact: Boolean, modifier: Modifier, channelFade: Float = 1f, depth: Float = if (compact) 1f else 0f) {
    val soft = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 12f)
    // (looks critic round 35, m-94: the corner over the words stood empty beside the frame's top;
    // the channel's face and name now stand there, on the frame's top line, and leave the line
    // under the title to the views and the date. Only while the title takes two lines or fewer,
    // so the column never runs out of room)
    val who = now.channel.trim()
    val channelUp = !compact && who.isNotEmpty() && playerTitle(now.title).length <= 48
    Column(modifier, verticalArrangement = Arrangement.Bottom) {
        if (channelUp) {
            // (it fades as the frame shrinks, gone by the time the words step down: it popped
            // away half way; looks critic round 36)
            Box(Modifier.graphicsLayer { alpha = channelFade }) { WatchChannel(now, who, soft) }
            Spacer(Modifier.weight(1f))
        }
        Text(osEn("SPELAS NU", "NOW PLAYING"), style = YtType.eyebrow(11.sp).copy(color = Color.White.copy(alpha = 0.72f), shadow = soft))
        Spacer(Modifier.height(6.dp))
        CutText(
            playerTitle(now.title),
            // (lines of even length, never one word alone under a long first line: looks critic round 19, m-94)
            // (its size follows the frame's shrink, never a jump from 24 to 18 half way: looks critic round 37)
            style = YtType.headline((24f - 6f * depth.coerceIn(0f, 1f)).sp).copy(shadow = soft, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
            maxLines = if (compact) 2 else 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        fun metaOf(withChannel: Boolean) = listOf(if (withChannel) now.channel else "", now.views, osDate(now.published)).map { it.trim() }.filter { it.isNotBlank() }.joinToString("  ·  ")
        val metaStyle = Yt.body(14.sp, Color.White.copy(alpha = 0.84f)).copy(shadow = soft)
        // (the channel's name comes into the line as it leaves the corner, the two lines crossfading
        // round half way, not the line set again in one frame: looks critic round 37, m-94/m-95)
        val canUp = who.isNotEmpty() && playerTitle(now.title).length <= 48
        // (the channel's name opening in front of "views · date", which slides over for it: two
        // whole lines crossfading showed "views · date" twice, 90 px apart; looks critic round 38)
        if (canUp && metaOf(false).isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            val t = ((depth - 0.4f) / 0.2f).coerceIn(0f, 1f)
            if (t > 0f) Text(
                who + "  ·  ", style = metaStyle, maxLines = 1, softWrap = false,
                modifier = Modifier
                    .graphicsLayer { alpha = t; clip = true }
                    .layout { m, c ->
                        val p = m.measure(c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
                        val w = (p.width * t).toInt().coerceAtMost(c.maxWidth)
                        layout(w, p.height) { p.place(0, 0) }
                    }
            )
            CutText(metaOf(false), style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        else CutText(metaOf(true), style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // (round 49: an empty line under the words while the video can't play said nothing)
        if (now.problem == null) {
            Spacer(Modifier.height(14.dp))
            WatchProgress(pos, dur)
        }
        if (!compact) Column(
            // (it fades and folds away with the frame's shrink, gone by half way, so nothing over it
            // drops when it goes: looks critic round 37)
            Modifier
                .graphicsLayer { alpha = channelFade; clip = true }
                .layout { m, c ->
                    val p = m.measure(c)
                    layout(p.width, (p.height * channelFade).toInt()) { p.place(0, 0) }
                }
        ) {
            Spacer(Modifier.height(14.dp))
            // (round 47: "▲ FULL SCREEN" in spaced capitals was the one hint in the OS not said as
            // its key in a chip, then the word)
            KeyHint(osEn("Upp", "Up"), if (now.problem != null) osEn("Försök igen", "Try again") else osEn("Hela skärmen", "Full screen"))
            // (and some air under it before "Up next": looks critic round 27 read the two as cramped, m-94)
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** The channel's face (its initial on its colour until the picture comes) and its name. */
@Composable
private fun WatchChannel(now: YtNowPlaying, who: String, soft: Shadow) {
    val pic = now.channelAvatar ?: now.channelId?.let { ChannelPictures.of(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(who), Color(0xFF0A1222), 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            Text(who.take(1).uppercase(), style = Yt.body(15.sp, Color.White, androidx.compose.ui.text.font.FontWeight.SemiBold))
            if (pic != null) AsyncImage(
                coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current).data(pic).crossfade(200).build(), null,
                Modifier.matchParentSize().clip(CircleShape), contentScale = ContentScale.Crop
            )
        }
        Spacer(Modifier.width(12.dp))
        CutText(who, style = Yt.body(15.sp, Color.White.copy(alpha = 0.92f), androidx.compose.ui.text.font.FontWeight.Medium).copy(shadow = soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What to press, as every hint in the OS says it: the key in its chip, then the word. */
@Composable
private fun KeyHint(key: String, word: String, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Box(
            Modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
        ) { Text(key, style = Yt.body(11.sp, Color.White.copy(alpha = 0.9f), androidx.compose.ui.text.font.FontWeight.Medium)) }
        Spacer(Modifier.width(8.dp))
        Text(word, maxLines = 1, style = Yt.body(13.sp, Color.White.copy(alpha = 0.8f)).copy(shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 12f)))
    }
}

/** How far the video has come: a thin line in the look's glow and the time, read four times a second. */
@Composable
private fun WatchProgress(pos: () -> Long, dur: () -> Long) {
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { tick = pos(); com.lumera.app.youtube.delayInFront(500) } }
    val total = dur().coerceAtLeast(0L)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(150.dp).height(3.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.26f), cornerRadius = r)
            val part = if (total > 0) (tick.toFloat() / total).coerceIn(0f, 1f) else 0f
            if (part > 0f) drawRoundRect(Yt.Glow, size = Size(size.width * part, size.height), cornerRadius = r)
        }
        Spacer(Modifier.width(12.dp))
        val said = if (total > 0) "${formatDuration(tick.coerceAtLeast(0))} / ${formatDuration(total)}" else formatDuration(tick.coerceAtLeast(0))
        Text(said, style = Yt.body(13.sp, Color.White.copy(alpha = 0.8f)))
    }
}

/** One row to browse: its name and its cards; [own] the channel whose row it is ("More from"), its name left off the titles in it. */
private data class MoreRow(val key: String, val title: String, val items: List<YtVideo>, val own: String? = null, /** its cards are on their way: their places stand meanwhile */ val coming: Boolean = false)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun WatchRows(
    now: YtNowPlaying,
    homeRows: () -> List<YtRow>,
    onDeep: (Boolean) -> Unit,
    onPick: (YtVideo, List<YtVideo>) -> Unit,
    /** a card in focus, and whether it is the very first */
    onCard: (YtVideo, Boolean) -> Unit,
    modifier: Modifier
) {
    val playingId = now.video?.id
    val turned by com.lumera.app.youtube.HomeRows.turned.collectAsState()
    // More from the channel, read once per channel (the first row of its page that has videos)
    // (null: on its way, its place held in the rows; critic round 73)
    val os = com.lumera.app.os.NeonOs.active
    val fromChannel by produceState<List<YtVideo>?>(if (os && now.channelId != null) null else emptyList(), now.channelId) {
        // (another channel's: the last one's stood under the new one's name until its own came)
        val id = now.channelId ?: run { value = emptyList(); return@produceState }
        if (os) { value = null; value = com.lumera.app.youtube.YtPagesKept.channelFirst(id); return@produceState }
        value = emptyList()
        value = runCatching {
            withTimeoutOrNull(8_000) { YtEngine.channel(id).first { rows -> rows.any { r -> r.items.count { it.playable } >= 3 } } }
                ?.firstOrNull { r -> r.items.count { it.playable } >= 3 }?.items?.filter { it.playable }
        }.getOrNull().orEmpty()
    }
    val rows = remember(now.upNext, fromChannel, playingId, turned) {
        buildList {
            val next = now.upNext.filter { it.id != playingId }.take(20)
            if (next.isNotEmpty()) add(MoreRow("next", osEn("Härnäst", "Up next"), next))
            // (signed out, without what was disliked or turned down on this TV: function critic round 21)
            val nope = com.lumera.app.youtube.YtLocalLists.nope()
            val channel = fromChannel.orEmpty().filter { it.id != playingId && it.id !in nope && !(com.lumera.app.os.NeonOs.active && it.id in com.lumera.app.youtube.HomeRows.dropped) }.take(20)
            if (fromChannel == null && now.channel.isNotBlank()) add(MoreRow("channel", "More from ${now.channel}", emptyList(), own = now.channel, coming = true))
            else if (channel.isNotEmpty()) add(MoreRow("channel", osEn("Mer från ${now.channel}", "More from ${now.channel}"), channel, own = now.channel))
            // (Neon Tokyo OS: each video once among them all, what is coming and the channel's included)
            val shown = HashSet<String>().apply { playingId?.let { add(it) }; next.forEach { add(it.id) }; channel.forEach { add(it.id) } }
            var n = 0
            for (r in homeRows()) {
                if (n == 6) break
                val left = if (com.lumera.app.os.NeonOs.active) r.items.filter { it.id !in shown } else r.items
                if (r.title.isBlank() || left.count { it.playable && it.kind == YtVideo.Kind.Video } < 3) continue
                val cards = left.filter { it.playable && it.id != playingId }.take(20)
                cards.mapTo(shown) { it.id }
                add(MoreRow("home${n++}", r.title, cards))
            }
        }
    }
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    val lead = rows.indexOfFirst { !it.coming }
    LaunchedEffect(lead >= 0) {
        if (lead < 0) return@LaunchedEffect
        repeat(25) {
            if (inside) return@LaunchedEffect
            runCatching { first.requestFocus() }
            delay(80)
        }
    }
    // (the card in focus turned down and gone with its row's place: never left with no focus at all)
    LaunchedEffect(turned) {
        delay(300)
        com.lumera.app.youtube.ui.YtCardMenu.shown.first { it == null }
        delay(120)
        if (!inside && rows.isNotEmpty()) runCatching { first.requestFocus() }
    }
    val density = LocalDensity.current
    // The row in focus comes to the top of the rows, as Home's rows do
    // (the card's row name above it stays in view: at 4 dp the "Up next" heading scrolled off, m-74/77)
    val pivot = remember(density) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { (if (com.lumera.app.os.NeonOs.active) 34.dp else 4.dp).toPx() }) }
    val across = remember(density) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { GUTTER.toPx() }) }
    // (nothing to show at all yet: the rows' own shape, and after a good while that there is none)
    if (os && rows.isEmpty()) {
        val none by produceState(false) { delay(9_000); value = true }
        Box(modifier, contentAlignment = Alignment.TopStart) {
            if (none) Text("Nothing more to show here", style = Yt.body(15.sp, Color.White.copy(alpha = 0.7f)), modifier = Modifier.padding(start = GUTTER, top = 8.dp))
            else CompositionLocalProvider(LocalYtGutter provides GUTTER) { YtSkeletonRows() }
        }
        return
    }
    if (rows.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.TopStart) {
            Text(osEn("Hämtar fler videor…", "Finding more videos…"), style = Yt.body(15.sp, Color.White.copy(alpha = 0.7f)), modifier = Modifier.padding(start = GUTTER, top = 8.dp))
        }
        return
    }
    CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
        LazyColumn(
            state = list,
            modifier = modifier.onFocusChanged { inside = it.hasFocus },
            contentPadding = PaddingValues(top = 4.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(rows, key = { _, r -> r.key }) { index, row ->
                CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides across) {
                    MoreRowView(
                        row,
                        firstRequester = if (index == lead.coerceAtLeast(0)) first else null,
                        onFocused = { onDeep(index > 0) },
                        onCard = { i, v -> onCard(v, index == lead.coerceAtLeast(0) && i == 0) },
                        onPick = { v -> onPick(v, row.items.dropWhile { it != v }.drop(1)) }
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun MoreRowView(row: MoreRow, firstRequester: FocusRequester?, onFocused: () -> Unit, onCard: (Int, YtVideo) -> Unit, onPick: (YtVideo) -> Unit) {
    val state = rememberLazyListState()
    var here by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (here) 1f else 0.72f, spring(stiffness = 400f), label = "rowLit")
    Column(Modifier.fillMaxWidth().onFocusChanged { here = it.hasFocus; if (it.hasFocus) onFocused() }) {
        CutText(
            row.title,
            style = YtType.rowTitle(17.sp).copy(color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 1f), 10f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // (8 dp under it, so a focused card's ring keeps clear of the heading as on the rows of
            // Home: looks critic round 38 found 9 px, m-94)
            modifier = Modifier.padding(start = GUTTER, end = GUTTER, bottom = 8.dp).graphicsLayer { alpha = lit }
        )
        if (row.coming) {
            CardsComing(Modifier.padding(start = GUTTER, top = 10.dp, bottom = 10.dp))
            return@Column
        }
        // (Neon Tokyo OS: the channel's own row leaves its name off its titles, as its page does:
        // looks critic round 24 read "Name - " on every card, m-95)
        androidx.compose.runtime.CompositionLocalProvider(LocalYtOwnChannel provides row.own?.takeIf { com.lumera.app.os.NeonOs.active }) {
        // (a card keeps its key whatever its place, and one turned down hands the focus on)
        val keys = remember(row.items) { countedKeys(row.items.map { it.key }) }
        val heir = remember { Heir() }
        if (com.lumera.app.os.NeonOs.active) LaunchedEffect(keys) { heir.handOver(keys) }
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = GUTTER, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(Yt.CardGap),
            modifier = Modifier
                .onFocusChanged { heir.focus(it.hasFocus) }
                .focusRestorer()
                .osLeadingFade(clearUntil = GUTTER - Yt.CardGap, opaqueAt = GUTTER - 5.dp)
                .osTrailingFade(GUTTER + 72.dp, clear = 14.dp) { state.canScrollForward }
        ) {
            itemsIndexed(row.items, key = { i, v -> if (com.lumera.app.os.NeonOs.active) keys[i] else "${v.key}#$i" }) { i, v ->
                val m = if (i == 0 && firstRequester != null) Modifier.focusRequester(firstRequester) else Modifier
                // (titles cleaned by YtCard itself now, on every card: looks critic round 40)
                YtCard(
                    v,
                    onClick = { onPick(v) },
                    onFocused = { heir.held(keys[i], i); onCard(i, v) },
                    modifier = if (i == heir.at) m.focusRequester(heir.spot) else m
                )
            }
        }
        }
    }
}
