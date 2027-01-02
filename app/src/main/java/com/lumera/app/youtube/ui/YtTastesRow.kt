package com.lumera.app.youtube.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.motion.osTrailingFade
import com.lumera.app.youtube.YtTastes
import com.lumera.app.youtube.YtVideo

private val FACE = 104.dp

/**
 * Neon Tokyo OS: "Who do you like?", a row of faces under what leads the music tab ([YtTastes]). OK
 * puts a white ring round one, OK again takes it off; with the third the mix is made. Passed by, it
 * is only a row.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TastesRow(asked: YtTastes.Asked, onFocused: (YtVideo) -> Unit, onPick: (YtVideo) -> Unit) {
    val gutter = LocalYtGutter.current
    val density = LocalDensity.current
    val at = rememberLazyListState()
    val first = remember { FocusRequester() }
    // (a row inside the page's own pivot scrolls by its own, as the doors over Explore do)
    val pivot = remember(density, gutter) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { gutter.toPx() }) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = gutter, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Who do you like?", style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1)
            val left = YtTastes.ENOUGH - asked.chosen.size
            Text(
                if (asked.making) "Making your mix\u2026" else if (left == YtTastes.ENOUGH) "Choose three and your mix is made" else if (left == 1) "One more" else "$left more",
                style = Yt.body(13.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 12.dp)
            )
            // (the three chosen beside the words, on their way into the mix: a ring said nothing of what was
            // being made; whole-OS critic round 62)
            if (asked.making) Row(Modifier.padding(start = 12.dp), horizontalArrangement = Arrangement.spacedBy((-9).dp)) {
                asked.chosen.mapNotNull { id -> asked.faces.firstOrNull { it.id == id } }.take(3).forEachIndexed { i, a ->
                    val come = remember(a.id) { androidx.compose.animation.core.Animatable(0f) }
                    LaunchedEffect(a.id) { kotlinx.coroutines.delay(i * 60L); come.animateTo(1f, tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
                    AsyncImage(a.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).graphicsLayer { alpha = come.value; translationY = (1f - come.value) * 36.dp.toPx(); val s = 1.8f - 0.8f * come.value; scaleX = s; scaleY = s }.clip(CircleShape).background(Yt.Raised))
                }
            }
        }
        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
            LazyRow(
                state = at,
                modifier = Modifier.fillMaxWidth().focusRestorer { if (at.firstVisibleItemIndex == 0) first else FocusRequester.Default }
                    .osLeadingFade(clearUntil = gutter - Yt.CardGap, opaqueAt = gutter - 5.dp)
                    .osTrailingFade(gutter + 72.dp, clear = 14.dp) { at.canScrollForward },
                contentPadding = PaddingValues(start = gutter, end = gutter, top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                itemsIndexed(asked.faces, key = { _, a -> a.id }) { i, a ->
                    Face(a, a.id in asked.chosen, asked.making, if (i == 0) Modifier.focusRequester(first) else Modifier, { onFocused(a) }) { onPick(a) }
                }
            }
        }
    }
}

@Composable
private fun Face(a: YtVideo, chosen: Boolean, making: Boolean, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "face")
    val ring by animateFloatAsState(if (chosen) 1f else 0f, Yt.focusSpring, label = "faceRing")
    // (the mix on its way: those it is made from stay lit)
    val back by animateFloatAsState(if (making && !chosen) 0.35f else 1f, tween(300), label = "faceBack")
    Column(Modifier.width(FACE).graphicsLayer { alpha = back }, horizontalAlignment = Alignment.CenterHorizontally) {
        // (the tick beside the focus's ring, not under it: it was drawn over; run 856, m-248)
        Box(Modifier.size(FACE).graphicsLayer { val z = 1f + 0.06f * lit; scaleX = z; scaleY = z }) {
            Box(
                modifier
                    .fillMaxSize()
                    .ytFocusRing(Color.White, FACE / 2) { lit }
                    .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            ) {
                // (their initial on a colour of their own until the picture is here: a row of empty discs; whole-OS critic round 64)
                Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF141B2A)), contentAlignment = Alignment.Center) {
                    // (a night disc, all alike, and the letter only where the picture is long in coming: the tab
                    // opened as a row of coloured letters; looks critic round 79)
                    var there by remember(a.id) { mutableStateOf(false) }
                    var late by remember(a.id) { mutableStateOf(false) }
                    LaunchedEffect(a.id) { kotlinx.coroutines.delay(1_500); late = true }
                    if (late && !there) Text(a.title.trim().take(1).uppercase(), style = Yt.body(30.sp, Color.White.copy(alpha = 0.6f), FontWeight.Medium), maxLines = 1)
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    AsyncImage(remember(a.thumb) { coil.request.ImageRequest.Builder(ctx).data(a.thumb).crossfade(160).build() }, null, contentScale = ContentScale.Crop, onSuccess = { there = true }, modifier = Modifier.fillMaxSize())
                }
                // (chosen: a white ring inside the picture's edge, clear of the focus's own round it, and a tick)
                Box(Modifier.fillMaxSize().drawBehind {
                    if (ring <= 0.01f) return@drawBehind
                    val w = 4.dp.toPx()
                    drawCircle(Color.Black, size.minDimension / 2, alpha = 0.22f * ring.coerceIn(0f, 1f))
                    drawCircle(Color.White, size.minDimension / 2 - w / 2, style = Stroke(w), alpha = ring.coerceIn(0f, 1f))
                })
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(28.dp).graphicsLayer { scaleX = ring; scaleY = ring; alpha = ring.coerceIn(0f, 1f) }.clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Check, if (chosen) "Chosen" else null, tint = Color(0xFF101014), modifier = Modifier.size(18.dp)) }
        }
        Text(
            a.title, style = Yt.body(13.sp, if (focused || chosen) Yt.Text else Yt.Muted, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp).fillMaxWidth()
        )
    }
}
