package com.lumera.app.youtube.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.ui.motion.NeonMotion
import com.lumera.app.youtube.HomeLead
import com.lumera.app.youtube.LocalResume
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: "Play something" lays three of the evening it dealt on the table, each with why it
 * is there. OK plays the one in focus with the rest of the evening after it, and Deal again brings
 * three others (critic of finding something to watch, 26 Dec: it began on whatever came first, and
 * whoever didn't want that one had only Next).
 */
@Composable
internal fun YtHandScreen(model: YtModel, onPlay: (YtVideo) -> Unit) {
    val hand = model.hand.collectAsState().value
    LaunchedEffect(hand == null) { if (hand == null) model.pop() }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        if (hand == null) return@Box
        val first = remember { FocusRequester() }
        var held by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            repeat(12) {
                if (held) return@LaunchedEffect
                runCatching { first.requestFocus() }
                delay(80)
            }
        }
        Column(Modifier.fillMaxSize().padding(start = YtPageGutter, end = YtPageGutter, top = 64.dp).onFocusChanged { held = it.hasFocus }) {
            // (what Up does with the one in focus, said beside the name: nobody finds it else)
            var onCards by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle("Three to choose from", "PLAY SOMETHING", Modifier.weight(1f))
                val hint by animateFloatAsState(if (onCards) 1f else 0f, label = "upHint")
                Row(Modifier.padding(bottom = 6.dp).graphicsLayer { alpha = hint }, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(Icons.Rounded.ArrowUpward, null, tint = Yt.Muted, modifier = Modifier.size(18.dp))
                    Text("Another instead of this one", style = Yt.body(15.sp, Yt.Muted, FontWeight.Medium), modifier = Modifier.padding(start = 6.dp))
                }
            }
            Spacer(Modifier.height(22.dp))
            // (which of the three is being thrown away: the one in its place has the focus once it lies there)
            val spots = remember { List(YtModel.Hand.UP) { FocusRequester() } }
            var thrown by remember { mutableIntStateOf(-1) }
            // (only if the one thrown away had it still: the next may be on its way out already)
            var takes by remember { mutableStateOf(false) }
            LaunchedEffect(hand) {
                val at = thrown
                if (at < 0) return@LaunchedEffect
                if (takes) repeat(8) { delay(30); if (runCatching { spots[at].requestFocus() }.isSuccess && held) { thrown = -1; return@LaunchedEffect } }
                else delay(30)
                thrown = -1
            }
            // (back from the one that was picked, it has the focus again: critic, 26 Dec, round 3)
            val from = remember(hand.deal) { hand.up.indexOfFirst { it.id == hand.picked }.coerceAtLeast(0) }
            key(hand.deal) {
                // (the one thrown away gone, what stands beside it takes the focus for no frame)
                Row(Modifier.onFocusChanged { onCards = it.hasFocus }, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    hand.up.forEachIndexed { i, v -> key(v.id) {
                        // (dealt with the three, or alone in another's place)
                        val alone = remember { thrown == i }
                        HandCard(
                            v, hand.why[v.id].orEmpty(), if (alone) 0 else i, alone,
                            onAway = { had ->
                                thrown = i; takes = had
                                model.swap(v.id).also { ok -> if (!ok) { thrown = -1; model.toast("Nothing more to deal just now") } }
                            },
                            Modifier.weight(1f).focusRequester(spots[i])
                                .then(if (i == from) Modifier.focusRequester(first) else Modifier)
                                .then(if (i == hand.up.lastIndex) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                        ) { hand.picked = v.id; onPlay(v) }
                    } }
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextChip("Deal again", icon = Icons.Rounded.Shuffle) { if (!model.deal()) model.toast("Nothing more to deal just now") }
                // (what is put away for later is an evening too, and was never offered as one)
                val waits = remember(hand.deal) { model.waiting().size >= YtModel.Hand.UP }
                // (one chip whichever it says: two took turns and the focus went with the one pressed)
                if (hand.later || waits) TextChip(if (hand.later) "From everything" else "From Watch later") {
                    if (hand.later) { if (!model.deal(anew = true)) model.toast("Nothing more to deal just now") }
                    else if (!model.dealLater()) model.toast("Nothing more in Watch later just now")
                }
                TextChip(HomeLead.runs(hand.run), icon = Icons.Rounded.PlayArrow, modifier = Modifier.focusProperties { right = FocusRequester.Cancel }) { hand.picked = hand.up.first().id; onPlay(hand.up.first()) }
            }
        }
    }
}

@Composable
private fun HandCard(v: YtVideo, why: String, place: Int, alone: Boolean, /** thrown away, with the focus on it or not: true when another takes its place */ onAway: (Boolean) -> Boolean, modifier: Modifier, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "hand")
    // (dealt from the lower right, one after the other, turning flat as it lands)
    val come = remember { Animatable(if (NeonMotion.enabled) 0f else 1f) }
    LaunchedEffect(Unit) { delay(80L * place); come.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 240f)) }
    // (Up throws it off the table: critic of finding something to watch, 27 Dec. Two of three were right
    // and one was not, and only all three could be dealt anew)
    val away = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // (how far it was seen, as its card in a row has it: signed out nothing of it came with the card)
    val kept by LocalResume.version.collectAsState()
    val into = remember(v, kept) { if (v.watchedPercent > 0 || v.durationMs <= 0L) v.watchedPercent else LocalResume.get(v.id)?.let { (it * 100 / v.durationMs).toInt() } ?: 0 }
    LaunchedEffect(focused) { if (focused) { delay(YT_REST); YtPlayback.warm(v) } }
    val context = LocalContext.current
    // (its menu put away gives the focus back here)
    val self = remember { FocusRequester() }
    val sink = LocalFocusSink.current
    val stills = remember(v.id) { listOf("https://i.ytimg.com/vi/${v.id}/hq720.jpg", "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg") }
    var tried by remember(v.id) { mutableIntStateOf(0) }
    val picKey = remember(v.id) { arrayOfNulls<coil.memory.MemoryCache.Key>(1) }
    Column(
        modifier
            .graphicsLayer {
                val c = come.value
                val a = away.value
                translationX = (1f - c) * (120 - 30 * place).dp.toPx()
                translationY = (1f - c) * 240.dp.toPx() - a * 300.dp.toPx()
                rotationZ = (1f - c) * (14f - 4f * place) - a * 7f
                alpha = (c * 1.8f).coerceIn(0f, 1f) * (1f - a * a)
                compositingStrategy = CompositingStrategy.ModulateAlpha
                val z = 1f + 0.04f * lit
                scaleX = z; scaleY = z
            }
            .ytFocusRing(Yt.GlowCore, CORNER) { lit }
            .clip(RoundedCornerShape(CORNER))
            .background(lerp(Yt.Raised, Color.White, 0.06f * lit))
            .ytFocusSpot(focused)
            .focusRequester(self)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) sink(self) }
            .holdForMenu { YtCardMenu.ask(v, plays = onPlay) }
            .onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionUp) return@onPreviewKeyEvent false
                // (one press, one card: held down it would empty the table)
                if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && !away.isRunning && away.value == 0f && come.value > 0.6f) scope.launch {
                    if (NeonMotion.enabled) away.animateTo(1f, tween(190))
                    if (!onAway(focused)) away.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 300f))
                }
                true
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onPlay)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Yt.Raised).ytPictureSpot(focused, 0.dp, id = v.id, url = stills[tried], key = { picKey[0] }, lift = 1.04f)) {
            AsyncImage(
                remember(v.id, tried) {
                    coil.request.ImageRequest.Builder(context).data(stills[tried]).noBars()
                        .apply { v.thumb?.takeIf { it.isNotBlank() }?.let { placeholderMemoryCacheKey(it) } }.crossfade(200).build()
                },
                null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                onError = { if (tried < stills.lastIndex) tried++ },
                // (YouTube's grey "no picture" is 120 x 90: the next still)
                onSuccess = { s -> picKey[0] = s.result.memoryCacheKey; if (s.result.drawable.intrinsicWidth == 120 && tried < stills.lastIndex) tried++ }
            )
            MovingStill(v, focused)
            if (v.durationMs > 0) Pill(formatDuration(v.durationMs), Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
            if (into in 1..94) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x59FFFFFF))) {
                Box(Modifier.fillMaxWidth(into / 100f).height(3.dp).background(Yt.Red))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(why, style = Yt.body(15.sp, Yt.Text.copy(alpha = 0.78f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                remember(v.title) { playerTitle(v.title) }, style = Yt.body(20.sp, Yt.Text, FontWeight.SemiBold).copy(lineHeight = 25.sp),
                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
            )
            Text(remember(v) { HomeLead.brief(v) }, style = Yt.body(15.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private val CORNER = 16.dp
