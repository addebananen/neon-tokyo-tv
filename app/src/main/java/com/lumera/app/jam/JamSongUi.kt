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
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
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

/** The open strings' names, low to high. */
private val BASS_NAMES = arrayOf("E", "A", "D", "G")
private val GUITAR_NAMES = arrayOf("E", "A", "D", "G", "B", "e")

/**
 * The neck, frets 0 to 7 (every root lies there on the two low strings), the low string at the
 * bottom as the Dojo draws it: where the song's chord is. The root filled in the instrument's
 * colour (the note to play), the chord's other notes as rings; on a new chord the roots land
 * with a small pop, and a note of the chord played lights its places (green, the root white).
 * [labels] (the corner card, big enough to read from the sofa): the root's letter in its dot,
 * the interval in each ring, the fret numbers under the neck and the strings' names at the nut.
 * Small necks (the panel's line) keep to plain dots with no glow.
 */
@Composable
internal fun SongNeck(
    chord: SongChord?, guitar: Boolean, accent: Color, changedAt: Long, modifier: Modifier,
    frets: Int = 7, ink: Color = Color.White, played: Int? = null, labels: Boolean = false,
) {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val fresh = SystemClock.uptimeMillis() - changedAt < 700
    if (fresh) LaunchedEffect(changedAt) { while (SystemClock.uptimeMillis() - changedAt < 700) withFrameMillis { now = SystemClock.uptimeMillis() } }
    val shown by animateFloatAsState(if (chord != null) 1f else 0f, tween(260), label = "SongNeck")
    // the note played now, when it is one of the chord's: its places light up
    val hitPc = played?.takeIf { p -> chord?.tones?.contains(p) == true }
    val lastHit = remember { intArrayOf(-1) }
    if (hitPc != null) lastHit[0] = hitPc
    val hit by animateFloatAsState(if (hitPc != null) 1f else 0f, if (hitPc != null) tween(90) else tween(520), label = "SongNeckHit")
    val words = rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    Canvas(modifier) {
        val open = if (guitar) GUITAR_OPEN else BASS_OPEN
        val n = open.size
        fun word(text: String, sp: Float, color: Color, at: Offset, alpha: Float = 1f) {
            val key = "$text|$sp|${color.value}"
            val l = laid.getOrPut(key) {
                words.measure(text, TextStyle(color = color, fontSize = sp.sp, fontFamily = Body, platformStyle = null))
            }
            drawText(l, topLeft = Offset(at.x - l.size.width / 2f, at.y - l.size.height / 2f), alpha = alpha)
        }
        val left = (if (labels) 22.dp else 10.dp).toPx()
        val right = size.width - 6.dp.toPx()
        // (a short neck keeps its strings apart: less room above and below; labels need a row)
        val edge = minOf(7.dp.toPx(), size.height * 0.13f)
        val top = edge
        val bottom = size.height - edge - (if (labels) 13.dp.toPx() else 0f)
        fun x(f: Int) = if (f == 0) left - (if (labels) 7.dp else 4.dp).toPx() else left + (f - 0.5f) * (right - left) / frets
        fun xf(f: Int) = left + f * (right - left) / frets
        fun y(s: Int) = bottom - s * (bottom - top) / (n - 1)
        // the wood: the markers on 3, 5 and 7, the frets, the nut
        for (f in listOf(3, 5, 7, 9)) if (f <= frets) drawCircle(ink.copy(alpha = 0.12f), 2.5.dp.toPx(), Offset(x(f), (top + bottom) / 2f))
        for (f in 0..frets) {
            val nut = f == 0
            drawLine(ink.copy(alpha = if (nut) 0.6f else 0.18f), Offset(xf(f), top - 2.dp.toPx()), Offset(xf(f), bottom + 2.dp.toPx()), if (nut) 2.5.dp.toPx() else 1.dp.toPx())
        }
        for (s in 0 until n) {
            drawLine(ink.copy(alpha = 0.32f), Offset(left - (if (labels) 2.dp else 8.dp).toPx(), y(s)), Offset(right, y(s)), ((if (guitar) 1.6f else 2.2f) - s * (if (guitar) 0.18f else 0.35f)).coerceAtLeast(0.7f).dp.toPx())
        }
        if (labels) {
            val names = if (guitar) GUITAR_NAMES else BASS_NAMES
            for (s in 0 until n) word(names[s], 9.5f, ink, Offset(left - 15.dp.toPx(), y(s)), 0.55f)
            for (f in listOf(1, 3, 5, 7)) if (f <= frets) word("$f", 9.5f, ink, Offset(x(f), size.height - 7.dp.toPx()), 0.5f)
        }
        val c = chord ?: return@Canvas
        val t = ((now - changedAt) / 420f).coerceIn(0f, 1f)
        val pop = if (t < 1f) 1f + 0.3f * kotlin.math.sin(t * Math.PI).toFloat() else 1f
        val tones = c.tones
        val gap = (bottom - top) / (n - 1)
        val r = minOf((if (labels) (if (guitar) 5.6f else 7.5f) else 4.6f).dp.toPx(), gap * 0.44f)
        for (s in 0 until n) for (f in 0..frets) {
            val pc = (open[s] + f) % 12
            val i = tones.indexOf(pc)
            if (i < 0) continue
            val at = Offset(x(f), y(s))
            val lit = if (pc == lastHit[0]) hit else 0f
            if (i == 0) {
                if (labels) drawCircle(accent.copy(alpha = (0.22f + 0.3f * lit) * shown), r * (1.6f + 0.6f * lit) * pop, at)
                else if (lit > 0f) drawCircle(accent.copy(alpha = 0.35f * lit * shown), r * 1.7f, at)
                drawCircle(accent.copy(alpha = shown), r * pop, at)
                if (lit > 0f) drawCircle(Color.White.copy(alpha = 0.85f * lit * shown), r * (if (labels) 1f else 0.45f), at)
                if (labels && r > 4.dp.toPx()) word(c.rootName, if (guitar) 8.5f else 10.5f, if (lit > 0.5f) Ink0 else Color.White, at, shown)
            } else {
                if (lit > 0f) drawCircle(LiveGreenHit.copy(alpha = 0.9f * lit * shown), r * 0.8f, at)
                drawCircle((if (lit > 0.5f) LiveGreenHit else ink).copy(alpha = (0.62f + 0.38f * lit) * shown), r * 0.8f, at, style = Stroke((if (labels) 1.6f else 1.3f).dp.toPx()))
                if (labels && r > 4.dp.toPx()) word(intervalOf(c.q, i), if (guitar) 7f else 8.5f, ink, at, 0.8f * shown)
            }
        }
    }
}

private val Ink0 = Color(0xFF0B0D12)

/** The interval a chord's note is from its root, as a chord chart says it. */
private fun intervalOf(q: Int, i: Int): String = when (i) {
    1 -> if (q == 1) "♭3" else "3"
    else -> when (q) { 2 -> "♯5"; 3 -> "♭5"; else -> "5" }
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
/** The panel's own night glass: dark enough that the chord reads over the brightest video. */
private val HudSmoke = Color(0xEB0B1A33)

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
            Column(Modifier.width(108.dp)) {
                // the key over the chord, the chord large, the ones just before it under it
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BassMark(accent, Modifier.size(14.dp), guitar = guitar, plain = true)
                    Spacer(Modifier.width(6.dp))
                    HudWords(key?.let { "Key ${it.name}" } ?: "Listening…", 11.5.sp, Color.White.copy(alpha = 0.72f))
                }
                ChordName(chord, 40.sp, accent)
                val before = JamSong.recent
                HudWords(if (before.isEmpty()) " " else before.joinToString("  ·  ") + "  ·", 11.sp, Color.White.copy(alpha = 0.45f))
            }
            Spacer(Modifier.width(10.dp))
            SongNeck(chord, guitar, accent, JamSong.changedAt, Modifier.size(250.dp, if (guitar) 92.dp else 76.dp), played = playedPc(), labels = true)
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
