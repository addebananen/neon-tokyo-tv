package com.lumera.app.livetv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.ui.components.NeonPalette

/*
 * Neon Tokyo OS: Live TV as a real guide. Each channel is a row of its programmes laid out on
 * one time line (two and a half hours from the last half hour), a thin cyan line where now is,
 * and the programme on now on the channel in focus large above the rows.
 */

/** Width of the channel cell left of the time line. */
internal val GUIDE_CELL: Dp = 236.dp
/** How much of the day the time line shows. */
private const val GUIDE_SPAN = 150 * 60_000L
private const val HALF_HOUR = 30 * 60_000L

private val Ice = Color(0xFFF4FBFF)
private val Ink = Color(0xFF0A1530)
private val Night = Color(0xFF0B1A33)

/** Where the time line starts for [now]: the last whole or half hour. */
internal fun guideStart(now: Long): Long {
    val zone = java.util.TimeZone.getDefault().getOffset(now)
    return ((now + zone) / HALF_HOUR) * HALF_HOUR - zone
}

/** The half-hour marks over the time line. */
@Composable
internal fun OsGuideRuler(now: Long, modifier: Modifier = Modifier) {
    val start = guideStart(now)
    Row(modifier.fillMaxWidth().height(26.dp)) {
        Spacer(Modifier.width(GUIDE_CELL))
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val w = maxWidth
            for (i in 0 until (GUIDE_SPAN / HALF_HOUR).toInt()) {
                val at = start + i * HALF_HOUR
                Text(
                    hhmm(at),
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.offset(x = w * (i * HALF_HOUR / GUIDE_SPAN.toFloat()) + 10.dp)
                )
            }
            // Now, as a small pill on the line
            val f = ((now - start) / GUIDE_SPAN.toFloat()).coerceIn(0f, 1f)
            Box(
                Modifier
                    .offset(x = w * f - 22.dp, y = 0.dp)
                    .clip(RoundedCornerShape(50))
                    .background(NeonPalette.Cyan)
                    .padding(horizontal = 7.dp, vertical = 1.dp)
            ) {
                Text(hhmm(now), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** What is on now on the channel in focus, large: its name, time, how far in, what follows. */
@Composable
internal fun OsGuideHero(channel: IptvChannel?, programmes: List<Programme>?, now: Long, modifier: Modifier = Modifier) {
    val nowNext = remember(programmes, now) { programmes?.nowNext(now) }
    val on = nowNext?.now
    val next = nowNext?.next
    Column(modifier.fillMaxWidth().height(112.dp)) {
        Text(
            channel?.let { "${it.number}  ·  ${it.name}".uppercase() } ?: " ",
            color = NeonPalette.Cyan.copy(alpha = 0.9f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            on?.title ?: channel?.name ?: " ",
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (on != null) {
                Text("${hhmm(on.start)} – ${hhmm(on.stop)}", color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp)
                Spacer(Modifier.width(12.dp))
                Progress(on.progress(now), Modifier.width(140.dp))
                Spacer(Modifier.width(12.dp))
                val left = ((on.stop - now) / 60_000L).coerceAtLeast(1)
                Text("$left min left", color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp)
            }
            if (next != null) {
                Text(
                    (if (on != null) "     " else "") + "Next  ${hhmm(next.start)}  ${next.title}",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (on == null && next == null && channel != null) {
                Text("No guide for this channel", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
            }
        }
        on?.description?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One channel: its cell, then its programmes on the time line. */
@Composable
internal fun OsGuideRow(
    modifier: Modifier = Modifier,
    channel: IptvChannel,
    programmes: List<Programme>?,
    now: Long,
    favourite: Boolean,
    last: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onHold: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 200 else 150), label = "guideLit")
    val start = guideStart(now)
    val end = start + GUIDE_SPAN
    val shows = remember(programmes, start) { programmes.orEmpty().filter { it.stop > start && it.start < end } }
    val cellShape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(62.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .okPress(onClick, onHold)
            .focusable()
            .semantics { contentDescription = channel.name },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The channel: white glass with dark writing in focus, as every OS focus
        Row(
            Modifier
                .width(GUIDE_CELL - 8.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    val s = 1f + 0.03f * lit
                    scaleX = s
                    scaleY = s
                }
                .clip(cellShape)
                .background(lerp(Color.White.copy(alpha = 0.07f), Ice, lit))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${channel.number}",
                color = lerp(Color.White.copy(alpha = 0.55f), Ink.copy(alpha = 0.6f), lit),
                fontSize = 13.sp,
                modifier = Modifier.width(30.dp)
            )
            Box(
                Modifier
                    .size(width = 58.dp, height = 36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(lerp(Color.White.copy(alpha = 0.08f), Night.copy(alpha = 0.9f), lit)),
                contentAlignment = Alignment.Center
            ) {
                if (channel.logo.isNotBlank()) {
                    AsyncImage(
                        model = channel.logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp)
                    )
                } else {
                    Text(channel.name.take(3).uppercase(), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                channel.name + (if (favourite) "  ★" else ""),
                color = lerp(Color.White.copy(alpha = 0.92f), Ink, lit),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (last) Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(NeonPalette.Cyan))
        }
        Spacer(Modifier.width(8.dp))
        // The programmes, each a block from its start to its end; the one on now reads brighter
        // and fills to where it has got, and the row in focus lifts all of its blocks a little
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val gap = 3.dp.toPx()
                    val r = CornerRadius(10.dp.toPx())
                    if (shows.isEmpty()) {
                        drawRoundRect(Color.White.copy(alpha = 0.04f + 0.04f * lit), size = Size(w, h), cornerRadius = r)
                    }
                    for (p in shows) {
                        val x0 = ((p.start - start).toFloat() / GUIDE_SPAN * w).coerceAtLeast(0f)
                        val x1 = ((p.stop - start).toFloat() / GUIDE_SPAN * w).coerceAtMost(w)
                        if (x1 - x0 < 2f) continue
                        val onNow = p.isOn(now)
                        val base = if (onNow) 0.13f else 0.06f
                        drawRoundRect(
                            Color.White.copy(alpha = base + 0.06f * lit),
                            topLeft = Offset(x0 + gap / 2, 0f), size = Size(x1 - x0 - gap, h), cornerRadius = r
                        )
                        if (onNow) {
                            // How far it has got, as a deeper cyan wash from its start to now
                            val xn = ((now - start).toFloat() / GUIDE_SPAN * w).coerceIn(x0, x1)
                            drawRoundRect(
                                Brush.horizontalGradient(listOf(NeonPalette.Cyan.copy(alpha = 0.04f), NeonPalette.Cyan.copy(alpha = 0.16f + 0.08f * lit)), startX = x0, endX = xn),
                                topLeft = Offset(x0 + gap / 2, 0f), size = Size((xn - x0 - gap / 2).coerceAtLeast(0f), h), cornerRadius = r
                            )
                            if (lit > 0.01f) drawRoundRect(
                                Color.White.copy(alpha = 0.55f * lit),
                                topLeft = Offset(x0 + gap / 2, 0f), size = Size(x1 - x0 - gap, h), cornerRadius = r,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
                            )
                        }
                    }
                    // Now, across every row
                    val xNow = ((now - start).toFloat() / GUIDE_SPAN * w)
                    drawRect(NeonPalette.Cyan.copy(alpha = 0.85f), topLeft = Offset(xNow - 1f, -6.dp.toPx()), size = Size(2f, h + 12.dp.toPx()))
                }
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val w = maxWidth
                for (p in shows) {
                    val f0 = ((p.start - start).toFloat() / GUIDE_SPAN).coerceAtLeast(0f)
                    val f1 = ((p.stop - start).toFloat() / GUIDE_SPAN).coerceAtMost(1f)
                    val bw = w * (f1 - f0)
                    if (bw < 44.dp) continue
                    Column(
                        Modifier
                            .offset(x = w * f0)
                            .width(bw)
                            .fillMaxHeight()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        val onNow = p.isOn(now)
                        Text(
                            p.title,
                            color = Color.White.copy(alpha = if (onNow) 0.96f else 0.74f),
                            fontSize = 14.sp,
                            fontWeight = if (onNow) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (bw >= 110.dp) Text(
                            hhmm(p.start),
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
                if (shows.isEmpty()) Text(
                    "No guide",
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp)
                )
            }
        }
    }
}
