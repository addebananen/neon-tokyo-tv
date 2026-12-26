package com.lumera.app.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.ui.theme.themed
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: a title's page on its way, opened from outside the app ("What should we watch?",
 * a phone, Home): its name and a dimmed Play with a ring stand over the picture until the page is
 * ready, so the screen says what is coming rather than showing a bare picture (whole-OS critic
 * round 58 found the opened match as a backdrop alone after 6 s). Shown only after a moment, so a
 * page that is ready at once never flashes it.
 */
@Composable
internal fun OsPageLoading(title: String) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(350L)
        shown = true
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(420), label = "pageLoading")
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }, contentAlignment = Alignment.CenterStart) {
        Column(
            modifier = Modifier.padding(start = 48.dp).widthIn(max = 620.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp, fontWeight = FontWeight.SemiBold, lineHeight = 50.sp).themed(),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(start = 22.dp, end = 28.dp)
            ) {
                // (a full ring under the turning arc, so a still frame shows a ring, not a speck:
                // round 59 saw a 4 px dot)
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    color = Color.White.copy(alpha = 0.9f),
                    strokeWidth = 3.dp,
                    trackColor = Color.White.copy(alpha = 0.22f)
                )
                Text(
                    text = "Play",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold).themed(),
                    color = Color.White.copy(alpha = 0.55f)
                )
            }
        }
    }
}
