package com.lumera.app.ui.player.os

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lumera.app.ui.theme.GlassFamily
import kotlinx.coroutines.delay

/** A pause this long is an interval. */
internal val intervalAfterMs: Long get() = com.lumera.app.os.OsPlayerPreview.intervalMs.takeIf { it > 0L } ?: (3 * 60_000L)

/** How far back the film goes on from after one. */
internal const val INTERVAL_BACK_MS = 5_000L

private val Lamp = Color(0xFFFFC387)

/**
 * Neon Tokyo OS: the house lights of a cinema in the interval: two lamps high on the walls, warm on the
 * dark round the paused film. Up slowly once it has stood a while; down in a second as it plays on.
 */
@Composable
internal fun OsHouseLights(up: Boolean) {
    val k by animateFloatAsState(
        if (up) 1f else 0f,
        if (com.lumera.app.os.OsAccess.reduceMotion) tween(0) else if (up) tween(5_200, easing = FastOutSlowInEasing) else tween(1_200, easing = LinearOutSlowInEasing),
        label = "houseLights"
    )
    if (!up && k <= 0.004f) return
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            for (x in listOf(0.14f, 0.86f)) {
                val at = Offset(size.width * x, -size.height * 0.05f)
                // (the lamp's own pool on the wall, and its reach into the room)
                drawRect(Brush.radialGradient(listOf(Lamp.copy(alpha = 0.34f * k), Lamp.copy(alpha = 0.13f * k), Color.Transparent), at, size.height * 0.34f))
                drawRect(Brush.radialGradient(listOf(Lamp.copy(alpha = 0.13f * k), Color.Transparent), at, size.width * 0.52f))
            }
        }
    )
}

/** "INTERVAL  \u00B7  4 MIN" under the clock. */
@Composable
internal fun OsIntervalLine(modifier: Modifier = Modifier) {
    var min by remember { mutableIntStateOf((intervalAfterMs / 60_000L).toInt()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000L); min++ } }
    Text(
        if (min < 1) "INTERVAL" else "INTERVAL  \u00B7  $min MIN",
        color = Lamp.copy(alpha = 0.86f), fontFamily = GlassFamily, fontSize = 12.sp, lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp, maxLines = 1, modifier = modifier
    )
}
