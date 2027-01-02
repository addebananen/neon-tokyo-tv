package com.lumera.app.launcher

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The volume on Home: not the system's bar over the picture but the water itself. The remote's
 * volume raises and lowers a lit waterline behind the tiles, which swings in after every press and
 * is gone again a moment after the last one. Only the line travels: the number stands among Home's top
 * buttons, clear of everything (it rode at the line's end and lay over the tiles there, round 68).
 *
 * With the sleep timer set the tide goes out: a still, pale sea with the moon on it that sinks a little every minute and
 * lies on the floor as the box turns off, with the time left beside the top buttons.
 */

/** A press of the volume as Home shows it: the level from 0 to 1, whether it is muted, and which press it was. */
internal data class WaterLevel(val level: Float, val muted: Boolean, val press: Int)

internal object WaterRules {
    /** Where the line stands for [level], in shares of the screen from its top: never up among the top buttons, never off the foot. */
    fun height(level: Float): Float = 0.972f - 0.757f * level.coerceIn(0f, 1f)

    /**
     * What a press came to, or null when Home has nothing to show: the level stood still without
     * being at its end, so the sound is somewhere else (the TV's own, over HDMI), which shows it itself.
     */
    fun after(was: Int, now: Int, max: Int, up: Boolean, muted: Boolean, press: Int): WaterLevel? {
        if (max <= 0) return null
        if (now == was && !(up && now >= max) && !(!up && now <= 0)) return null
        return WaterLevel(now / max.toFloat(), muted || now == 0, press)
    }
}

internal object WaterLine {
    /** Home has the screen and the remote. Written on the main thread, read on the keys' own. */
    @Volatile
    var there = false
    var now by mutableStateOf<WaterLevel?>(null)
        private set
    private var presses = 0
    @Volatile
    private var held = 0
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** The remote's volume and mute while Home is in front (the overlay service's keys): true when it was taken. */
    fun key(context: Context, event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_MUTE) return false
        if (event.action != KeyEvent.ACTION_DOWN) return (held == code).also { if (it) held = 0 }
        if (!there || !NeonOs.box) return false
        if (code == KeyEvent.KEYCODE_VOLUME_MUTE && event.repeatCount > 0) return held == code
        val step = when (code) { KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE; KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER; else -> AudioManager.ADJUST_TOGGLE_MUTE }
        return turn(context, step).also { if (it) held = code }
    }

    /** One [step] of the volume, shown as the water. False when the system should take it (a fixed output: the TV's own volume). */
    fun turn(context: Context, step: Int): Boolean {
        if (!there || !NeonOs.box) return false
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        if (audio.isVolumeFixed) return false
        val music = AudioManager.STREAM_MUSIC
        return runCatching {
            val was = audio.getStreamVolume(music)
            audio.adjustStreamVolume(music, step, 0)
            val level = audio.getStreamVolume(music)
            val max = audio.getStreamMaxVolume(music)
            val muted = audio.isStreamMute(music)
            main.post {
                presses += 1
                val next = if (step == AudioManager.ADJUST_TOGGLE_MUTE) WaterLevel(if (muted) 0f else level / max.toFloat().coerceAtLeast(1f), muted, presses)
                else WaterRules.after(was, level, max, step == AudioManager.ADJUST_RAISE, muted, presses)
                if (next != null) now = next
                Log.i("WaterLine", if (next == null) "the volume is somewhere else" else "volume ${(next.level * 100).roundToInt()}${if (next.muted) ", muted" else ""}")
            }
        }.isSuccess
    }

    /** One level for the shots and the kit. */
    fun stage(level: Float) { presses += 1; now = WaterLevel(level, level == 0f, presses) }
}

/** The sleep timer as Home shows it. Set by the Control Center, whoever asked it (main thread). */
internal object SleepTide {
    /** When the box turns off (elapsedRealtime), 0 while no timer is set, and how long that was from the start. */
    var ends by mutableLongStateOf(0L)
        private set
    private var whole = 1L
    /** Where it stands as the timer is set. */
    const val HIGH = 0.78f

    fun set(minutes: Int) {
        whole = minutes.coerceAtLeast(1) * 60_000L
        ends = if (minutes <= 0) 0L else SystemClock.elapsedRealtime() + whole
    }

    /** The box's own walk: the timer now set was [minutes] long when it began, so the tide has sunk already. */
    fun began(minutes: Int) { whole = minutes.coerceAtLeast(1) * 60_000L }

    /** What is left at [now], in minutes as they are said: the last one is a minute until it is over. */
    fun minutes(ends: Long, now: Long): Int = ((ends - now + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

    /** Where the tide stands with [left] of [whole] to go: above the tiles at first, on the floor at the end. */
    fun level(left: Long, whole: Long): Float = HIGH * (left.toFloat() / whole.coerceAtLeast(1L)).coerceIn(0f, 1f)

    fun level(now: Long): Float = level(ends - now, whole)
}

/** The water as it stands this moment, moved by [WaterMoves] and drawn in two places: under the tiles and over them. */
@Stable
internal class WaterState {
    val level = Animatable(0.5f)
    val seen = Animatable(0f)
    var swing by mutableFloatStateOf(0f)
    var at by mutableFloatStateOf(0f)
    var shown by mutableStateOf<WaterLevel?>(null)
    /** The sleep timer's tide: where it stands, how much of it shows, and the minutes left (0: no timer). */
    val tide = Animatable(SleepTide.HIGH)
    val tideSeen = Animatable(0f)
    var minutes by mutableIntStateOf(0)
}

/** Follows [WaterLine] for as long as Home stands: up at once, a second and a half still, and away. */
@Composable
internal fun rememberWater(): WaterState {
    val w = remember { WaterState() }
    val focused = LocalWindowInfo.current.isWindowFocused
    DisposableEffect(focused) {
        WaterLine.there = focused
        onDispose { WaterLine.there = false }
    }
    val now = WaterLine.now
    LaunchedEffect(now?.press) {
        if (now == null) return@LaunchedEffect
        // (what was pressed before Home was built again is not shown anew)
        if (w.shown == null && !WaterLine.there) return@LaunchedEffect
        val fresh = w.seen.value < 0.05f
        w.shown = now
        // (a first press: the line is there where the sound was, and goes from there)
        if (fresh && w.at == 0f) w.level.snapTo((now.level + if (now.level > 0.5f) -0.06f else 0.06f).coerceIn(0f, 1f))
        launch { w.seen.animateTo(1f, tween(if (fresh) 110 else 60)) }
        if (OsAccess.still) w.level.snapTo(now.level) else launch { w.level.animateTo(now.level, spring(dampingRatio = 0.72f, stiffness = 190f)) }
        // the swing of it: as high as the press was, and quiet within a second
        val from = w.at
        val high = (w.swing + 0.5f).coerceAtMost(1f)
        var first = 0L
        while (true) {
            val t = withFrameNanos { it }
            if (first == 0L) first = t
            val s = (t - first) / 1e9f
            w.at = from + s
            w.swing = if (OsAccess.still) 0f else high * exp(-s / 0.6f)
            // (the software emulator draws a frame in seconds)
            if (s > if (HomeBoard.demo) 14f else 1.5f) break
        }
        w.seen.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
        w.swing = 0f
    }
    // the tide goes out: a step every half minute, too small to see it move
    val ends = SleepTide.ends
    LaunchedEffect(ends) {
        if (ends == 0L) { w.tideSeen.animateTo(0f, tween(500)); w.minutes = 0; return@LaunchedEffect }
        w.minutes = SleepTide.minutes(ends, SystemClock.elapsedRealtime())
        if (w.tideSeen.value < 0.05f) w.tide.snapTo(SleepTide.level(SystemClock.elapsedRealtime()))
        launch { w.tideSeen.animateTo(1f, tween(900)) }
        while (true) {
            val now = SystemClock.elapsedRealtime()
            w.minutes = SleepTide.minutes(ends, now)
            val to = SleepTide.level(now)
            if (OsAccess.still) w.tide.snapTo(to) else w.tide.animateTo(to, tween(1200, easing = FastOutSlowInEasing))
            // (the words change on the minute itself)
            delay(minOf(30_000L, (ends - SystemClock.elapsedRealtime()).let { if (it <= 0) 30_000L else (it - 1) % 60_000L + 1 }).coerceAtLeast(1_000L))
        }
    }
    return w
}

/** The water and its lit line, behind everything that stands on Home. */
@Composable
internal fun WaterUnder(w: WaterState, lit: () -> Float) {
    val accent = LocalHomeLook.current.accent
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        // (the tide steps aside while the volume's own line is there)
        val out = w.tideSeen.value * lit() * (1f - w.seen.value)
        if (out > 0.004f) {
            // (nothing like the volume's line: a soft edge and no line at all, the moon on it far to the
            // right, clear of every word at the left, and a wet mark where it stood when it began: h18)
            val y = size.height * WaterRules.height(w.tide.value)
            val moon = Color(0xFFDCE6FF)
            val edge = 16.dp.toPx()
            drawRect(Brush.verticalGradient(0f to Color.Transparent, edge / (edge + 200.dp.toPx()) to moon.copy(alpha = 0.2f), 0.5f to moon.copy(alpha = 0.1f), 1f to moon.copy(alpha = 0.06f), startY = y - edge, endY = y + 200.dp.toPx()), Offset(0f, y - edge), androidx.compose.ui.geometry.Size(size.width, size.height - y + edge), alpha = out)
            val from = size.width * 0.62f
            val wide = size.width * 0.3f
            for (k in 0..3) {
                // (the moon's path: four short strokes, each lower and narrower than the last)
                val s = wide * (1f - 0.24f * k)
                val x = from + (wide - s) / 2
                val at = y + k * 5.dp.toPx()
                drawLine(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to moon.copy(alpha = 0.5f - 0.11f * k), 1f to Color.Transparent, startX = x, endX = x + s), Offset(x, at), Offset(x + s, at), 1.3.dp.toPx(), StrokeCap.Round, alpha = out)
            }
            val mark = size.height * WaterRules.height(SleepTide.HIGH)
            if (y - mark > 8.dp.toPx()) {
                val x = size.width - 20.dp.toPx()
                drawLine(moon, Offset(x - 12.dp.toPx(), mark), Offset(x, mark), 1.6.dp.toPx(), StrokeCap.Round, alpha = 0.6f * out)
            }
        }
        val a = w.seen.value * lit()
        if (a <= 0.004f) return@Canvas
        val y = size.height * WaterRules.height(w.level.value)
        val high = 7.dp.toPx() * w.swing
        val whole = (2 * PI).toFloat()
        path.reset()
        val steps = 56
        for (i in 0..steps) {
            val x = size.width * i / steps
            val f = i / steps.toFloat()
            val up = high * (0.62f * sin(whole * (1.5f * f) - w.at * 5.2f) + 0.38f * sin(whole * (2.7f * f) + w.at * 3.4f))
            if (i == 0) path.moveTo(x, y + up) else path.lineTo(x, y + up)
        }
        val light = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.55f)
        val line = Path().apply { addPath(path) }
        path.lineTo(size.width, size.height)
        path.lineTo(0f, size.height)
        path.close()
        val deep = 150.dp.toPx()
        drawPath(path, Brush.verticalGradient(0f to light.copy(alpha = 0.34f), 0.35f to light.copy(alpha = 0.19f), 1f to light.copy(alpha = 0.13f), startY = y - high, endY = y + deep), alpha = a)
        // (bright where the water is open, at the screen's two sides, and only a thread of light behind the
        // tiles: a white line cut every icon in two, round 70)
        fun shore(c: Color, mid: Float) = Brush.horizontalGradient(0f to c, 0.03f to c, 0.1f to c.copy(alpha = c.alpha * mid), 0.9f to c.copy(alpha = c.alpha * mid), 0.97f to c, 1f to c, startX = 0f, endX = size.width)
        drawPath(line, shore(light, 0.4f), alpha = 0.2f * a, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
        drawPath(line, shore(light, 0.3f), alpha = 0.36f * a, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
        // (muted: the line lies quiet on the floor)
        drawPath(line, shore(Color.White, 0.3f), alpha = (if (w.shown?.muted == true) 0.4f else 0.92f) * a, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** The number, at the left end of Home's top buttons. */
@Composable
internal fun WaterSays(w: WaterState, lit: () -> Float) {
    val said = w.shown ?: return
    Box(
        Modifier.graphicsLayer { alpha = w.seen.value * lit() }
            .height(32.dp)
            // (the night glass of the OS, not a black plate among the glass buttons: h18)
            .then(if (OsAccess.contrast) Modifier.background(Color(0xFF0B1738), CircleShape) else Modifier.background(ToolsGlass, CircleShape))
            .border(0.8.dp, if (OsAccess.contrast) androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.3f)) else ToolsRim, CircleShape)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(15.dp)) {
                // a loudspeaker, with as many rings as it is loud
                val u = size.width / 15f
                drawPath(Path().apply {
                    moveTo(0.5f * u, 5.2f * u); lineTo(3.4f * u, 5.2f * u); lineTo(7.2f * u, 1.8f * u); lineTo(7.2f * u, 13.2f * u); lineTo(3.4f * u, 9.8f * u); lineTo(0.5f * u, 9.8f * u); close()
                }, Color.White)
                val s = Stroke(1.5f * u, cap = StrokeCap.Round)
                if (said.muted) {
                    drawLine(Color.White, Offset(9.8f * u, 5.4f * u), Offset(14f * u, 9.6f * u), 1.5f * u, StrokeCap.Round)
                    drawLine(Color.White, Offset(14f * u, 5.4f * u), Offset(9.8f * u, 9.6f * u), 1.5f * u, StrokeCap.Round)
                } else for (r in 0..1) drawArc(
                    Color.White.copy(alpha = if (said.level > r * 0.45f) 1f else 0.28f), -42f, 84f, false,
                    Offset(7.2f * u - (2.6f + 3.2f * r) * u, 7.5f * u - (2.6f + 3.2f * r) * u), androidx.compose.ui.geometry.Size((5.2f + 6.4f * r) * u, (5.2f + 6.4f * r) * u), style = s
                )
            }
            BoardWords(if (said.muted) "Muted" else "${(said.level * 100).roundToInt()}%", 14.5f, bold = true)
        }
    }
}
