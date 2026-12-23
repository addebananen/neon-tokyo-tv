package com.lumera.app.ui.player.os

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.ui.theme.themed

/**
 * Neon Tokyo OS: episodes that followed on by themselves, with no press on the remote in between.
 * After the third such episode the player asks before the next one, as Netflix does, so a series
 * doesn't play on to an empty sofa all night.
 */
object StillWatching {
    /** Episodes started by the countdown alone since the last press on the remote. */
    var unattended = 0
        private set

    /** How many may follow on alone before the player asks. */
    const val ASK_AFTER = 2

    fun pressed() { unattended = 0 }

    fun followedOn() { unattended++ }

    val shouldAsk: Boolean get() = unattended >= ASK_AFTER
}

/**
 * "Still watching?" over the paused film, at the end of an episode: the show's name, the episode
 * that waits, Continue (in focus) or I'm done. Back means I'm done.
 */
@Composable
fun StillWatchingOverlay(
    show: String,
    nextLine: String?,
    onContinue: () -> Unit,
    onStop: () -> Unit
) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 220f)) }
    val continueRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(120)
        runCatching { continueRequester.requestFocus() }
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
            .background(
                Brush.verticalGradient(
                    0f to Color(0xB3050B18),
                    0.5f to Color(0xD9050B18),
                    1f to Color(0xF2050B18)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 620.dp)
                .graphicsLayer {
                    val t = appear.value
                    translationY = (1f - t) * 26.dp.toPx()
                    val s = 0.96f + 0.04f * t
                    scaleX = s; scaleY = s
                }
        ) {
            Text(
                text = "STILL WATCHING?",
                // (spaced as "UP NEXT" and "CREDITS": the theme's own spacing drew it tighter, round 11)
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold).themed().copy(letterSpacing = 1.4.sp),
                // (the OS's one cyan, as Up next's and the guide's eyebrows: round 2 found it paler)
                color = com.lumera.app.ui.components.NeonPalette.Cyan.copy(alpha = 0.92f)
            )
            // (why it asks, and that nothing plays until it is answered: the question alone left
            // open what would happen next, critic film round 19; as the fourth and dimmest line it
            // was read last, after the buttons' question had been taken in: it is the question's
            // own second half, right under it, whole-OS round 56)
            Spacer(Modifier.height(8.dp))
            Text(
                text = when (StillWatching.ASK_AFTER) { 2 -> "Two"; 3 -> "Three"; else -> "${StillWatching.ASK_AFTER}" } +
                    " episodes played on their own, so the next one waits for you",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp).themed(),
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = show,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 36.sp, fontWeight = FontWeight.SemiBold).themed(),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!nextLine.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = nextLine,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp).themed(),
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(30.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MomentButton("Keep watching", Modifier.focusRequester(continueRequester), onContinue)
                MomentButton("I\u2019m done", Modifier, onStop)
            }
        }
    }
}

@Composable
private fun MomentButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "momentButton")
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .graphicsLayer { val s = 1f + 0.06f * lit; scaleX = s; scaleY = s }
            .height(48.dp)
            .clip(shape)
            .background(lerp(Color.White.copy(alpha = 0.14f), Color(0xFFF5F7FA), lit))
            // (a hairline rim when not in focus, as the player's other pills have: a bare dark
            // plate stood apart from them, critic film round 21)
            .border(1.dp, Color.White.copy(alpha = 0.16f * (1f - lit)), shape)
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .focusable(interactionSource = interaction)
            .padding(horizontal = 26.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold).themed(),
            color = lerp(Color.White, Color(0xFF0A1726), lit)
        )
    }
}
