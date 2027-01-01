package com.lumera.app.ui.motion

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.lumera.app.os.NeonOs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/**
 * Neon Motion: the Apple TV-like motion of Neon Tokyo OS, one system for the film app, YouTube
 * and Home.
 *
 *  - Focus: a poster tips towards where the remote came from, settles with a spring, a light
 *    sweeps over it once, its shadow deepens, and while you rest on it it breathes a little.
 *  - Pages: a new page comes forward out of depth (fades in from slightly smaller) instead of a
 *    flat crossfade.
 *  - Play: the lights go down before the film starts.
 *
 * Everything moves a layer's properties only (scale, rotation, alpha) or draws one gradient, so
 * nothing re-measures or recomposes per frame: it stays at 60 fps on the TCL too.
 *
 * Neon Tokyo OS only (Adrian, 2026-12-09): nothing of this reaches the Google TV app until he
 * says so.
 */
object NeonMotion {
    /** Whether the new motion is used: Neon Tokyo OS only. The Google TV app never changes. */
    val enabled: Boolean get() = NeonOs.active

    /** Apple's feel: quick to answer, a soft landing, a hint of overshoot on things that lift. */
    val Lift = spring<Float>(dampingRatio = 0.74f, stiffness = 340f)
    val Settle = spring<Float>(dampingRatio = 0.9f, stiffness = 180f)
    val Enter = CubicBezierEasing(0.16f, 1f, 0.3f, 1f) // ease-out-expo

    const val POSTER_LIFT = 1.12f

    // ---- where focus came from, for the tilt ----

    /** -1 left, 1 right, 0 none; and the same for up (-1) / down (1). From the last arrow key. */
    @Volatile var fromX = 0
        private set
    @Volatile var fromY = 0
        private set

    /** Call from dispatchKeyEvent (KeyPace does). */
    fun noteKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN) return
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { fromX = 1; fromY = 0 }   // focus moved left: it came from the right
            KeyEvent.KEYCODE_DPAD_RIGHT -> { fromX = -1; fromY = 0 }
            KeyEvent.KEYCODE_DPAD_UP -> { fromX = 0; fromY = 1 }
            KeyEvent.KEYCODE_DPAD_DOWN -> { fromX = 0; fromY = -1 }
        }
    }

    // ---- lights out before the film ----

    /** 0..1, how dark the screen is on the way into the player. */
    internal val dark = Animatable(0f)
    internal var going by mutableStateOf<(() -> Unit)?>(null)

    /** The lights are on their way down and the player not asked for yet: Back still means "no". */
    internal var onTheWay by mutableStateOf(false)
    private var down: kotlinx.coroutines.Job? = null

    /** Whether the way into the player is under way (the page's own lights are off until it is done). */
    val leaving: Boolean get() = going != null

    /** The way out of a page whose signs go out by themselves: the veil alone, late if they are still to go. */
    @Volatile internal var signs = false
    @Volatile internal var signsLeft = false

    /**
     * How dark to draw the veil: only while lights-out runs. A veil left at any darkness with
     * nothing running is never drawn, so it can never stand as a black screen over the app.
     */
    internal val veilNow: Float get() = if (going != null || dark.isRunning) dark.value else 0f

    /**
     * Dims the page and lets it sink back, then runs [start] (which opens the player). With the
     * motion off, [start] runs at once.
     */
    fun lightsOut(start: () -> Unit) {
        if (!enabled) {
            start()
            return
        }
        going = start
    }

    /** The dark's way down, for [callOff] to end. */
    internal fun goesDown(job: kotlinx.coroutines.Job) { down = job; onTheWay = true }
    internal fun isDown() { down = null; onTheWay = false }

    /**
     * Neon Tokyo OS: Back while the lights go down. The page did its own step back and the film
     * opened over it all the same (speed critic, round 29): the lights come up again instead, on
     * the page as it stood, and what had begun for the film is let go.
     */
    fun callOff() {
        if (!onTheWay) return
        onTheWay = false
        down?.cancel()
        com.lumera.app.ui.player.os.FilmAhead.letGo()
        com.lumera.app.ui.player.os.NeonStartAhead.letGo()
        android.util.Log.i("NeonMotion", "called off: the page stands as it did")
    }
}

/**
 * The poster in focus, Apple TV style. Replaces the plain lift: [focused] drives a spring to
 * [lift]; on arrival it tips away from the side focus came from (up to 7°) and settles; a band of
 * light crosses it once; after a moment at rest it sways very slightly, like a card held in air.
 */
fun Modifier.neonFocus(
    focused: Boolean,
    shape: Shape,
    lift: Float = NeonMotion.POSTER_LIFT,
    sweep: Boolean = true,
    breathe: Boolean = true,
    glow: Color = Color.Unspecified,
    ring: Boolean = true,
    shadow: androidx.compose.ui.unit.Dp = 26.dp,
    /** Grows to the right only, its left edge where it stood: a row's card on the page's keyline. */
    pinLeft: Boolean = false
): Modifier = composed {
    val t = remember { Animatable(0f) }
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val light = remember { Animatable(0f) }
    // (Neon Tokyo OS: the ring in the look's own light, a white with a quarter of its colour, so a
    // look turns the light in focus as its name says: Ember warm, Aurora mint, Ice frost; only the
    // rail pill and the glow took it, critic film round 36)
    // (the look's own light, not the page's: a title page tints its theme from the poster, and the
    // ring there went cream or pink, critic film round 37)
    val ringColor = if (NeonOs.active) OsLookLight.ring else Color.White
    var restSince by remember { mutableStateOf(0L) }
    var now by remember { mutableStateOf(0L) }
    LaunchedEffect(focused) {
        if (focused) {
            // Tip from the side the remote came from, then let the spring stand it up
            tiltX.snapTo(NeonMotion.fromX * 7f)
            tiltY.snapTo(NeonMotion.fromY * -5f)
            light.snapTo(0f)
            restSince = 0L
            kotlinx.coroutines.coroutineScope {
                launch { t.animateTo(1f, NeonMotion.Lift) }
                launch { tiltX.animateTo(0f, NeonMotion.Settle) }
                launch { tiltY.animateTo(0f, NeonMotion.Settle) }
                if (sweep) launch { light.animateTo(1f, tween(760, delayMillis = 60, easing = NeonMotion.Enter)) }
            }
            if (breathe) {
                restSince = System.nanoTime()
                // Only the layer's rotation changes per frame: nothing recomposes or redraws
                // It settles after BREATHE_S so an idle screen stops drawing (no heat on a still TV)
                val end = restSince + (BREATHE_S * 1e9f).toLong()
                while (now < end) withFrameNanos { now = it }
            }
        } else {
            restSince = 0L
            kotlinx.coroutines.coroutineScope {
                launch { t.animateTo(0f, NeonMotion.Settle) }
                launch { tiltX.animateTo(0f, NeonMotion.Settle) }
                launch { tiltY.animateTo(0f, NeonMotion.Settle) }
            }
        }
    }
    graphicsLayer {
        val k = t.value
        val s = 1f + (lift - 1f) * k
        scaleX = s
        scaleY = s
        if (pinLeft) translationX = (s - 1f) * size.width / 2f
        // The sway fades in after 0.9 s at rest: a slow figure of eight, at most 1.6°
        var swayX = 0f
        var swayY = 0f
        if (restSince != 0L && now > restSince) {
            val sec = (now - restSince) / 1e9f
            val fade = ((sec - 0.9f) / 1.2f).coerceIn(0f, 1f) * ((BREATHE_S - sec) / 2f).coerceIn(0f, 1f)
            if (fade > 0f) {
                swayX = sin(sec * 2f * PI.toFloat() / 6.5f) * 1.6f * fade
                swayY = sin(sec * 4f * PI.toFloat() / 6.5f) * 0.9f * fade
            }
        }
        rotationY = tiltX.value + swayX
        rotationX = tiltY.value + swayY
        cameraDistance = 18f * density
        shadowElevation = shadow.toPx() * k.coerceIn(0f, 1f)
        this.shape = shape
        clip = false
        // The spin on Apple's lift: the shadow under the card in focus carries the theme's neon
        // (the OS draws its own light, even on all sides: the system's shadow falls down and to one
        // side, so the neon was a smear under the left edge, critic film round 69)
        if (glow.isSpecified && !NeonOs.active) {
            ambientShadowColor = glow
            spotShadowColor = glow
        } else {
            ambientShadowColor = Color.Black
            spotShadowColor = Color.Black
        }
        transformOrigin = TransformOrigin.Center
    }.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this@drawWithCache)
        val round = (outline as? androidx.compose.ui.graphics.Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val path = Path().apply {
            when (val o = outline) {
                is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(o.rect)
                is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(o.roundRect)
                is androidx.compose.ui.graphics.Outline.Generic -> addPath(o.path)
            }
        }
        val w = size.width
        val h = size.height
        val band = w * 0.55f
        onDrawWithContent {
            if (NeonOs.active && glow.isSpecified) osNeonGlowAt(Offset.Zero, size, round, 0.8f * t.value.coerceIn(0f, 1f))
            drawContent()
            val k = t.value.coerceIn(0f, 1f)
            if (k < 0.01f) return@onDrawWithContent
            clipPath(path) {
                // A soft gloss on top that leans with the tilt
                val lean = (tiltX.value / 7f) * w * 0.25f
                drawRect(
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.18f * k),
                        0.4f to Color.White.copy(alpha = 0.04f * k),
                        0.62f to Color.Transparent,
                        start = Offset(lean, 0f),
                        end = Offset(w * 0.6f + lean, h)
                    )
                )
                // The light band that crosses once on arrival
                val p = light.value
                if (sweep && p > 0f && p < 1f) {
                    val x = -band + (w + band * 2f) * p
                    drawRect(
                        Brush.linearGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.26f * (1f - p)),
                            1f to Color.Transparent,
                            start = Offset(x - band / 2f, 0f),
                            end = Offset(x + band / 2f, h * 0.35f)
                        )
                    )
                }
            }
            // Neon Tokyo OS: a white hairline round the card in focus, so a card that only grows
            // still says it is the one (critic round 17: scale alone was too shy on bright posters);
            // as bright as the theme picker's ring, one focus ring for every picture card (round
            // 22: a thin grey ring here, a white one there)
            // (on a dark hairline either side, so the look's tinted ring keeps its edge on a pale
            // poster: on Ember, Sakura and Neon Night it all but vanished into a cream one, critic
            // film round 61)
            if (ring && com.lumera.app.os.NeonOs.active) {
                // (3 dp, and half again as wide a night round it: at 2 the focus was the same thin
                // pale rim on every look, critic film rounds 65 and 66)
                drawPath(path, Color.Black, alpha = 0.35f * k, style = Stroke(5.dp.toPx()))
                drawPath(path, ringColor, alpha = 0.97f * k, style = Stroke(3.dp.toPx()))
            }
        }
    }
}

/**
 * A page that comes forward out of depth when [key] changes: from 96 % and transparent to full
 * size, in about 0.45 s with a long soft landing (the OS: 0.22 s, a page is read while it lands).
 * Off when the motion is off.
 */
fun Modifier.depthEnter(key: Any?): Modifier = composed {
    if (!NeonMotion.enabled) return@composed this
    // (from nothing already as it is composed: set back to it in the effect, the new page stood
    // there whole for one frame, went out and came again; the speed critic, round 25)
    val first = remember { booleanArrayOf(true) }
    val p = remember(key) { Animatable(if (first[0]) 1f else 0f) }
    LaunchedEffect(key) {
        first[0] = false
        if (p.value < 1f) p.animateTo(1f, tween(if (NeonOs.active) 220 else 460, easing = NeonMotion.Enter))
    }
    graphicsLayer {
        val v = p.value
        if (v < 1f) {
            alpha = (v * 1.6f).coerceAtMost(1f)
            // (the OS: from a touch nearer, so the page never shows an edge of its own inside the
            // screen's as it lands, critic film round 66)
            val s = if (NeonOs.active) 1.03f - 0.03f * v else 0.96f + 0.04f * v
            scaleX = s
            scaleY = s
        }
    }
}

/**
 * The lights going down before the film: a dark veil over everything, drawn by the activity's
 * root. Runs [NeonMotion.going] when it is dark, then lifts as the player takes over.
 */
@Composable
fun LightsOutLayer() {
    // One collector for the whole life of the screen. It used to be LaunchedEffect(going), and
    // clearing going inside it changed its own key: Compose cancelled it before the veil lifted,
    // so the veil stayed down under the player and the page came back black when the film was
    // left (Google TV app, Adrian 2026-12-30: black after leaving an episode, until a force stop).
    LaunchedEffect(Unit) {
        // A veil left down (the app put away mid-way): lifted as the screen comes
        if (NeonMotion.going == null && NeonMotion.dark.value > 0f) NeonMotion.dark.snapTo(0f)
        snapshotFlow { NeonMotion.going }.collect { start ->
            if (start == null) return@collect
            try {
                android.util.Log.i("NeonMotion", "lights out: the veil goes down")
                // (the OS: dark in a fifth of a second. The player isn't there before it is, so every
                // film waited for the lights; the speed critic, round 25)
                // (from a title's page: its signs go out one by one where they stand and the title
                // with the veil, no bars and no sinking: under them the order did not read, and the
                // shrunk page showed its own edges, critic film round 66. Signs out already, the
                // source having been looked for: the veil alone, quicker)
                val signs = NeonOs.active && com.lumera.app.ui.details.OsSignsOut.here
                NeonMotion.signs = signs
                val ms = when {
                    !NeonOs.active -> 460
                    !signs -> 200
                    com.lumera.app.ui.details.OsSignsOut.allOut -> 140
                    else -> com.lumera.app.ui.details.OsSignsOut.LEAVE_MS
                }
                NeonMotion.signsLeft = signs && ms == com.lumera.app.ui.details.OsSignsOut.LEAVE_MS
                // (the film start's tube catches with the press and runs out over the page as it
                // goes: one motion from the press to the film, not a dark in between; whole-OS
                // critic round 64)
                val lit = com.lumera.app.ui.player.os.NeonStartAhead.lit
                if (!NeonOs.active) NeonMotion.dark.animateTo(1f, tween(ms, easing = LinearEasing)) else {
                    val whole = kotlinx.coroutines.coroutineScope {
                        val down = launch { NeonMotion.dark.animateTo(1f, tween(ms, easing = LinearEasing)) {
                            // (from a page with signs the tube waits till they are out: it burned through the
                            // buttons with the page's words half lit, critic film rounds 69 to 71)
                            lit?.way(if (NeonMotion.signsLeft) ((value - SIGNS_GO) / (1f - SIGNS_GO)).coerceIn(0f, 1f) else value)
                        } }
                        NeonMotion.goesDown(down)
                        try { down.join() } finally { NeonMotion.isDown() }
                        !down.isCancelled
                    }
                    if (!whole) {
                        NeonMotion.signsLeft = false
                        if (NeonMotion.going === start) NeonMotion.going = null
                        NeonMotion.dark.animateTo(0f, tween(120))
                        return@collect
                    }
                }
                start()
                if (lit != null) {
                    // (the street lives on until the player's own start has it; a player that never
                    // comes, or one without this start, lifts the dark as before)
                    var last = withFrameNanos { it }
                    val from = last
                    while (!lit.taken && last - from < 4_000_000_000L) {
                        withFrameNanos { now -> lit.on(now - last); last = now }
                    }
                    if (lit.taken) NeonMotion.dark.snapTo(0f) else com.lumera.app.ui.player.os.NeonStartAhead.letGo()
                }
                NeonMotion.signsLeft = false
                // The player starts on black; the veil lifts behind its own fade-in
                NeonMotion.dark.animateTo(0f, tween(if (NeonOs.active) 260 else 420, delayMillis = if (NeonOs.active) 60 else 120))
                android.util.Log.i("NeonMotion", "lights up: the veil is off")
            } finally {
                // (only this run's start: one asked meanwhile is left for the next round)
                if (NeonMotion.going === start) NeonMotion.going = null
                if (!NeonMotion.dark.isRunning && NeonMotion.dark.value > 0f && NeonMotion.going == null) {
                    withContext(NonCancellable) { NeonMotion.dark.snapTo(0f) }
                }
            }
        }
    }
    if (!NeonMotion.enabled) return
    // (put in as it is asked for: the last one in is the first one asked, before the page's own)
    if (NeonOs.active && NeonMotion.onTheWay) androidx.activity.compose.BackHandler { NeonMotion.callOff() }
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    // The cinema's curtain: black bars close in to a wide-screen frame, a thin neon line on their
    // edges, then the room goes dark and the film starts. Read only where it is drawn.
    Box(Modifier.fillMaxSize().drawBehind {
        val d = NeonMotion.veilNow
        if (d <= 0f) return@drawBehind
        val ahead = com.lumera.app.ui.player.os.NeonStartAhead.lit
        val street = ahead?.scene
        if (street != null) {
            drawIntoCanvas { street.drawOver(it.nativeCanvas, size.width, size.height, ahead.clock.floatValue,
                if (NeonMotion.signsLeft) ((d - SIGNS_GO) / 0.4f).coerceIn(0f, 1f) else ((d - 0.2f) / 0.55f).coerceIn(0f, 1f),
                tube = if (NeonMotion.signsLeft) ((d - SIGNS_GO) / 0.12f).coerceIn(0f, 1f) else 1f) }
            return@drawBehind
        }
        if (NeonMotion.signs) {
            val v = if (NeonMotion.signsLeft) ((d - 0.68f) / 0.32f).coerceIn(0f, 1f) else d
            if (v > 0f) drawRect(Color.Black, alpha = v)
            return@drawBehind
        }
        val w = size.width
        val h = size.height
        val bars = NeonMotion.Enter.transform((d / 0.6f).coerceIn(0f, 1f))
        val bar = h * 0.12f * bars
        drawRect(Color.Black, topLeft = Offset.Zero, size = Size(w, bar))
        drawRect(Color.Black, topLeft = Offset(0f, h - bar), size = Size(w, bar))
        val line = 2.dp.toPx()
        val lit = (bars * (1f - ((d - 0.6f) / 0.4f).coerceIn(0f, 1f))).coerceIn(0f, 1f)
        if (lit > 0f) {
            val edge = Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.9f * lit), Color.White.copy(alpha = 0.8f * lit), accent.copy(alpha = 0.9f * lit), Color.Transparent))
            drawRect(edge, topLeft = Offset(0f, bar - line), size = Size(w, line))
            drawRect(edge, topLeft = Offset(0f, h - bar), size = Size(w, line))
            // a soft bloom of the same light into the picture
            drawRect(Brush.verticalGradient(listOf(accent.copy(alpha = 0.18f * lit), Color.Transparent), startY = bar, endY = bar + 40.dp.toPx()), topLeft = Offset(0f, bar), size = Size(w, 40.dp.toPx()))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.18f * lit)), startY = h - bar - 40.dp.toPx(), endY = h - bar), topLeft = Offset(0f, h - bar - 40.dp.toPx()), size = Size(w, 40.dp.toPx()))
        }
        val veil = ((d - 0.45f) / 0.55f).coerceIn(0f, 1f)
        if (veil > 0f) drawRect(Color.Black, alpha = veil)
    })
}

/** How far down the lights are when the last of a page's signs is out ([com.lumera.app.ui.details.OsSignsOut.OUT_MS] of its way). */
private const val SIGNS_GO = 0.46f

/**
 * The page behind the veil sinks back a little as the lights go down. Put it on the page's root.
 */
fun Modifier.sinkWithLights(): Modifier = if (!NeonMotion.enabled) this else graphicsLayer {
    val d = NeonMotion.veilNow
    if (d > 0f && !NeonMotion.signs) {
        val s = 1f - 0.035f * d
        scaleX = s
        scaleY = s
    }
}

/**
 * Runs this from 0 to 1 over [durationMs] on the beat the slow animations of the home screen
 * keep (30 a second, all on the same frames). For slow drifts over full-screen pictures, which
 * look the same at half the frames and cost half the drawing; quick motion stays on every frame.
 */
internal suspend fun Animatable<Float, *>.beatTo(durationMs: Int, easing: Easing) {
    val start = withFrameNanos { it }
    while (true) {
        val now = com.lumera.app.launcher.awaitBeat()
        val f = ((now - start) / 1e6f / durationMs).coerceIn(0f, 1f)
        snapTo(easing.transform(f))
        if (f >= 1f) break
    }
}

/** How long a card in focus keeps swaying before it comes to rest. */
private const val BREATHE_S = 24f

/**
 * The hero's backdrop drifting closer, as a film's opening shot: 1.0 to 1.07 with a slight pan
 * over 16 s, then it holds still (an idle screen stops drawing). Restarts for each new picture
 * because each one composes its own. Only the layer moves. Off when the motion is off.
 */
fun Modifier.kenBurns(): Modifier = composed {
    if (!NeonMotion.enabled) return@composed this
    val p = remember { Animatable(0f) }
    // On the home screen's 30-a-second beat: at this speed a step is under a pixel even at 4K,
    // and the full-screen picture is drawn half as often (see [beatTo])
    LaunchedEffect(Unit) { p.beatTo(16_000, LinearOutSlowInEasing) }
    graphicsLayer {
        val v = p.value
        val s = 1f + 0.07f * v
        scaleX = s
        scaleY = s
        translationX = -size.width * 0.012f * v
        transformOrigin = TransformOrigin(0.62f, 0.32f)
    }
}

/**
 * A line of the hero's text rising into place after [delayMs]: from 16 dp lower and clear to
 * where it belongs, so title, details and synopsis build one after another. Composed once per
 * item; only the layer moves. Off when the motion is off.
 */
fun Modifier.riseIn(delayMs: Int, key: Any? = Unit): Modifier = composed {
    if (!NeonMotion.enabled) return@composed this
    val p = remember { Animatable(0f) }
    // [key]: the text becoming ready (shown) starts the rise again
    LaunchedEffect(key) {
        p.snapTo(0f)
        p.animateTo(1f, tween(620, delayMillis = delayMs, easing = NeonMotion.Enter))
    }
    graphicsLayer {
        val v = p.value
        alpha = v
        translationY = (1f - v) * 16.dp.toPx()
    }
}

/**
 * A band of light crossing whatever is drawn here once, lighting only its own pixels (a title
 * logo catches the light, the space around it does not), [delayMs] after [play] turns true.
 * Offscreen only while the light crosses. Off when the motion is off.
 */
fun Modifier.shine(play: Boolean, delayMs: Int = 0): Modifier = composed {
    if (!NeonMotion.enabled) return@composed this
    val p = remember { Animatable(0f) }
    LaunchedEffect(play) {
        if (play) {
            p.snapTo(0f)
            p.animateTo(1f, tween(1_150, delayMillis = delayMs, easing = NeonMotion.Enter))
        }
    }
    graphicsLayer {
        val v = p.value
        compositingStrategy = if (v > 0f && v < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        val v = p.value
        if (v <= 0f || v >= 1f) return@drawWithContent
        val w = size.width
        val band = maxOf(w * 0.32f, 70.dp.toPx())
        val x = -band + (w + band * 2f) * v
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to Color.White.copy(alpha = 0.7f),
                1f to Color.Transparent,
                start = Offset(x - band / 2f, 0f),
                end = Offset(x + band / 2f, size.height)
            ),
            blendMode = BlendMode.SrcAtop
        )
    }
}

/**
 * A soft neon light leak drifting once across a backdrop, as light catches a lens: the theme's
 * colour, in and out over [durationMs], then nothing is drawn. Off when the motion is off.
 */
fun Modifier.lightLeak(color: Color, durationMs: Int = 9_000): Modifier = composed {
    if (!NeonMotion.enabled) return@composed this
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.beatTo(durationMs, LinearEasing) }
    drawWithContent {
        drawContent()
        val v = p.value
        if (v <= 0f || v >= 1f) return@drawWithContent
        val a = sin(v * PI.toFloat())
        val c = Offset(size.width * (0.42f + 0.5f * v), size.height * (0.12f + 0.16f * v))
        val r = size.width * 0.42f
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.22f * a), color.copy(alpha = 0.06f * a), Color.Transparent), center = c, radius = r),
            radius = r,
            center = c
        )
    }
}

/**
 * A quick glint across a button the moment it takes the focus: one band of light in about half
 * a second, drawn over what is under it (clip the button first). Off when the motion is off.
 */
fun Modifier.glint(focused: Boolean): Modifier = composed {
    if (!NeonMotion.enabled) return@composed this
    val p = remember { Animatable(1f) }
    LaunchedEffect(focused) {
        if (focused) {
            p.snapTo(0f)
            p.animateTo(1f, tween(560, delayMillis = 40, easing = NeonMotion.Enter))
        }
    }
    drawWithContent {
        drawContent()
        val v = p.value
        if (v >= 1f) return@drawWithContent
        val w = size.width
        val band = maxOf(w * 0.5f, 40.dp.toPx())
        val x = -band + (w + band * 2f) * v
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to Color.White.copy(alpha = 0.32f),
                1f to Color.Transparent,
                start = Offset(x - band / 2f, 0f),
                end = Offset(x + band / 2f, size.height)
            )
        )
    }
}

/**
 * Neon Tokyo OS: the look's own light for every focus ring (posters, stills, cast circles): white
 * with about a quarter of the look's colour. Set by the app's theme; a page that tints its own
 * colours from a poster leaves it as it is.
 */
object OsLookLight {
    var primary by mutableStateOf(Color.White)
    val ring: Color get() = androidx.compose.ui.graphics.lerp(Color.White, primary, 0.28f)
}

/**
 * Neon Tokyo OS: the one rim for what has the focus and is no poster (a story, a picture in the
 * multiview): the posters' tube in the look's own light with its glow outside it. Hard white boxes
 * stood there beside neon ones (whole-OS critic round 62). Put it before the thing's clip; [lit]
 * is read as it is drawn.
 */
fun Modifier.osNeonRim(
    corner: androidx.compose.ui.unit.Dp,
    thick: androidx.compose.ui.unit.Dp = 3.dp,
    reach: androidx.compose.ui.unit.Dp = OS_RIM_REACH,
    lit: () -> Float
): Modifier = drawWithContent {
    drawContent()
    osNeonRimAt(Offset.Zero, size, corner.toPx(), thick.toPx(), lit(), reach.toPx())
}

/** [osNeonRim]'s light round the box at [at] of [box], its tube just inside the edge. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.osNeonRimAt(at: Offset, box: Size, corner: Float, thick: Float, lit: Float, reach: Float = OS_RIM_REACH.toPx()) {
    if (lit <= 0f) return
    osNeonGlowAt(at, box, corner, lit, reach)
    drawRoundRect(
        OsLookLight.ring, topLeft = at + Offset(thick / 2f, thick / 2f), size = Size(box.width - thick, box.height - thick),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius((corner - thick / 2f).coerceAtLeast(0f)), style = Stroke(thick), alpha = lit
    )
}

/** [osNeonRimAt]'s light alone, without its tube. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.osNeonGlowAt(at: Offset, box: Size, corner: Float, lit: Float, reach: Float = OS_RIM_REACH.toPx()) {
    if (lit <= 0f) return
    val glow = OsLookLight.primary
    // (one soft fall-off, ring by ring: three wide steps read as three boxes round it, critic film
    // round 67)
    val step = reach / OS_RIM_STEPS
    for (i in 0 until OS_RIM_STEPS) {
        val out = (i + 0.5f) * step
        val far = 1f - i / OS_RIM_STEPS.toFloat()
        drawRoundRect(
            glow, topLeft = at - Offset(out, out), size = Size(box.width + 2 * out, box.height + 2 * out),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner + out), style = Stroke(step + 0.5f), alpha = 0.5f * far * far * lit
        )
    }
}

private const val OS_RIM_STEPS = 9
private val OS_RIM_REACH = 13.dp
