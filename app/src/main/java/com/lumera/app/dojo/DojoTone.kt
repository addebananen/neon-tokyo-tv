package com.lumera.app.dojo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.BassMark
import kotlinx.coroutines.delay

/**
 * The bass sound just picked with a number key, said for a moment at the top centre of the
 * Dojo, between the lesson's name and its score (the OS's own banner would sit over the score).
 */
@Composable
internal fun TonePill() {
    val t = DojoNav.tone ?: return
    val shown = remember(t) { Animatable(0f) }
    // (says once when it is drawn all the way in: the CI waits for that)
    val told = remember(t) { booleanArrayOf(false) }
    LaunchedEffect(t) {
        shown.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 500f))
        // (longer only for the CI's pictures: the jam debug broadcast's bannerhold)
        delay(maxOf(2_200L, com.lumera.app.jam.JamWidgets.ciHoldMs))
        shown.animateTo(0f, tween(280))
        if (DojoNav.tone === t) DojoNav.tone = null
    }
    // (at the top, in the header's free middle: low down it covered the neck's fret numbers, round 13)
    Box(Modifier.fillMaxSize().padding(top = 26.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier
                // (a little left of the middle: clear of a demo's pill by the combo)
                .offset(x = (-56).dp)
                .graphicsLayer {
                    alpha = shown.value.coerceIn(0f, 1f)
                    translationY = -(1f - shown.value) * 16.dp.toPx()
                }
                .drawBehind {
                    if (!told[0] && shown.value > 0.98f) { told[0] = true; android.util.Log.i("BassDojo", "tone said") }
                    val r = CornerRadius(size.height / 2)
                    drawRoundRect(Ink.copy(alpha = 0.9f), cornerRadius = r)
                    // (a neutral rim: cyan fought the purple of Scales and the green of Root grooves, round 14)
                    drawRoundRect(Color.White.copy(alpha = 0.32f), cornerRadius = r, style = Stroke(1.5.dp.toPx()))
                }
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BassMark(Color.White, Modifier.size(18.dp), plain = true)
            Spacer(Modifier.width(10.dp))
            Say(t.first, 15.sp, font = Heavy)
        }
    }
}
