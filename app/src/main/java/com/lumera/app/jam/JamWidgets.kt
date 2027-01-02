package com.lumera.app.jam

import android.os.Handler
import android.os.Looper
import android.util.Log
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.control.CcExtra
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.LocalHomeLook
import com.lumera.app.launcher.NeonTile
import com.lumera.app.launcher.TodayExtra
import com.lumera.app.os.NeonOs
import com.lumera.app.overlay.BannerNote
import com.lumera.app.overlay.NeonOverlayService

/**
 * Where the bass mode shows itself in the rest of the OS, so it is plain that a bass plays too:
 * a wide tile in the Control Center under Now Playing (its mark, "Live · Warm"), a card first in
 * Home's Today row, and a banner as the sound card comes or goes or the mode changes. OK on the
 * tile or the card opens the mode's own panel ([JamPanel]).
 */
internal object JamWidgets {
    private const val TAG = "JamWidgets"
    private val main = Handler(Looper.getMainLooper())
    private var panelUp = false

    /** Bass Dojo is on the screen and says a picked mode itself. */
    @Volatile var ownFlash = false
    private var icons = HashMap<Boolean, androidx.compose.ui.graphics.ImageBitmap>()

    /** The instrument was made anew: the banner's picture of it with it. */
    fun newLook() {
        icons.clear()
    }

    fun panelOpen(open: Boolean) {
        panelUp = open
    }

    /** Puts the tile and the card in step with the mode (from the main thread). */
    fun publish() {
        if (!NeonOs.box) return
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { publish() }; return }
        val show = Jam.live || Jam.cardIn
        CcExtra.icon = ccIcon
        CcExtra.trailing = ccChord
        CcExtra.open = { JamPanel.open(it) }
        CcExtra.title = if (Jam.guitar) "Guitar" else "Bass"
        CcExtra.status = statusLine()
        CcExtra.live = Jam.live || Jam.waking
        CcExtra.shown = show
        if (show) TodayExtra.put(TodayExtra.Card("mode", CcExtra.title, content = todayCard)) else TodayExtra.remove("mode")
        JamSong.update()
        JamSongHud.update()
    }

    /** "Live · Warm": the words for a playing bass, the same on every surface. */
    fun liveWords(): String = "Live · ${Jam.current?.name ?: ""}"

    private fun statusLine(): String = when {
        // (the song's chord has its own place at the tile's right end)
        Jam.live && Jam.problem == JamProblem.Feedback -> "Feedback caught"
        Jam.live -> liveWords()
        Jam.waking -> "Starting · ${Jam.current?.name ?: ""}"
        Jam.problem != null -> Jam.problem!!.title
        Jam.cardIn -> "Ready · OK to play"
        else -> "Plug in a sound card"
    }

    /**
     * The CI's pictures only (the DUMP-protected debug broadcast, `--ei bannerhold`): the least a
     * banner holds. The 4K emulator's log took longer to read than a banner held.
     */
    @Volatile var ciHoldMs = 0L

    /** A banner in the top right corner, as the OS's others (left in the Control Center's notices). */
    fun banner(title: String, detail: String, notice: Boolean = true, holdMs: Long = 3_400L) {
        if (!NeonOs.box) return
        val holdMs = maxOf(holdMs, ciHoldMs)
        main.post {
            val service = NeonOverlayService.current ?: return@post
            val icon = icons.getOrPut(Jam.guitar) {
                BassShape.bitmap(128, Color.White, Jam.guitar, back = accentOf(Jam.guitar).copy(alpha = 0.55f).compositeOverDark())
            }
            runCatching { service.showBanner(BannerNote(Glyph.Speaker, title, detail, icon = icon), holdMs, notice) }
                .onFailure { Log.w(TAG, "banner", it) }
        }
    }

    /**
     * The mode just picked, said briefly over what is on screen (not while the panel is open: it
     * shows the mode itself). Not kept in the notices.
     */
    fun flash(text: String, mode: Int) {
        if (panelUp) return
        // (Bass Dojo shows the sound in its own corner, not over its score)
        if (ownFlash) return
        val n = Jam.modes.size
        val key = if (mode == 9) "0" else "${mode + 1}"
        // (live first, as every surface says it: "Live · …")
        banner(text, if (Jam.live) "Live · mode $key of $n" else "Mode $key of $n", notice = false, holdMs = 2_200L)
    }

    private val ccIcon: @Composable (Color) -> Unit = { c -> BassMark(c, Modifier.size(17.dp), guitar = Jam.guitar, plain = true) }

    /** The Control Center tile's right end: the song's chord over its key, while chords play. */
    private val ccChord: @Composable (Color) -> Unit = { c ->
        val ch = JamSong.chord.takeIf { JamSong.enabled && Jam.live }
        // (no level bar here: unlabelled on a small tile it said nothing, round 10; the panel and
        // Today's card show the level)
        if (ch != null) {
            // (the chord the tile's live news: large, its key beside it, round 11)
            // (the chord first, then its key, as the panel, Today's card and the corner card say it, round 14)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 4.dp)) {
                ChordName(ch, 26.sp, c, ink = c, glow = false, tight = true)
                JamSong.key?.let { k ->
                    // (the same words as the panel and Today's card: "Key C major", never a bare
                    // "C major" that reads as the chord's full name)
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.foundation.text.BasicText("Key ${k.name}", maxLines = 1, style = androidx.compose.ui.text.TextStyle(color = c.copy(alpha = 0.7f), fontSize = 10.sp, fontFamily = Body))
                }
            }
        }
    }

    private val todayCard: @Composable (Modifier) -> Unit = { m -> TodayCard(m) }
}

private fun Color.compositeOverDark(): Color {
    val base = Color(0xFF0B1A33)
    val a = alpha
    return Color(red * a + base.red * (1 - a), green * a + base.green * (1 - a), blue * a + base.blue * (1 - a), 1f)
}

/**
 * Today's card: the mark in its disc ringing with what is played, the mode, and a line saying
 * it is live; OK opens the panel.
 */
@Composable
private fun TodayCard(modifier: Modifier) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val accent = accentOf(Jam.guitar)
    val shape = RoundedCornerShape(look.corner)
    NeonTile(
        width = com.lumera.app.launcher.LocalCardWidth.current ?: 236.dp, height = 84.dp, shape = shape, color = accent,
        onClick = { JamPanel.open(context) },
        onFocus = {},
        modifier = modifier,
    ) { focused ->
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val live = Jam.live
            // (the level read beside the drawing, never in the card's body: eight readings a
            // second built the whole card again each time, with the bass only plugged in)
            val ring = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(live) {
                if (!live) { ring.animateTo(0f, spring(stiffness = 900f)); return@LaunchedEffect }
                androidx.compose.runtime.snapshotFlow { ((Jam.meters.outRmsDb + 48f) / 40f).coerceIn(0f, 1f) }
                    .collectLatest { ring.animateTo(it, spring(stiffness = 900f)) }
            }
            Box(
                Modifier.size(58.dp).drawBehind {
                    val accent = if (Jam.problem == JamProblem.Feedback) WarnAmber else accent
                    drawCircle(accent.copy(alpha = 0.16f))
                    // (the level as an arc round the mark, clockwise over a faint track: a closed
                    // ring that only thickened did not read as a level, round 12)
                    if (live) {
                        val w = 3f * density
                        drawCircle(accent.copy(alpha = 0.2f), size.minDimension / 2f - w / 2f, style = Stroke(w))
                        drawArc(accent, -90f, 360f * ring.value, false, androidx.compose.ui.geometry.Offset(w / 2f, w / 2f), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                },
                contentAlignment = Alignment.Center
            ) {
                BassMark(accent, Modifier.size(42.dp), guitar = Jam.guitar)
            }
            Spacer(Modifier.width(11.dp))
            val chord = if (live && JamSong.enabled) JamSong.chord ?: JamSong.held else null
            if (live) {
                // one layout, chord or not (nothing jumps when a song starts): the state, then one
                // large word (the song's chord with its key, or the mode), then a line under it
                Column(Modifier.weight(1f)) {
                    // (with no song the mode is the large word under it: the row says Live and the
                    // delay, never the mode twice)
                    LiveRow(
                        title = if (Jam.guitar) "Guitar" else "Bass",
                        words = if (chord == null) listOfNotNull("Live", Jam.latencyMs?.let { "${it.roundToInt()} ms" }).joinToString(" · ") else null
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        if (chord != null) {
                            // (a short chord keeps a little room: the key moves less as names change)
                            // (a fixed slot: the key stays put as the chords change, round 10)
                            // (the chord at the mode's own size; its slot a little tighter, round 12)
                            Box(Modifier.widthIn(min = 40.dp)) { ChordName(chord, 28.sp, accent, font = look.font) }
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.padding(bottom = 6.dp)) { CardWords(JamSong.key?.let { "Key ${it.name}" } ?: "", 11.sp, alpha = 0.7f) }
                        } else CardWords(Jam.current?.name ?: "", 25.sp)
                    }
                    // (the chords in time order up to the one now, as the corner card says them)
                    CardWords(
                        when {
                            chord != null -> songPath(chord).takeIf { it.isNotBlank() } ?: "Song chords"
                            Drummer.here && Drummer.look.mood >= DrumMood.Playing -> "Drummer at ${Drummer.look.bpm(Jam.sampleRate())} BPM"
                            Jam.simulated -> "Demo bass · no sound card"
                            else -> Jam.route?.inName ?: "Sound card"
                        },
                        11.sp, alpha = 0.7f
                    )
                }
                return@Row
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // (theirs by name, and the sound it was left on: with "Bass" and "Sound card ready" it
                // said nothing of whose it is or what comes when they play, round 68)
                CardWords(ownerOf(Jam.guitar), 13.sp, bold = true)
                CardWords(Jam.problem?.title ?: Jam.current?.name ?: "", if (Jam.problem != null) 11.sp else 17.sp, alpha = if (Jam.problem != null) 0.75f else 1f)
                CardWords(if (Jam.waking) "Starting" else "OK to play", 11.sp, color = accent, alpha = 0.95f)
            }
        }
    }
}

/**
 * The bass's state in the words every surface uses (the Control Center tile, the panel's head):
 * a green dot, "Live · Warm", and the level as a thin bar after it.
 */
@Composable
private fun LiveRow(title: String? = null, words: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // (the card's title kept where the chord takes the card: Bass or Guitar, then its state)
        if (title != null) { CardWords(title, 11.sp, bold = true); Spacer(Modifier.width(7.dp)) }
        // (the feedback guard at work: amber, said here as in the panel)
        val guard = Jam.problem == JamProblem.Feedback
        val c = if (guard) WarnAmber else LiveGreen
        Box(Modifier.size(6.dp).drawBehind { drawCircle(c) })
        Spacer(Modifier.width(6.dp))
        // (the panel's own title for it, short enough to stay whole beside "Bass"; the level bar
        // gives its room while the guard holds the sound down)
        CardWords(if (guard) "Feedback caught" else words ?: JamWidgets.liveWords(), 11.sp, color = c, alpha = 0.95f)
        // (no level bar: unlabelled it said nothing, and the Control Center tile has none, round
        // 11; the ring round the mark rings with what is played)
    }
}

@Composable
private fun CardWords(text: String, size: TextUnit, color: Color? = null, alpha: Float = 1f, bold: Boolean = false) {
    val look = LocalHomeLook.current
    BasicText(
        text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = look.font,
            fontWeight = if (bold) FontWeight.SemiBold else look.weight,
            fontSize = size,
            color = (color ?: look.text).copy(alpha = alpha),
            shadow = look.shade?.let { Shadow(it, blurRadius = 8f) }
        )
    )
}
