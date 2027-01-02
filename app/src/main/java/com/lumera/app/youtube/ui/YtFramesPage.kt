package com.lumera.app.youtube.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.lumera.app.os.OsAccess
import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.youtube.YtFrames
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Neon Tokyo OS: the frame that stands on the screen, kept ([YtFrames]): it lifts off the picture and lands
 * small at the left, where it says so. The same hold again within its moment takes it back.
 */
internal class FrameKeeper {
    class Flying(val picture: ImageBitmap, val frame: YtFrames.Frame?)
    var flying by mutableStateOf<Flying?>(null)
        private set
    var words by mutableStateOf("")
        private set
    val way = Animatable(0f)
    val out = Animatable(1f)
    private var busy = false
    private var busyOn = "" to 0L
    private var back = false
    /** The last one kept here, small enough to hold on to. */
    private var taken: Pair<Long, ImageBitmap>? = null

    suspend fun press(video: YtVideo, title: String, channel: String, atMs: Long) {
        // (the same picture, asked for again: taken back, on its way there still or not)
        if (busy) { if (flying != null && video.id == busyOn.first && kotlin.math.abs(busyOn.second - atMs) < SAME_MS) { back = true; words = "Let go" }; return }
        val last = flying?.frame ?: YtFrames.now().firstOrNull()
        if (last != null && last.video.id == video.id && kotlin.math.abs(last.atMs - atMs) < SAME_MS) { letGo(last); return }
        busy = true; back = false; busyOn = video.id to atMs
        var mine: Flying? = null
        try {
            if (YtFrames.now().size >= YtFrames.MOST) { YtPlayback.say("${YtFrames.MOST} frames are kept. Let one go in the Library first"); return }
            val took = pictureNow(YtFrames.WIDE)
            if (took == null) { YtPlayback.say("That picture couldn\u2019t be kept"); return }
            words = "Kept"
            way.snapTo(0f); out.snapTo(1f)
            val picture = took.asImageBitmap()
            mine = Flying(picture, null)
            flying = mine
            // (on its way at the press; the disk behind it)
            val kept = kotlinx.coroutines.coroutineScope {
                val written = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { YtFrames.keep(video, title, channel, atMs, took) }
                if (OsAccess.still) way.snapTo(1f) else way.animateTo(1f, tween(320, easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)))
                written.await()
            }
            if (kept == null) { flying = null; YtPlayback.say("No room to keep that frame"); return }
            mine = Flying(picture, kept)
            taken = kept.key to runCatching { Bitmap.createScaledBitmap(took, 336, (336L * took.height / took.width).toInt().coerceAtLeast(1), true).asImageBitmap() }.getOrDefault(picture)
            flying = mine
        } finally { busy = false }
        if (back) { back = false; mine?.frame?.let { letGo(it) }; return }
        delay(1_700)
        // (another one kept meanwhile has its own time)
        if (flying !== mine) return
        out.animateTo(0f, tween(220))
        if (flying === mine) flying = null
    }

    /** Said where it hangs, for a moment, and gone: it was a chip at the screen's top (looks critic round 80). */
    private suspend fun letGo(f: YtFrames.Frame) {
        YtFrames.drop(f.key)
        words = "Let go"
        val it = flying ?: run {
            // (its picture gone from the screen by now: the same one again, dimmed, where it hung)
            val was = taken?.takeIf { t -> t.first == f.key }?.second ?: run { YtPlayback.say("That frame is let go"); return }
            way.snapTo(1f); out.snapTo(1f)
            Flying(was, null).also { n -> flying = n }
        }
        delay(600)
        if (flying !== it) return
        out.animateTo(0f, tween(220))
        if (flying === it) flying = null
    }

    companion object {
        /** Two holds this near each other in the video mean the same picture. */
        private const val SAME_MS = 400L
        /** How often Play tells of it, until one has done it. */
        const val TOLD = 5
    }
}

/** The film's own picture as it stands, [wide] at most, with nothing of what lies over it; null where there is none. */
internal suspend fun pictureNow(wide: Int): Bitmap? {
    val s = YtPicture.surface ?: return null
    if (s.width < 2 || s.height < 2 || !s.holder.surface.isValid || !YtPicture.drawn) return null
    val w = minOf(s.width, wide)
    val h = (w.toLong() * s.height / s.width).toInt().coerceAtLeast(1)
    return kotlinx.coroutines.withTimeoutOrNull(800) {
        suspendCancellableCoroutine { c ->
            runCatching {
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                PixelCopy.request(s, b, { r -> if (c.isActive) c.resume(b.takeIf { r == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
            }.onFailure { if (c.isActive) c.resume(null) }
        }
    }
}

/**
 * YouTube come back to with its video paused: the picture it was left on, until the film has drawn its own
 * again. The screen was black until a decoder had been started anew (critic round 80).
 */
@Composable
internal fun ReturnStill(player: androidx.media3.common.Player, id: String?, modifier: Modifier) {
    val now by androidx.compose.runtime.rememberUpdatedState(id)
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var shot by remember { mutableStateOf<com.lumera.app.youtube.YtLastFrame.Shot?>(null) }
    androidx.compose.runtime.DisposableEffect(player, life) {
        val kept = com.lumera.app.youtube.YtLastFrame
        val onLife = androidx.lifecycle.LifecycleEventObserver { _, e ->
            val v = now
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE && v != null) kept.note(v, player.currentPosition, now = true, leaving = true)
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START) shot = kept.shot?.takeIf { it.id == v && kotlin.math.abs(it.atMs - player.currentPosition) < 1_500L }
        }
        val onFrame = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() { if (shot != null) android.util.Log.i("NeonYouTube", "left: come back to on its own picture"); shot = null; kept.shot = null }
        }
        life.addObserver(onLife); player.addListener(onFrame)
        onDispose { life.removeObserver(onLife); player.removeListener(onFrame) }
    }
    // (never over a film that plays without saying so)
    LaunchedEffect(shot) { if (shot != null) { delay(2_500); shot = null; com.lumera.app.youtube.YtLastFrame.shot = null } }
    shot?.let { Box(modifier.background(Color.Black)) { Image(it.picture, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) } }
}

/** How far down a kept frame hangs: clear of the middle of the picture and of the deck. */
private val LANDS = 230.dp

/** The kept frame on its way, over the player: drawn from the layer alone. */
@Composable
internal fun FrameKept(keeper: FrameKeeper) {
    val f = keeper.flying ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val shape = f.picture.width.toFloat() / f.picture.height
        val wide = maxWidth; val high = maxHeight
        val fullW = if (shape >= wide / high) wide else high * shape
        val fullH = fullW / shape
        val smallH = if (shape >= 1f) 168.dp / shape else 120.dp
        Image(
            f.picture, null, contentScale = ContentScale.FillBounds,
            modifier = Modifier.align(Alignment.TopStart).size(fullW, fullH).graphicsLayer {
                val p = keeper.way.value
                val s = androidx.compose.ui.util.lerp(1f, smallH / fullH, p)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = s; scaleY = s
                translationX = androidx.compose.ui.util.lerp(((wide - fullW) / 2).toPx(), 55.dp.toPx(), p)
                translationY = androidx.compose.ui.util.lerp(((high - fullH) / 2).toPx(), LANDS.toPx(), p)
                alpha = (if (OsAccess.still) 1f else (p * 6f).coerceIn(0f, 1f)) * keeper.out.value
                this.shape = RoundedCornerShape((8.dp.toPx() / s) * p)
                shadowElevation = 14.dp.toPx() * p * keeper.out.value
                clip = true
            }
        )
        // (what became of it, inside it at its foot: under it the word lay on a bright cloud; looks critic round 80)
        Box(
            Modifier.padding(start = 55.dp, top = LANDS).size(smallH * shape, smallH)
                .graphicsLayer { alpha = ((keeper.way.value - 0.7f) / 0.3f).coerceIn(0f, 1f) * keeper.out.value; this.shape = RoundedCornerShape(8.dp); clip = true }
                .drawBehind { val h = 36.dp.toPx(); drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f), startY = size.height - h, endY = size.height)) },
            contentAlignment = Alignment.BottomStart
        ) { Text(keeper.words, style = Yt.body(14.sp, Color.White, FontWeight.SemiBold), maxLines = 1, modifier = Modifier.padding(start = 10.dp, bottom = 7.dp)) }
    }
}

/**
 * The frames kept, all of them, hung together whole and in their own shapes ([YtFrames.hung]). Nothing is
 * written on them: the page's head says which film the one in focus is from, and where in it.
 */
@Composable
internal fun YtFramesPage(model: YtModel, open: OpenCard) {
    val news by YtFrames.news.collectAsState()
    val all = remember(news) { YtFrames.now() }
    val spots = remember { HashMap<Long, FocusRequester>() }
    var on by remember { mutableStateOf<Long?>(null) }
    val place = LocalYtPlace.current
    // (one let go: the focus goes to the one that took its place)
    val were = remember { arrayOf(all) }
    LaunchedEffect(all) {
        val at = were[0].indexOfFirst { it.key == on }
        val gone = on != null && all.none { it.key == on }
        were[0] = all
        if (all.isEmpty()) { model.pop(); return@LaunchedEffect }
        if (on == null && place?.back == true) return@LaunchedEffect
        if (on != null && !gone) return@LaunchedEffect
        val to = all[(if (gone) at else 0).coerceIn(all.indices)]
        repeat(12) { if (runCatching { spots[to.key]!!.requestFocus() }.isSuccess) return@LaunchedEffect; delay(32) }
    }
    val list = rememberLazyListState()
    val said = all.firstOrNull { it.key == on }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth - YtPageGutter - 55.dp
        val lines = remember(all, width) { YtFrames.hung(all.map { it.shape }, width.value, 236f, 8f) }
        Column(Modifier.fillMaxSize()) {
            // (which page this is, over what the picture in focus is from; looks critic round 80)
            Text(YtFrames.ROW.uppercase(), style = YtType.eyebrow(11.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = YtPageGutter, top = 20.dp).height(15.dp))
            AnimatedContent(said, contentKey = { it?.key }, transitionSpec = { fadeIn(tween(110, 30)) togetherWith fadeOut(tween(60)) using null }, label = "frameSaid", modifier = Modifier.padding(start = YtPageGutter, top = 3.dp, end = 55.dp).fillMaxWidth().height(58.dp)) { f ->
                Column {
                    Text(if (f == null) "" else remember(f.video.title) { playerTitle(f.video.title) }, style = Yt.body(24.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (f == null) "" else listOf(YtFrames.at(f), f.video.channel).filter { it.isNotBlank() }.joinToString("  \u00B7  "), style = Yt.body(14.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            LazyColumn(
                state = list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 12.dp, bottom = 60.dp),
                modifier = Modifier.fillMaxSize().focusGroup().osTopFade(22.dp) { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 }
            ) {
                itemsIndexed(lines, key = { _, l -> all.getOrNull(l.from)?.key ?: l.from }) { _, line ->
                    Row(Modifier.padding(start = YtPageGutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (i in line.from until (line.from + line.count)) {
                            val f = all.getOrNull(i) ?: continue
                            androidx.compose.runtime.key(f.key) {
                                HungFrame(f, line.height, spots.getOrPut(f.key) { FocusRequester() }, onFocused = { on = f.key; model.focused.value = null }) { open(YtFrames.card(f), null, false) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HungFrame(f: YtFrames.Frame, high: Float, spot: FocusRequester, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 140 else 160, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "frameLift")
    val card = remember(f.key) { YtFrames.card(f) }
    val sink = LocalFocusSink.current
    Box(
        Modifier.zIndex(if (focused) 1f else 0f).size((high * f.shape).dp, high.dp)
            .keepsPlace(card.key)
            .graphicsLayer { val s = 1f + 0.03f * lift; scaleX = s; scaleY = s }
            .focusRequester(spot)
            .onFocusChanged { if (it.isFocused != focused) { focused = it.isFocused; if (it.isFocused) { sink(spot); onFocused() } } }
            .holdForMenu { YtCardMenu.ask(card) }
            .ytFocusSpot(focused)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = f.video.title, onClick = onClick)
            .ytFocusRing(Color.White, 8.dp) { if (focused) 1f else 0f }
    ) {
        AsyncImage(java.io.File(f.file), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Yt.Raised))
    }
}
