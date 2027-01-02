package com.lumera.app.launcher

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.ScreenStill
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Where the water line is asked to stand, and how the person leaves it: told by the picker's own keys. */
internal class LookLine {
    /** The share of the screen that is still the look worn, from the left. */
    var to by mutableFloatStateOf(MIDDLE)
        private set
    /** 1 the new look goes on, -1 back to the picker. */
    var end by mutableIntStateOf(0)
        private set
    /** Both looks are there to be moved between. */
    var ready by mutableStateOf(false)

    /** True when the key was the line's. */
    fun key(event: android.view.KeyEvent): Boolean {
        val down = event.action == android.view.KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> if (down) move(-STEP)
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) move(STEP)
            // (the OK held to come here repeats until it is let go of: only a fresh one puts the look on)
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_A -> if (down && event.repeatCount == 0 && end == 0) end = 1
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            else -> return false
        }
        // (its release goes on to the card that was held: it is that card's to end)
        return down
    }

    fun back() { if (end == 0) end = -1 }

    // (pressed before the two are there, it is where the line comes to stand: for three seconds no key
    // did anything, speed critic, round 33)
    private fun move(by: Float) { if (end == 0) to = moved(to, by) }

    companion object {
        const val MIDDLE = 0.5f
        private const val STEP = 0.05f
        /** To the screen's very edges, where one look has it all. */
        fun moved(at: Float, by: Float): Float = (at + by).coerceIn(0f, 1f)
    }
}

/**
 * Home's own rows stand under the line too (the picker had them step away): a look is its glass and
 * its icons as much as its wallpaper, and there was nothing of either to compare (critic t15).
 */
internal object BesideRows {
    var on by mutableStateOf(false)
    /** How far Home's rows are still away, 0 when they stand there whole: told by Home itself. */
    @Volatile var away = 0f
}

/**
 * Neon Tokyo OS: a look beside the one worn (Hold OK on a card of the picker). Home as it is stays at the
 * left, Home in the new look comes in from the right behind a line of water, and Left and Right move
 * that line: the same clock, tile and card seen in the one and in the other. What is left of the line
 * is a still of Home taken as this opens, what is right of it is Home itself.
 */
@Composable
internal fun BoxScope.LookBeside(
    line: LookLine, worn: String, name: String, light: Color,
    /** Home already tries something: it is given back what it wears first. */
    tried: Boolean,
    clear: () -> Unit, tryIt: () -> Unit, onKeep: () -> Unit, onBack: () -> Unit
) {
    var still by remember { mutableStateOf<ImageBitmap?>(null) }
    val at = remember { Animatable(1f) }
    val there = remember { Animatable(0f) }
    val all = remember { Animatable(1f) }
    // The water's own time, and how much it is stirred (by being moved)
    val time = remember { mutableFloatStateOf(0f) }
    val stir = remember { mutableFloatStateOf(0f) }
    val calm = OsAccess.still
    val context = LocalContext.current
    val activity = remember(context) { generateSequence(context) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity } }
    androidx.compose.runtime.DisposableEffect(Unit) { BesideRows.on = true; onDispose { BesideRows.on = false } }
    LaunchedEffect(Unit) {
        clear()
        // (the picker is gone by then, Home has its own look back and its rows are up)
        delay(if (tried) 1_100 else 560)
        // (a busy chip is later than the clock: the still had the tiles' glass and nothing on it, run 1114.
        // The rows say themselves when they are up, and a few frames more have it drawn in both layers)
        val patience = com.lumera.app.os.OsHealth.patience
        withTimeoutOrNull(700L + 4_300L * (patience - 1).coerceAtMost(1)) { while (BesideRows.away > 0f) withFrameNanos { } }
        repeat(6) { withFrameNanos { } }
        // (Home reads its own window and wallpaper; the system's picture of the screen only if it can't:
        // on a busy chip the system gave none at all, twice over, runs 1106 and 1110)
        if (activity != null) still = withTimeoutOrNull(if (patience > 1) 8_000L else 1_000L) {
            suspendCancellableCoroutine { c -> ScreenStill.own(activity, wide = 1920) { if (c.isActive) c.resume(it) } }
        }
        val service = NeonOverlayService.current
        if (still == null && service != null) still = withTimeoutOrNull(if (patience > 1) 12_000L else 800L) {
            suspendCancellableCoroutine { c -> ScreenStill.take(service, wide = 1920) { if (c.isActive) c.resume(it) } }
        }
        if (still == null) android.util.Log.w("OsThemes", "no still of Home to stand beside")
        if (still == null) at.snapTo(0f) else { withFrameNanos { }; withFrameNanos { } }
        tryIt()
        // (Home changes under the still: nothing of its wallpaper being read is seen)
        delay(700)
        launch { there.animateTo(1f, tween(220, delayMillis = 120)) }
        // (in from the right to where the line is asked to stand, by the spring below: a press on the way turns it)
        line.ready = true
        android.util.Log.i("OsThemes", "beside $name${if (still == null) ", alone" else ""}")
    }
    LaunchedEffect(line.to, line.ready) {
        if (!line.ready || still == null) return@LaunchedEffect
        if (calm) at.snapTo(line.to) else at.animateTo(line.to, spring(dampingRatio = 0.9f, stiffness = 260f))
    }
    LaunchedEffect(line.end) {
        when (line.end) {
            1 -> if (!line.ready) onKeep() else {
                launch { there.animateTo(0f, tween(120)) }
                // (the new look takes the rest of the screen, and is on)
                if (!calm && still != null) at.animateTo(-0.03f, tween(420, easing = FastOutSlowInEasing))
                onKeep()
            }
            -1 -> { launch { there.animateTo(0f, tween(140)) }; all.animateTo(0f, tween(200)); onBack() }
        }
    }
    if (!calm) LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        var was = at.value
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9f).coerceIn(0.001f, 0.05f)
            last = now
            val speed = abs(at.value - was) / dt
            was = at.value
            stir.floatValue += ((speed * 1.5f).coerceAtMost(1f) - stir.floatValue) * (dt * 7f).coerceAtMost(1f)
            time.floatValue += dt
        }
    }
    val path = remember { Path() }
    val edge = remember { Path() }
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = all.value }) {
        val home = still ?: return@Canvas
        val x = at.value * size.width
        if (x < -24.dp.toPx()) return@Canvas
        // The line: two long waves and a short one, higher as it is moved
        val wave = (if (calm) 0f else 2.5f + 11f * stir.floatValue).dp.toPx()
        fun shape(into: Path, off: Float, closed: Boolean) {
            into.rewind()
            val n = 54
            for (i in 0..n) {
                val y = size.height * i / n
                val k = i / n.toFloat()
                val w = sin(k * 9.5f + time.floatValue * 1.35f) * 0.62f + sin(k * 21f - time.floatValue * 2.1f) * 0.28f + sin(k * 43f + time.floatValue * 3.3f) * 0.1f
                val px = x + w * wave + off
                if (i == 0) into.moveTo(px, y) else into.lineTo(px, y)
            }
            if (closed) { into.lineTo(-size.width, size.height); into.lineTo(-size.width, 0f); into.close() }
        }
        val whole = IntSize(size.width.toInt() + 1, size.height.toInt() + 1)
        shape(path, 0f, true)
        clipPath(path) { drawImage(home, dstSize = whole, filterQuality = FilterQuality.Medium) }
        if (x > size.width + 2f) return@Canvas
        // (the water bends what it is about to cover: the last of the old look drawn a little aside, toward the line)
        val lens = 9.dp.toPx()
        clipPath(path) {
            shape(edge, -lens, false)
            edge.lineTo(size.width * 2f, size.height); edge.lineTo(size.width * 2f, 0f); edge.close()
            clipPath(edge) { drawImage(home, dstOffset = IntOffset((lens * 1.4f).toInt(), 0), dstSize = whole, filterQuality = FilterQuality.Medium) }
        }
        shape(edge, 0f, false)
        fun stroke(c: Color, w: Float) = drawPath(edge, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        stroke(light.copy(alpha = 0.10f), 26.dp.toPx())
        stroke(light.copy(alpha = 0.16f), 12.dp.toPx())
        stroke(lerp(light, Color.White, 0.45f).copy(alpha = 0.42f), 4.5.dp.toPx())
        stroke(Color.White.copy(alpha = 0.95f), 1.6.dp.toPx())
        grip(Offset(x, GripY.toPx()), light, there.value)
    }
    // Each look's name on its own side, by the line, with the key that takes it
    val sides = @Composable { left: Boolean, title: String ->
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(top = GripY - 34.dp)
                .layout { measurable, limits ->
                    val p = measurable.measure(limits.copy(minWidth = 0, maxWidth = 250.dp.roundToPx()))
                    layout(0, 0) {
                        val x = at.value * limits.maxWidth
                        // (no still to be had: the new look has the whole screen, its name in the middle of it)
                        p.place((if (!left && still == null) (limits.maxWidth - p.width) / 2f else if (left) x - 26.dp.toPx() - p.width else x + 26.dp.toPx()).toInt(), 0)
                    }
                }
                .graphicsLayer {
                    val w = 960.dp.toPx()
                    // (gone before its side is too narrow for it, or the clock and the buttons would be under it)
                    val room = (if (left) at.value else 1f - at.value) * w
                    alpha = there.value * all.value * ((room - 190.dp.toPx()) / 60.dp.toPx()).coerceIn(0f, 1f)
                }
                // (on a plate of night glass: on the brightest water the key's words could not be read)
                .background(Color(0x9E061022), RoundedCornerShape(15.dp))
                .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(15.dp))
                .padding(start = 14.dp, end = 14.dp, top = 7.dp, bottom = 9.dp),
            horizontalAlignment = if (left) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BasicText(
                title,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp, color = Color.White, shadow = Shadow(Color(0xB3040914), blurRadius = 16f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (left) SheetHint("Back", "To the looks") else SheetHint("OK", "Put it on")
        }
    }
    Box(Modifier.fillMaxSize()) { sides(true, worn); sides(false, name) }
}

private val GripY = 168.dp

/** The line's handle: a drop of glass with its two ways on it. */
private fun DrawScope.grip(at: Offset, light: Color, shown: Float) {
    if (shown <= 0f) return
    val r = 15.dp.toPx() * (0.7f + 0.3f * shown)
    drawCircle(light.copy(alpha = 0.22f * shown), r * 1.7f, at)
    drawCircle(Color.White.copy(alpha = 0.94f * shown), r, at)
    val ink = Color(0xFF0A1530).copy(alpha = shown)
    for (side in listOf(-1f, 1f)) {
        val tip = at + Offset(side * r * 0.56f, 0f)
        val p = Path().apply { moveTo(tip.x - side * r * 0.26f, tip.y - r * 0.28f); lineTo(tip.x, tip.y); lineTo(tip.x - side * r * 0.26f, tip.y + r * 0.28f) }
        drawPath(p, ink, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
