package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.youtube.YtNight
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: the night's question in the corner ("Still watching?", the sleep timer's last
 * minute, where to go on from in the morning) and the black screen after it ([YtNight]). The
 * remote's keys reach it before anything under it, so it takes no focus from what is open.
 */
@Composable
internal fun NightOver(modifier: Modifier = Modifier) {
    val card by YtNight.card.collectAsState()
    val dark by YtNight.dark.collectAsState()
    // (what it said stays on it while it leaves)
    var last by remember { mutableStateOf<YtNight.Card?>(null) }
    LaunchedEffect(card) { if (card != null) last = card }
    Box(modifier) {
        AnimatedVisibility(
            card != null, Modifier.align(Alignment.BottomEnd),
            enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 6 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(240)) { it / 8 }
        ) { (card ?: last)?.let { Question(it) } }
        // The screen goes dark slowly, as a lamp turned down, and comes back at once
        val black by animateFloatAsState(if (dark) 1f else 0f, tween(if (dark) 2_400 else 280), label = "night")
        Box(Modifier.fillMaxSize().drawBehind { if (black > 0.002f) drawRect(Color.Black, alpha = black) })
    }
}

@Composable
private fun Question(c: YtNight.Card) {
    val left by androidx.compose.runtime.produceState(secondsTo(c.until), c.until) { while (c.until > 0L) { value = secondsTo(c.until); delay(500) } }
    Column(
        Modifier
            .padding(end = 55.dp, bottom = 36.dp)
            .width(420.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Yt.Panel.copy(alpha = 0.985f))
            .border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
            .padding(22.dp)
    ) {
        Text(c.title, style = Yt.body(22.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1)
        Text(
            if (c.until > 0L) "${c.line} in $left s" else c.line,
            style = Yt.body(15.sp, Yt.Muted), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)
        )
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            c.choices.forEachIndexed { i, t ->
                val lit by animateFloatAsState(if (i == c.pick) 1f else 0f, tween(140), label = "lit")
                Box(
                    Modifier
                        .height(40.dp)
                        .drawBehind {
                            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                            // (the dark glass and fine edge the app's other buttons wear: looks critic round 44)
                            drawRoundRect(Color(0x99101318), cornerRadius = r)
                            val w = 1.dp.toPx()
                            drawRoundRect(Color.White.copy(alpha = 0.18f), androidx.compose.ui.geometry.Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), r, androidx.compose.ui.graphics.drawscope.Stroke(w))
                            if (lit > 0.01f) drawRoundRect(Color.White, cornerRadius = r, alpha = lit)
                        }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(t, style = Yt.body(15.sp, androidx.compose.ui.graphics.lerp(Yt.Text, Color.Black, lit), FontWeight.SemiBold), maxLines = 1)
                }
            }
        }
    }
}

private fun secondsTo(until: Long): Long = ((until - android.os.SystemClock.uptimeMillis() + 999L) / 1000L).coerceAtLeast(0L)
