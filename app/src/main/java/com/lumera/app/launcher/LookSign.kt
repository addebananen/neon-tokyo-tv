package com.lumera.app.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A word as a lit neon tube in [light]: its halo, its glow, and the white-hot tube itself. */
@Composable
internal fun NeonWord(words: String, light: Color, size: TextUnit, modifier: Modifier = Modifier, glow: Float = 1f) {
    val px = LocalDensity.current.density
    val base = TextStyle(fontFamily = tiltNeon(), fontSize = size, letterSpacing = 1.sp)
    val halo = lerp(light, Color.White, 0.08f)
    Box(modifier) {
        BasicText(words, style = base.copy(color = halo.copy(alpha = 0.5f), shadow = Shadow(halo.copy(alpha = glow), blurRadius = 30f * px)), maxLines = 1)
        BasicText(words, style = base.copy(color = halo, shadow = Shadow(halo.copy(alpha = glow), blurRadius = 11f * px)), maxLines = 1)
        BasicText(words, style = base.copy(color = lerp(light, Color.White, 0.82f), shadow = Shadow(halo.copy(alpha = glow), blurRadius = 3f * px)), maxLines = 1)
    }
}

/**
 * Neon Tokyo OS: a whole look just put on signs itself. Its name lights once under Home's clock as a neon
 * tube in the look's own light, stutters alight as the rows come back, and goes out by itself. It
 * takes no focus and holds nothing up: a press that goes elsewhere puts it out at once.
 */
internal object LookSign {
    class Sign(val name: String, val light: Color)

    var sign by mutableStateOf<Sign?>(null)
        private set

    fun light(name: String, light: Color) {
        if (!com.lumera.app.os.NeonOs.box || name.isBlank()) return
        sign = Sign(name, light)
    }

    fun out(of: Sign) { if (sign === of) sign = null }
}

@Composable
internal fun BoxScope.LookSignOver(/** Home itself is what is seen: no sheet, panel or app over it. */ seen: Boolean) {
    val now = LookSign.sign ?: return
    val lit = remember(now) { Animatable(0f) }
    LaunchedEffect(now, seen) {
        if (!seen) {
            // (put on from a page of its own, as the album's: it waits a little for Home to be seen)
            if (lit.value > 0f) LookSign.out(now) else { kotlinx.coroutines.delay(6_000); LookSign.out(now) }
            return@LaunchedEffect
        }
        android.util.Log.i("LookSign", "lit ${now.name}")
        if (com.lumera.app.os.OsAccess.still) lit.animateTo(1f, tween(240)) else {
            kotlinx.coroutines.delay(180)
            lit.animateTo(1f, keyframes { durationMillis = 620; 0f at 0; 0.8f at 70; 0.15f at 140; 0.95f at 230; 0.5f at 300; 1f at 400; 0.8f at 460; 1f at 560 })
        }
        // (an animation's own time, so the CI can hold it for its shot; with no animations a plain wait)
        if (com.lumera.app.os.OsAccess.still) kotlinx.coroutines.delay(2_400) else Animatable(0f).animateTo(1f, tween(2_400, easing = androidx.compose.animation.core.LinearEasing))
        lit.animateTo(0f, tween(520))
        LookSign.out(now)
    }
    // (under the clock, in the corner the pictures leave dark for it: in the middle it stood across the
    // faces of a photo of one's own)
    val size = (32f * (14f / now.name.length.coerceAtLeast(1))).coerceIn(22f, 32f).sp
    NeonWord(
        now.name, now.light, size,
        Modifier
            .align(Alignment.TopStart)
            .padding(start = Side, top = 124.dp)
            .graphicsLayer { alpha = lit.value; clip = false; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
            .drawBehind {
                // a little night behind it, so it reads over a white sky too, and its light on that
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                val r = this.size.width * 0.72f + 26.dp.toPx()
                fun pool(color: Color, k: Float) = drawContext.canvas.run {
                    save(); translate(c.x, c.y); scale(1f, 0.46f); translate(-c.x, -c.y)
                    drawCircle(Brush.radialGradient(0f to color.copy(alpha = k), 0.42f to color.copy(alpha = k * 0.82f), 0.74f to color.copy(alpha = k * 0.28f), 1f to color.copy(alpha = 0f), center = c, radius = r), r, c)
                    restore()
                }
                pool(Color(0xFF04081A), 0.8f)
                pool(now.light, 0.2f)
            }
    )
}
