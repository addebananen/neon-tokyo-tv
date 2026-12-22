package com.lumera.app.youtube.ui

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtScreen
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: a channel's head, as YouTube's own apps have it: its round picture, its name, how
 * many subscribe, and what to do (Play all, Shuffle, Subscribe). The picture's colours glow softly
 * behind it. Subscribers and whether you subscribe come with the first of its videos' details.
 */
@Composable
internal fun ChannelHeader(screen: YtScreen.Channel, rows: List<YtRow>, onPlayAll: (List<YtVideo>, Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account by YtEngine.account.collectAsState()
    // The channel's own videos: the first row of plain videos (not Shorts, not live)
    val videos = remember(rows) {
        rows.firstOrNull { r -> r.items.count { it.playable && !it.isShorts && !it.isLive } >= 3 }
            ?.items?.filter { it.playable && !it.isShorts && !it.isLive }.orEmpty()
    }
    var avatar by remember(screen.channelId) { mutableStateOf(screen.avatar?.takeIf { it.isNotBlank() }) }
    var subscribers by remember(screen.channelId) { mutableStateOf<String?>(null) }
    var subscribed by remember(screen.channelId) { mutableStateOf<Boolean?>(null) }
    val probe = videos.firstOrNull() ?: rows.firstNotNullOfOrNull { r -> r.items.firstOrNull { it.playable && it.channelId == screen.channelId } }
    LaunchedEffect(probe?.id) {
        val v = probe ?: return@LaunchedEffect
        val meta = YtEngine.metadata(v) ?: return@LaunchedEffect
        // Only when the video is the channel's own (a "featured" row can lead with someone else's)
        if (meta.channelId != null && meta.channelId != screen.channelId) return@LaunchedEffect
        if (avatar == null) avatar = meta.authorImageUrl?.takeIf { it.isNotBlank() }
        subscribers = meta.subscriberCount?.takeIf { it.isNotBlank() }
        subscribed = meta.isSubscribed
        Log.i("NeonYouTube", "channel ${screen.title}: ${subscribers ?: "no count"}, subscribed=${meta.isSubscribed}")
    }
    val play = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { delay(120); play.requestFocus() } }
    val shown by animateFloatAsState(if (avatar != null) 1f else 0f, tween(400), label = "avatar")
    Box(Modifier.fillMaxWidth().height(196.dp)) {
        // The picture's colours alone, blurred wide behind the head (never its shapes)
        avatar?.let { a ->
            AsyncImage(
                model = ImageRequest.Builder(context).data(a).size(96, 96).transformations(ColoursOnly).build(),
                contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.offset(x = (-40).dp, y = (-60).dp).size(560.dp, 300.dp).blur(70.dp).graphicsLayer { alpha = 0.42f * shown }
            )
        }
        Row(Modifier.padding(start = 56.dp, top = 40.dp, end = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(104.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            ) {
                avatar?.let { a ->
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(a).size(240, 240).crossfade(200).build(),
                        contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(104.dp).clip(CircleShape)
                    )
                }
            }
            Spacer(Modifier.width(26.dp))
            Column(Modifier.weight(1f)) {
                Text("CHANNEL", style = YtType.eyebrow(11.sp))
                Text(screen.title, style = YtType.headline(30.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val facts = listOfNotNull(subscribers, if (videos.isNotEmpty()) "${videos.size} videos here" else null).joinToString("  \u00B7  ")
                Text(facts.ifEmpty { " " }, style = Yt.body(14.sp, Yt.Muted, FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.focusRequester(play)) {
                        TextChip("\u25B6  Play all", lit = true) { if (videos.isNotEmpty()) onPlayAll(videos, false) }
                    }
                    if (videos.size > 1) TextChip("Shuffle") { onPlayAll(videos, true) }
                    val on = subscribed
                    if (account != null && on != null) TextChip(if (on) "Subscribed" else "Subscribe", lit = false) {
                        subscribed = !on
                        Log.i("NeonYouTube", "channel ${if (on) "unsubscribe" else "subscribe"} ${screen.channelId}")
                        scope.launch { YtEngine.subscribe(screen.channelId, !on) }
                    }
                }
            }
        }
    }
}
