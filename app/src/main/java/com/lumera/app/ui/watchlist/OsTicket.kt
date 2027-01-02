package com.lumera.app.ui.watchlist

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.lumera.app.livetv.okPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.components.PosterFlight
import com.lumera.app.ui.theme.GlassFamily

/**
 * Neon Tokyo OS: what you have watched, kept as the tickets it was seen on. Each is made out to the
 * profile ("ADMIT ADRIAN"), with its poster, the title and when it was; seen to the end its stub is
 * torn off, and one you left midway still has its stub, with how long is left on it (whole-OS critic
 * round 62; Adrian, 30 Dec: a system of its own, personal where it matters). No badge, bar or word
 * says "finished": the paper does.
 */
internal object OsTickets {
    val HEIGHT: Dp = 150.dp
    val POSTER: Dp = 100.dp
    val PAPER: Dp = 176.dp
    val STUB: Dp = 66.dp
    /** The film's colours along the ticket's foot. */
    val BAND: Dp = 9.dp

    fun width(torn: Boolean): Dp = POSTER + PAPER + if (torn) 0.dp else STUB

    /** How deep tooth [i] of a torn edge bites, 0 to 1: [id]'s own tear, the same each time it is seen. */
    fun tooth(id: String, i: Int): Float {
        var h = id.hashCode() * 31 + i * 0x9E3779B1.toInt()
        h = h xor (h ushr 15)
        h *= 0x2C1B3C6D
        h = h xor (h ushr 12)
        return (h ushr 1) % 1000 / 1000f
    }

    /** What is left, on the stub: "1 h 12" over "LEFT", "38 min"; only the share seen is known: "62 %". */
    fun left(position: Long, duration: Long, shareOnly: Boolean): Pair<String, String>? {
        if (duration <= 0L || position <= 0L || position >= duration) return null
        if (shareOnly) return "${(position * 100 / duration).coerceIn(1, 99)} %" to "SEEN"
        val m = ((duration - position + 59_999L) / 60_000L).coerceAtLeast(1)
        return (if (m >= 60) "${m / 60} h ${m % 60}".removeSuffix(" 0") else "$m min") to "LEFT"
    }

    /** "S2 E5" from a series' history id ("tt123:2:5"), null for a film's. */
    fun episode(id: String): String? {
        val p = id.split(":")
        if (p.size < 3) return null
        val s = p[p.size - 2].toIntOrNull() ?: return null
        val e = p.last().toIntOrNull() ?: return null
        return "S$s E$e"
    }

    /** A guest with no profile here, on the ticket as a guest list says it. */
    const val GUEST = "+1"

    /** The ticket's head and, for two, whose it is: "ADMIT ADRIAN"; "ADMIT TWO" over "ADRIAN + VILMA". */
    fun admit(name: String, with: String?): Pair<String, String?> {
        val who = name.trim().uppercase()
        val other = with?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        return when {
            other != null -> "ADMIT TWO" to (if (who.isEmpty()) null else if (other == GUEST) "$who + 1" else "$who + $other")
            who.isEmpty() -> "ADMIT ONE" to null
            else -> "ADMIT $who" to null
        }
    }

    // (whom a title was seen with: said by the viewer on the ticket itself, kept on this box)
    private const val PREFS = "os_tickets_with"
    fun with(context: android.content.Context, profile: Int?, title: String): String? =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString("${profile ?: 0}|$title", null)
    fun setWith(context: android.content.Context, profile: Int?, title: String, name: String?, seat: Int? = null) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .apply { if (name == null) remove("${profile ?: 0}|$title") else putString("${profile ?: 0}|$title", name) }
            .apply { if (seat == null) remove("seat|${profile ?: 0}|$title") else putInt("seat|${profile ?: 0}|$title", seat) }
            .apply()
    }

    /** The colour of the guest's phone it was seen with (an index in the phones' own colours), null for anyone else. */
    fun seat(context: android.content.Context, profile: Int?, title: String): Int? =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt("seat|${profile ?: 0}|$title", -1).takeIf { it >= 0 }

    /** A guest whose phone was let in tonight: their name and its colour. */
    data class Here(val name: String, val seat: Int)

    private val inNow: List<Here> get() = com.lumera.app.remote_input.phone.PhoneGuests.lights.value
        .mapNotNull { g -> g.name.trim().takeIf { it.isNotEmpty() }?.let { Here(it, g.seat) } }.distinctBy { it.name }

    /** While [id] plays: whose phones are in, kept with it, so its ticket can name them when they have gone home. */
    fun company(context: android.content.Context, profile: Int?, id: String) {
        val here = inNow.ifEmpty { return }
        val key = "in|${profile ?: 0}|${id.substringBefore(':')}"
        val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val all = (here + guestsOf(p.getString(key, null))).distinctBy { it.name }.take(4)
        p.edit().putString(key, all.joinToString("\n") { "${it.seat} ${it.name}" }).apply()
    }

    /** The guests to ask about for [title]: those in as it played, then those in now. */
    fun guests(context: android.content.Context, profile: Int?, title: String): List<Here> =
        (guestsOf(context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString("in|${profile ?: 0}|$title", null)) + inNow).distinctBy { it.name }.take(4)

    fun guestsOf(kept: String?): List<Here> = kept.orEmpty().split('\n').mapNotNull { l ->
        val seat = l.substringBefore(' ').toIntOrNull() ?: return@mapNotNull null
        l.substringAfter(' ', "").trim().takeIf { it.isNotEmpty() }?.let { Here(it, seat) }
    }
}

private val Paper = Color(0xFFF4FBFF)
private val Ink = Color(0xFF0A1530)

@Composable
internal fun OsTicket(
    w: OsWatched,
    /** Whose ticket it is, "Adrian"; blank and it says only what it is. */
    admit: String,
    whenLine: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The row's first card: its left edge stays on the page's line. */
    first: Boolean = false,
    /** Whom it was seen with, [OsTickets.GUEST] for one with no profile here. */
    with: String? = null,
    /** The colour of that guest's phone ([OsTickets.seat]), a small light after their name. */
    seat: Int? = null,
    /** The film's own colours along its foot ([com.lumera.app.ui.player.os.OsFilmColours]), what wasn't seen blank. */
    colours: IntArray? = null,
    /** The one word said about it, stamped on the paper ([OsStamps]). */
    word: String? = null,
    /** The stamp drawn by someone else (the picker, where it comes down). */
    stamp: (@Composable () -> Unit)? = null,
    /** White as in focus, whoever has it: the ticket the picker holds up. */
    held: Boolean = false,
    /** OK held on it: what to do about it. */
    onHold: (() -> Unit)? = null,
    /** Another art than a poster, and another foot than a film's colours: a match's ticket. */
    art: (@Composable () -> Unit)? = null,
    foot: androidx.compose.ui.graphics.ImageBitmap? = null
) {
    val band = foot ?: remember(colours) { colours?.let { com.lumera.app.ui.player.os.OsFilmColours.picture(it) } }
    var focused by remember { mutableStateOf(false) }
    val litNow = animateFloatAsState(if (focused || held) 1f else 0f, tween(if (focused) 180 else 150), label = "ticketLit")
    val anchor = remember { PosterFlight.Anchor() }
    val standsAt = remember { androidx.compose.runtime.mutableFloatStateOf(Float.MAX_VALUE) }
    val light = com.lumera.app.ui.motion.OsLookLight.ring
    val torn = w.left == null
    Row(
        modifier
            .width(OsTickets.width(torn))
            .height(OsTickets.HEIGHT)
            .zIndex(if (focused) 1f else 0f)
            // (the first grows from the page's own line, the rest from their middle: grown to the
            // right, a ticket stood 7 px from the next and 28 from the one before, critic film
            // round 67)
            // (and so does any that stands at that line once the row has moved: 13 px left of it, critic film round 74)
            .onGloballyPositioned { c -> standsAt.floatValue = c.positionInRoot().x }
            .graphicsLayer {
                val s = 1f + 0.045f * litNow.value
                scaleX = s
                scaleY = s
                val off = ((standsAt.floatValue - 120.dp.toPx()) / 48.dp.toPx()).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(if (first) 0f else 0.5f * off, 0.5f)
            }
            .onFocusChanged { focused = it.isFocused }
            // (the release of a held OK comes here too, as the menu's window takes the keys: left to
            // the click it opened the title's page under the menu)
            .okPress(onClick = { PosterFlight.launch(w.item.poster, anchor); onClick() }, onHold = onHold)
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                PosterFlight.launch(w.item.poster, anchor)
                onClick()
            }
            .drawWithCache {
                val shape = ticketPath(size, w.item.id, torn, this)
                val perf = (OsTickets.POSTER + OsTickets.PAPER).toPx()
                val posterEnds = OsTickets.POSTER.toPx()
                // (the posters' own soft glow, widest first: one thin line of cyan was another
                // focus than the rest of the system's, critic film round 67)
                val halo = List(8) { Stroke((6 + 26 * (8 - it) / 8f).dp.toPx(), join = StrokeJoin.Round) }
                val tube = Stroke(6.dp.toPx(), join = StrokeJoin.Round)
                val edge = Stroke(1.dp.toPx())
                onDrawWithContent {
                    val lit = litNow.value
                    // the neon follows the paper's own edge, its tear and notches too
                    if (lit > 0f) {
                        for (h in halo) drawPath(shape, com.lumera.app.ui.motion.OsLookLight.primary, alpha = 0.075f * lit, style = h)
                        drawPath(shape, light, alpha = lit, style = tube)
                    }
                    clipPath(shape) {
                        drawRect(lerp(Color.White.copy(alpha = 0.10f), Paper, lit))
                        this@onDrawWithContent.drawContent()
                        // the poster's shade onto the paper, so it lies on it
                        drawRect(
                            Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent), startX = posterEnds, endX = posterEnds + 12.dp.toPx()),
                            topLeft = Offset(posterEnds, 0f), size = Size(12.dp.toPx(), size.height)
                        )
                        if (band != null) {
                            val tall = OsTickets.BAND.roundToPx()
                            val from = posterEnds.toInt()
                            val wide = size.width.toInt() - from
                            drawRect(lerp(Color.White.copy(alpha = 0.10f), Ink.copy(alpha = 0.10f), lit), Offset(from.toFloat(), size.height - tall), Size(wide.toFloat(), tall.toFloat()))
                            drawImage(
                                band, dstOffset = androidx.compose.ui.unit.IntOffset(from, size.height.toInt() - tall), dstSize = androidx.compose.ui.unit.IntSize(wide, tall),
                                filterQuality = androidx.compose.ui.graphics.FilterQuality.None
                            )
                        }
                        if (!torn) {
                            // the holes it will tear along
                            val dot = 1.4.dp.toPx()
                            var y = 15.dp.toPx()
                            while (y < size.height - 13.dp.toPx()) {
                                drawCircle(lerp(Color.White.copy(alpha = 0.42f), Ink.copy(alpha = 0.42f), lit), dot, Offset(perf, y))
                                y += 7.dp.toPx()
                            }
                        }
                    }
                    if (lit < 1f) drawPath(shape, Color.White, alpha = 0.16f * (1f - lit), style = edge)
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(OsTickets.POSTER).fillMaxHeight().onPlaced { anchor.coordinates = it }) {
            // (a title with no poster, or one still coming: its first letter as the ticket's art)
            if (art != null) art() else Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF274B78), Color(0xFF0B1530)))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    w.item.name.trim().take(1).uppercase(),
                    fontFamily = GlassFamily, fontSize = 60.sp, lineHeight = 64.sp, fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.3f)
                )
            }
            if (!w.item.poster.isNullOrBlank()) AsyncImage(
                model = w.item.poster, contentDescription = w.item.name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        Box(Modifier.width(OsTickets.PAPER).fillMaxHeight()) {
        Column(
            Modifier.width(OsTickets.PAPER).fillMaxHeight().padding(start = 16.dp, end = 14.dp, top = if (with != null) 12.dp else 15.dp, bottom = if (band != null) 18.dp else 14.dp)
        ) {
            val (head, names) = OsTickets.admit(admit, with)
            Line(
                head, litNow,
                rest = com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), on = com.lumera.app.os.OsOn.ink, size = 10.5f, line = 14f, weight = FontWeight.Bold, spacing = 1.4f
            )
            if (names != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) {
                    Line(
                        names, litNow,
                        rest = Color.White.copy(alpha = 0.86f), on = Ink.copy(alpha = 0.86f), size = 10.5f, line = 14f, weight = FontWeight.Bold, spacing = 1.2f
                    )
                }
                // (the light their phone has in this house: on Home's foot, at the door, and here)
                if (seat != null) {
                    val theirs = com.lumera.app.launcher.SeatColours[seat % com.lumera.app.launcher.SeatColours.size]
                    Box(
                        Modifier.padding(start = 6.dp).width(8.dp).height(8.dp).drawBehind {
                            drawCircle(theirs.copy(alpha = 0.28f), radius = size.minDimension * 0.85f)
                            // (a pale one keeps an edge on the white paper)
                            drawCircle(lerp(theirs, lerp(theirs, Ink, 0.35f), litNow.value))
                            drawCircle(theirs, radius = size.minDimension * 0.5f - 1.dp.toPx() * litNow.value)
                        }
                    )
                }
            }
            Spacer(Modifier.height(if (names != null) 4.dp else 7.dp))
            Line(
                w.item.name, litNow, rest = Color.White.copy(alpha = 0.96f), on = Ink,
                size = 17f, line = 21f, weight = FontWeight.SemiBold, lines = 2
            )
            Spacer(Modifier.weight(1f))
            w.episode?.let {
                Line(it, litNow, rest = Color.White.copy(alpha = 0.7f), on = Ink.copy(alpha = 0.78f), size = 13f, line = 17f, weight = FontWeight.Medium)
            }
            Line(whenLine, litNow, rest = Color.White.copy(alpha = 0.7f), on = Ink.copy(alpha = 0.78f), size = 13f, line = 17f)
        }
        // (over the paper's lower right, clear of the title above it and the day below)
        if (stamp != null || word != null) Box(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (band != null) 40.dp else 36.dp)) {
            if (stamp != null) stamp() else if (word != null) OsStamp(word, lit = { litNow.value })
        }
        }
        w.left?.let { (big, small) ->
            Column(
                Modifier.width(OsTickets.STUB).fillMaxHeight().padding(bottom = if (band != null) OsTickets.BAND else 0.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Line(big, litNow, rest = Color.White.copy(alpha = 0.94f), on = Ink, size = 14f, line = 18f, weight = FontWeight.SemiBold, centre = true)
                Line(small, litNow, lines = if ('\n' in small) 2 else 1, rest = Color.White.copy(alpha = 0.6f), on = Ink.copy(alpha = 0.66f), size = 9.5f, line = 13f, weight = FontWeight.Bold, spacing = 1.2f, centre = true)
            }
        }
    }
}

/** A line of the ticket, its ink read only as it is drawn. */
@Composable
private fun Line(
    text: String, lit: androidx.compose.runtime.State<Float>, rest: Color, on: Color, size: Float, line: Float,
    weight: FontWeight = FontWeight.Normal, spacing: Float = 0f, lines: Int = 1, centre: Boolean = false
) {
    androidx.compose.foundation.text.BasicText(
        text,
        style = TextStyle(
            fontFamily = GlassFamily, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp,
            textAlign = if (centre) TextAlign.Center else TextAlign.Start
        ),
        color = ColorProducer { lerp(rest, on, lit.value) },
        maxLines = lines,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * The paper's outline: round corners at the poster's side, a half-round notch over and under the
 * line it tears along, and past it either the stub or, [torn], the ragged edge it left.
 */
private fun ticketPath(size: Size, id: String, torn: Boolean, density: Density): Path = with(density) {
    val r = 12.dp.toPx()
    val notch = 7.dp.toPx()
    val w = size.width
    val h = size.height
    val perf = (OsTickets.POSTER + OsTickets.PAPER).toPx().coerceAtMost(w)
    Path().apply {
        moveTo(r, 0f)
        if (torn) {
            val bite = 5.dp.toPx()
            val teeth = 15
            lineTo(w - 2.dp.toPx(), 0f)
            for (i in 1 until teeth) lineTo(w - 1.dp.toPx() - bite * (if (i % 2 == 0) 0.15f else 1f) * (0.45f + 0.55f * OsTickets.tooth(id, i)), h * (i + 0.3f * (OsTickets.tooth(id, i + 40) - 0.5f)) / teeth)
            lineTo(w - 3.dp.toPx(), h)
        } else {
            lineTo(perf - notch, 0f)
            arcTo(Rect(perf - notch, -notch, perf + notch, notch), 180f, -180f, false)
            lineTo(w - r, 0f)
            arcTo(Rect(w - 2 * r, 0f, w, 2 * r), 270f, 90f, false)
            lineTo(w, h - r)
            arcTo(Rect(w - 2 * r, h - 2 * r, w, h), 0f, 90f, false)
            lineTo(perf + notch, h)
            arcTo(Rect(perf - notch, h - notch, perf + notch, h + notch), 0f, -180f, false)
        }
        lineTo(r, h)
        arcTo(Rect(0f, h - 2 * r, 2 * r, h), 90f, 90f, false)
        lineTo(0f, r)
        arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
        close()
    }
}
