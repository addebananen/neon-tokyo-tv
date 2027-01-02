package com.lumera.app.youtube.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.youtube.YtPlayback
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Neon Tokyo OS: the video in the bottom-right corner while you browse for more (Back from a
 * playing video). The same player and the same picture as the full player ([YtPicture]), only
 * smaller: it shrinks there from the whole screen on a spring and grows back on [growing] before
 * the full player takes over. Never takes the focus; Play/Pause runs it, Up from the top of the
 * page brings it back to the whole screen, Back on the Home tab closes it.
 */
@Composable
fun YtMiniPlayer(growing: Boolean, onGrown: () -> Unit, preferUp: Boolean = false, inRail: Boolean = false) {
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
            if (YtPicture.holdAt < 1f) {
                p.animateTo(YtPicture.holdAt, tween(200))
                android.util.Log.i("YtPlayer", "mini: held at ${YtPicture.holdAt}")
                repeat(600) { if (YtPicture.holdAt < 1f) delay(50) }
            }
            p.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 260f))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = maxWidth * WIDTH
        val h = w * 9f / 16f
        val full = maxWidth / w
        val padPx = with(density) { PAD.toPx() }
        // (its right edge on the keyline every page and the search end on: looks critic round 46)
        val side = if (com.lumera.app.os.NeonOs.active) 55.dp else PAD
        val sidePx = with(density) { side.toPx() }
        val shape = RoundedCornerShape(CORNER)
        // Neon Tokyo OS: the window keeps its one corner and steps out of the way of what you're
        // looking at by shrinking there: focus on a card under it tucks it into a small chip of the
        // video, focus anywhere else lets it out again (looks critic round 7 found it over the last
        // cards of a row; whole-OS critic round 55 found it changing corners, m-100..102, m-88/89)
        val wPx = with(density) { w.toPx() }
        val hPx = with(density) { h.toPx() }
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        var tucked by remember { androidx.compose.runtime.mutableStateOf(false) }
        if (com.lumera.app.os.NeonOs.active) LaunchedEffect(wPx, hPx, screenW, screenH) {
            val room = with(density) { 10.dp.toPx() }
            val low = androidx.compose.ui.geometry.Rect(screenW - sidePx - wPx - room, screenH - padPx - hPx - room, screenW, screenH)
            fun set(on: Boolean) { if (on != tucked) { tucked = on; android.util.Log.i("YtPlayer", if (on) "mini: tucked, out of the focused card's way" else "mini: out again") } }
            var first = true
            // (and small while the focus moves from card to card, full again after three quiet
            // seconds: looks critic round 12 found it over cards and their titles in every browse
            // shot, the channel's and search's too)
            // (and small for as long as the focus is on the cards, not only while it moves: grown
            // after three quiet seconds it stood over the cards and titles being read; full again
            // only once the focus is off the cards. Search keeps it small: its results run under
            // the corner whatever has the focus; looks critic round 13, m-89/m-91/m-104)
            androidx.compose.runtime.snapshotFlow { YtFocusSpot.rect to YtFocusSpot.keepSmall }.collectLatest { (r, small) ->
                val under = r != null && r.overlaps(low)
                if (first) { first = false; set(under || small); return@collectLatest }
                if (small) { set(true); return@collectLatest }
                // (focus off the cards, on a button or a chip: out again, after a moment, so a
                // step across a chip row doesn't pump it)
                if (r == null) { delay(1_200); set(false); return@collectLatest }
                set(true)
            }
        }
        val tuck by androidx.compose.animation.core.animateFloatAsState(if (tucked && !growing) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 320f), label = "miniTuck")
        // (a video that can't play keeps its small window with what happened on it)
        val problemNow by remember { YtPlayback.state.map { it.problem != null }.distinctUntilChanged() }.collectAsState(false)
        val disc = com.lumera.app.os.NeonOs.active && !problemNow
        // (tucked, the window goes all the way into its corner and a small disc stands there for it)
        fun sizeNow(v: Float) = (full + (1f - full) * v) * (if (disc) (1f - tuck * v).coerceAtLeast(0.002f) else 1f - TUCK * tuck * v)
        // The picture at the back, laid out over the whole screen, where the window below is
        ShowsPicture {
            val v = p.value
            val s = sizeNow(v) * wPx / size.width
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(1f, 1f)
            translationX = -sidePx * v - padPx * 0.33f * tuck * v
            translationY = -padPx * v + padPx * 0.25f * tuck * v
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = side, bottom = PAD)
                .size(w, h)
                .graphicsLayer {
                    val v = p.value
                    // (Neon Tokyo OS: tucked, the window goes all the way into its corner and a small
                    // disc stands there for it: the chip at a third of its size still covered a
                    // card's name and length in every browse shot; looks critic round 20, m-90..92)
                    val s = sizeNow(v)
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(1f, 1f)
                    // Pinned to the corner of the screen when whole, to the padded corner when small
                    // (and tucked lower, nearer the screen's edge, as a chip)
                    // (tucked, it keeps inside the screen's safe edges, no nearer the right than the
                    // pages' cards and a little lower: at half a pad nearer both edges it stood 25 px
                    // from them; looks critic round 19, m-91/m-92/m-106)
                    translationX = sidePx * (1f - v) - padPx * 0.33f * tuck * v
                    translationY = padPx * (1f - v) + padPx * 0.25f * tuck * v
                    this.shape = RoundedCornerShape(CORNER * v)
                    clip = true
                    shadowElevation = 24.dp.toPx() * v
                }
                .drawWithContent {
                    drawContent()
                    // A glass rim: light along the top edge, a thin bright line all around
                    val v = p.value
                    if (v > 0.05f) {
                        // (the rim on the same corner as the window is cut to on its way)
                        val r = CORNER.toPx() * v
                        val line = 1.5.dp.toPx()
                        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f * v), 0.3f to Color.Transparent))
                        drawRoundRect(
                            Brush.linearGradient(listOf(Color.White.copy(alpha = 0.6f * v), Color(0xFFFF3355).copy(alpha = 0.45f * v), Color.White.copy(alpha = 0.2f * v))),
                            topLeft = Offset(line / 2, line / 2),
                            size = Size(size.width - line, size.height - line),
                            cornerRadius = CornerRadius((r - line / 2).coerceAtLeast(0f)),
                            style = Stroke(line)
                        )
                    }
                }
                // (an upright video leaves bars at its sides: black, not the cards showing through; critic round 4)
                .background(Color.Black)
        ) {
            // (the same picture as the whole player's, at the back of the window: [YtPicture])
            Box(Modifier.fillMaxSize().pictureWindow())
            // Neon Tokyo OS: a video that can't play keeps its picture in the corner, with what
            // happened on it, never a black slab (round 44); Up brings back the whole player,
            // where Try again is
            if (com.lumera.app.os.NeonOs.active) {
                val now by YtPlayback.state.collectAsState()
                val problem = now.problem
                val v = now.video
                // (the next video in the corner, until its first frame is drawn there: its still, never
                // a black slab; function critic round 8. The one that came down from the whole screen
                // is on it already)
                val firstFrame by YtPlayback.firstFrame.collectAsState()
                val framed = YtPicture.drawn && firstFrame == v?.id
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
                        .graphicsLayer { alpha = ((p.value - 0.75f) / 0.25f).coerceIn(0f, 1f) * (1f - tuck) }
                        // (deeper and taller, so the name reads over a bright cover too: looks critic
                        // round 15 found it lost over a pink sleeve, m-90)
                        .background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.88f)))
                        .padding(start = 12.dp, end = 12.dp, top = 30.dp, bottom = 8.dp)
                ) {
                    Column {
                        // (the end's countdown shows here too, as it does over the whole player:
                        // function critic round 6 found the next video starting unannounced in the corner)
                        val cd = now.countdown
                        // (the count in white, bold, the next title quieter after it: the amber of
                        // the count stood alone among YouTube's red and white, looks critic round 12)
                        androidx.compose.foundation.text.BasicText(
                            if (cd != null) androidx.compose.ui.text.buildAnnotatedString {
                                withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { append("Up next in ${countdownLeft(cd)} s") }
                                withStyle(androidx.compose.ui.text.SpanStyle(color = Color.White.copy(alpha = 0.72f))) { append("  \u00B7  ${playerTitle(cd.next.title)}") }
                            } else androidx.compose.ui.text.AnnotatedString(playerTitle(now.title.ifBlank { v.title })),
                            style = Yt.body(12.sp, Color.White, androidx.compose.ui.text.font.FontWeight.Medium),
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
                                    androidx.compose.foundation.text.BasicText("Up", style = Yt.body(11.sp, Color.White.copy(alpha = 0.9f), androidx.compose.ui.text.font.FontWeight.Medium))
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
                            // (an upcoming stream waits here: when it starts, not "can't play")
                            androidx.compose.foundation.text.BasicText(
                                if (now.upcomingAt > 0L) (if (now.upcomingAt == com.lumera.app.youtube.YtPlayback.START_UNKNOWN || now.upcomingAt < System.currentTimeMillis()) "Live soon" else "Live at " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(now.upcomingAt))) + " \u00B7 plays when it starts" else "Can\u2019t play this video",
                                style = Yt.body(14.sp, Color.White, androidx.compose.ui.text.font.FontWeight.Medium),
                                maxLines = 1
                            )
                            // (the key in its chip, then the word, as every hint in the OS: round 46)
                            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                Box(Modifier.background(Color.White.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                    androidx.compose.foundation.text.BasicText("Up", style = Yt.body(11.sp, Color.White.copy(alpha = 0.9f), androidx.compose.ui.text.font.FontWeight.Medium))
                                }
                                androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                                androidx.compose.foundation.text.BasicText(if (now.upcomingAt > 0L) "Full screen" else "Try again", style = Yt.body(12.sp, Color.White.copy(alpha = 0.78f)), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        // (the disc in the window's place: the video's progress round it, three red bars while it
        // plays, two while paused, and the count while the next one counts down)
        // (out of the cards' way altogether: on a tab, in the rail's free place above the account,
        // where the music button stands while music plays; on a page with no rail, at the top
        // right, which a page's head leaves empty. Looks critic round 21 found it over a Short's
        // picture and title, and over a search result's length, m-91/m-106)
        if (disc && tuck > 0.02f) TuckedDisc(
            player, tuck * p.value,
            when {
                inRail -> Modifier.align(Alignment.BottomStart).offset(x = 36.dp - 20.dp, y = -(91.dp - 20.dp))
                else -> Modifier.align(Alignment.TopEnd).padding(top = 34.dp, end = if (com.lumera.app.os.NeonOs.active) 55.dp - 12.dp else PAD * 0.66f)
            },
            origin = if (inRail) TransformOrigin.Center else TransformOrigin(1f, 0f)
        )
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
    /**
     * A screen whose own content runs under the corner (search's results, a channel's rows) keeps
     * the window small while it shows; held by each such screen, so one closing as the next opens
     * doesn't let it out (looks critic round 14 found it grown over a channel's Videos row, m-102).
     */
    private val smallBy = androidx.compose.runtime.mutableStateListOf<Any>()
    val keepSmall: Boolean get() = smallBy.isNotEmpty()
    fun holdSmall(by: Any, on: Boolean) { if (on) { if (smallBy.none { it === by }) smallBy.add(by) } else smallBy.removeAll { it === by } }
    internal var owner: Any? = null
    /** A song's row or a button that plays has the focus: the remote's Play presses it ([PlaysOnPlay]). */
    internal var plays: Any? = null
    /**
     * The card's own picture inside [rect] and its corner, for the ring an open card menu leaves on
     * it: the same ring as the card's focus, round the picture (looks critic round 35 found a ring
     * round the whole card under the menu, m-71, and round the picture alone everywhere else, m-90).
     */
    var picture: androidx.compose.ui.geometry.Rect? = null
    var pictureCorner: androidx.compose.ui.unit.Dp = 0.dp
    internal var pictureOwner: Any? = null
    /** Whose picture it is, where it came from and how much larger the focus draws it: what the card grows into the player from ([YtFlight]). */
    var pictureId: String? = null
    var pictureUrl: String? = null
    var pictureKey: () -> coil.memory.MemoryCache.Key? = { null }
    var pictureLift: Float = 1f
}

/** Neon Tokyo OS: while this has the focus the remote's Play, with nothing playing, presses it (a card is known by its picture). */
@Composable
internal fun PlaysOnPlay(focused: Boolean, plays: Boolean = true) {
    if (!com.lumera.app.os.NeonOs.active) return
    val me = remember { Any() }
    androidx.compose.runtime.DisposableEffect(focused, plays) {
        if (focused && plays) YtFocusSpot.plays = me
        onDispose { if (YtFocusSpot.plays === me) YtFocusSpot.plays = null }
    }
}

/** Neon Tokyo OS: tells [YtFocusSpot] where this card's picture is while the card has the focus. */
internal fun Modifier.ytPictureSpot(
    focused: Boolean, corner: androidx.compose.ui.unit.Dp,
    /** The video, its picture's address and its place in memory, and how much larger the focus draws it ([YtFlight]). */
    id: String? = null, url: String? = null, key: () -> coil.memory.MemoryCache.Key? = { null }, lift: Float = 1f
): Modifier = if (!com.lumera.app.os.NeonOs.active) this else this.composed {
    val me = remember { Any() }
    val where = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    fun tell(c: androidx.compose.ui.layout.LayoutCoordinates) {
        YtFocusSpot.pictureOwner = me; YtFocusSpot.picture = c.boundsInRoot(); YtFocusSpot.pictureCorner = corner
        YtFocusSpot.pictureId = id; YtFocusSpot.pictureUrl = url; YtFocusSpot.pictureKey = key; YtFocusSpot.pictureLift = lift
    }
    androidx.compose.runtime.DisposableEffect(focused, id, url) {
        if (focused) where[0]?.takeIf { it.isAttached }?.let { tell(it) }
        onDispose { if (YtFocusSpot.pictureOwner === me) { YtFocusSpot.pictureOwner = null; YtFocusSpot.picture = null; YtFocusSpot.pictureId = null; YtFocusSpot.pictureUrl = null; YtFocusSpot.pictureKey = { null } } }
    }
    this.then(Modifier.onGloballyPositioned { c ->
        where[0] = c
        if (focused) tell(c)
    })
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
        while (true) { value = left(); com.lumera.app.youtube.delayInFront(250) }
    }
    return left
}

private const val WIDTH = 0.28f
/** How much smaller the window gets, tucked out of a focused card's way. */
// (0.66: at 0.58 the chip still stood over the next row's last title; looks critic round 15, m-92)
private const val TUCK = 0.66f
private val PAD = 36.dp
private val CORNER = 18.dp

/**
 * Neon Tokyo OS: what stands in the corner while the video is tucked away for the cards: a 40 dp
 * disc of night glass, its rim the video's progress, red bars while it plays. Read once a second.
 */
@Composable
private fun TuckedDisc(player: androidx.media3.common.Player, shown: Float, modifier: Modifier, origin: TransformOrigin = TransformOrigin(1f, 1f)) {
    var playing by remember { androidx.compose.runtime.mutableStateOf(player.isPlaying) }
    // (Neon Tokyo OS: waiting for the stream is not paused: a turning arc while it loads, a play
    // mark only when paused; function critic round 21 found buffering shown as the paused bars)
    fun loadingNow() = player.playWhenReady && player.playbackState == androidx.media3.common.Player.STATE_BUFFERING
    var loading by remember { androidx.compose.runtime.mutableStateOf(loadingNow()) }
    androidx.compose.runtime.DisposableEffect(player) {
        val l = object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; loading = loadingNow() }
            override fun onPlaybackStateChanged(state: Int) { loading = loadingNow() }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { loading = loadingNow() }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    val done by androidx.compose.runtime.produceState(0f, player) {
        while (true) {
            val d = player.duration
            value = if (d > 0) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            com.lumera.app.youtube.delayInFront(1_000)
        }
    }
    val now by YtPlayback.state.collectAsState()
    val cd = now.countdown
    val faceContext = androidx.compose.ui.platform.LocalContext.current
    val face by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, now.video?.id) {
        value = null
        val id = now.video?.id?.takeIf { com.lumera.app.os.NeonOs.active && it.length == 11 } ?: return@produceState
        value = runCatching {
            val r = coil.Coil.imageLoader(faceContext).execute(coil.request.ImageRequest.Builder(faceContext).data(now.video?.thumb?.takeIf { it.isNotBlank() } ?: "https://i.ytimg.com/vi/$id/mqdefault.jpg").size(160, 90).noBars().allowHardware(false).build())
            ((r as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.asImageBitmap()
        }.getOrNull()
    }
    val turn = if (loading) rememberInfiniteTransition(label = "discLoad").animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing)), label = "discTurn"
    ) else null
    Box(
        modifier.size(40.dp).graphicsLayer {
            val a = ((shown - 0.45f) / 0.55f).coerceIn(0f, 1f)
            alpha = a
            val sc = 0.7f + 0.3f * a
            scaleX = sc; scaleY = sc
            transformOrigin = origin
            if (com.lumera.app.os.NeonOs.active) { shape = androidx.compose.foundation.shape.CircleShape; clip = true }
        }.drawWithContent {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            val ring = 2.dp.toPx()
            drawCircle(Color(0xF00D0F1C), r, c)
            // (what it is that plays, its picture far back under the bars: a bare ring said nothing; looks critic round 78)
            face?.let { b ->
                val side = minOf(b.width, b.height)
                drawImage(b, androidx.compose.ui.unit.IntOffset((b.width - side) / 2, (b.height - side) / 2), androidx.compose.ui.unit.IntSize(side, side),
                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), alpha = 0.5f, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
            }
            drawCircle(Color.White.copy(alpha = 0.16f), r - ring / 2f, c, style = Stroke(ring))
            if (done > 0f) drawArc(
                Yt.Red, -90f, 360f * done, false,
                topLeft = Offset(ring / 2f, ring / 2f), size = Size(size.width - ring, size.height - ring),
                style = Stroke(ring, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
            if (cd == null && turn != null && !playing) {
                val inner = r * 0.42f
                drawArc(
                    Color.White.copy(alpha = 0.85f), turn.value, 250f, false,
                    topLeft = Offset(c.x - inner, c.y - inner), size = Size(inner * 2f, inner * 2f),
                    style = Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            } else if (cd == null && !playing) {
                // (a play mark: what OK on it would do)
                val h = size.height * 0.3f
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(c.x - h * 0.36f, c.y - h / 2f); lineTo(c.x + h * 0.5f, c.y); lineTo(c.x - h * 0.36f, c.y + h / 2f); close()
                }
                drawPath(path, Color.White)
            } else if (cd == null) {
                val bw = 3.dp.toPx()
                val gap = 3.dp.toPx()
                val heights = floatArrayOf(0.42f, 0.7f, 0.52f)
                val total = heights.size * bw + (heights.size - 1) * gap
                heights.forEachIndexed { i, hf ->
                    val h = size.height * hf * 0.62f
                    drawRoundRect(
                        Yt.Red,
                        topLeft = Offset(c.x - total / 2f + i * (bw + gap), c.y + size.height * 0.22f - h),
                        size = Size(bw, h), cornerRadius = CornerRadius(bw / 2f)
                    )
                }
            }
            drawContent()
        },
        contentAlignment = Alignment.Center
    ) {
        if (cd != null) androidx.compose.foundation.text.BasicText(
            "${countdownLeft(cd)}", style = Yt.body(13.sp, Color.White, androidx.compose.ui.text.font.FontWeight.SemiBold)
        )
    }
}
