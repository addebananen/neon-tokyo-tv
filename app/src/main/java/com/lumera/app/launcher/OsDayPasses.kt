package com.lumera.app.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.lumera.app.launcher.glass.DeepBlueTide
import java.util.Calendar
import kotlin.math.cos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DAY_MS = 86_400_000L

/**
 * A whole day passes over Deep Blue (Hold OK on its card in the picker): the sea goes through its
 * dawn, day, golden hour, dusk and night in about six seconds with Home's clock running along, and
 * lands on now. Let go on the way and it glides back to now, the short way round. A day let go of
 * in its first second runs to its end by itself, so a remote that can't hold a key sees it too.
 */
@Composable
internal fun BoxScope.DayPasses(letGo: () -> Int, onDone: () -> Unit) {
    val context = LocalContext.current
    val start = remember { System.currentTimeMillis() }
    // Hours gone since now, 0 .. 24
    val gone = remember { Animatable(0f) }
    val there = remember { Animatable(0f) }
    DisposableEffect(Unit) { onDispose { DeepBlueTide.pass(0L) } }
    LaunchedEffect(Unit) {
        warmDayStills(context)
        android.util.Log.i("OsThemes", "the day passes")
        launch { snapshotFlow { gone.value }.collect { DeepBlueTide.pass((it % 24f * 3_600_000f).toLong()) } }
        launch { there.animateTo(1f, tween(260)) }
        // (a breath at now, then even through the day, slowing as it comes home)
        val run = launch { gone.animateTo(24f, tween(6_400, delayMillis = 120, easing = CubicBezierEasing(0.28f, 0.12f, 0.6f, 1f))) }
        val back = launch {
            snapshotFlow { gone.value > 2f }.first { it }
            val early = letGo()
            snapshotFlow { letGo() > early }.first { it }
            run.cancel()
            val h = gone.value
            val home = if (h < 12f) 0f else 24f
            gone.animateTo(home, tween((420 + 70 * kotlin.math.abs(home - h)).toInt(), easing = FastOutSlowInEasing))
        }
        run.join()
        if (gone.value < 24f) back.join() else back.cancel()
        DeepBlueTide.pass(0L)
        android.util.Log.i("OsThemes", "the day is back at now")
        there.animateTo(0f, tween(220))
        onDone()
    }
    val cal = remember { Calendar.getInstance().apply { timeInMillis = start } }
    val sun = remember { DeepBlueTide.sunTimes(cal.get(Calendar.DAY_OF_YEAR), cal.timeZone.getOffset(start) / 3_600_000.0) }
    fun hour(): Float = (((start + (gone.value * 3_600_000f).toLong() + cal.timeZone.getOffset(start)) % DAY_MS) / 3_600_000f)
    val name by remember {
        derivedStateOf {
            DeepBlueTide.turn(start + ((gone.value % 24f) * 3_600_000f).toLong(), "").let { OsSky.name(if (it.f < 0.5) it.from else it.to) }
        }
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = there.value }.drawBehind {
            drawRect(Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color(0xB3040914)))
        }
    )
    Column(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp).width(420.dp).graphicsLayer { alpha = there.value },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        // The day's own line: the sun's path over the horizon from midnight to midnight, and the
        // sun on it, or the moon while it is under
        Canvas(Modifier.fillMaxWidth().height(58.dp)) {
            val rise = sun.first.toFloat(); val set = sun.second.toFloat()
            val noon = (rise + set) / 2f; val half = (set - rise) / 2f
            // the height of the sun at [h], 1 at noon, 0 at sunrise and sunset, under it at night
            fun height(h: Float): Float {
                var d = h - noon
                if (d > 12f) d -= 24f
                if (d < -12f) d += 24f
                val c0 = cos(Math.PI * half / 12.0).toFloat()
                val c = cos(Math.PI * d / 12.0).toFloat()
                return if (c >= c0) (c - c0) / (1f - c0) else -(c0 - c) / (1f + c0)
            }
            val sea = size.height * 0.62f
            fun y(h: Float): Float = height(h).let { if (it > 0f) sea - it * (sea - 9.dp.toPx()) else sea - it * (size.height - sea - 7.dp.toPx()) }
            fun x(h: Float) = 7.dp.toPx() + h / 24f * (size.width - 14.dp.toPx())
            val path = Path()
            for (i in 0..96) (i / 4f).let { h -> if (i == 0) path.moveTo(x(h), y(h)) else path.lineTo(x(h), y(h)) }
            drawPath(path, Color.White.copy(alpha = 0.34f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
            drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, sea), Offset(size.width, sea), 1.dp.toPx())
            // (now, where it will land)
            val h0 = (((start + cal.timeZone.getOffset(start)) % DAY_MS) / 3_600_000f)
            drawCircle(Color.White.copy(alpha = 0.75f), 2.6.dp.toPx(), Offset(x(h0), y(h0)))
            val h = hour()
            val at = Offset(x(h), y(h))
            val up = height(h) > 0f
            val glow = if (up) Color(0xFFFFD79A) else Color(0xFFBFD4FF)
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.65f), Color.Transparent), at, 17.dp.toPx()), 17.dp.toPx(), at)
            drawCircle(if (up) Color(0xFFFFEBC8) else Color(0xFFE8F0FF), (if (up) 6.5f else 5.5f).dp.toPx(), at)
        }
    }
}
