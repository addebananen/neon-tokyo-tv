package com.lumera.app.youtube.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.ui.motion.NeonMotion
import com.lumera.app.youtube.HomeLead
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay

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
            SectionTitle("Three to choose from", "PLAY SOMETHING")
            Spacer(Modifier.height(22.dp))
            // (back from the one that was picked, it has the focus again: critic, 26 Dec, round 3)
            val from = remember(hand.deal) { hand.up.indexOfFirst { it.id == hand.picked }.coerceAtLeast(0) }
            key(hand.deal) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    hand.up.forEachIndexed { i, v ->
                        HandCard(
                            v, hand.why[v.id].orEmpty(), i,
                            Modifier.weight(1f)
                                .then(if (i == from) Modifier.focusRequester(first) else Modifier)
                                .then(if (i == hand.up.lastIndex) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                        ) { hand.picked = v.id; onPlay(v) }
                    }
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
private fun HandCard(v: YtVideo, why: String, place: Int, modifier: Modifier, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "hand")
    // (dealt from the lower right, one after the other, turning flat as it lands)
    val come = remember { Animatable(if (NeonMotion.enabled) 0f else 1f) }
    LaunchedEffect(Unit) { delay(80L * place); come.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 240f)) }
    LaunchedEffect(focused) { if (focused) { delay(900); YtPlayback.warm(v) } }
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
                translationX = (1f - c) * (120 - 30 * place).dp.toPx()
                translationY = (1f - c) * 240.dp.toPx()
                rotationZ = (1f - c) * (14f - 4f * place)
                alpha = (c * 1.8f).coerceIn(0f, 1f)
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
            if (v.watchedPercent in 1..94) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x59FFFFFF))) {
                Box(Modifier.fillMaxWidth(v.watchedPercent / 100f).height(3.dp).background(Yt.Red))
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
