package com.lumera.app.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.data.Online
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.theme.themed
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: a title's page that got nothing to show, because the box has no network or because
 * no add-on answered. Try again has the focus; without a network the page also opens by itself when
 * the box is back on one.
 */
@Composable
internal fun OsPageFailed(
    why: String = "None of your add-ons answered. It may work in a moment.",
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val retry by rememberUpdatedState(onRetry)
    val offline = remember { !Online.connected(context) }
    val button = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // (the first frame has nothing to give the focus to yet)
        repeat(10) {
            withFrameNanos { }
            if (focused) return@LaunchedEffect
            runCatching { button.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        if (!offline) return@LaunchedEffect
        while (!Online.connected(context)) delay(1_000L)
        // (a network's first moment has no names looked up yet)
        delay(1_000L)
        retry()
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        Column(
            modifier = Modifier.padding(start = 48.dp).widthIn(max = 520.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (offline) "No network right now" else "This page didn't open",
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, fontWeight = FontWeight.SemiBold).themed(),
                color = Color.White
            )
            Text(
                text = if (offline) com.lumera.app.os.osTv("It opens by itself when the box is online again.")
                else why,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp).themed(),
                color = Color.White.copy(alpha = 0.72f)
            )
            val lit by animateFloatAsState(if (focused) 1f else 0f, Glass.Fade, label = "failedPill")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 14.dp)
                    .graphicsLayer { val s = 1f + (Glass.LIFT_SMALL - 1f) * lit; scaleX = s; scaleY = s }
                    .height(50.dp)
                    .widthIn(min = 180.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(lerp(Color.White.copy(alpha = 0.16f), Glass.PaneFocused, lit))
                    .focusRequester(button)
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { retry() }
                    .padding(horizontal = 30.dp)
            ) {
                Text(
                    text = "Try again",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold).themed(),
                    color = lerp(Color.White, Glass.OnFocused, lit)
                )
            }
        }
    }
}
