package com.lumera.app.youtube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.HomeLead

/**
 * Neon Tokyo OS: what Home leads with, across the page ([HomeLead]): its picture melting into the
 * card from the right, why it leads, its name, and Play with "Play something" beside it. Only the
 * buttons take the focus.
 */
@Composable
internal fun YtLeadCard(lead: HomeLead.Lead, first: FocusRequester, onPlay: () -> Unit, onSomething: (() -> Unit)?, onFocused: () -> Unit) {
    val v = lead.video
    val sink = LocalFocusSink.current
    val self = remember { FocusRequester() }
    val other = remember { FocusRequester() }
    Box(
        Modifier
            .padding(start = LocalYtGutter.current, end = 55.dp, top = 2.dp, bottom = 4.dp)
            .fillMaxWidth()
            .height(212.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Yt.Panel)
    ) {
        // (its large still, then the ones every video has, as the card's own do)
        val stills = remember(v.id) { listOf("https://i.ytimg.com/vi/${v.id}/maxresdefault.jpg", "https://i.ytimg.com/vi/${v.id}/hq720.jpg", "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg") }
        var tried by remember(v.id) { mutableIntStateOf(0) }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.62f)
                .drawWithContent {
                    drawContent()
                    // the picture melts into the card where the words begin
                    drawRect(Brush.horizontalGradient(0f to Yt.Panel, 0.12f to Yt.Panel.copy(alpha = 0.92f), 0.55f to Yt.Panel.copy(alpha = 0.18f), 0.8f to Color.Transparent))
                    drawRect(Brush.verticalGradient(0.7f to Color.Transparent, 1f to Yt.Panel.copy(alpha = 0.45f)))
                }
        ) {
            AsyncImage(
                stills[tried], null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                onError = { if (tried < stills.lastIndex) tried++ },
                // (YouTube's grey "no picture" is 120 x 90: the next still)
                onSuccess = { s -> if (s.result.drawable.intrinsicWidth == 120 && tried < stills.lastIndex) tried++ }
            )
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 28.dp, end = 12.dp).fillMaxWidth(0.52f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (lead.kind == HomeLead.Kind.Live) Box(Modifier.padding(end = 8.dp).width(8.dp).height(8.dp).drawBehind { drawCircle(Yt.Red) })
                Text(lead.why.uppercase(), style = YtType.eyebrow(11.sp), maxLines = 1)
            }
            CutText(playerTitle(v.title), style = YtType.headline(24.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            if (lead.facts.isNotBlank()) CutText(lead.facts, style = Yt.body(14.sp, Yt.Muted, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val word = when (lead.kind) { HomeLead.Kind.Resume -> "Resume"; HomeLead.Kind.Live -> "Watch live"; else -> "Play" }
                TextChip(
                    word, lit = true, icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.focusRequester(first).focusRequester(self).onFocusChanged { if (it.isFocused) { sink(self); onFocused() } }
                ) { onPlay() }
                if (onSomething != null) TextChip(
                    "Play something", icon = Icons.Rounded.Shuffle,
                    modifier = Modifier.focusRequester(other).focusProperties { right = FocusRequester.Cancel }.onFocusChanged { if (it.isFocused) { sink(other); onFocused() } }
                ) { onSomething() }
                else Spacer(Modifier.width(1.dp))
            }
        }
        // How far one got, along the card's foot
        if (v.watchedPercent in 1..99 && lead.kind == HomeLead.Kind.Resume) Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).drawBehind {
                drawRect(Color.White.copy(alpha = 0.16f))
                drawRect(Yt.Red, Offset.Zero, Size(size.width * v.watchedPercent / 100f, size.height))
            }
        )
    }
}
