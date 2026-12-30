package com.lumera.app.jam

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.R
import com.lumera.app.control.ccPane
import com.lumera.app.launcher.btPanel
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.OverlayWindow
import com.lumera.app.os.OsSounds
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class JamPage { Main, Amp, Output }

/** The main page's lines, top to bottom, in the order the remote walks them. */
internal enum class JamRow { Instrument, Song, Modes, Pedals, Level, Music, Bottom }

/** A pedal on the main page: its switch and its colour (the music app's pedal colours). */
internal data class JamPedal(val name: String, val on: Int, val color: Color, val what: String = "")

/** One line of a list page. */
internal sealed class JLine(val key: String) {
    class Head(key: String, val label: String) : JLine(key)
    class Slider(
        key: String,
        val label: String,
        val value: () -> Float,
        val min: Float,
        val max: Float,
        val step: Float,
        val text: (Float) -> String,
        val set: (Float) -> Unit,
        val center: Float? = null,
    ) : JLine(key)
    class Pick(key: String, val label: String, val detail: String?, val selected: () -> Boolean, val warn: Boolean = false, val pick: () -> Unit) : JLine(key)
    class Action(key: String, val label: String, val detail: String?, val act: () -> Unit) : JLine(key)

    val focusable: Boolean get() = this !is Head
}

internal val Numbers = FontFamily(Font(R.font.oswald_medium, FontWeight.Medium))
internal val Body = FontFamily(Font(R.font.outfit_medium, FontWeight.Medium))
internal val BassBlue = Color(0xFF39C4FF)
internal val GuitarPink = Color(0xFFFF5FA2)
internal val LiveGreen = Color(0xFF4CD07D)
internal val WarnAmber = Color(0xFFFFB340)
internal val StopRed = Color(0xFFC8102E)
private val Ink = Color(0xFF0B0D12)
private val Soft = Color.White.copy(alpha = 0.7f)
private val Faint = Color.White.copy(alpha = 0.45f)
private val Smoke = Color(0xF00B1A33)
private val Sheet = RoundedCornerShape(28.dp)
private const val W = 336

internal fun accentOf(guitar: Boolean) = if (guitar) GuitarPink else BassBlue

internal fun pedalsOf(guitar: Boolean): List<JamPedal> = if (guitar) listOf(
    JamPedal("Gate", JamP.GATE_ON, Color(0xFFC3E05B), "silences the hum between notes"),
    JamPedal("Comp", JamP.COMP_ON, Color(0xFF64D2FF), "evens out your attack"),
    JamPedal("Drive", JamP.DRIVE_ON, Color(0xFFFFB340), "grit and sustain"),
    JamPedal("Chorus", JamP.CHORUS_ON, Color(0xFFFF7EB6), "a shimmer, as two guitars"),
    JamPedal("Delay", JamP.DELAY_ON, Color(0xFF4CD07D), "echoes of each note"),
    JamPedal("Reverb", JamP.REVERB_ON, Color(0xFF8FB8FF), "a room round the sound"),
) else listOf(
    JamPedal("Comp", JamP.COMP_ON, Color(0xFF64D2FF), "evens out your attack"),
    // (not "Octave": mode 8 has that name, one word for two things in one sheet)
    JamPedal("Sub", JamP.OCT_ON, Color(0xFFFF7EB6), "a note an octave under"),
    JamPedal("Amp", JamP.AMP_ON, Color(0xFFA296FF), "the amp's warmth and grit"),
    JamPedal("Speaker", JamP.CAB_ON, Color(0xFFFFB340), "a bass cabinet's tone"),
    JamPedal("Chorus", JamP.CHORUS_ON, Color(0xFFC3A6FF), "a wide shimmer over the lows"),
    JamPedal("Echo", JamP.DELAY_ON, Color(0xFF4CD07D), "echoes of each note"),
)

private fun dbText(v: Float): String = when {
    v <= -39.5f -> "Off"
    abs(v) < 0.05f -> "0 dB"
    v > 0 -> "+${"%.1f".format(v).removeSuffix(".0")} dB"
    else -> "−${"%.1f".format(-v).removeSuffix(".0")} dB"
}

private fun signed(v: Float, unit: String): String = when {
    abs(v) < 0.05f -> "0 $unit"
    v > 0 -> "+${"%.1f".format(v).removeSuffix(".0")} $unit"
    else -> "−${"%.1f".format(-v).removeSuffix(".0")} $unit"
}

// (no space: as the rest of the OS writes it, "70%", round 14)
private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

/**
 * The bass and guitar mode's own Control Center: hangs in the top right over whatever plays (a
 * YouTube video goes on beside it), with the modes on number keys, the pedals, the levels, where
 * the sound goes and the speakers' guard. The remote is its own while it is open.
 */
internal object JamPanel {
    private const val TAG = "JamPanel"
    private val main = Handler(Looper.getMainLooper())
    private var window: OverlayWindow? = null

    var page by mutableStateOf(JamPage.Main)
        private set
    /** The main page's height (px) as last drawn: the other pages take it, so the sheet keeps its size. */
    var mainHeight by mutableStateOf(0)
    var row by mutableStateOf(JamRow.Modes)
        private set
    /** The column on the row in focus (the mode's index on the modes' grid). */
    var col by mutableStateOf(0)
        private set
    var line by mutableStateOf(0)
        private set

    /** A warning took the song line's place: the focus on it moves down to the modes. */
    fun songLineGone() {
        if (page == JamPage.Main && row == JamRow.Song) { row = JamRow.Modes; col = Jam.mode.coerceIn(0, Jam.modes.size - 1) }
    }

    val isOpen: Boolean get() = window?.isShowing == true

    /** OK held down on what has the focus. */
    val give = JamPress()

    fun open(context: Context) {
        if (!com.lumera.app.os.NeonOs.box) return
        Jam.init(context)
        val service = NeonOverlayService.current
        if (service == null) {
            Log.w(TAG, "no overlay service to hang the panel from")
            return
        }
        if (isOpen) return
        page = JamPage.Main
        row = if (Jam.live) JamRow.Modes else JamRow.Bottom
        col = if (row == JamRow.Modes) Jam.mode else 2
        line = 0
        val w = OverlayWindow(service, OverlayWindow.FULL, exitMs = 200L, fullScreen = true) { shown -> JamPanelUi(shown) }
        window = w
        if (!w.show()) {
            window = null
            return
        }
        Jam.watching++
        NeonOverlayService.keyFirst = keys
        JamWidgets.panelOpen(true)
        JamSongHud.update()
        snd(OsSounds.Kind.Open)
        Log.i(TAG, "open")
    }

    fun close() {
        val w = window ?: return
        window = null
        give.drop()
        if (NeonOverlayService.keyFirst === keys) NeonOverlayService.keyFirst = null
        Jam.watching = (Jam.watching - 1).coerceAtLeast(0)
        JamWidgets.panelOpen(false)
        snd(OsSounds.Kind.Close)
        w.hide()
        JamSongHud.update()
        Log.i(TAG, "closed")
    }

    /** For the CI's pictures: a page, a line or a mode in focus. */
    fun show(p: JamPage, focus: Int = 0) {
        page = p
        if (p == JamPage.Main) {
            row = JamRow.values().getOrElse(focus) { JamRow.Modes }
            col = if (row == JamRow.Modes) Jam.mode else 0
        } else line = firstFocusable(linesOf(p), focus)
    }

    // ---------------------------------------------------------------- the remote

    private val keys: (KeyEvent) -> Boolean? = { onKey(it) }
    private val held = java.util.Collections.synchronizedSet(HashSet<Int>())
    private val passing = setOf(
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_TV_POWER, KeyEvent.KEYCODE_SETTINGS,
    )

    /** keyFirst: true when the panel took it, null when it isn't the panel's. */
    fun onKey(e: KeyEvent): Boolean? {
        if (!isOpen) return null
        val code = e.keyCode
        if (code == KeyEvent.KEYCODE_HOME) {
            main.post { close() }
            return null
        }
        if (code in passing) return null
        if (e.action == KeyEvent.ACTION_UP) {
            main.post {
                com.lumera.app.os.OsAnswer.key(e, window?.root, "Bass")
                if (code in okKeys || digitOf(code) >= 0) give.release()
            }
            return if (held.remove(code)) true else null
        }
        if (e.action != KeyEvent.ACTION_DOWN) return true
        held.add(code)
        main.post {
            com.lumera.app.os.OsAnswer.key(e, window?.root, "Bass")
            press(code, e.repeatCount)
        }
        return true
    }

    private val okKeys = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)

    private fun digitOf(code: Int): Int = when (code) {
        in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_1
        KeyEvent.KEYCODE_0 -> 9
        in KeyEvent.KEYCODE_NUMPAD_1..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_1
        KeyEvent.KEYCODE_NUMPAD_0 -> 9
        else -> -1
    }

    private fun press(code: Int, repeat: Int) {
        val digit = digitOf(code)
        if (digit >= 0) {
            if (digit in Jam.modes.indices) {
                Jam.pickMode(digit)
                page = JamPage.Main
                row = JamRow.Modes
                col = digit
                if (repeat == 0) { give.press(); snd(OsSounds.Kind.Select) }
            }
            return
        }
        when (code) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (page != JamPage.Main) back() else close()
            KeyEvent.KEYCODE_DPAD_UP -> if (page == JamPage.Main) mainMove(0, -1) else listMove(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (page == JamPage.Main) mainMove(0, 1) else listMove(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (page == JamPage.Main) mainMove(-1, 0, repeat) else listSide(-1, repeat)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (page == JamPage.Main) mainMove(1, 0, repeat) else listSide(1, repeat)
            in okKeys -> if (repeat == 0) {
                val from = page
                give.press()
                if (page == JamPage.Main) mainOk() else listOk()
                if (page != from) give.drop()
            }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> if (page == JamPage.Main) go(JamPage.Amp)
        }
    }

    private fun back() {
        val from = page
        page = JamPage.Main
        row = JamRow.Bottom
        col = if (from == JamPage.Amp) 0 else 1
        snd(OsSounds.Kind.Back)
    }

    private fun go(p: JamPage) {
        page = p
        line = firstFocusable(linesOf(p), 0)
        snd(OsSounds.Kind.Select)
    }

    private fun cols(r: JamRow): Int = when (r) {
        JamRow.Instrument -> 2
        JamRow.Song -> 1
        JamRow.Modes -> Jam.modes.size
        JamRow.Pedals -> pedalsOf(Jam.guitar).size
        JamRow.Level, JamRow.Music -> 1
        JamRow.Bottom -> 3
    }

    private fun gridCols() = if (Jam.guitar) 5 else 4

    private fun mainMove(dx: Int, dy: Int, repeat: Int = 0) {
        val rows = JamRow.values()
        if (dy != 0) {
            // the modes' grid first walks its own rows
            if (row == JamRow.Modes) {
                val n = Jam.modes.size
                val g = gridCols()
                val to = col + dy * g
                if (to in 0 until n) { col = to; tick(); return }
            }
            var next = row.ordinal + dy
            // (the song line isn't there while a warning takes its place)
            if (next in rows.indices && rows[next] == JamRow.Song && Jam.problem != null) next += dy
            if (next !in rows.indices) { edge(); return }
            val from = row
            row = rows[next]
            col = when (row) {
                // (into the modes: the one playing first)
                JamRow.Modes -> Jam.mode.coerceIn(0, Jam.modes.size - 1)
                JamRow.Instrument -> if (Jam.guitar) 1 else 0
                else -> if (from == JamRow.Modes) (col % gridCols()).coerceIn(0, cols(row) - 1) else col.coerceIn(0, cols(row) - 1)
            }
            tick()
            return
        }
        when (row) {
            // the chords' switch: right on, left off
            JamRow.Song -> if ((dx > 0) != JamSong.enabled) { JamSong.setChords(dx > 0); snd(if (dx > 0) OsSounds.Kind.On else OsSounds.Kind.Off) } else edge()
            JamRow.Level -> Jam.setLevel(Jam.levelDb + dx * (if (repeat > 6) 2f else 1f))
            JamRow.Music -> Jam.changeMusic(Jam.music + dx * 0.05f)
            else -> {
                val to = col + dx
                if (to in 0 until cols(row)) { col = to; tick() } else edge()
            }
        }
    }

    private fun tick() = snd(OsSounds.Kind.Move)
    private fun edge() = snd(OsSounds.Kind.Edge)
    private fun snd(k: OsSounds.Kind) = OsSounds.play(k, claim = true)

    private fun mainOk() {
        val ctx = NeonOverlayService.current ?: return
        when (row) {
            JamRow.Instrument -> Jam.pickInstrument(col == 1).also { snd(OsSounds.Kind.Select) }
            JamRow.Song -> { JamSong.setChords(!JamSong.enabled); snd(if (JamSong.enabled) OsSounds.Kind.On else OsSounds.Kind.Off) }
            JamRow.Modes -> { Jam.pickMode(col); snd(OsSounds.Kind.Select) }
            JamRow.Pedals -> pedalsOf(Jam.guitar).getOrNull(col)?.let { p ->
                Jam.tweak(p.on, if (Jam.on(p.on)) 0f else 1f)
                snd(if (Jam.on(p.on)) OsSounds.Kind.On else OsSounds.Kind.Off)
            }
            JamRow.Level, JamRow.Music -> {}
            JamRow.Bottom -> when (col) {
                0 -> go(JamPage.Amp)
                1 -> go(JamPage.Output)
                else -> if (Jam.live || Jam.waking) { Jam.stop("panel"); snd(OsSounds.Kind.Back) } else {
                    Jam.start(ctx, "panel")
                    snd(if (Jam.live || Jam.waking) OsSounds.Kind.Select else OsSounds.Kind.Edge)
                }
            }
        }
    }

    private fun firstFocusable(lines: List<JLine>, from: Int): Int {
        for (i in from until lines.size) if (lines[i].focusable) return i
        return lines.indexOfFirst { it.focusable }.coerceAtLeast(0)
    }

    private fun listMove(d: Int) {
        val lines = linesOf(page)
        var i = line + d
        while (i in lines.indices && !lines[i].focusable) i += d
        if (i in lines.indices) { line = i; tick() } else edge()
    }

    private fun listSide(d: Int, repeat: Int) {
        val l = linesOf(page).getOrNull(line) as? JLine.Slider ?: return
        val k = if (repeat > 8) 4 else if (repeat > 3) 2 else 1
        l.set((l.value() + d * l.step * k).coerceIn(l.min, l.max))
    }

    private fun listOk() {
        when (val l = linesOf(page).getOrNull(line)) {
            is JLine.Pick -> { l.pick(); snd(OsSounds.Kind.Select) }
            is JLine.Action -> {
                l.act()
                snd(OsSounds.Kind.Select)
                // (Reset takes its own line away: the focus on the one now last, never on nothing)
                val lines = linesOf(page)
                if (lines.getOrNull(line)?.focusable != true) line = lines.indexOfLast { it.focusable }.coerceAtLeast(0)
            }
            else -> {}
        }
    }

    // ---------------------------------------------------------------- the list pages' lines

    fun linesOf(p: JamPage): List<JLine> = when (p) {
        JamPage.Main -> emptyList()
        JamPage.Amp -> ampLines()
        JamPage.Output -> outputLines()
    }

    private fun knob(key: String, label: String, i: Int, min: Float, max: Float, step: Float, text: (Float) -> String, center: Float? = null) =
        JLine.Slider(key, label, { Jam.param(i) }, min, max, step, text, { Jam.tweak(i, it) }, center)

    private fun ampLines(): List<JLine> {
        val g = Jam.guitar
        val out = ArrayList<JLine>()
        out += JLine.Head("h-amp", if (g) "Amp" else "Amp & speaker")
        out += knob("gain", if (g) "Gain" else "Drive", JamP.AMP_GAIN, 0f, 1f, 0.05f, ::pct)
        out += knob("bass", "Bass", JamP.AMP_BASS, -12f, 12f, 0.5f, { signed(it, "dB") }, 0f)
        out += knob("mid", "Mid", JamP.AMP_MID, -12f, 12f, 0.5f, { signed(it, "dB") }, 0f)
        out += knob("treble", "Treble", JamP.AMP_TREBLE, -12f, 12f, 0.5f, { signed(it, "dB") }, 0f)
        if (g) out += knob("presence", "Presence", JamP.AMP_PRESENCE, -12f, 12f, 0.5f, { signed(it, "dB") }, 0f)
        else out += knob("cab", "Speaker brightness", JamP.CAB_TONE, 1500f, 12000f, 250f, { "%.1f kHz".format(it / 1000f) })
        out += JLine.Head("h-fx", "Pedals")
        if (Jam.on(JamP.COMP_ON)) out += knob("comp", "Compressor", JamP.COMP_AMT, 0f, 1f, 0.05f, ::pct)
        if (Jam.on(JamP.OCT_ON) && !g) out += knob("oct", "Octave below", JamP.OCT_SUB, 0f, 1f, 0.05f, ::pct)
        if (Jam.on(JamP.DRIVE_ON) && g) out += knob("drive", "Drive", JamP.DRIVE_AMT, 0f, 1f, 0.05f, ::pct)
        if (Jam.on(JamP.CHORUS_ON)) out += knob("chorus", "Chorus", JamP.CHORUS_MIX, 0f, 1f, 0.05f, ::pct)
        if (Jam.on(JamP.DELAY_ON)) {
            out += knob("dtime", "Echo time", JamP.DELAY_MS, 60f, 1200f, 10f, { "${it.roundToInt()} ms" })
            out += knob("dmix", "Echo", JamP.DELAY_MIX, 0f, 0.8f, 0.02f, ::pct)
        }
        if (Jam.on(JamP.REVERB_ON)) out += knob("rmix", "Reverb", JamP.REVERB_MIX, 0f, 0.8f, 0.02f, ::pct)
        if (out.last() is JLine.Head) out.removeAt(out.size - 1)
        val name = Jam.current?.name ?: ""
        if (Jam.changed) out += JLine.Action("reset", "Reset $name", "Back to how $name comes") { Jam.resetMode() }
        return out
    }

    private fun outputLines(): List<JLine> {
        val ctx = NeonOverlayService.current
        val out = ArrayList<JLine>()
        // what keeps the speakers safe first, where it is seen without scrolling
        out += JLine.Head("h-safe", "Speaker safety")
        out += JLine.Slider("ceiling", "Never louder than", { Jam.ceilingDb }, -24f, -1f, 1f, { dbText(it) }, { Jam.setCeiling(it) })
        // what it plays on, under it (the lows it may have, and headphones' own lower cap), the one
        // in use in sight without scrolling
        out += JLine.Head("h-spk", "What you listen on")
        val spk = listOf("Headphones" to "Down to 20 Hz · held lower, for your ears", "TV or small speakers" to "Nothing under 55 Hz", "Hi-fi or a bass amp" to "All of it · a five-string's low B (31 Hz) too")
        spk.forEachIndexed { i, (label, detail) -> out += JLine.Pick("spk-$i", label, detail, { Jam.speakers == i }) { Jam.changeSpeakers(i) } }
        out += JLine.Head("h-out", "Play through")
        val kinds = ctx?.let { JamDevices.outputs(it) } ?: listOf(OutKind.Tv)
        val now = Jam.route?.outKind ?: Jam.outPick ?: OutKind.Card
        for (k in kinds) {
            val detail = when (k) {
                OutKind.Card -> Jam.route?.takeIf { it.outKind == OutKind.Card }?.outName ?: "Least delay"
                // (as Play in sync measured it, where it has)
                OutKind.Tv -> com.lumera.app.dojo.DojoProgress.syncMs(OutKind.Tv.name)?.let { "Adds $it ms, measured · the TV’s Game mode cuts it" } ?: "Adds the TV’s own delay · Bass Dojo measures it"
                OutKind.Bluetooth -> "Too slow to play along"
                OutKind.Analog -> "The box’s 3.5 mm jack"
                OutKind.Optical -> "The box’s optical out"
                OutKind.Other -> "What the box itself picks"
            }
            out += JLine.Pick("out-${k.name}", k.label, detail, { now == k }, warn = k.tooSlow) { ctx?.let { Jam.pickOutput(it, k) } }
        }
        // a card with two inputs (a Scarlett 2i2): which one this instrument is plugged into
        if (Jam.inputs >= 2) {
            val name = if (Jam.guitar) "Guitar" else "Bass"
            out += JLine.Head("h-in", "$name plugged into")
            val auto = if (Jam.guitar) 2 else 1
            listOf(1 to "Input 1", 2 to "Input 2", 0 to "Both inputs").forEach { (i, label) ->
                val detail = when (i) {
                    auto -> "Where the ${name.lowercase()} goes by itself"
                    0 -> "One instrument on either"
                    else -> null
                }
                out += JLine.Pick("in-$i", label, detail, { Jam.inputNow() == i }) { Jam.pickInput(if (i == auto) -1 else i) }
            }
        }
        out += JLine.Head("h-lvl", "Input level")
        out += JLine.Action("autolevel", if (Jam.leveling) "Listening… play your loudest" else "Set it for me", if (Jam.leveling) "5 seconds" else if (!Jam.live) "Press Play first: it listens to the bass" else "Play for 5 seconds: the input finds its level") { Jam.autoLevel() }
        out += JLine.Slider("ingain", "Input", { Jam.inGainDb }, -12f, 24f, 1f, { signed(it.roundToInt().toFloat(), "dB") }, { Jam.setInGain(it) }, 0f)
        out += JLine.Head("h-auto", "When a sound card is plugged in")
        out += JLine.Pick("auto-1", "Play at once", null, { Jam.auto }) { Jam.pickAuto(true) }
        out += JLine.Pick("auto-0", "Wait for me", "Press play here or in Control Center", { !Jam.auto }) { Jam.pickAuto(false) }
        return out
    }
}

// ==================================================================== the drawing

private fun style(size: TextUnit, color: Color, numbers: Boolean = false, align: TextAlign = TextAlign.Start, shade: Boolean = true) =
    TextStyle(
        color = color,
        fontSize = size,
        fontFamily = if (numbers) Numbers else Body,
        textAlign = align,
        shadow = if (shade) Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 1f), 6f) else null
    )

@Composable
private fun Words(text: String, size: TextUnit, color: Color = Color.White, modifier: Modifier = Modifier, numbers: Boolean = false, align: TextAlign = TextAlign.Start, shade: Boolean = true) {
    BasicText(text, modifier, style = style(size, color, numbers, align, shade), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun JamPanelUi(shown: Boolean) {
    val enter by animateFloatAsState(
        if (shown) 1f else 0f,
        if (shown) spring(dampingRatio = 1f, stiffness = 620f) else tween(160, easing = FastOutSlowInEasing),
        label = "JamIn"
    )
    Box(Modifier.fillMaxSize()) {
        val told = remember(shown) { arrayOfNulls<JamPage>(1) }
        // the right side dims a little, so the panel reads over a bright video; the video stays
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = enter }.drawBehind {
                val pg = JamPanel.page
                if (shown && told[0] != pg && enter > 0.98f) {
                    told[0] = pg
                    Log.i("JamPanel", "drawn $pg")
                }
                drawRect(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.45f to Color.Transparent,
                        0.7f to Color.Black.copy(alpha = 0.38f),
                        1f to Color.Black.copy(alpha = 0.62f)
                    )
                )
            }
        )
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 26.dp, end = 55.dp)
                .graphicsLayer {
                    alpha = enter.coerceIn(0f, 1f)
                    val s = 0.9f + 0.1f * enter
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(1f, 0f)
                }
        ) {
            Box {
            AnimatedContent(
                targetState = JamPanel.page,
                modifier = Modifier
                    .drawBehind { drawOutline(Sheet.createOutline(size, layoutDirection, this), Smoke) }
                    .btPanel(Sheet, sheet = true, tone = 0.66f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                transitionSpec = {
                    val deeper = targetState != JamPage.Main
                    (fadeIn(tween(150, delayMillis = 40)) + scaleIn(tween(200, easing = LinearOutSlowInEasing), initialScale = if (deeper) 0.96f else 1.03f)) togetherWith
                        fadeOut(tween(80)) using SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 1f, stiffness = 520f) }
                },
                label = "JamPage"
            ) { p ->
                when (p) {
                    JamPage.Main -> MainPage()
                    else -> ListPage(p)
                }
            }
            // the sheet hangs on a bass string: its left edge is one, and swings as they play
            // (it winds up while the card opens, and a picked mode plucks it)
            val live = Jam.live
            val wind = remember { Animatable(1f) }
            LaunchedEffect(Jam.waking) {
                if (Jam.waking) { wind.snapTo(0f); wind.animateTo(0.92f, tween(1_400, easing = LinearOutSlowInEasing)) }
                else wind.animateTo(1f, tween(120))
            }
            Box(Modifier.matchParentSize().padding(vertical = 26.dp)) {
                LiveString(
                    if (Jam.problem == JamProblem.Feedback) WarnAmber else accentOf(Jam.guitar), vertical = true, reach = 7.dp,
                    modifier = Modifier.offset(x = (-12).dp).width(24.dp).fillMaxHeight(),
                    wound = wind.value, rest = if (live) 0.8f else 0.35f,
                    plucked = Triple(Jam.mode, Jam.guitar, live), held = Jam.problem == JamProblem.Feedback
                )
            }
            }
        }
    }
}

// ---------------------------------------------------------------- the main page

@Composable
private fun MainPage() {
    val guitar = Jam.guitar
    val accent = accentOf(guitar)
    Column(Modifier.width(W.dp).onSizeChanged { JamPanel.mainHeight = it.height }) {
        Header(accent)
        // (the spacing a little tighter for the larger words: the sheet keeps its margin at the foot)
        // (tighter again: the sheet's foot sat under the TV's title-safe line, round 14)
        Spacer(Modifier.height(8.dp))
        Meter(accent)
        Spacer(Modifier.height(8.dp))
        ModeGrid(accent)
        val focusMode = if (JamPanel.row == JamRow.Modes) Jam.modes.getOrNull(JamPanel.col) else Jam.current
        // (a warning takes the song line's place at the same height: nothing under it moves)
        Spacer(Modifier.height(6.dp))
        // (the line says what has focus: a mode, or a pedal with what OK does to it)
        val focusPedal = if (JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Pedals) pedalsOf(Jam.guitar).getOrNull(JamPanel.col) else null
        val songFocus = JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Song
        val words = when {
            songFocus -> if (JamSong.enabled) "Song chords on · the music's chord and key · OK turns them off" else "Song chords off · OK turns them on"
            else -> focusPedal?.let { p -> val on = Jam.on(p.on); "${p.name} · ${if (on) "on" else "off"} · ${p.what} · OK turns it ${if (on) "off" else "on"}" } ?: focusMode?.what ?: ""
        }
        Words(words, 12.sp, Soft, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
        Spacer(Modifier.height(6.dp))
        Pedals()
        Spacer(Modifier.height(10.dp))
        LevelLine("Level", dbText(Jam.levelDb), ((Jam.levelDb + 40f) / 46f).coerceIn(0f, 1f), JamPanel.row == JamRow.Level, accent, mark = 40f / 46f)
        Spacer(Modifier.height(6.dp))
        LevelLine("YouTube music", pct(Jam.music), Jam.music, JamPanel.row == JamRow.Music,
            // (not white: white is focus alone, critic round 61)
            Color(0xFF9DB4DA))
        Spacer(Modifier.height(8.dp))
        Bottom()
    }
}

@Composable
private fun Header(accent: Color) {
    val live = Jam.live
    Row(verticalAlignment = Alignment.CenterVertically) {
        // the mark in its disc, a ring round it breathing with what is played
        val level = ((Jam.meters.outRmsDb + 48f) / 40f).coerceIn(0f, 1f)
        val ring by animateFloatAsState(if (live) level else 0f, spring(stiffness = 900f), label = "JamRing")
        Box(
            Modifier.size(46.dp).drawBehind {
                val rim = if (Jam.problem == JamProblem.Feedback) WarnAmber else accent
                drawCircle(rim.copy(alpha = 0.16f))
                if (live) {
                    drawCircle(rim.copy(alpha = 0.25f + 0.55f * ring), style = Stroke(width = (1.5f + 2.5f * ring) * density))
                }
            },
            contentAlignment = Alignment.Center
        ) {
            BassMark(accent, Modifier.size(34.dp), guitar = Jam.guitar)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Words(if (Jam.guitar) "Guitar" else "Bass", 19.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val p = Jam.problem
                val dot = when {
                    p != null -> WarnAmber
                    live -> LiveGreen
                    Jam.waking -> WarnAmber
                    else -> Faint
                }
                Box(Modifier.size(7.dp).drawBehind { drawCircle(dot) })
                Spacer(Modifier.width(6.dp))
                val status = when {
                    p != null && !live -> p.title
                    // (the guard at work said here too: a plain "Live" stood over the warning, round 16)
                    live && p == JamProblem.Feedback -> listOfNotNull("Turned down", Jam.current?.name).joinToString(" · ")
                    live -> listOfNotNull("Live", Jam.current?.name, Jam.latencyMs?.let { "${it.roundToInt()} ms" }).joinToString(" · ")
                    Jam.waking -> "Starting · ${Jam.current?.name ?: ""}"
                    else -> "Ready · ${Jam.current?.name ?: ""}"
                }
                Words(status, 13.sp, if (p != null && !live) WarnAmber else Soft)
            }
        }
        // bass or guitar
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Bass", "Guitar").forEachIndexed { i, label ->
                val focused = JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Instrument && JamPanel.col == i
                val chosen = (i == 1) == Jam.guitar
                Box(Modifier.gives(JamPanel.give, focused)) { Chip(label, focused, chosen, accentOf(i == 1)) }
            }
        }
    }
}

/** A warning in the tuner's place (the panel keeps its height): what happened and what to do. */
@Composable
private fun ProblemBox(p: JamProblem) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).drawBehind {
            drawRoundRect(WarnAmber.copy(alpha = 0.14f), cornerRadius = CornerRadius(14.dp.toPx()))
            drawRoundRect(WarnAmber.copy(alpha = 0.35f), cornerRadius = CornerRadius(14.dp.toPx()), style = Stroke(1.dp.toPx()))
        }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // a warning sign: an amber triangle with its mark
        Box(Modifier.size(18.dp).drawBehind {
            val w = size.width
            val tri = androidx.compose.ui.graphics.Path().apply {
                moveTo(w / 2f, 1.dp.toPx()); lineTo(w - 0.5.dp.toPx(), size.height - 1.5.dp.toPx()); lineTo(0.5.dp.toPx(), size.height - 1.5.dp.toPx()); close()
            }
            drawPath(tri, WarnAmber)
            drawLine(Ink, Offset(w / 2f, size.height * 0.36f), Offset(w / 2f, size.height * 0.64f), 2.dp.toPx(), StrokeCap.Round)
            drawCircle(Ink, 1.2.dp.toPx(), Offset(w / 2f, size.height * 0.78f))
        })
        Spacer(Modifier.width(9.dp))
        Column {
            Words(p.title, 12.sp, WarnAmber)
            Words(p.detail, 10.5.sp, Soft)
        }
    }
}

@Composable
private fun Chip(label: String, focused: Boolean, chosen: Boolean, accent: Color) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamChip")
    Box(
        Modifier
            .graphicsLayer { val s = 1f + 0.06f * lit; scaleX = s; scaleY = s }
            .ccPane(RoundedCornerShape(50), { lit })
            .drawBehind { if (chosen && lit < 0.5f) drawRoundRect(accent.copy(alpha = 0.85f * (1f - lit)), cornerRadius = CornerRadius(size.height / 2f)) }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Words(label, 11.5.sp, if (lit > 0.5f || chosen) Ink else Color.White, shade = false)
    }
}

/**
 * What comes out: a bar to the ceiling (the end of the bar is the loudest any sample may be), the
 * peak held a moment, a lamp when the limiter holds it down, and the tuner's note when one rings.
 */
@Composable
private fun Meter(accent: Color) {
    val m = Jam.meters
    val ceil = Jam.ceilingNow
    // (the bar spans 48 dB under the ceiling)
    fun place(db: Float) = ((db - (ceil - 48f)) / 48f).coerceIn(0f, 1f)
    // the bar: the sound's body (rms); the peak, held a moment, a bright mark over it
    val level by animateFloatAsState(if (Jam.live) place(m.outRmsDb) else 0f, spring(stiffness = 1400f), label = "JamLevel")
    val peak = if (Jam.live) place(m.outPeakDb) else 0f
    val hold = remember { floatArrayOf(0f, 0f) }
    val limiting = m.limitDb < -0.5f
    // (the guard at work: by how much it holds the sound down, or, while its warning shows, on)
    val guarding = m.duckDb > 0.5f || Jam.problem == JamProblem.Feedback
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // (larger and brighter: a tiny grey "Out" was lost, round 14)
            Words("Out", 12.5.sp, Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.weight(1f).height(10.dp).drawBehind {
                    val r = CornerRadius(size.height / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.1f), cornerRadius = r)
                    // the last 3 dB under the ceiling, the track's own end in amber: loud, the guard
                    // near (flat where it starts, rounded with the track where it ends)
                    val hot = place(ceil - 3f)
                    clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, r)) }) {
                        // (quiet at rest: a faint amber glow into the end, no block (a tan stub read as
                        // dirt, round 9); only the guard's own amber is loud)
                        // (nor a block while it guards: the hatch below runs all the way to the ceiling)
                        if (!guarding) {
                            val from = size.width * minOf(hot, 0.92f)
                            drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to WarnAmber.copy(alpha = 0.25f), startX = from, endX = size.width), Offset(from, 0f), Size(size.width - from, size.height))
                        }
                    }
                    val w = size.width * level
                    // (while the feedback guard holds the sound down the bar says so, as the warning
                    // does: amber, and what it cut drawn after it, hatched)
                    if (guarding) {
                        if (w > 0f) drawRoundRect(WarnAmber.copy(alpha = 0.85f), size = Size(w, size.height), cornerRadius = r)
                        // (one stretch from the sound to the ceiling, shrinking as the guard lets go: a
                        // hatch, a gap and a block at the end were three things to decode, round 16)
                        val to = size.width
                        clipPath(Path().apply { addRect(androidx.compose.ui.geometry.Rect(w, 0f, to, size.height)) }) {
                            drawRect(WarnAmber.copy(alpha = 0.18f), Offset(w, 0f), Size(to - w, size.height))
                            var hx = w - size.height
                            while (hx < to) {
                                drawLine(WarnAmber.copy(alpha = 0.7f), Offset(hx, size.height), Offset(hx + size.height, 0f), 1.5.dp.toPx())
                                hx += 5.dp.toPx()
                            }
                        }
                    } else if (w > 0f) drawRoundRect(
                        Brush.horizontalGradient(0f to accent.copy(alpha = 0.75f), 0.82f to accent, 1f to Color.White, endX = size.width),
                        size = Size(w, size.height), cornerRadius = r
                    )
                    // (no scale under it: unlabelled ticks said nothing; the amber end and the
                    // ceiling's bar are the marks that matter)
                    // the ceiling: the track's end, marked (nothing ever goes past it)
                    // (a crisp amber tick, standing proud of the track)
                    drawRect(WarnAmber, Offset(size.width - 1.5.dp.toPx(), -4.dp.toPx()), Size(1.5.dp.toPx(), size.height + 8.dp.toPx()))
                    // the peak, held for a second: a bead, never mistaken for the ceiling's bar
                    val now = System.nanoTime() / 1e9f
                    if (peak >= hold[0] || now - hold[1] > 1.2f) { hold[0] = peak; hold[1] = now }
                    val x = (size.width * hold[0]).coerceAtMost(size.width - 6.dp.toPx())
                    if (hold[0] > 0.02f && !guarding) drawLine(if (hold[0] >= hot) WarnAmber else Color.White.copy(alpha = 0.85f), Offset(x, -1.dp.toPx()), Offset(x, size.height + 1.dp.toPx()), 2.dp.toPx())
                }
            )
            Spacer(Modifier.width(8.dp))
            // the limiter's lamp: amber while it holds the sound under the ceiling
            val lamp by animateFloatAsState(if (limiting || guarding) 1f else 0f, tween(if (limiting || guarding) 40 else 400), label = "JamLamp")
            // (it says what holds the sound down while it does: the feedback guard, by how much, or
            // the limiter at the ceiling; at rest, the ceiling)
            val say = when {
                guarding -> if (m.duckDb > 0.5f) "Guard −${m.duckDb.roundToInt()} dB" else "Guard on"
                limiting -> "Limiting"
                else -> "Max ${dbText(ceil)}"
            }
            Box(
                Modifier.width(84.dp).drawBehind {
                    drawRoundRect(lerpColor(Color.White.copy(alpha = 0.12f), WarnAmber, lamp), cornerRadius = CornerRadius(size.height / 2f))
                }.padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Words(say, 10.sp, if (lamp > 0.5f) Ink else Soft, shade = false)
            }
        }
        Spacer(Modifier.height(6.dp))
        val p = Jam.problem
        if (p != null) {
            LaunchedEffect(p) { JamPanel.songLineGone() }
            ProblemBox(p)
        } else SongLine(accent, JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Song)
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

/**
 * The line under the meter: the song's chord while music plays and the chords are on (the
 * music app's chord view), the tuner otherwise; at its end the chords' switch. A white plate in
 * focus, as every line here; OK (or right and left) turns the chords on and off.
 */
@Composable
private fun SongLine(accent: Color, focused: Boolean) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamSongLine")
    val plate = lit > 0.5f
    val chord = if (JamSong.enabled) JamSong.chord else null
    // (says once it is drawn in a new state: the CI shoots it then)
    val told = remember(focused, JamSong.enabled) { booleanArrayOf(false) }
    val sw by animateFloatAsState(if (JamSong.enabled) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 600f), label = "JamChordSwitch")
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .gives(JamPanel.give, focused)
            .ccPane(RoundedCornerShape(14.dp), { lit })
            .drawBehind {
                // (the plate and the switch both settled)
                if (!told[0] && (lit - (if (focused) 1f else 0f)).let { it * it } < 0.01f && (sw - (if (JamSong.enabled) 1f else 0f)).let { it * it } < 0.0004f) {
                    told[0] = true
                    android.util.Log.i("JamPanel", "drawn song ${if (focused) "focused" else "rest"} chords ${if (JamSong.enabled) "on" else "off"}")
                }
            }
            .padding(start = 12.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            // (a song line only: with the chords off or no music it says so; the tuner has its
            // place on the Amp page, a row that turned into a tuner read as another control)
            if (chord != null) SongNow(chord, accent, plate) else SongIdle(plate)
        }
        Spacer(Modifier.width(8.dp))
        // (its position read here, in the composition: a draw-only change inside the glass pane
        // did not reach the screen, runs 406 and 411 showed the switch on with the chords off)
        ChordSwitch(sw, plate, accent)
    }
}

/**
 * The chord now, its name large with the key under it, then its notes (root filled, each named,
 * what it is in the chord under it; the one played lights). The corner card has the neck.
 */
@Composable
private fun SongNow(chord: SongChord, accent: Color, plate: Boolean) {
    val ink = if (plate) Ink else Color.White
    Row(verticalAlignment = Alignment.CenterVertically) {
        // (the chord the line's hero, larger than the panel's title words; its key beside it in two
        // short lines: under it, the 44 dp line had no room and cut the key off, run 445)
        Row(Modifier.width(136.dp), verticalAlignment = Alignment.CenterVertically) {
            // (a fixed slot, room for "B♭maj7": the key stays put as the chords change, rounds 10, 11)
            // (a slot as wide as a triad's name; a longer name widens it, round 12)
            Box(Modifier.widthIn(min = 46.dp)) { ChordName(chord, when { chord.name.length > 4 -> 17.sp; chord.name.length > 3 -> 20.sp; else -> 28.sp }, accent, ink = ink, glow = !plate, tight = true) }
            Spacer(Modifier.width(4.dp))
            // (one line, as the corner card and Today say it)
            // (and under it the chord to come, once the song goes round in the same few, round 16)
            Column {
                JamSong.key?.let { k -> Words("Key ${k.name}", 11.sp, ink.copy(alpha = 0.8f), shade = !plate) }
                JamSong.next?.let { n ->
                    Row {
                        Words("then ", 12.sp, ink.copy(alpha = 0.6f), shade = !plate)
                        Words(n.name, 12.sp, ink.copy(alpha = 0.92f), shade = !plate)
                    }
                }
            }
        }
        ChordTones(chord, accent, ink)
        Spacer(Modifier.weight(1f))
    }
}

/** The song line with no chord to show: the chords off, or no music playing. */
@Composable
private fun SongIdle(plate: Boolean) {
    val ink = if (plate) Ink else Color.White
    Row(verticalAlignment = Alignment.CenterVertically) {
        Words("Song chords", 12.sp, ink.copy(alpha = 0.85f), shade = !plate)
        Spacer(Modifier.width(8.dp))
        Words(
            when {
                // (the help line under the rows says what OK does: said once)
                !JamSong.enabled -> "Off"
                Jam.live -> "Waiting for music"
                else -> "Shown while you play"
            },
            11.sp, ink.copy(alpha = 0.6f), shade = !plate
        )
    }
}

/** The chords' switch: a small pill that slides on, in the instrument's colour. */
@Composable
private fun ChordSwitch(k: Float, plate: Boolean, accent: Color) {
    val ink = if (plate) Ink else Color.White
    Row(verticalAlignment = Alignment.CenterVertically) {
        // (named only while on: off, the row itself says "Song chords · Off", round 10)
        if (JamSong.enabled) {
            Words("Chords", 10.sp, ink.copy(alpha = if (plate) 0.8f else 0.5f), shade = !plate)
            Spacer(Modifier.width(6.dp))
        }
        Box(
            Modifier.size(30.dp, 17.dp).drawBehind {
                val r = CornerRadius(size.height / 2f)
                // (on the white plate the off track is a darker grey, so the knob reads on it)
                drawRoundRect(lerpColor(ink.copy(alpha = if (plate) 0.34f else 0.2f), accent, k), cornerRadius = r)
                val d = size.height - 4.dp.toPx()
                val x = 2.dp.toPx() + (size.width - 4.dp.toPx() - d) * k
                val at = Offset(x + d / 2f, size.height / 2f)
                drawCircle(Color.Black.copy(alpha = if (plate) 0.28f else 0.18f), d / 2f + 0.8.dp.toPx(), at + Offset(0f, 0.6.dp.toPx()))
                drawCircle(Color.White, d / 2f, at)
            }
        )
    }
}

/** The note ringing now, with a needle for how far it is from the note (green within 5 cents). */
@Composable
private fun TunerLine(accent: Color, plate: Boolean = false) {
    val n = Jam.note
    val ink = if (plate) Ink else Color.White
    Row(verticalAlignment = Alignment.CenterVertically) {
        Words("Tuner", 13.sp, ink, shade = !plate)
        Spacer(Modifier.width(10.dp))
        if (n == null) {
            Words(if (Jam.live) "Play an open string" else "—", 11.sp, ink.copy(alpha = 0.7f), shade = !plate)
            return@Row
        }
        Words("${n.name}${n.octave}", 15.sp, ink, shade = !plate)
        Spacer(Modifier.width(10.dp))
        val inTune = abs(n.cents) <= 5f
        // (on the white plate a deep green and amber: the light ones vanish on white)
        val c = if (inTune) (if (plate) Color(0xFF0A7A43) else LiveGreen) else (if (plate) Color(0xFF9A5A00) else WarnAmber)
        val needle by animateFloatAsState((n.cents / 50f).coerceIn(-1f, 1f), spring(stiffness = 500f), label = "JamNeedle")
        Box(
            Modifier.weight(1f).height(14.dp).drawBehind {
                val mid = size.width / 2f
                for (i in -5..5) {
                    val x = mid + i * size.width / 10.5f
                    val tall = if (i == 0) size.height else size.height * 0.45f
                    drawRect(ink.copy(alpha = if (i == 0) 0.7f else 0.25f), Offset(x - 0.5.dp.toPx(), (size.height - tall) / 2f), Size(1.dp.toPx(), tall))
                }
                val x = mid + needle * size.width / 2.1f
                drawRoundRect(c, Offset(x - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height), CornerRadius(1.5.dp.toPx()))
            }
        )
        Spacer(Modifier.width(8.dp))
        Words(if (inTune) "In tune" else "${if (n.cents > 0) "+" else "−"}${abs(n.cents).roundToInt()} ¢", 11.sp, c, numbers = false, shade = !plate)
    }
}

/** The modes, numbered as the keys that pick them. */
@Composable
private fun ModeGrid(accent: Color) {
    val modes = Jam.modes
    val cols = if (Jam.guitar) 5 else 4
    val gap = 6
    val w = (W - gap * (cols - 1)).toFloat() / cols
    Column(verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        modes.chunked(cols).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                line.forEach { m ->
                    val focused = JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Modes && JamPanel.col == m.index
                    ModeTile(m, Jam.mode == m.index, focused, accent, w)
                }
            }
        }
    }
}

@Composable
private fun ModeTile(m: JamMode, chosen: Boolean, focused: Boolean, accent: Color, w: Float) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamTile")
    val on by animateFloatAsState(if (chosen) 1f else 0f, tween(220), label = "JamTileOn")
    val shape = RoundedCornerShape(14.dp)
    // (says once the chosen mode in focus has turned into the plate: the CI shoots it then)
    val told = remember(focused, chosen) { booleanArrayOf(!(focused && chosen)) }
    Box(
        Modifier
            .size(w.dp, 44.dp)
            .gives(JamPanel.give, focused)
            .graphicsLayer { val s = 1f + 0.07f * lit; scaleX = s; scaleY = s }
            .ccPane(shape, { lit })
            .drawBehind {
                if (!told[0] && lit > 0.98f && on > 0.98f) { told[0] = true; Log.i("JamPanel", "drawn mode ${m.name}") }
                // (the mode playing: a tint, a rim and its dot, never a solid fill; the white plate
                // is focus alone, as everywhere in the OS, round 14)
                if (on > 0f && lit < 1f) {
                    val o = shape.createOutline(size, layoutDirection, this)
                    drawOutline(o, accent.copy(alpha = 0.22f * on * (1f - lit)))
                    drawOutline(o, accent.copy(alpha = on * (1f - lit)), style = Stroke(2.dp.toPx()))
                }
            }
    ) {
        val key = if (m.index == 9) "0" else "${m.index + 1}"
        val dark = lit > 0.5f
        // its number key, as a keycap: the remote's digits pick the sound from anywhere
        Box(
            // (five to a row for the guitar: the bare digit, its cap's rim ran into the names, round 16)
            Modifier.align(Alignment.TopStart).padding(start = 5.dp, top = 4.dp).size(if (Jam.guitar) 13.dp else 15.dp).drawBehind {
                if (!Jam.guitar) drawRoundRect(if (dark) Ink.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.3f), cornerRadius = CornerRadius(4.dp.toPx()), style = Stroke(1.dp.toPx()))
            },
            contentAlignment = Alignment.Center
        ) {
            Words(key, 9.sp, if (dark) Ink.copy(alpha = 0.7f) else Soft, numbers = true, shade = false)
        }
        // (the mode playing keeps a mark when focus turns it white: its colour's dot at the top right)
        // (its dot at rest too: one mark for "playing", with focus or without)
        if (on > 0f) Box(Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 7.dp).size(7.dp).drawBehind { drawCircle(accent.copy(alpha = on)) })
        // (five to a row for the guitar: a little smaller, so "Acoustic" keeps air at its sides)
        Words(m.name, if (Jam.guitar) 11.5.sp else 12.5.sp, if (dark) Ink else Color.White, Modifier.align(Alignment.Center).padding(top = 14.dp, start = 6.dp, end = 6.dp), align = TextAlign.Center, shade = !dark)
    }
}

/** The pedals' switches: lit in their own colour when on. */
@Composable
private fun Pedals() {
    val pedals = pedalsOf(Jam.guitar)
    // (in a little: the first one's ring nearly met the string swinging on the sheet's edge, round 17)
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        pedals.forEachIndexed { i, p ->
            val focused = JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Pedals && JamPanel.col == i
            val on = Jam.on(p.on)
            val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamPedal")
            val glow by animateFloatAsState(if (on) 1f else 0f, tween(200), label = "JamPedalOn")
            // (says once it has turned into the plate: the CI shoots it then)
            val told = remember(focused) { booleanArrayOf(!focused) }
            // (read here, in the composition: a draw-only read inside the glass pane did not reach
            // the screen, run 467 showed the focused pedal without its white disc)
            val litNow = lit
            val glowNow = glow
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(40.dp)
                        .gives(JamPanel.give, focused)
                        .graphicsLayer { val s = 1f + 0.08f * litNow; scaleX = s; scaleY = s }
                        .ccPane(CircleShape, { litNow })
                        .drawBehind {
                            // (focus drawn here too, a white disc with a ring in the pedal's colour: the
                            // glass pane's own plate on a small circle hardly showed, run 445)
                            if (litNow > 0f) {
                                drawCircle(Color.White.copy(alpha = litNow), size.minDimension / 2f)
                                drawCircle(p.color.copy(alpha = litNow), size.minDimension / 2f + 2.5.dp.toPx(), style = Stroke(2.5.dp.toPx()))
                            }
                            if (glowNow > 0f) {
                                drawCircle(p.color.copy(alpha = 0.22f * glowNow * (1f - litNow)))
                                drawCircle(p.color.copy(alpha = glowNow * (1f - 0.6f * litNow)), radius = size.minDimension / 2f - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                            }
                            // what it does, drawn; its lamp over it at the rim, lit when on
                            pedalGlyph(p.name, if (litNow > 0.5f) Ink else if (on) p.color else Color.White.copy(alpha = 0.42f))
                            if (!told[0] && litNow > 0.98f) { told[0] = true; Log.i("JamPanel", "drawn pedal ${p.name}") }
                            drawCircle(if (on) p.color else Color.White.copy(alpha = 0.2f), radius = 2.dp.toPx(), center = Offset(size.width / 2f, 6.5.dp.toPx()))
                        }
                )
                // (clear of the focus ring: it touched the name, round 9)
                Spacer(Modifier.height(8.dp))
                Words(p.name, 11.5.sp, if (focused) Color.White else Soft)
            }
        }
    }
}

/**
 * A pedal's mark, on an 18 dp grid round the switch's middle: a gate's burst between silences,
 * a squeeze, a clipped wave, two waves apart, echoes fading, a room's rings, a note with its
 * octave under it, an amp's knob, a speaker's cone.
 */
private fun DrawScope.pedalGlyph(name: String, c: Color) {
    val u = 1.dp.toPx()
    val o = Offset(size.width / 2f, size.height / 2f + 1.5f * u)
    fun at(x: Float, y: Float) = Offset(o.x + x * u, o.y + y * u)
    val w = 1.6f * u
    fun wave(x0: Float, x1: Float, amp: Float, cycles: Float, col: Color, dy: Float = 0f, clip: Float = 99f) {
        val path = Path()
        val n = 28
        for (i in 0..n) {
            val x = x0 + (x1 - x0) * i / n
            val y = (amp * kotlin.math.sin(2.0 * Math.PI * cycles * i / n).toFloat()).coerceIn(-clip, clip) + dy
            if (i == 0) path.moveTo(at(x, y).x, at(x, y).y) else path.lineTo(at(x, y).x, at(x, y).y)
        }
        drawPath(path, col, style = Stroke(w, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
    when (name) {
        "Gate" -> {
            drawLine(c, at(-8f, 0f), at(-4.5f, 0f), w, StrokeCap.Round)
            wave(-4.5f, 4.5f, 4.5f, 2f, c)
            drawLine(c, at(4.5f, 0f), at(8f, 0f), w, StrokeCap.Round)
        }
        "Comp" -> {
            wave(-8f, 8f, 5.5f, 1.5f, c, clip = 2.6f)
            drawLine(c.copy(alpha = c.alpha * 0.5f), at(-8f, -5.5f), at(8f, -5.5f), 1f * u)
            drawLine(c.copy(alpha = c.alpha * 0.5f), at(-8f, 5.5f), at(8f, 5.5f), 1f * u)
        }
        "Drive" -> wave(-8f, 8f, 7f, 1.5f, c, clip = 4f)
        "Chorus" -> {
            wave(-8f, 8f, 4f, 1.25f, c.copy(alpha = c.alpha * 0.45f), dy = 1.5f)
            wave(-8f, 8f, 4f, 1.25f, c, dy = -1.5f)
        }
        "Delay", "Echo" -> {
            drawCircle(c, 2.8f * u, at(-5.5f, 0f))
            drawCircle(c.copy(alpha = c.alpha * 0.6f), 2.1f * u, at(0.5f, 0f))
            drawCircle(c.copy(alpha = c.alpha * 0.32f), 1.5f * u, at(5.5f, 0f))
        }
        "Reverb" -> {
            drawCircle(c, 1.6f * u, at(-6f, 0f))
            for ((k, r) in listOf(5f, 9f, 13f).withIndex()) {
                drawArc(c.copy(alpha = c.alpha * (0.85f - 0.25f * k)), -40f, 80f, false, at(-6f - r, -r), androidx.compose.ui.geometry.Size(2 * r * u, 2 * r * u), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        "Sub" -> {
            drawCircle(c, 2f * u, at(-3f, -3.5f), style = Stroke(1.4f * u))
            drawLine(c, at(-1f, -3.5f), at(-1f, -8f), 1.4f * u, StrokeCap.Round)
            drawCircle(c, 3.2f * u, at(1.5f, 4f))
            drawLine(c, at(4.7f, 4f), at(4.7f, -3f), w, StrokeCap.Round)
        }
        "Amp" -> {
            drawCircle(c, 7f * u, o, style = Stroke(w))
            val a = Math.toRadians(-50.0)
            drawLine(c, o, at((5f * kotlin.math.cos(a)).toFloat(), (5f * kotlin.math.sin(a)).toFloat()), w, StrokeCap.Round)
        }
        "Speaker" -> {
            drawCircle(c, 7.5f * u, o, style = Stroke(w))
            drawCircle(c, 3.6f * u, o, style = Stroke(1.2f * u))
            drawCircle(c, 1.3f * u, o)
        }
        else -> drawCircle(c, 3f * u, o)
    }
}

@Composable
private fun LevelLine(label: String, value: String, fill: Float, focused: Boolean, color: Color, mark: Float? = null) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamLine")
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .ccPane(shape, { lit })
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words(label, 12.5.sp, if (lit > 0.5f) Ink else Color.White, Modifier.weight(1f), shade = lit < 0.5f)
            if (focused) Words("◀ ▶  ", 9.sp, Ink.copy(alpha = 0.5f), shade = false)
            Words(value, 12.5.sp, if (lit > 0.5f) Ink else Soft, numbers = true, shade = lit < 0.5f)
        }
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier.fillMaxWidth().height(4.dp).drawBehind {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect((if (lit > 0.5f) Ink else Color.White).copy(alpha = 0.15f), cornerRadius = r)
                drawRoundRect(if (lit > 0.5f) Ink else color, size = Size(size.width * fill, size.height), cornerRadius = r)
                if (mark != null) drawRect((if (lit > 0.5f) Ink else Color.White).copy(alpha = 0.5f), Offset(size.width * mark - 0.5.dp.toPx(), -2.dp.toPx()), Size(1.dp.toPx(), size.height + 4.dp.toPx()))
            }
        )
    }
}

@Composable
private fun Bottom() {
    val out = Jam.route?.outName ?: when (Jam.outPick) { null, OutKind.Card -> "Sound card"; else -> Jam.outPick!!.label }
    // (from the press: the card takes up to a second to open)
    val playing = Jam.live || Jam.waking
    val items = listOf("Amp & tone", out, if (playing) "Stop" else "Play")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, label ->
            val focused = JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Bottom && JamPanel.col == i
            val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamBottom")
            val primary = i == 2
            // (one deep red for both instruments: a coral Stop sat too near the guitar's pink, round 9)
            val tint = if (playing) StopRed else LiveGreen
            // (read in the composition: a draw-only read inside the glass pane may not reach the screen)
            val litNow = lit
            Box(
                Modifier
                    .weight(if (i == 1) 1.25f else 1f)
                    .height(36.dp)
                    .gives(JamPanel.give, focused)
                    .graphicsLayer { val s = 1f + 0.06f * lit; scaleX = s; scaleY = s }
                    .ccPane(RoundedCornerShape(50), { lit })
                    // (Stop a solid red with white words at rest, plain from the sofa; white in focus)
                    .drawBehind { if (primary && litNow < 1f) drawRoundRect(tint.copy(alpha = 1f - litNow), cornerRadius = CornerRadius(size.height / 2f)) },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i == 1) {
                        // (said as plainly as its neighbours: a grey "Output ·" read as disabled, round 11)
                        Words("Output · ", 12.sp, if (lit > 0.5f) Ink else Color.White, shade = false)
                    }
                    val ink = if (lit > 0.5f) Ink else if (primary) (if (playing) Color.White else Ink) else Color.White
                    // (the button's sign before its word: ■ stops, ▶ plays)
                    if (primary) {
                        Box(Modifier.size(10.dp).drawBehind {
                            if (playing) drawRoundRect(ink, Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), CornerRadius(1.5.dp.toPx()))
                            else drawPath(Path().apply { moveTo(1.dp.toPx(), 0f); lineTo(size.width, size.height / 2f); lineTo(1.dp.toPx(), size.height); close() }, ink)
                        })
                        Spacer(Modifier.width(7.dp))
                    }
                    Words(label, 12.sp, if (i == 1) ink.copy(alpha = 0.72f) else ink, shade = lit < 0.5f && !primary)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- the list pages

@Composable
private fun ListPage(p: JamPage) {
    val lines = JamPanel.linesOf(p).also { Jam.version }
    val density = LocalDensity.current
    // the same height as the main page (one sheet that changes what it holds, never its size); the
    // list under the title scrolls in what is left
    val sheetH = with(density) { JamPanel.mainHeight.toDp() }.takeIf { it > 200.dp }
    var headH by remember { mutableStateOf(0) }
    Column(Modifier.width(W.dp).then(if (sheetH != null) Modifier.height(sheetH) else Modifier)) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(start = 2.dp, bottom = 8.dp).onSizeChanged { headH = it.height }) {
            // Back: a chevron as tall as the title's line, level with it
            Box(Modifier.size(18.dp, 24.dp).drawBehind {
                val u = 1.dp.toPx()
                val cx = size.width / 2f - 1.5f * u
                val cy = size.height / 2f
                val path = Path().apply { moveTo(cx + 3.5f * u, cy - 7f * u); lineTo(cx - 3.5f * u, cy); lineTo(cx + 3.5f * u, cy + 7f * u) }
                drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(2.4f * u, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            })
            Spacer(Modifier.width(6.dp))
            Column {
                Words(if (p == JamPage.Amp) (Jam.current?.name ?: "Amp") else "Output", 17.sp)
                Words(if (p == JamPage.Amp) "${if (Jam.guitar) "Guitar" else "Bass"} · changes are kept for this mode" else "Where it plays, and how loud it may ever get", 11.sp, Soft)
            }
        }
        // a long page (many pedals on, or a card with two inputs) scrolls, the focused line kept in
        // view with room round it; its edges fade where more lies beyond
        val scroll = rememberScrollState()
        val spans = remember(p) { HashMap<Int, IntRange>() }
        val listMax = if (sheetH != null) sheetH - with(density) { headH.toDp() } - 8.dp else 404.dp
        // (a page longer than the sheet keeps a band under the list for its chevron: never over a line)
        val long = scroll.maxValue > 0
        Column(
            Modifier
                .heightIn(max = (listMax - if (long) 20.dp else 0.dp).coerceAtLeast(120.dp))
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val f = 26.dp.toPx()
                    if (scroll.value > 0) drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = f), size = Size(size.width, f), blendMode = BlendMode.DstIn)
                    if (scroll.value < scroll.maxValue) {
                        drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - f, endY = size.height), topLeft = Offset(0f, size.height - f), size = Size(size.width, f), blendMode = BlendMode.DstIn)
                    }
                }
                .verticalScroll(scroll, enabled = false)
        ) {
            lines.forEachIndexed { i, l ->
                Box(Modifier.onGloballyPositioned { c -> val y = c.positionInParent().y.roundToInt(); spans[i] = y..(y + c.size.height) }) {
                    LineUi(l, JamPanel.line == i)
                }
            }
        }
        // the chevron's band: more lies below (Down reaches it); at the end, faint
        if (long) {
            val more = scroll.value < scroll.maxValue
            Box(Modifier.fillMaxWidth().height(20.dp).drawBehind {
                val u = 1.dp.toPx()
                val cx = size.width / 2f
                val cy = size.height / 2f
                val path = Path().apply { moveTo(cx - 7f * u, cy - 3.5f * u); lineTo(cx, cy + 3.5f * u); lineTo(cx + 7f * u, cy - 3.5f * u) }
                drawPath(path, Color.White.copy(alpha = if (more) 0.8f else 0.18f), style = Stroke(2.2f * u, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            })
        }
        // the Amp page's foot: the tuner (its place in the panel), in the room under the lines
        if (p == JamPage.Amp && !long && sheetH != null) {
            // (right under the lines, a row as they are: at the foot it left a dead band, round 11)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().height(44.dp)
                    .drawBehind {
                        drawRoundRect(Color.White.copy(alpha = 0.07f), cornerRadius = CornerRadius(14.dp.toPx()))
                        drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = CornerRadius(14.dp.toPx()), style = Stroke(1.dp.toPx()))
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) { TunerLine(accentOf(Jam.guitar)) }
        }
        val focus = JamPanel.line
        LaunchedEffect(p, focus, lines.size) {
            val r = spans[focus] ?: return@LaunchedEffect
            val room = with(density) { 44.dp.toPx() }.roundToInt()
            val view = scroll.viewportSize
            val to = when {
                r.first - room < scroll.value -> r.first - room
                r.last + room > scroll.value + view -> r.last + room - view
                else -> return@LaunchedEffect
            }
            scroll.animateScrollTo(to.coerceIn(0, scroll.maxValue), spring(dampingRatio = 1f, stiffness = 500f))
        }
    }
}

/** The accent deepened a touch, for a bar on the white focus plate (a black bar there read as a fault, round 14). */
private fun onPlate(c: Color) = androidx.compose.ui.graphics.lerp(c, Ink, 0.22f)

@Composable
private fun LineUi(l: JLine, focused: Boolean) {
    if (l is JLine.Head) {
        Words(l.label.uppercase(), 10.sp, Faint, Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp))
        return
    }
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamListLine")
    val ink = if (lit > 0.5f) Ink else Color.White
    val soft = if (lit > 0.5f) Ink.copy(alpha = 0.6f) else Soft
    val listening = remember { Animatable(0f) }
    if (l.key == "autolevel") LaunchedEffect(Jam.leveling) {
        if (Jam.leveling) { listening.snapTo(0.03f); listening.animateTo(1f, tween(5_000, easing = androidx.compose.animation.core.LinearEasing)) } else listening.snapTo(0f)
    }
    val heard = listening.value
    Column(
        Modifier
            .padding(vertical = 2.dp)
            // (no growth in focus: the list's edge cut the wider row's round ends flat, round 16)
            .fillMaxWidth()
            .gives(JamPanel.give, focused && l !is JLine.Slider)
            .ccPane(RoundedCornerShape(14.dp), { lit })
            // (the five seconds it listens, filling the line: how long is left is seen, not guessed)
            .drawBehind { if (heard > 0f) drawRoundRect(accentOf(Jam.guitar).copy(alpha = 0.3f), size = Size(size.width * heard, size.height), cornerRadius = CornerRadius(14.dp.toPx())) }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        when (l) {
            is JLine.Slider -> {
                val v = l.value()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words(l.label, 12.5.sp, ink, Modifier.weight(1f), shade = lit < 0.5f)
                    if (focused) Words("◀ ▶  ", 9.sp, Ink.copy(alpha = 0.5f), shade = false)
                    Words(l.text(v), 12.5.sp, soft, numbers = true, shade = lit < 0.5f)
                }
                Spacer(Modifier.height(5.dp))
                val f = ((v - l.min) / (l.max - l.min)).coerceIn(0f, 1f)
                val c = l.center?.let { ((it - l.min) / (l.max - l.min)) }
                Box(
                    Modifier.fillMaxWidth().height(4.dp).drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(ink.copy(alpha = 0.15f), cornerRadius = r)
                        if (c != null) {
                            val a = size.width * minOf(c, f)
                            val b = size.width * maxOf(c, f)
                            drawRoundRect(if (lit > 0.5f) onPlate(accentOf(Jam.guitar)) else accentOf(Jam.guitar), Offset(a, 0f), Size((b - a).coerceAtLeast(2.dp.toPx()), size.height), r)
                            drawRect(ink.copy(alpha = 0.5f), Offset(size.width * c - 0.5.dp.toPx(), -2.dp.toPx()), Size(1.dp.toPx(), size.height + 4.dp.toPx()))
                        } else drawRoundRect(if (lit > 0.5f) onPlate(accentOf(Jam.guitar)) else accentOf(Jam.guitar), size = Size(size.width * f, size.height), cornerRadius = r)
                    }
                )
                // (the ceiling's ruler: where the slider's ends and middle are in dB, so "−6 dB"
                // reads against a scale)
                if (l.key == "ceiling") {
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.fillMaxWidth()) {
                        for ((at, say) in listOf(l.min to dbText(l.min), -12f to dbText(-12f), -6f to dbText(-6f), l.max to dbText(l.max))) {
                            val k = ((at - l.min) / (l.max - l.min)).coerceIn(0f, 1f)
                            Words(
                                say, 9.5.sp, soft.copy(alpha = 0.8f),
                                // (its middle under the very place on the bar, the ends kept inside: a
                                // bias put "−6 dB" 7 dp short of the bar's own −6, round 16)
                                Modifier.layout { m, c ->
                                    val pl = m.measure(c.copy(minWidth = 0))
                                    layout(c.maxWidth, pl.height) { pl.place((c.maxWidth * k - pl.width / 2f).roundToInt().coerceIn(0, (c.maxWidth - pl.width).coerceAtLeast(0)), 0) }
                                },
                                // (the body font: its minus is a true one, the digits' face drew a hyphen)
                                shade = lit < 0.5f
                            )
                        }
                    }
                }
            }
            is JLine.Pick -> Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words(l.label, 12.5.sp, ink, shade = lit < 0.5f)
                    l.detail?.let { Words(it, 10.5.sp, if (l.warn && lit < 0.5f) WarnAmber else soft, shade = lit < 0.5f) }
                }
                if (l.selected()) Words("✓", 14.sp, if (lit > 0.5f) Ink else BassBlue, shade = false)
            }
            is JLine.Action -> Column {
                Words(l.label, 12.5.sp, ink, shade = lit < 0.5f)
                l.detail?.let { Words(it, 10.5.sp, soft, shade = lit < 0.5f) }
            }
            else -> {}
        }
    }
}
