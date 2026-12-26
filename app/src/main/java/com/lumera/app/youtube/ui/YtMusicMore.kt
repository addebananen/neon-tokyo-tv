package com.lumera.app.youtube.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.youtube.HomeRows
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtSettings
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** Neon Tokyo OS: Now Playing's sleep line asked for from outside it (More's row, the CI's shot of it). */
internal val sleepAsked = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** Neon Tokyo OS: Now Playing's queue opened on what has been played, for the CI's shot of it. */
internal val playedAsked = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** "Off", the last of [SleepLine]'s choices while a timer runs. */
private const val SLEEP_OFF = -2

/**
 * Neon Tokyo OS: the sleep timer in two presses, in the place of Now Playing's buttons: how long, or
 * to the end of this song or its album, last night's choice in focus (critic of an evening with
 * music, 26 Dec: it stood twelve rows down in More and was stepped through one press at a time, and
 * at half past ten that is the button one is looking for). Back, or a move away, closes it.
 */
@Composable
internal fun SleepLine(album: Boolean, height: Dp, onLeft: () -> Unit, onDone: () -> Unit) {
    val settings = YtSettings.get(LocalContext.current)
    val set = remember { YtPlayback.sleep.value }
    val choices = remember(album) {
        listOf(15, 30, 45, 60, 0) + (if (album) listOf(YtPlayback.Sleep.ALBUM) else emptyList()) + (if (set != null) listOf(SLEEP_OFF) else emptyList())
    }
    val first = remember { (set?.minutes ?: settings.sleepLast).let { m -> if (m in choices) m else if (m == YtPlayback.Sleep.ALBUM) 0 else 30 } }
    var on by remember { mutableIntStateOf(first) }
    val here = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    val came = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        android.util.Log.i("NeonYouTube", "sleep line: ${choices.joinToString(",")}, on $first")
        launch { came.animateTo(1f, tween(240)) }
        repeat(20) { if (inside) return@LaunchedEffect; runCatching { here.requestFocus() }; delay(40) }
    }
    // (left for good, not between two of its choices: a row says for a moment that no one holds it as the
    // focus goes from one to the next, and Right from 30 closed the line; runs 783-810)
    LaunchedEffect(held, inside) { if (inside && !held) { delay(80); onLeft() } }
    BackHandler { onDone() }
    Column(
        Modifier.heightIn(min = height).graphicsLayer { alpha = came.value; translationX = 14.dp.toPx() * (1f - came.value) }
            .onFocusChanged { held = it.hasFocus; if (it.hasFocus) inside = true }
    ) {
        Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Bedtime, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(2.dp))
            choices.forEach { m ->
                SleepChip(
                    when (m) { 60 -> "60 min"; 0 -> "This song"; YtPlayback.Sleep.ALBUM -> "This album"; SLEEP_OFF -> "Off"; else -> "$m" },
                    chosen = set?.minutes == m, modifier = if (m == first) Modifier.focusRequester(here) else Modifier, onFocus = { on = m }
                ) {
                    if (m == SLEEP_OFF) YtPlayback.setSleep(null) else { settings.sleepLast = m; YtPlayback.setSleep(m) }
                    onDone()
                }
            }
        }
        Text(
            when (on) {
                SLEEP_OFF -> "The music plays on"
                0 -> "The music stops after this song and the TV goes dark"
                YtPlayback.Sleep.ALBUM -> "The music stops when the album ends and the TV goes dark"
                else -> "The music fades out in $on minutes and the TV goes dark"
            },
            style = Yt.body(13.sp, Color.White.copy(alpha = 0.72f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SleepChip(label: String, chosen: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "sleepChip")
    Text(
        label, maxLines = 1, softWrap = false,
        style = Yt.body(13.5.sp, lerp(if (chosen) Color.White else Color.White.copy(alpha = 0.82f), Color.Black, f), if (chosen) FontWeight.Bold else FontWeight.Medium),
        modifier = modifier
            .graphicsLayer { val s = 1f + 0.05f * f; scaleX = s; scaleY = s }
            .drawBehind {
                val r = CornerRadius(size.height / 2f)
                if (f > 0.01f) drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.22f * f, style = Stroke(5.dp.toPx()))
                drawRoundRect(lerp(if (chosen) Color(0x4DFFFFFF) else Color.White.copy(alpha = 0.08f), Yt.GlowCore, f), cornerRadius = r)
            }
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp)
    )
}

/** How many of the songs played the queue keeps above it. */
private const val PLAYED = 10

/** Neon Tokyo OS: the songs played before the one playing, the oldest first, none that waits to be played again. */
internal fun playedBefore(now: YtNowPlaying): List<YtVideo> {
    val waits = now.upNext.take(60).mapTo(HashSet()) { it.id }
    now.video?.let { waits.add(it.id) }
    return now.history.filter { it.playable && !it.isLive && it.id !in waits && (it.kind == YtVideo.Kind.Music || HomeRows.looksLikeMusic(it)) }
        .distinctBy { it.id }.take(PLAYED).asReversed()
}

/**
 * Neon Tokyo OS: over the queue, one press up from its first song: what has been played. OK opens the
 * songs in its place, the latest nearest the queue (critic of an evening with music, 26 Dec: the song
 * three back could only be reached by pressing Previous past the two between).
 */
@Composable
internal fun PlayedLine(songs: Int, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "played")
    Row(
        Modifier.fillMaxWidth().height(40.dp)
            .graphicsLayer { val s = 1f + 0.03f * f; scaleX = s; scaleY = s }
            .drawBehind { if (f > 0.01f) drawRoundRect(Color(0xFFF5F5F7), cornerRadius = CornerRadius(12.dp.toPx()), alpha = f) }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.History, null, tint = plateInk(Yt.Muted, f), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("Played before this", style = Yt.body(13.sp, plateInk(Color.White.copy(alpha = 0.8f), f), FontWeight.Medium), maxLines = 1, modifier = Modifier.weight(1f))
        Text("$songs", style = Yt.body(12.sp, plateInk(Yt.Muted, f)), maxLines = 1)
    }
}
