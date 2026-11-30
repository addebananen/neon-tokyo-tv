package com.lumera.app.youtube.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.R
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.components.glowLayer
import com.lumera.app.ui.components.neonFocusRing
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** Where a card reports that it took focus, so focus can come back to it after the player closes. */
val LocalFocusSink = androidx.compose.runtime.staticCompositionLocalOf<(FocusRequester) -> Unit> { {} }

/** The YouTube mode's look: Neon Tokyo night, with YouTube's red turned into the app's magenta. */
object Yt {
    val Night = NeonPalette.Night
    val Deep = Color(0xFF07031A)
    val Panel = Color(0xCC160A2E)
    val Text = NeonPalette.Text
    val Muted = NeonPalette.Lilac
    val Magenta = NeonPalette.Magenta
    val Cyan = NeonPalette.Cyan
    val Sun = NeonPalette.Sun
    val Red = Color(0xFFFF2E63)
    val Sponsor = Color(0xFF00D26A)

    val Body = FontFamily(
        Font(R.font.outfit_regular, FontWeight.Normal),
        Font(R.font.outfit_medium, FontWeight.Medium),
        Font(R.font.outfit_bold, FontWeight.Bold)
    )

    fun body(size: TextUnit = 14.sp, color: Color = Text, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = Body, fontSize = size, color = color, fontWeight = weight)

    // Sized so five videos (six songs, nine Shorts) show across: more to see, less to walk
    val CardWidth = 188.dp
    val SquareCard = 138.dp
    val ShortCard = 104.dp
    val CardCorner = 14.dp

    /** The springs every focus change uses: quick to arrive, a touch of give, no wobble. */
    val focusSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return ""
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Night sky behind every YouTube screen. */
@Composable
fun YtBackground(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Yt.Deep, Yt.Night, Color(0xFF12082B))))
    )
}

/**
 * A YouTube card: 16:9 picture (square for music, round for channels), title and channel under it.
 * Focus lifts it with a spring and lights a neon edge; the picture zooms in slowly behind the edge.
 * Everything that moves is read while drawing, so focus never recomposes the row.
 */
@Composable
fun YtCard(
    video: YtVideo,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    square: Boolean = false,
    fill: Boolean = false,
    vertical: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val selfRequester = remember { FocusRequester() }
    val focusSink = LocalFocusSink.current
    val lift by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "lift")
    val channel = video.kind == YtVideo.Kind.Channel
    val width = if (vertical) Yt.ShortCard else if (square || channel) Yt.SquareCard else Yt.CardWidth
    val ratio = if (vertical) 9f / 16f else if (square || channel) 1f else 16f / 9f
    // Songs show their album's cover, looked up once, instead of a frame of their video
    val cover by if (square && !channel && com.lumera.app.youtube.CoverArt.wanted(video)) {
        androidx.compose.runtime.produceState(com.lumera.app.youtube.CoverArt.known(video), video.id) {
            if (value == null) value = com.lumera.app.youtube.CoverArt.find(video)
        }
    } else remember { mutableStateOf<String?>(null) }
    val cardShape = if (channel) CircleShape else RoundedCornerShape(Yt.CardCorner)
    val density = LocalDensity.current
    val context = LocalContext.current
    val pxW = with(density) { width.roundToPx() }
    val request = remember(video.thumb, cover, pxW) {
        ImageRequest.Builder(context)
            .data(cover ?: video.thumb)
            .size(pxW, (pxW / ratio).toInt())
            .crossfade(180)
            .build()
    }
    Column(
        modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier.width(width))
            .focusRequester(selfRequester)
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) { focusSink(selfRequester); onFocused() }
                }
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .graphicsLayer {
                    val s = 1f + 0.075f * lift
                    scaleX = s; scaleY = s
                    translationY = -6.dp.toPx() * lift
                }
                .neonFocusRing(if (video.kind == YtVideo.Kind.Music) Yt.Cyan else Yt.Magenta, if (channel) width / 2 else Yt.CardCorner) { lift }
                .clip(cardShape)
                .background(Color(0xFF1B0F38))
        ) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { val z = 1f + 0.04f * lift; scaleX = z; scaleY = z }
            )
            // Light catching the card as it lifts: one band sweeps across it, as on an Apple TV
            // poster, then a faint gloss stays along the top. Drawn only on the card in focus.
            val sweep = remember { Animatable(0f) }
            LaunchedEffect(focused) {
                if (focused) {
                    sweep.snapTo(0f)
                    delay(70)
                    sweep.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                } else sweep.snapTo(0f)
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val l = lift.coerceIn(0f, 1f)
                        if (l < 0.01f) return@drawBehind
                        val w = size.width
                        drawRect(
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f * l), Color.Transparent), 0f, size.height * 0.45f)
                        )
                        val p = sweep.value
                        if (p > 0f && p < 1f) {
                            val x = -0.4f * w + p * 1.8f * w
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.26f * l), Color.Transparent),
                                    start = Offset(x - w * 0.3f, 0f),
                                    end = Offset(x + w * 0.3f, size.height)
                                )
                            )
                        }
                    }
            )
            CardBadges(video)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            video.title,
            style = Yt.body(if (vertical) 12.sp else 13.sp, Yt.Text, FontWeight.Medium),
            maxLines = if (vertical) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer { alpha = 0.78f + 0.22f * lift; translationY = 4.dp.toPx() * lift }
        )
        val sub = when {
            channel -> video.subtitle
            video.channel.isNotEmpty() -> video.channel
            else -> video.subtitle
        }
        if (sub.isNotEmpty() && !vertical) {
            Text(
                sub,
                style = Yt.body(12.sp, Yt.Muted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp).graphicsLayer { translationY = 4.dp.toPx() * lift }
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.CardBadges(video: YtVideo) {
    when {
        video.isLive -> Pill("LIVE", Yt.Red, Modifier.align(Alignment.BottomEnd).padding(8.dp))
        video.isUpcoming -> Pill("SNART", Yt.Sun.copy(alpha = 0.9f), Modifier.align(Alignment.BottomEnd).padding(8.dp), dark = true)
        video.kind == YtVideo.Kind.Playlist -> Pill(video.badge ?: "SPELLISTA", Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
        video.durationMs > 0 -> Pill(formatDuration(video.durationMs), Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
        video.badge != null && video.kind != YtVideo.Kind.Channel -> Pill(video.badge, Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
    if (video.watchedPercent > 0) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF))) {
            Box(
                Modifier
                    .fillMaxWidth(video.watchedPercent / 100f)
                    .height(4.dp)
                    .background(Brush.horizontalGradient(listOf(Yt.Magenta, Yt.Red)))
            )
        }
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, dark: Boolean = false) {
    Text(
        text,
        style = Yt.body(11.sp, if (dark) Yt.Night else Color.White, FontWeight.Bold),
        modifier = modifier
            .background(color, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/**
 * A titled row of cards. Asks for the next page when focus gets near the end, as YouTube does.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun YtRowView(
    row: YtRow,
    onOpen: (YtVideo, YtRow) -> Unit,
    onFocused: (YtVideo) -> Unit,
    onNeedMore: (YtRow) -> Unit,
    modifier: Modifier = Modifier,
    square: Boolean = false,
    firstRequester: FocusRequester? = null,
    vertical: Boolean = false
) {
    val state = com.lumera.app.ui.motion.rememberRowState(cards = 5)
    var focusedIndex by remember { mutableStateOf(0) }
    LaunchedEffect(row.items.size, row.canGrow) {
        snapshotFlow { focusedIndex }
            .distinctUntilChanged()
            .filter { row.canGrow && it >= row.items.size - 6 }
            .collect { onNeedMore(row) }
    }
    Column(modifier.fillMaxWidth()) {
        if (row.title.isNotBlank()) {
            Text(
                row.title,
                style = NeonType.rowTitle(16.sp).copy(color = Yt.Text),
                modifier = Modifier.padding(start = 56.dp, bottom = 4.dp)
            )
        }
        // The focused card glides to one place at the row's start, as in the film rows
        val density = LocalDensity.current
        val pivot = remember(density) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { 56.dp.toPx() }) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
        LazyRow(
            state = state,
            contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(if (vertical) 12.dp else 16.dp)
        ) {
            itemsIndexed(row.items, key = { i, v -> "${v.key}#$i" }) { i, v ->
                val m = if (i == 0 && firstRequester != null) Modifier.focusRequester(firstRequester) else Modifier
                YtCard(
                    v,
                    onClick = { onOpen(v, row) },
                    onFocused = { focusedIndex = i; onFocused(v) },
                    square = square,
                    vertical = vertical,
                    modifier = m
                )
            }
        }
        }
    }
}

/** A ring of neon light that runs round while something loads. */
@Composable
fun NeonSpinner(modifier: Modifier = Modifier, size: Dp = 56.dp, color: Color = Yt.Magenta) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "a")
    val sweep by t.animateFloat(40f, 250f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s")
    Canvas(modifier.size(size)) {
        val w = 4.dp.toPx()
        val inset = w * 2
        val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
        drawArc(color.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w * 3))
        drawArc(
            Brush.sweepGradient(listOf(Yt.Cyan, color, Yt.Cyan)), angle, sweep, false,
            Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round)
        )
    }
}

/** A gentle intro: fades and lifts content in once it first appears. */
@Composable
fun rememberEntrance(key: Any?): Animatable<Float, *> {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 180f)) }
    return a
}

@Composable
fun SectionTitle(text: String, eyebrow: String? = null, modifier: Modifier = Modifier) {
    // Glowing text in a layer of its own: blurred once, not on every frame the page scrolls
    Column(modifier.glowLayer()) {
        if (eyebrow != null) Text(eyebrow, style = NeonType.eyebrow(12.sp))
        Text(text, style = NeonType.headline(30.sp))
    }
}

@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = Yt.body(16.sp, Yt.Muted))
    }
}

/**
 * Rows of empty cards in the feed's own layout while it loads, so the page has its shape from the
 * first moment and the cards simply fill in, rather than a lone spinner and then a jump.
 */
@Composable
fun YtSkeletonRows(square: Boolean = false, modifier: Modifier = Modifier) {
    val glow by rememberInfiniteTransition(label = "skeleton").animateFloat(
        0.45f, 0.8f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow"
    )
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .graphicsLayer {
                alpha = glow
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
    ) {
        repeat(3) { r ->
            Box(Modifier.padding(start = 56.dp, bottom = 14.dp).width(if (r == 0) 220.dp else 160.dp).height(16.dp).background(Color(0x22FFFFFF), RoundedCornerShape(8.dp)))
            Row(Modifier.padding(start = 56.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                repeat(5) {
                    Column(Modifier.width(if (square) Yt.SquareCard else Yt.CardWidth)) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 16f / 9f)
                                .background(Color(0x1FFFFFFF), RoundedCornerShape(Yt.CardCorner))
                        )
                        Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.85f).height(11.dp).background(Color(0x1AFFFFFF), RoundedCornerShape(6.dp)))
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth(0.5f).height(9.dp).background(Color(0x14FFFFFF), RoundedCornerShape(5.dp)))
                    }
                }
            }
        }
    }
}
