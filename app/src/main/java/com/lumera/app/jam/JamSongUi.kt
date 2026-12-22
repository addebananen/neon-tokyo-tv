package com.lumera.app.jam

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.lumera.app.launcher.btPanel
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.OverlayWindow

/** A chord's note played: green, as the tuner's in tune. */
private val LiveGreenHit = Color(0xFF4CD07D)

/** The open strings, low to high (bass: E A D G; guitar: E A D G B E). */
private val BASS_OPEN = intArrayOf(28, 33, 38, 43)
private val GUITAR_OPEN = intArrayOf(40, 45, 50, 55, 59, 64)

/**
 * The neck, frets 0 to [frets], the low string at the bottom (as the Dojo draws it): where the
 * song's chord is. The root large in the instrument's colour (that is the note to play), the
 * chord's other notes as rings; on a new chord the roots land with a small pop.
 */
@Composable
internal fun SongNeck(chord: SongChord?, guitar: Boolean, accent: Color, changedAt: Long, modifier: Modifier, frets: Int = 12, ink: Color = Color.White, played: Int? = null) {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val fresh = SystemClock.uptimeMillis() - changedAt < 700
    if (fresh) LaunchedEffect(changedAt) { while (SystemClock.uptimeMillis() - changedAt < 700) withFrameMillis { now = SystemClock.uptimeMillis() } }
    val shown by animateFloatAsState(if (chord != null) 1f else 0f, tween(260), label = "SongNeck")
    // the note played now, when it is one of the chord's: its places light up (the root brightest)
    val hitPc = played?.takeIf { p -> chord?.tones?.contains(p) == true }
    val lastHit = remember { intArrayOf(-1) }
    if (hitPc != null) lastHit[0] = hitPc
    val hit by animateFloatAsState(if (hitPc != null) 1f else 0f, if (hitPc != null) tween(90) else tween(520), label = "SongNeckHit")
    Canvas(modifier) {
        val open = if (guitar) GUITAR_OPEN else BASS_OPEN
        val n = open.size
        val left = 10.dp.toPx()
        val right = size.width - 6.dp.toPx()
        // (a short neck, as in the panel's line, keeps its strings apart: less room above and below)
        val edge = minOf(7.dp.toPx(), size.height * 0.13f)
        val top = edge
        val bottom = size.height - edge
        // the open string's place sits left of the nut
        fun x(f: Int) = if (f == 0) left - 4.dp.toPx() else left + (f - 0.5f) * (right - left) / frets
        fun xf(f: Int) = left + f * (right - left) / frets
        fun y(s: Int) = bottom - s * (bottom - top) / (n - 1)
        // the wood and its markers
        for (f in listOf(3, 5, 7, 9)) if (f <= frets) drawCircle(ink.copy(alpha = 0.1f), 2.5.dp.toPx(), Offset(x(f), (top + bottom) / 2f))
        if (frets >= 12) {
            drawCircle(ink.copy(alpha = 0.1f), 2.5.dp.toPx(), Offset(x(12), top + (bottom - top) * 0.3f))
            drawCircle(ink.copy(alpha = 0.1f), 2.5.dp.toPx(), Offset(x(12), bottom - (bottom - top) * 0.3f))
        }
        for (f in 0..frets) {
            val nut = f == 0
            drawLine(ink.copy(alpha = if (nut) 0.55f else 0.16f), Offset(xf(f), top - 2.dp.toPx()), Offset(xf(f), bottom + 2.dp.toPx()), if (nut) 2.5.dp.toPx() else 1.dp.toPx())
        }
        for (s in 0 until n) {
            drawLine(ink.copy(alpha = 0.3f), Offset(left - 8.dp.toPx(), y(s)), Offset(right, y(s)), ((if (guitar) 1.6f else 2.2f) - s * (if (guitar) 0.18f else 0.35f)).coerceAtLeast(0.7f).dp.toPx())
        }
        val c = chord ?: return@Canvas
        val t = ((now - changedAt) / 420f).coerceIn(0f, 1f)
        val pop = if (t < 1f) 1f + 0.35f * kotlin.math.sin(t * Math.PI).toFloat() else 1f
        val tones = c.tones
        val r = minOf((if (guitar) 3.4f else 4.6f).dp.toPx(), (bottom - top) / (n - 1) * 0.46f)
        for (s in 0 until n) for (f in 0..frets) {
            val pc = (open[s] + f) % 12
            val i = tones.indexOf(pc)
            if (i < 0) continue
            val at = Offset(x(f), y(s))
            val lit = if (pc == lastHit[0]) hit else 0f
            if (i == 0) {
                drawCircle(accent.copy(alpha = (0.28f + 0.3f * lit) * shown), r * (2.1f + 0.9f * lit) * pop, at)
                drawCircle(accent.copy(alpha = shown), r * pop, at)
                if (lit > 0f) drawCircle(Color.White.copy(alpha = 0.85f * lit * shown), r * 0.45f, at)
            } else {
                if (lit > 0f) drawCircle(LiveGreenHit.copy(alpha = 0.9f * lit * shown), r * 0.75f, at)
                drawCircle((if (lit > 0.5f) LiveGreenHit else ink).copy(alpha = (0.6f + 0.4f * lit) * shown), r * 0.7f, at, style = Stroke(1.3.dp.toPx()))
            }
        }
    }
}

/** The chord's name, large, changing with a short lift (the old one goes up, the new one rises in). */
@Composable
internal fun ChordName(chord: SongChord?, size: TextUnit, accent: Color, modifier: Modifier = Modifier, ink: Color = Color.White, glow: Boolean = true, font: androidx.compose.ui.text.font.FontFamily = Body) {
    AnimatedContent(
        targetState = chord?.name ?: "–",
        transitionSpec = {
            (fadeIn(tween(180, delayMillis = 40)) + slideInVertically(tween(260, easing = LinearOutSlowInEasing)) { it / 3 }) togetherWith
                (fadeOut(tween(120)) + slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -it / 3 })
        },
        modifier = modifier,
        label = "ChordName"
    ) { name ->
        BasicText(
            name, maxLines = 1, overflow = TextOverflow.Clip,
            style = TextStyle(color = ink, fontSize = size, fontFamily = font, shadow = if (glow) Shadow(accent.copy(alpha = 0.85f), Offset.Zero, 18f) else null)
        )
    }
}

/**
 * The chord over whatever is on screen (a YouTube video above all) while the bass plays and
 * the song's chords are on: a small glass card in the top left corner, the chord large, the key,
 * and the neck with the root lit. Not while the panel is open (it says the chord itself) nor in
 * Bass Dojo; gone a moment after the music stops.
 */
internal object JamSongHud {
    private const val TAG = "JamSongHud"
    private val main = Handler(Looper.getMainLooper())
    private var window: OverlayWindow? = null
    private var hidePending = false

    /** Home is in front: its Today card shows the chord itself (and the clock is in this corner). */
    @Volatile var homeInFront = false
        set(v) { if (field != v) { field = v; main.post { update() } } }

    /** YouTube's title and controls (or a menu) are up in that corner: the card fades aside. */
    var covered by mutableStateOf(false)
    private val hideLater = Runnable { hidePending = false; hide() }

    /** Shows or hides it as things are now (main thread; on every look). */
    fun update() {
        val allowed = JamSong.listening && !JamPanel.isOpen && !JamWidgets.ownFlash && !homeInFront
        when {
            allowed && JamSong.chord != null -> {
                if (hidePending) { main.removeCallbacks(hideLater); hidePending = false }
                show()
            }
            !allowed -> {
                if (hidePending) { main.removeCallbacks(hideLater); hidePending = false }
                hide()
            }
            // (a break in the song, a quiet bar: the last chord stays a moment)
            window != null && !hidePending -> { hidePending = true; main.postDelayed(hideLater, 1_600L) }
        }
    }

    private fun show() {
        if (window?.isShowing == true) return
        val service = NeonOverlayService.current ?: return
        val w = OverlayWindow(service, OverlayWindow.TOP_LEFT, exitMs = 220L, align = Alignment.TopStart) { shown -> HudCard(shown) }
        if (w.show()) {
            window = w
            // (the tuner runs while it shows: a note of the chord played lights its places)
            Jam.watching++
            Log.i(TAG, "shown")
        }
    }

    private fun hide() {
        val w = window ?: return
        window = null
        w.hide()
        Jam.watching = (Jam.watching - 1).coerceAtLeast(0)
        Log.i(TAG, "hidden")
    }
}

private val HudShape = RoundedCornerShape(22.dp)
/** The panel's own night glass, a little lighter: it sits over a picture for a long time. */
private val HudSmoke = Color(0xD90B1A33)

@Composable
private fun HudCard(shown: Boolean) {
    val enter by animateFloatAsState(
        if (shown) 1f else 0f,
        if (shown) spring(dampingRatio = 0.85f, stiffness = 420f) else tween(180),
        label = "SongHud"
    )
    val aside by animateFloatAsState(if (JamSongHud.covered) 1f else 0f, tween(if (JamSongHud.covered) 160 else 320), label = "SongHudAside")
    val guitar = Jam.guitar
    val accent = accentOf(guitar)
    val chord = JamSong.chord ?: JamSong.held
    val key = JamSong.key
    Box(
        Modifier
            .padding(start = 48.dp, top = 30.dp)
            .graphicsLayer {
                alpha = enter.coerceIn(0f, 1f) * (1f - aside)
                val s = 0.92f + 0.08f * enter
                scaleX = s
                scaleY = s
                translationY = (1f - enter) * -10.dp.toPx()
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            }
            .drawBehind { drawRoundRect(HudSmoke, cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx())) }
            .btPanel(HudShape, sheet = true, tone = 0.66f)
            .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(92.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BassMark(accent, Modifier.size(13.dp), guitar = guitar, plain = true)
                    Spacer(Modifier.width(5.dp))
                    HudWords("SONG", 9.5.sp, accent, spaced = true)
                }
                ChordName(chord, 30.sp, accent)
                HudWords(key?.name ?: "Listening…", 10.5.sp, Color.White.copy(alpha = 0.65f))
            }
            Spacer(Modifier.width(8.dp))
            SongNeck(chord, guitar, accent, JamSong.changedAt, Modifier.size(214.dp, if (guitar) 62.dp else 54.dp), played = playedPc())
        }
    }
}

@Composable
private fun HudWords(text: String, size: TextUnit, color: Color, spaced: Boolean = false) {
    BasicText(
        text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = TextStyle(color = color, fontSize = size, fontFamily = Body, letterSpacing = if (spaced) 1.6.sp else 0.sp, shadow = Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 1f), 6f))
    )
}

/** The pitch class of the note the bass plays now (0 = C), or null. */
internal fun playedPc(): Int? = Jam.note?.let { n -> ((n.midi.roundToInt() % 12) + 12) % 12 }
