package com.lumera.app.jam

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.geometry.Size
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

/** The open strings, low to high (bass: E A D G; guitar: E A D G B E). */

/** The open strings' names, low to high. */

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
    playedMidi: Int? = null, next: SongChord? = null,
) {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val fresh = SystemClock.uptimeMillis() - changedAt < 700
    if (fresh) LaunchedEffect(changedAt) { while (SystemClock.uptimeMillis() - changedAt < 700) withFrameMillis { now = SystemClock.uptimeMillis() } }
    val shown by animateFloatAsState(if (chord != null) 1f else 0f, tween(260), label = "SongNeck")
    // the note played now, when it is one of the chord's: its places light up
    val hitPc = played?.takeIf { p -> chord?.tones?.contains(p) == true }
    // (and with its exact pitch known, only where that pitch lies: both octaves lit read as two
    // notes played, round 11)
    val lastHit = remember { intArrayOf(-1, -1) }
    if (hitPc != null) { lastHit[0] = hitPc; lastHit[1] = playedMidi ?: -1 }
    val hit by animateFloatAsState(if (hitPc != null) 1f else 0f, if (hitPc != null) tween(90) else tween(520), label = "SongNeckHit")
    val words = rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    Canvas(modifier) {
        val open = MyAxe.open(guitar)
        val n = open.size
        fun word(text: String, sp: Float, color: Color, at: Offset, alpha: Float = 1f) {
            val key = "$text|$sp|${color.value}"
            val l = laid.getOrPut(key) {
                words.measure(text, TextStyle(color = color, fontSize = sp.sp, fontFamily = Body, platformStyle = null))
            }
            drawText(l, topLeft = Offset(at.x - l.size.width / 2f, at.y - l.size.height / 2f), alpha = alpha)
        }
        // (with labels: the strings' names, then the open strings' marks before the nut, apart)
        // (room for the string's name clear of an open string's ring at the nut)
        val left = (if (labels) 48.dp else 10.dp).toPx()
        val right = size.width - 6.dp.toPx()
        // (a short neck keeps its strings apart: less room above and below; labels need a row)
        val edge = minOf((if (labels) 10.dp else 7.dp).toPx(), size.height * 0.13f)
        val top = edge
        val bottom = size.height - edge - (if (labels) 19.dp.toPx() else 0f)
        // (an open string's mark in its own column, clear of the nut: at the nut it read as the
        // string's name, round 10)
        fun x(f: Int) = if (f == 0) left - (if (labels) 15.dp else 4.dp).toPx() else left + (f - 0.5f) * (right - left) / frets
        fun xf(f: Int) = left + f * (right - left) / frets
        fun y(s: Int) = bottom - s * (bottom - top) / (n - 1)
        // the wood: a faint board under the strings (the outer strings' rings sit on it), the frets
        // and the nut (no inlay dots: beside the chord's notes they read as notes)
        // (on the card, of the player's own neck's wood)
        if (labels) drawRoundRect(androidx.compose.ui.graphics.lerp(MyAxe.of(guitar).board.top, Color.White, 0.06f).copy(alpha = 0.62f), Offset(xf(0), top - 11.dp.toPx()), Size(right - xf(0), bottom - top + 22.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
        for (f in 0..frets) {
            val nut = f == 0
            drawLine(ink.copy(alpha = if (nut) 0.6f else 0.18f), Offset(xf(f), top - 2.dp.toPx()), Offset(xf(f), bottom + 2.dp.toPx()), if (nut) 2.5.dp.toPx() else 1.dp.toPx())
        }
        for (s in 0 until n) {
            drawLine(ink.copy(alpha = 0.32f), Offset(left - (if (labels) 28.dp else 8.dp).toPx(), y(s)), Offset(right, y(s)), ((if (guitar) 1.6f else 2.2f) - s * (if (guitar) 0.18f else 0.35f)).coerceAtLeast(0.7f).dp.toPx())
        }
        if (labels) {
            val names = MyAxe.names(guitar)
            // (large enough to read from the sofa; the fret numbers low, clear of a root's halo)
            // (every string named, always: an open string that is one of the chord's notes has an
            // unlettered mark beside its name, the name says the note)
            for (s in 0 until n) word(names[s], 12f, ink, Offset(left - 40.dp.toPx(), y(s)), 0.75f)
            for (f in listOf(1, 3, 5, 7)) if (f <= frets) word("$f", 12f, ink, Offset(x(f), size.height - 6.dp.toPx()), 0.7f)
        }
        val c = chord ?: return@Canvas
        val t = ((now - changedAt) / 420f).coerceIn(0f, 1f)
        val pop = if (t < 1f) 1f + 0.3f * kotlin.math.sin(t * Math.PI).toFloat() else 1f
        val tones = c.tones
        val gap = (bottom - top) / (n - 1)
        val r = minOf((if (labels) (if (guitar) 8f else if (n == 5) 9f else 11f) else 4.6f).dp.toPx(), gap * 0.46f)
        // (a ring as large as the root's dot where it is labelled: "♭3" needs the room)
        val ring = if (labels) 0.92f else 0.8f
        // (the letters on a dark note of their own: the string ran through them as a strike, round 16)
        val noteBack = Color(0xFF14233F)
        // (the chord to come: its root in a dashed ring, where the hand goes next)
        if (labels && next != null) {
            val dash = Stroke(1.6.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.5.dp.toPx())))
            for (s in 0 until n) for (f in 0..frets) if ((open[s] + f) % 12 == next.root && next.root !in tones) {
                val at = Offset(x(f), y(s))
                drawCircle(noteBack.copy(alpha = 0.6f * shown), r * ring, at)
                drawCircle(accent.copy(alpha = 0.75f * shown), r * ring, at, style = dash)
            }
        }
        for (s in 0 until n) for (f in 0..frets) {
            val pc = (open[s] + f) % 12
            val i = tones.indexOf(pc)
            if (i < 0) continue
            val at = Offset(x(f), y(s))
            val lit = if (pc == lastHit[0] && (lastHit[1] < 0 || open[s] + f == lastHit[1])) hit else 0f
            if (i == 0) {
                // (its halo kept clear of the nut: smaller beside it, at the open column and at fret 1)
                if (labels) drawCircle(accent.copy(alpha = (0.22f + 0.3f * lit) * shown), r * ((if (f <= 1) 1.35f else 1.6f) + 0.3f * lit) * pop, at)
                else if (lit > 0f) drawCircle(accent.copy(alpha = 0.35f * lit * shown), r * 1.7f, at)
                drawCircle(accent.copy(alpha = shown), r * pop, at)
                // (played: a white ring round it, as everywhere a chord's note is played; the fill kept)
                if (lit > 0f) drawCircle(Color.White.copy(alpha = 0.9f * lit * shown), r * pop + 2.5.dp.toPx(), at, style = Stroke((if (labels) 2f else 1.5f).dp.toPx()))
                if (labels && r > 4.dp.toPx() && f > 0) word(c.rootName, if (guitar) 9.5f else 13f, Color.White, at, shown)
            } else {
                if (labels && f > 0) drawCircle(noteBack.copy(alpha = shown), r * ring, at)
                // (close in: further out it touched the ring on the string below, round 16)
                if (lit > 0f) drawCircle(Color.White.copy(alpha = 0.9f * lit * shown), r * ring + 1.7.dp.toPx(), at, style = Stroke((if (labels) 1.8f else 1.5f).dp.toPx()))
                // (the third, what makes it major or minor, tinted in the instrument's colour; the
                // fifth a plain ring)
                if (labels && i == 1) {
                    drawCircle(accent.copy(alpha = 0.3f * shown), r * ring, at)
                    drawCircle(accent.copy(alpha = shown), r * ring, at, style = Stroke(2.5.dp.toPx()))
                }
                else drawCircle(ink.copy(alpha = (0.62f + 0.38f * lit) * shown), r * ring, at, style = Stroke((if (labels) 1.6f else 1.3f).dp.toPx()))
                // (its note's name, as the panel's discs say it: on a neck a bassist reads notes,
                // and a "3" over the fret numbers read as a fret)
                val nm = JamSong.noteName(pc, JamSong.key)
                if (labels && r > 4.dp.toPx() && f > 0) word(nm, (if (guitar) 9f else 13f) - (if (nm.length > 1) 2f else 0f), ink, at, shown)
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

/**
 * The chord's name, large. A new chord is drawn the moment it is heard (never a frame of the old
 * name beside the new neck), rising the last few pixels into place as it brightens.
 */
@Composable
internal fun ChordName(chord: SongChord?, size: TextUnit, accent: Color, modifier: Modifier = Modifier, ink: Color = Color.White, glow: Boolean = true, font: androidx.compose.ui.text.font.FontFamily = Body, tight: Boolean = false) {
    val name = chord?.name ?: "–"
    val rise = remember(name) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(name) { rise.animateTo(1f, tween(160, easing = LinearOutSlowInEasing)) }
    // (full white from its first frame: a chord brightening from grey read as disabled, and at
    // the 4K emulator's frame a second, ten of seventeen pictures caught it grey; it only rises)
    val k = rise.value
    BasicText(
        name, maxLines = 1, overflow = TextOverflow.Clip,
        modifier = modifier.graphicsLayer {
            translationY = (1f - k) * size.toPx() * 0.05f
        },
        // (tight: the line no taller than the letters, so a large chord sits close over its key)
        style = TextStyle(
            color = ink, fontSize = size, fontFamily = font, shadow = if (glow) Shadow(accent.copy(alpha = 0.85f), Offset.Zero, 18f) else null,
            lineHeight = if (tight) size * 1.02f else TextUnit.Unspecified,
            lineHeightStyle = if (tight) androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both) else null
        )
    )
}

/**
 * The chord's notes as a row of small discs, root first: the root filled in the instrument's
 * colour, the others ringed, each with its name and, under it, what it is in the chord (1, 3,
 * ♭3, 5). A note of the chord being played lights green. The panel's song line uses it: a neck
 * at that height was too cramped to read.
 */
@Composable
internal fun ChordTones(chord: SongChord, accent: Color, ink: Color, modifier: Modifier = Modifier) {
    val key = JamSong.key
    val played = playedPc()
    Row(modifier, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        chord.tones.forEachIndexed { i, pc ->
            val lit by animateFloatAsState(if (played == pc) 1f else 0f, if (played == pc) tween(90) else tween(480), label = "ChordTone")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    // (a touch smaller: the row's top edge had no air over them, round 16)
                    Modifier.size(24.dp).graphicsLayer { val z = 1f + 0.12f * lit; scaleX = z; scaleY = z }.drawBehind {
                        val r = size.minDimension / 2f
                        // (the root by its heavy ring; filled is what sounds, round 22)
                        if (i == 0) drawCircle(accent, r - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
                        // (the third in the instrument's colour, as the corner card rings it)
                        else if (i == 1) {
                            drawCircle(accent.copy(alpha = 0.3f), r - 1.25.dp.toPx())
                            drawCircle(accent, r - 1.25.dp.toPx(), style = Stroke(2.5.dp.toPx()))
                        }
                        // (the instrument's colour, faint: a white ring is the remote's)
                        else drawCircle(accent.copy(alpha = 0.5f), r - 0.8.dp.toPx(), style = Stroke(1.6.dp.toPx()))
                        // (played: filled with the instrument's own colour and a touch larger; a white
                        // ring is the remote's focus everywhere else, round 21)
                        if (lit > 0f) drawCircle(accent.copy(alpha = lit), r)
                    },
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        JamSong.noteName(pc, key), maxLines = 1,
                        style = TextStyle(color = if (lit > 0.5f) Ink0 else ink, fontSize = 12.sp, fontFamily = Body)
                    )
                }
                Spacer(Modifier.height(1.dp))
                BasicText(
                    if (i == 0) "1" else intervalOf(chord.q, i), maxLines = 1,
                    style = TextStyle(color = ink.copy(alpha = 0.7f), fontSize = 10.5.sp, fontFamily = Body)
                )
            }
        }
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
    /**
     * YouTube's own pages are in front (its tabs, a channel, a list: its logo and menu live in
     * this corner): the card fades aside until a video or Now Playing fills the screen again.
     */
    var browsing by mutableStateOf(false)
    /** The CI's pictures only (the debug broadcast): its emulator plays no video, so the card is shot over YouTube's pages. */
    @Volatile var overPages = false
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
            Log.i(TAG, "shown")
        }
    }

    private fun hide() {
        val w = window ?: return
        window = null
        w.hide()
        Log.i(TAG, "hidden")
    }
}

private val HudShape = RoundedCornerShape(22.dp)
/** The panel's own night glass: dark enough that the chord reads over the brightest video. */
private val HudSmoke = Color(0xF50B1A33)

@Composable
private fun HudCard(shown: Boolean) {
    val enter by animateFloatAsState(
        if (shown) 1f else 0f,
        if (shown) spring(dampingRatio = 0.85f, stiffness = 420f) else tween(180),
        label = "SongHud"
    )
    // (nor over the roots that lie under the resting record: they say the chord themselves)
    val away = JamRoots.shown || JamRoots.scored > 0 || JamSongHud.covered || (JamSongHud.browsing && !JamSongHud.overPages)
    val aside by animateFloatAsState(if (away) 1f else 0f, tween(if (away) 160 else 320), label = "SongHudAside")
    // (the tuner runs while it is seen, a note of the chord played lights its places; faded aside,
    // over an evening in YouTube's pages, it searched for a pitch 30 times a second for no one)
    val seen = shown && !away
    androidx.compose.runtime.DisposableEffect(seen) {
        if (seen) Jam.watching++
        onDispose { if (seen) Jam.watching = (Jam.watching - 1).coerceAtLeast(0) }
    }
    val guitar = Jam.guitar
    val accent = accentOf(guitar)
    val chord = JamSong.chord ?: JamSong.held
    val key = JamSong.key
    Box(
        Modifier
            // (over YouTube's own pages, clear of its side bar and logo)
            .padding(start = if (JamSongHud.browsing) 84.dp else 48.dp, top = 30.dp)
            .graphicsLayer {
                alpha = enter.coerceIn(0f, 1f) * (1f - aside)
                val s = 0.92f + 0.08f * enter
                scaleX = s
                scaleY = s
                translationY = (1f - enter) * -10.dp.toPx()
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            }
            .drawBehind { drawRoundRect(HudSmoke, cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx())) }
            .btPanel(HudShape, sheet = true, tone = 0.82f)
            .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(132.dp)) {
                // the key over the chord, the chord large, the ones just before it under it
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BassMark(accent, Modifier.size(14.dp), guitar = guitar, plain = true)
                    Spacer(Modifier.width(6.dp))
                    HudWords(key?.let { "Key ${it.name}" } ?: "Listening…", 13.sp, Color.White.copy(alpha = 0.8f))
                }
                // (a long name, "F♯(♭5)", set smaller: the column never clips it)
                ChordName(chord, if ((chord?.name?.length ?: 0) > 3) 38.sp else 54.sp, accent, tight = true)
                // (in time order, up to the chord now: "C · Am · F → G" reads as what led here,
                // never as chords to come; the last three)
                // (once the song goes round in the same few, the one to come instead: what a player
                // needs before the change, round 16)
                val next = JamSong.next.takeIf { chord != null }
                if (next != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    HudWords("then ", 13.sp, Color.White.copy(alpha = 0.72f))
                    HudWords(next.name, 17.sp, Color.White)
                } else HudWords(songPath(chord), 13.sp, Color.White.copy(alpha = 0.72f))
            }
            Spacer(Modifier.width(10.dp))
            SongNeck(chord, guitar, accent, JamSong.changedAt, Modifier.size(244.dp, if (guitar) 108.dp else 100.dp), played = playedPc(), labels = true, playedMidi = Jam.note?.midi?.roundToInt(), next = JamSong.next)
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

/** The song's last chords in time order up to the one now ("C · Am · F → G"), or a blank line. */
internal fun songPath(chord: SongChord?): String {
    val before = JamSong.recent.takeLast(3)
    if (chord == null || before.isEmpty()) return " "
    return before.joinToString(" · ") + " → " + chord.name
}

/** The pitch class of the note the bass plays now (0 = C), or null. */
internal fun playedPc(): Int? = Jam.note?.let { n -> ((n.midi.roundToInt() % 12) + 12) % 12 }
