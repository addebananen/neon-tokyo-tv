package com.lumera.app.livetv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.ui.components.NeonPalette
import kotlin.math.abs

/*
 * Neon Tokyo OS: Live TV as a real guide. Each channel is a row of its programmes laid out on
 * one time line (from the last half hour, as much of the coming hours as fits), a thin cyan line
 * where now is, and the programme on now on the channel in focus large above the rows.
 */

/** Width of the channel cell left of the time line: number, a small logo and the name. */
internal val GUIDE_CELL: Dp = 200.dp
/**
 * How wide half an hour is, whatever the width of the screen: wide enough for a title to read
 * whole (at 2.5 hours across the line it was 56 dp, and titles cut to "Fo…"). The line shows
 * as much time as fits, about an hour and a half with the groups folded away.
 */
// (160 dp: about two hours across the line with the groups folded, as the TV guides show it;
// critic round 2 found 85 minutes too little to plan by)
internal val GUIDE_HALF_HOUR: Dp = 160.dp

/** Narrower than this a programme's block has no room for its name (17 minutes of the line). */
private val GUIDE_NAMED: Dp = 90.dp
/**
 * From this wide a programme gives its name and when, cut to fit: four letters and the dots at
 * least ("Ro…" read as a stray mark, critic film round 18); one that began before the line needs
 * room for its "‹" too.
 */
private val GUIDE_TITLED: Dp = 52.dp

/** Under this a block's name would be a stub ("Ski J…"): it says its start time instead. */
private val GUIDE_TIME_ONLY: Dp = 76.dp
private val GUIDE_TITLED_BACK: Dp = 64.dp
/** Narrower than this the programme in focus stands over the next on a plate as wide as its words. */
private val GUIDE_LIFT: Dp = 180.dp

/** How tall a channel's row is, and the room between two. */
internal val GUIDE_ROW: Dp = 52.dp
internal val GUIDE_ROW_GAP: Dp = 4.dp
/** How far past the start of the line programmes are looked at; more than ever fits on it. */
private const val GUIDE_REACH = 4 * 60 * 60_000L
private const val HALF_HOUR = 30 * 60_000L

private val Ice = Color(0xFFF4FBFF)
private val Ink = Color(0xFF0A1530)

/**
 * Where the guide scrolls the row in focus: always [pivotPx] from the top of the list (the second
 * row), the rows moving under it a whole row at a time, so no row is ever left half under the time
 * line. Near the top the list can't move and the focus walks down the first rows instead.
 */
@androidx.compose.foundation.ExperimentalFoundationApi
internal class GuidePivot(private val pivotPx: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val d = offset - pivotPx
        return if (abs(d) < 1f) 0f else d
    }
}

/**
 * Where the time line starts for [now]: a quarter of an hour before it, on five minutes, so now
 * always stands 100-133 dp into the line and the programme on now has room for its name and how
 * long it has left, however soon it ends (on the half hour, a show ending at 21:05 seen at 21:01
 * was a blank sliver at the edge). The half hours keep their marks on the ruler wherever they fall.
 */
internal fun guideStart(now: Long): Long {
    val back = now - GUIDE_LEAD
    return back - Math.floorMod(back, GUIDE_STEP)
}

/**
 * Where the guide's time line starts, moved on [shift] later: on a whole or half hour in the TV's
 * own time ("from 02:30", not "from 02:25", critic film round 14); at now, as [guideStart].
 */
/**
 * The time the guide is about: now, or with the line moved later a little past its start, so what
 * the focus lands on is a block that shows, never the last minutes of one that began before the
 * line ("from 03:30" lit a 2-minute sliver of a 03:02 programme, critic film round 16).
 */
internal fun guideAt(now: Long, shift: Long, look: Long = 0L): Long =
    if (look > now) look else if (shift <= 0L) now else guideFrom(now, shift) + GUIDE_AT_PAST

/** How much time the rows show, as last drawn: which programmes Right can light where they stand. */
internal var guideSpan = 3 * 60 * 60_000L

/** Past a programme's start, so it is the one on there. */
private const val GUIDE_LOOK_PAST = 60_000L

/** Less of a programme than this in sight is not somewhere to land (the row leaves it out, 56 dp). */
private const val GUIDE_LOOK_LEAST = 11 * 60_000L

/**
 * One press of Right in the guide: the next programme on the row in focus lights where it stands,
 * and the time line moves on only when that is past its end. Every press moved the whole board an
 * hour, so a programme in plain sight could not be picked (critic film round 69). The new shift
 * and the time looked at (0: the line's own).
 */
internal fun guideRight(programmes: List<Programme>, now: Long, shift: Long, look: Long, span: Long): Pair<Long, Long> {
    val at = guideAt(now, shift, look)
    val next = programmes.filter { it.start > at }.minByOrNull { it.start }
    if (next != null && next.start < guideFrom(now, shift) + span - GUIDE_LOOK_LEAST) return shift to next.start + GUIDE_LOOK_PAST
    if (shift >= GUIDE_SHIFT_MAX) return shift to look
    if (next == null) {
        // (no guide that far: the line goes on by itself, and never lights something earlier)
        val on = (shift + GUIDE_SHIFT_STEP).coerceAtMost(GUIDE_SHIFT_MAX)
        return on to if (guideAt(now, on) > at) 0L else at
    }
    // (as far as the next one needs: an hour on, half of a long film's row lit what was before it)
    var on = shift
    while (on < GUIDE_SHIFT_MAX && next.start >= guideFrom(now, on) + span - GUIDE_LOOK_LEAST) on += GUIDE_SHIFT_STEP
    on = on.coerceAtMost(GUIDE_SHIFT_MAX)
    val inSight = next.start < guideFrom(now, on) + span - GUIDE_LOOK_LEAST
    return on to if (inSight) next.start + GUIDE_LOOK_PAST else maxOf(at, guideAt(now, on))
}

/**
 * Fast forward or rewind onto [shift]: the first programme of the row in focus that begins in the
 * new board, whole from its start (0: the line's own, for a row with none). It lit whatever was
 * running where the board began, the tail of a programme without its name (critic film round 70).
 */
internal fun guideOnto(programmes: List<Programme>, now: Long, shift: Long, span: Long): Long {
    if (shift <= 0L) return 0L
    val from = guideFrom(now, shift)
    val first = programmes.filter { it.start >= from && it.start < from + span - GUIDE_LOOK_LEAST }.minByOrNull { it.start } ?: return 0L
    return (first.start + GUIDE_LOOK_PAST).takeIf { it > now } ?: 0L
}

/** One press of Left: the programme before, then an hour back; null when now itself is lit and Left leaves the rows. */
internal fun guideLeft(programmes: List<Programme>, now: Long, shift: Long, look: Long): Pair<Long, Long>? {
    val at = guideAt(now, shift, look)
    if (shift <= 0L && at == now) return null
    val lit = programmes.firstOrNull { it.isOn(at) }
    val before = programmes.filter { it.stop <= (lit?.start ?: at) + 60_000L && it !== lit }.maxByOrNull { it.start }
    if (before == null || before.stop <= now) return (shift - GUIDE_SHIFT_STEP).coerceAtLeast(0L) to 0L
    // (back on what is on now: the line is home again)
    if (before.isOn(now)) return 0L to 0L
    var less = shift.coerceAtLeast(0L)
    while (less > 0L && before.stop <= guideFrom(now, less) + GUIDE_LOOK_LEAST) less = (less - GUIDE_SHIFT_STEP).coerceAtLeast(0L)
    return less to maxOf(before.start, guideFrom(now, less)) + GUIDE_LOOK_PAST
}

private const val GUIDE_AT_PAST = 12 * 60_000L

internal fun guideFrom(now: Long, shift: Long): Long {
    if (shift <= 0L) return guideStart(now)
    val s = guideStart(now) + shift
    val zone = java.util.TimeZone.getDefault().getOffset(s)
    return Math.floorDiv(s + zone, HALF_HOUR) * HALF_HOUR - zone
}

/** How far one press of Right moves the guide's time line, and how far it can go past now. */
internal const val GUIDE_SHIFT_STEP = 60 * 60_000L

/** The channels one channel-up or page key moves the guide by, before the guide has laid out its rows. */
internal const val GUIDE_PAGE = 6
// (twenty hours, so tomorrow morning is there to plan from tonight: the guide keeps a day ahead,
// critic film round 29 asked for a day further; at twelve, 08:00 was out of reach after 20:00)
internal const val GUIDE_SHIFT_MAX = 20 * 60 * 60_000L

private const val GUIDE_LEAD = 15 * 60_000L
private const val GUIDE_STEP = 5 * 60_000L

/** Where [time] falls on the time line that starts at [start]. */
private fun guideX(time: Long, start: Long): Dp = GUIDE_HALF_HOUR * ((time - start).toFloat() / HALF_HOUR)

/** The half-hour marks over the time line. */
@Composable
internal fun OsGuideRuler(
    now: Long,
    modifier: Modifier = Modifier,
    shift: Long = 0L,
    /** The time looked at, lit further along the line than its own; 0 for none. */
    look: Long = 0L,
    /** The rows have the focus: the keys that move the line stand at its two ends, where each leads. */
    keys: Boolean = false
) {
    val start = guideFrom(now, shift)
    Row(modifier.fillMaxWidth().height(22.dp)) {
        // (Left goes to the groups, or back towards now with the line moved on; one wording each)
        Box(Modifier.width(GUIDE_CELL).fillMaxHeight()) {
            if (keys) com.lumera.app.os.OsKeyHint(
                "\u25C0", if (shift > 0L || look > now) "Earlier" else "Groups and search",
                wordColor = Color.White.copy(alpha = 0.62f), small = true
            )
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().osBoardFlip(start, row = { 0 }, hinge = false) { wide ->
            // (between one half hour's words and the next's)
            val half = GUIDE_HALF_HOUR.toPx()
            val zone = java.util.TimeZone.getDefault().getOffset(start)
            val first = Math.floorDiv(start + zone + HALF_HOUR - 1, HALF_HOUR) * HALF_HOUR - zone
            (0..(wide / half).toInt() + 1).map { (first - start).toFloat() / HALF_HOUR * half + it * half - 34.dp.toPx() }.filter { it > 0f && it < wide }
        }) {
            val w = maxWidth
            val xNow = guideX(now, start)
            // The first whole or half hour on the line, in the TV's own time
            val zone = java.util.TimeZone.getDefault().getOffset(start)
            val first = Math.floorDiv(start + zone + HALF_HOUR - 1, HALF_HOUR) * HALF_HOUR - zone
            for (i in 0..(w / GUIDE_HALF_HOUR).toInt() + 1) {
                val mark = first + i * HALF_HOUR
                val x = guideX(mark, start)
                // A mark too near either end to read whole is left out, and so is one the now pill
                // would sit on: "19:11" covered "19:00"
                val nearest = if (shift > 0L) 130.dp else 24.dp
                // (the pill runs from 22 dp before now to about 18 after it: a mark is left out
                // only where its words would touch it, so "22:00" nine minutes on stays, critic
                // film round 25: at 52 dp either side the ruler jumped from 21:51 to 22:30)
                // (and 24 dp clear of it either way: "07:30" stood 11 px off the "07:20" pill,
                // critic film round 32)
                // (15 dp clear, 20 px: at 24 the half hour after now went missing for eight
                // minutes of every half hour, and the first mark stood 300 px off the pill, critic
                // film round 35; the pill reaches 22 dp back and 24 on, a mark 17 dp either way)
                if (x + 30.dp > w || nearest > x || (shift == 0L && (x - xNow).value in -56f..56f)) continue
                // Centred on its half hour, a short tick under it, so "20:30" reads at 20:30
                Text(
                    hhmm(mark),
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    // (one line 16 sp tall, so the tick under it stays clear of its colon: at 22 dp
                    // the tick ran into it and "04:00" read "04;00", critic film round 18)
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.offset(x = x - 30.dp).width(60.dp)
                )
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = x - 0.5.dp)
                        .size(width = 1.dp, height = 3.dp)
                        .background(Color.White.copy(alpha = 0.35f))
                )
            }
            // Now, as a small pill on the line (moved on later, the day it shows at the line's start)
            // (past midnight the day itself, "Tomorrow · from 01:00": the times alone read as
            // tonight's, critic film round 29)
            if (shift > 0L) Text(
                "${osGuideDayWord(start, now) ?: "Later"}  ·  from ${hhmm(start)}",
                color = com.lumera.app.os.OsOn.lit,
                // (the ruler's own size and line, so it stands on the marks' baseline: at 12 sp
                // on its own line it sat 8 px under "11:30", critic film round 63)
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.offset(x = (-2).dp)
            ) else Box(
                Modifier
                    .offset(x = xNow - 22.dp, y = (-1).dp)
                    .clip(RoundedCornerShape(50))
                    .background(com.lumera.app.os.OsOn.lit)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                // (a line of its own height, on the marks' baseline: on the style's taller line the
                // digits stood 13 px under the pill's top and 1 over its foot, critic film round 65)
                Text(hhmm(now), color = Ink, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        // (over the rows' own "›", what it says of every one of them)
        Spacer(Modifier.width(3.dp))
        Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            if (keys) com.lumera.app.os.OsKeycap("\u25B6", minWidth = 24.dp, small = true)
        }
    }
}

/** What is on now on the channel in focus, large: its name, time, how far in, what follows. */
@Composable
internal fun OsGuideHero(
    channel: IptvChannel?,
    programmes: List<Programme>?,
    now: Long,
    modifier: Modifier = Modifier,
    shift: Long = 0L,
    /** The time looked at ([guideRight]). */
    look: Long = 0L,
    /** A due reminder stands beside it: "Next" is left out, as cut to a stub it said nothing. */
    narrow: Boolean = false
) {
    // With the line moved later, what is on at its start (the plate the row in focus lights)
    val at = guideAt(now, shift, look)
    val nowNext = remember(programmes, at) { programmes?.nowNext(at) }
    val on = nowNext?.now
    val next = nowNext?.next
    // (OS: a match on now has its score by its name, as the banner has it, critic film round 37)
    val matchOn = if (!com.lumera.app.os.NeonOs.active) null else on?.takeIf { it.isOn(now) && OsTeams.teamsOf(it.title).size == 2 }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(matchOn?.title, matchOn?.start) {
        if (matchOn == null) return@LaunchedEffect
        while (true) {
            OsLiveScore.games(context)
            kotlinx.coroutines.delay(OsLiveScore.everyMs.coerceAtLeast(30_000L))
        }
    }
    val score = matchOn?.let { OsLiveScore.of(it.title, OsLiveScore.seen, now, it.start, it.stop) }
    // (three lines with air between them: the group, the programme, and its channel and times on
    // one line; the channel had a line of its own and the story a fifth, 5 to 10 px apart, whole-OS
    // critic round 62. The story is a press away, in the channel's menu and on its banner)
    // (the room it has: a size found too large while the groups stood beside it stayed small once they
    // were gone, and the same match was written in two sizes, critic film round 71)
    var room by remember { mutableStateOf(0) }
    Column(modifier.fillMaxWidth().onSizeChanged { room = it.width }.padding(top = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // (a size smaller before it is cut: beside the groups the hero read "SHL: Luleå –
            // Frölu…", critic film round 48)
            val heroTitle = on?.title ?: channel?.name ?: " "
            var titleSmaller by remember(heroTitle, room) { mutableStateOf(false) }
            Text(
                heroTitle,
                color = Color.White,
                fontSize = if (titleSmaller) 22.sp else 26.sp,
                lineHeight = 29.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { r -> if (r.hasVisualOverflow && !titleSmaller) titleSmaller = true },
                modifier = Modifier.weight(1f, fill = false)
            )
            // (OS on the box: the programme being kept says so, in the red of LIVE, critic film
            // round 23: nothing on the guide's head told that SHL Studio was recording)
            if (com.lumera.app.BuildConfig.NEON_OS && channel != null && on != null && LiveRecordings.has(channel.id, on.start)) {
                Spacer(Modifier.width(12.dp))
                OsRecChip(LiveRecordings.isRecording(channel.id, on.start))
            }
            if (score != null) {
                Spacer(Modifier.width(14.dp))
                OsScoreChip(score)
            }
        }
        Spacer(Modifier.height(6.dp))
        // (every word in it on a 19 sp line in a 21 dp row: on the theme's 24 sp line the row's 20 dp
        // cut the g and y of "Next … City Lights Quiz" off, critic film round 22)
        Row(Modifier.height(21.dp), verticalAlignment = Alignment.CenterVertically) {
            if (channel != null) {
                Text(
                    "${channel.number}  \u00B7  ${channel.said}".uppercase(),
                    color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 190.dp)
                )
                Spacer(Modifier.width(16.dp))
            }
            if (on != null && on.start > now) {
                // later: when it starts (the day too, once it is another), and how soon
                Text("${osGuideDayWord(on.start, now)?.let { "$it  " } ?: ""}${hhmm(on.start)} – ${hhmm(on.stop)}", color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 19.sp)
                Spacer(Modifier.width(12.dp))
                val wait = ((on.start - now + 59_999L) / 60_000L).coerceAtLeast(1)
                // (in the cyan the banner and the reminder say it in, critic film round 19)
                Text(if (wait >= 60) "Starts in ${wait / 60} h ${wait % 60} min".replace(" 0 min", "") else "Starts in $wait min", color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), fontSize = 15.sp, lineHeight = 19.sp)
            } else if (on != null) {
                Text("${hhmm(on.start)} – ${hhmm(on.stop)}", color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 19.sp)
                Spacer(Modifier.width(12.dp))
                // (the bar gives way when the hero is narrow, beside a due reminder, never the words:
                // "1 h 4 min left" lost its "left" and read as a length, critic film round 20)
                // (on a track you can see, as the banner's bar: the fill alone said nothing of how far
                // in it was, critic film round 21)
                // (its track always one width, so "left" stays put: with the weight not filling, the bar
                // was only as wide as its fill and "left" slid along with it, critic film round 22)
                Progress(
                    on.progress(now),
                    if (narrow) Modifier.weight(1f).widthIn(max = 84.dp) else Modifier.width(84.dp),
                    track = 0.24f
                )
                Spacer(Modifier.width(12.dp))
                // As the Top Shelf writes it: "1 h 4 min left", "42 min left"
                Text(leftOf(on.stop - now), color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, softWrap = false)
            }
            // (beside a due reminder only when nothing is on: there "Next 15:01 · Hock…" was cut to a
            // stub and took the bar's room, critic film round 21)
            // (whole or not at all, else its time alone: in the narrow hero beside the groups it was
            // cut to "26 min left." with its dot read as a full stop, critic film round 48)
            // (with room for a good part of it, the name cut rather than gone: "Next 02:28" stood
            // alone beside 140 px of nothing, critic film round 67)
            if (next != null && !(narrow && on != null)) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                val roomy = maxWidth >= 165.dp
                var nextStep by remember(next.title, next.start, constraints.maxWidth) { mutableStateOf(0) }
                if (nextStep < 2) Text(
                    (if (on != null) "     " else "") + "Next ${hhmm(next.start)}" + if (nextStep == 0) "  ·  ${next.title}" else "",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = if (roomy) TextOverflow.Ellipsis else TextOverflow.Clip,
                    onTextLayout = { r -> if (!roomy && r.hasVisualOverflow && nextStep < 2) nextStep++ }
                )
            }
            if (on == null && next == null && channel != null) {
                Text("No guide for this channel", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp, lineHeight = 19.sp)
            }
        }
    }
}

/** One channel: its cell, then its programmes on the time line. */
@Composable
internal fun OsGuideRow(
    modifier: Modifier = Modifier,
    channel: IptvChannel,
    /** The country it is from, where this list has more than one ([OsChannelNames]). */
    country: String? = channel.country,
    programmes: List<Programme>?,
    now: Long,
    favourite: Boolean,
    last: Boolean,
    /** The household's own team plays on it ([OsMyTeam]): it stands first and says why. */
    team: Boolean = false,
    /** Still playing on in the guide's window, with sound: "WATCHING", as the channel list says it. */
    playingOn: Boolean = false,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onHold: () -> Unit,
    /** How far past now the time line starts (Right moves it on) */
    shift: Long = 0L,
    /** The time looked at ([guideRight]): what is on then is the programme the plate lights. */
    look: Long = 0L,
    /** Which row down the board it is ([osBoardFlip]). */
    boardRow: () -> Int = { 0 },
    /**
     * Something over the guide takes OK (a reminder that is due): the row in focus keeps only a
     * faint plate, so the white one is never a second thing OK would act on (critic film round 8)
     */
    held: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    // (held while a reminder is due: at .6, so where Back returns to still shows, critic film
    // round 19: at .22 the row in focus all but went)
    // (read only while the row is drawn: read as it is composed, every one of its twelve frames
    // composed the row that got the focus and the one that lost it, all their programmes with them,
    // and with Down held that was most of the box's frame: the speed critic, round 24)
    val litNow = animateFloatAsState(if (focused) (if (held) 0.6f else 1f) else 0f, tween(if (focused) 200 else 150), label = "guideLit")
    val lit by litNow
    val litAtAll by remember(litNow) { androidx.compose.runtime.derivedStateOf { litNow.value > 0f } }
    val litMostly by remember(litNow) { androidx.compose.runtime.derivedStateOf { litNow.value > 0.5f } }
    val start = guideFrom(now, shift)
    // The time the row is about: now, or with the line moved later the start of the line, so the
    // plate in focus lands on what is on then (critic round 3: after Right only the channel lit)
    val at = guideAt(now, shift, look)
    // (the tail of a programme that began before the line, left with under 44 dp of it, is left
    // out, and the one after it reaches back to the line's start as [lead] below: a blank stub
    // at the row's start read as something broken, critic film round 28; never the one on at
    // the row's time, which the plate in focus names)
    val shows = remember(programmes, start, at) {
        val window = programmes.orEmpty().filter { it.stop > start && it.start < start + GUIDE_REACH }
        val stub = window.firstOrNull { it.start < start && guideX(it.stop, start) < 44.dp && !it.isOn(at) && window.any { o -> o.start >= it.stop } }
        if (stub == null) window else window.filter { it !== stub }
    }
    var visibleEnd by remember { androidx.compose.runtime.mutableLongStateOf(Long.MAX_VALUE) }
    // The first programme, when the guide has nothing for the few minutes before it at the line's
    // start: its block reaches back to the start, so the row never opens on a hole too narrow to
    // say "nothing" (critic round 17)
    val lead = remember(shows, start) {
        shows.minByOrNull { it.start }?.takeIf { it.start > start + 60_000L && guideX(it.start, start) < 70.dp }
    }
    fun opens(p: Programme) = if (p === lead) start else p.start
    // A programme that begins just before the line's end shows only as a sliver there (under
    // 40 dp): it is left out, and the programme before it runs on to the line's end, so the row
    // never ends on a thin empty box before its chevron (round 26) and every row's end cell stands
    // in one straight column (round 27: the end cell reaching back made a ragged edge).
    // [tailOf] is that sliver's programme for a line [w] px wide.
    fun tailOf(w: Float, half: Float, most: Float): Programme? {
        if (w <= 0f) return null
        val ends = start + (w / half * HALF_HOUR).toLong()
        val p = shows.filter { opens(it) < ends && it.stop > ends }.maxByOrNull { opens(it) } ?: return null
        val seen = w - (opens(p) - start).toFloat() / HALF_HOUR * half
        return if (seen in 0.5f..most) p else null
    }
    /** Whether [p] is the programme just before the sliver [tail], and so runs on to the line's end. */
    fun runsOn(p: Programme, tail: Programme?) =
        tail != null && p !== tail && kotlin.math.abs(p.stop - opens(tail)) <= 60_000L
    val cellShape = RoundedCornerShape(12.dp)
    // With nothing on now to light, the channel cell is the ice-white plate itself
    val solid = remember(shows, at) { shows.none { it.isOn(at) } }
    val cellOn = if (solid) Ice else Color.White.copy(alpha = 0.17f)
    Row(
        modifier
            .fillMaxWidth()
            // (52 dp, 4 apart: six rows under the time line, as a TV guide shows them; at 56 and a
            // taller head four showed, critic film round 17)
            .height(GUIDE_ROW)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .okPress(onClick, onHold)
            .focusable()
            .semantics { contentDescription = channel.said },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The channel: a lighter glass in focus with white writing; the one ice-white plate in the
        // row is the programme on now, which OK plays. Narrow (number, a small logo, the name), so
        // the time line has the width for the titles
        Row(
            Modifier
                .width(GUIDE_CELL - 8.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    val s = 1f + 0.03f * lit
                    scaleX = s
                    scaleY = s
                }
                .clip(cellShape)
                .drawBehind { drawRect(lerp(Color.White.copy(alpha = 0.07f), cellOn, lit)) }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.widthIn(min = 24.dp)) {
                LitText(
                    "${channel.number}",
                    color = { lerp(Color.White.copy(alpha = 0.55f), if (solid) Ink.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.8f), lit) },
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    softWrap = false
                )
                // (from where, under its number: before the name it was all one read of the row,
                // whole-OS critic rounds 63 and 64)
                if (country != null) LitText(
                    country,
                    color = { lerp(Color.White.copy(alpha = 0.4f), if (solid) Ink.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.66f), lit) },
                    fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, maxLines = 1, softWrap = false
                )
            }
            Spacer(Modifier.width(6.dp))
            // (no logo, no box of initials: its room goes to the name, which takes two lines there,
            // whole-OS critic round 63: "SE: Channel …" beside a box saying "SCH")
            val pictured = channel.logo.isNotBlank()
            if (pictured) {
                Box(
                    Modifier
                        .size(width = 44.dp, height = 30.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .drawBehind { drawRect(lerp(Color.White.copy(alpha = 0.08f), if (solid) Ink.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.14f), lit)) },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = channel.logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(3.dp)
                    )
                }
                Spacer(Modifier.width(9.dp))
            } else Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                LitText(
                    channel.name + (if (favourite) "  ★" else ""),
                    color = { lerp(Color.White.copy(alpha = 0.92f), if (solid) Ink else Color.White, lit) },
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = if (playingOn || last || team) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                // (the channel watched last says so in a word under its name: a bare cyan dot said
                // nothing, whole-OS round 56; beside the name it cut it, "Hockey … LAST", round 24)
                // (grey, not cyan: cyan names the one thing featured, here the programme on now,
                // critic film round 28)
                // ("WATCHING" while it still plays on in the window, as the channel list says it:
                // the one playing behind the guide was "LAST WATCHED" there, critic film round 31)
                // (WATCHING the channel list's own chip, cyan on the glass and navy on the white
                // plate: grey capitals here and a chip there read as two marks, critic film round 32)
                // (and whose team it is beside it, on the very channel where both are true, where there is
                // room: the chip took its place, critic film round 70)
                if (playingOn) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .height(14.dp)
                        .drawBehind { drawRoundRect(lerp(com.lumera.app.os.OsOn.lit, if (solid) Color(0xFF0A1F3A) else com.lumera.app.os.OsOn.lit, lit), cornerRadius = CornerRadius(3.dp.toPx())) }
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LitText(
                        "WATCHING",
                        color = { lerp(Color(0xFF06223A), if (solid) Color.White else Color(0xFF06223A), lit) },
                        fontSize = 8.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, maxLines = 1, softWrap = false
                    )
                }
                if (team && !pictured) LitText(
                    "YOUR TEAM",
                    color = { lerp(Color(0xFF7CC4FF), if (solid) com.lumera.app.os.OsOn.ink else Color(0xFFA9D8FF), lit) },
                    modifier = Modifier.padding(start = 8.dp),
                    fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1, softWrap = false
                )
                } else if (team) LitText(
                    "YOUR TEAM",
                    color = { lerp(Color(0xFF7CC4FF), if (solid) com.lumera.app.os.OsOn.ink else Color(0xFFA9D8FF), lit) },
                    fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1, softWrap = false
                ) else if (last) LitText(
                    "LAST WATCHED",
                    color = { lerp(Color.White.copy(alpha = 0.55f), if (solid) Ink.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.8f), lit) },
                    // (a hair tighter: in the narrow column it read "LAST WA…", critic film round 32)
                    fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, maxLines = 1, softWrap = false
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // The programmes, each a block from its start to its end, half an hour always as wide;
        // the one on now reads brighter and fills to where it has got. In the row in focus it is
        // the lit one, an ice-white plate with dark writing like the channel cell (OK plays it)
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                // (turned as the line moves, and as this channel's guide comes in)
                .osBoardFlip(start to (programmes == null), boardRow) { wide ->
                    val half = GUIDE_HALF_HOUR.toPx()
                    val tail = tailOf(wide, half, 56.dp.toPx())
                    shows.filter { it !== tail }.flatMap { p ->
                        listOfNotNull(opens(p), p.stop.takeIf { !runsOn(p, tail) }).map { (it - start).toFloat() / HALF_HOUR * half }
                    }.filter { it > 0f && it < wide }
                }
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val half = GUIDE_HALF_HOUR.toPx()
                    val tail = tailOf(w, half, 56.dp.toPx())
                    val gap = 3.dp.toPx()
                    val r = CornerRadius(10.dp.toPx())
                    fun x(time: Long) = (time - start).toFloat() / HALF_HOUR * half
                    if (shows.isEmpty()) {
                        drawRoundRect(Color.White.copy(alpha = 0.04f + 0.04f * lit), size = Size(w, h), cornerRadius = r)
                    } else {
                        // Where the guide has nothing, a faint empty block rather than a hole in the row
                        var from = start
                        fun hole(a: Long, b: Long) {
                            val x0 = x(a).coerceAtLeast(0f)
                            val x1 = x(b).coerceAtMost(w)
                            // only its outline: an empty cell filled like a programme read as one with no name;
                            // a narrow one not at all (a small empty box at the start of a row read as missing)
                            if (x1 - x0 > 70.dp.toPx()) drawRoundRect(
                                Color.White.copy(alpha = 0.05f + 0.03f * lit),
                                topLeft = Offset(x0 + gap / 2 + 0.5f, 0.5f), size = Size(x1 - x0 - gap - 1f, h - 1f), cornerRadius = r,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                            )
                        }
                        for (p in shows.sortedBy { it.start }) {
                            if (opens(p) > from + 60_000L) hole(from, opens(p))
                            from = maxOf(from, p.stop)
                        }
                        if (x(from) < w) hole(from, start + GUIDE_REACH)
                    }
                    for (p in shows) {
                        val x0 = x(opens(p)).coerceAtLeast(0f)
                        val x1 = if (runsOn(p, tail)) w else x(p.stop).coerceAtMost(w)
                        // A sliver too thin for a title (a programme cut by the start of the line) is left out
                        if (x1 - x0 < 14.dp.toPx()) continue
                        // (and one cut by the end: the programme before it runs on over its place)
                        if (p === tail) continue
                        val onNow = p.isOn(now)
                        val plate = if (p.isOn(at)) lit else 0f
                        // a block too narrow for its name (the tail of one that began before the line)
                        // recedes, so it never reads as an empty box with its title missing (under
                        // 90 dp: one that starts in it says only when, critic film round 7)
                        // (one that starts on the line has its name from 48 dp: title, then when,
                        // as every block, critic film round 17)
                        val back = p.start < start
                        val nameless = x1 - x0 < (if (back) GUIDE_TITLED_BACK else GUIDE_TITLED).toPx()
                        val base = (if (onNow) 0.13f else 0.06f) * (if (nameless && !onNow) 0.5f else 1f)
                        drawRoundRect(
                            lerp(Color.White.copy(alpha = base + 0.06f * lit), Ice, plate),
                            topLeft = Offset(x0 + gap / 2, 0f), size = Size(x1 - x0 - gap, h), cornerRadius = r
                        )
                        // (what has been shown no longer sits a shade darker: the bar and the now
                        // line say it already, three ways was one too many, critic film round 9)
                        // (one that began before the line says so in its words, "‹ Name", where it
                        // has room for them, else it is an empty block: a lone "‹" read as a
                        // missing name, critic film round 18)
                        if (onNow) {
                            // How far it has got: a thin bar along its foot, under the words (a wash
                            // ending at now drew an edge through the title): cyan on the glass, dark on the plate
                            val left = x0 + gap / 2 + 12.dp.toPx()
                            val right = x1 - gap / 2 - 12.dp.toPx()
                            val bar = (if (plate > 0.5f) 3 else 2).dp.toPx()
                            // (8 dp clear under the words, which sit up from the foot for it: at
                            // 7 dp up it struck through "1 h 4 min left", critic round 3)
                            val y = h - bar - 5.dp.toPx()
                            if (right > left) {
                                drawRoundRect(lerp(Color.White.copy(alpha = 0.1f), Ink.copy(alpha = 0.12f), plate), topLeft = Offset(left, y), size = Size(right - left, bar), cornerRadius = CornerRadius(bar / 2))
                                // (filled on the guide's own time line, up to the now line: filled by
                                // the programme's share across a cell cut at the guide's start, the
                                // fills stopped short of the line, critic film round 4)
                                val fill = (x(now) - left).coerceIn(0f, right - left)
                                if (fill > 0f) drawRoundRect(lerp(com.lumera.app.os.OsOn.lit.copy(alpha = 0.75f), Ink.copy(alpha = 0.55f), plate), topLeft = Offset(left, y), size = Size(fill, bar), cornerRadius = CornerRadius(bar / 2))
                            }
                        }
                    }
                    // Now, across every row: bright in the gaps between the rows, and only a faint
                    // trace over the programmes, so it never cuts through their titles
                    val xn = x(now) - 1f
                    if (xn < 0f || xn > w) return@drawBehind
                    val line = com.lumera.app.os.OsOn.lit.copy(alpha = 0.85f)
                    drawRect(line, topLeft = Offset(xn, -6.dp.toPx()), size = Size(2f, 6.dp.toPx()))
                    drawRect(line, topLeft = Offset(xn, h), size = Size(2f, 6.dp.toPx()))
                    // and on into the row above and below its words, so now reads as one line down
                    // the guide (critic round 1: only stubs showed) without striking a title
                    // (round 3: it ran through "Shibuya After Dark"); not on the white plate of the
                    // row in focus, whose bar says it there
                    // (round 7: at .5 and 13 dp up from the foot it read as running on through
                    // "1 h 19 min left": .4, and only as high as the programme's own bar)
                    val faint = line.copy(alpha = 0.4f * (1f - lit))
                    drawRect(faint, topLeft = Offset(xn, 0f), size = Size(2f, 4.dp.toPx()))
                    drawRect(faint, topLeft = Offset(xn, h - 9.dp.toPx()), size = Size(2f, 9.dp.toPx()))
                }
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val w = maxWidth
                // (where the window ends in time, for the row end's bell)
                val endsAt = start + (w / GUIDE_HALF_HOUR * HALF_HOUR).toLong()
                androidx.compose.runtime.SideEffect { if (visibleEnd != endsAt) visibleEnd = endsAt; guideSpan = endsAt - start }
                val density = androidx.compose.ui.platform.LocalDensity.current
                val tail = with(density) { tailOf(constraints.maxWidth.toFloat(), GUIDE_HALF_HOUR.toPx(), 56.dp.toPx()) }
                // The programme in focus, on a block too narrow for its whole name and when: it
                // stands over the next on a plate as wide as its words, as YouTube TV's guide
                // does, so the focus never reads "Hockey Hi…" (critic film round 17); the block
                // under it starts its words past the plate (round 18: Overtime lost its name)
                val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                val textStyle = androidx.compose.material3.LocalTextStyle.current
                val lifted = if (litAtAll && !held) shows.firstOrNull { it !== tail && it.isOn(at) } else null
                val liftLength = lifted?.let { lp ->
                    val mins = ((lp.stop - lp.start) / 60_000L).toInt()
                    if (mins >= 60) "${mins / 60} h ${mins % 60} min".replace(" 0 min", "") else "$mins min"
                }
                val liftTitle = lifted?.let { lp -> (if (lp.start < start) "‹  " else "") + lp.title }
                val liftLine = lifted?.let { lp -> if (lp.isOn(now)) leftOf(lp.stop - now) else "${hhmm(lp.start)}  ·  $liftLength" }
                // where the plate stands and how wide, or none when the block holds its words
                val liftBox: Pair<Dp, Dp> = run {
                    var a = 0.dp
                    var b = 0.dp
                    if (lifted != null && liftTitle != null && liftLine != null) {
                        val lx0 = guideX(opens(lifted), start).coerceAtLeast(0.dp)
                        val lx1 = if (runsOn(lifted, tail)) w else guideX(lifted.stop, start).coerceAtMost(w)
                        val lw = lx1 - lx0
                        if (lw in 14.dp..GUIDE_LIFT) {
                            val words = with(density) {
                                maxOf(
                                    measurer.measure(liftTitle, textStyle.merge(androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))).size.width,
                                    measurer.measure(liftLine, textStyle.merge(androidx.compose.ui.text.TextStyle(fontSize = 12.sp))).size.width + (if (LiveReminders.has(channel.id, lifted.start)) 15.dp.roundToPx() else 0)
                                ).toDp()
                            }
                            val room = (w - lx0 - 3.dp).coerceAtLeast(lw - 3.dp)
                            val hi = maxOf(minOf(room, 300.dp), lw - 3.dp)
                            a = lx0 + 1.5.dp
                            b = (words + 28.dp).coerceIn(lw - 3.dp, hi)
                        }
                    }
                    a to b
                }
                val liftAt = liftBox.first
                val liftW = liftBox.second
                val coverTo = if (liftW > 0.dp) liftAt + liftW else 0.dp
                // (a stretch the guide has nothing for says so: two blank outlined cells read as
                // something missing to load, whole-OS round 56)
                if (shows.isNotEmpty()) {
                    val gaps = buildList {
                        var from = start
                        for (p in shows.sortedBy { it.start }) {
                            if (opens(p) > from + 60_000L) add(from to opens(p))
                            from = maxOf(from, p.stop)
                        }
                        if (guideX(from, start) < w) add(from to start + GUIDE_REACH)
                    }
                    for ((a, b) in gaps) {
                        val gx0 = guideX(a, start).coerceAtLeast(0.dp)
                        val gx1 = guideX(b, start).coerceAtMost(w)
                        if (gx1 - gx0 < 110.dp) continue
                        Text(
                            "No information",
                            color = Color.White.copy(alpha = 0.34f),
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .offset(x = gx0)
                                .width(gx1 - gx0)
                                .fillMaxHeight()
                                .padding(start = 12.dp, end = 8.dp)
                                .wrapContentHeight(Alignment.CenterVertically)
                        )
                    }
                }
                for (p in shows) {
                    if (p === tail) continue
                    val x0 = guideX(opens(p), start).coerceAtLeast(0.dp)
                    val x1 = if (runsOn(p, tail)) w else guideX(p.stop, start).coerceAtMost(w)
                    // (a block the plate in focus stands over keeps its words where its time is,
                    // under the plate, back in sight as the focus leaves: started past the plate,
                    // "Overtime 17:45" stood at 17:58 on the ruler, critic film round 23)
                    // (but a block left blank under it read as a programme gone, "City Lights Quiz"
                    // vanished, round 24: its words start past the plate while it stands there,
                    // with their own start time under them, when there is room for them)
                    val under = p !== lifted && coverTo > x0 && coverTo < x1
                    val tx0 = if (under) coverTo + 12.dp else x0
                    val bw = x1 - tx0
                    if (under && bw < 64.dp) continue
                    val back = p.start < start
                    val onNow = p.isOn(now)
                    // (the light's plate is under it)
                    val onAt = p.isOn(at)
                    val reminded = LiveReminders.has(channel.id, p.start)
                    // One template on every block wide enough for it: the name, cut to fit (with
                    // "‹" before it when it began before the line), over when it starts or how
                    // long it has left (a bell before that when a reminder is set); narrower, the
                    // block alone (critic film rounds 17 and 18)
                    val narrow = bw < GUIDE_NAMED
                    // (too narrow for more than four letters of a name, a block says when it
                    // starts, in the words under every block's name, at the block's own start, so
                    // it does not read as the ruler's: "Ski J…", "Rob…", "Worl…" said nothing,
                    // critic film round 25; the name is in the head once the row is in focus)
                    if (!back && !under && bw < GUIDE_TIME_ONLY) {
                        // (from 54 dp, where "04:06" fits whole: at 40 it was cut to "04:0", critic film round 28)
                        if (bw >= 54.dp) LitText(
                            if (onNow) leftOf(p.stop - now) else hhmm(p.start),
                            color = { lerp(Color.White.copy(alpha = 0.56f), Ink.copy(alpha = 0.78f), if (onAt) lit else 0f) },
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .offset(x = tx0)
                                .width(bw)
                                .fillMaxHeight()
                                .padding(start = 9.dp, end = 3.dp, bottom = 9.dp)
                                .wrapContentHeight(Alignment.CenterVertically)
                        )
                        continue
                    }
                    // (a tail too narrow for its name says it began before the line, a "‹" alone:
                    // empty, the 07:00–07:08 tails read as holes in the guide, critic film round 31)
                    // (with room, its start too, "‹ 10:41"; under 40 dp the tint alone: a lone "‹"
                    // in a 55 dp cell broke the guide's own rule for narrow cells, critic film round 33)
                    // (and between 44 and 56 dp its start alone, as every narrow cell says it: a
                    // lone "‹" said nothing, critic film round 60; under 44 dp the tint alone)
                    if (back && !under && bw < GUIDE_TITLED_BACK) {
                        if (bw >= 44.dp) LitText(
                            if (bw >= 56.dp) "\u2039 " + hhmm(p.start) else hhmm(p.start),
                            color = { lerp(Color.White.copy(alpha = 0.56f), Ink.copy(alpha = 0.78f), if (onAt) lit else 0f) },
                            fontSize = if (bw >= 56.dp) 12.sp else 11.sp,
                            lineHeight = 15.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .offset(x = tx0)
                                .width(bw)
                                .fillMaxHeight()
                                .padding(start = if (bw >= 56.dp) 9.dp else 6.dp, bottom = 9.dp)
                                .wrapContentHeight(Alignment.CenterVertically)
                        )
                        continue
                    }
                    if (bw < (if (back && !under) GUIDE_TITLED_BACK else GUIDE_TITLED)) continue
                    Column(
                        Modifier
                            .offset(x = tx0)
                            .width(bw)
                            .fillMaxHeight()
                            // (up off the foot, where the programme's bar runs)
                            .padding(start = if (narrow) 9.dp else 12.dp, end = if (narrow) 6.dp else 12.dp, bottom = 9.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        // One line; at half an hour to 200 dp only a really long title needs the dots
                        OsGuideTitle(
                            (if (back && !under) "‹  " else "") + p.title,
                            color = { lerp(Color.White.copy(alpha = if (onNow) 0.96f else 0.74f), Ink, if (onAt) lit else 0f) },
                            fontSize = if (narrow) 13.sp else 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = if (onNow && !narrow) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // (OS on the box: a red mark on a programme being kept or set to be:
                            // a dot while it records, a ring when set, a dot in a ring for every
                            // time, critic film round 26)
                            // (and a kept airing a small grey play mark, critic film round 27)
                            val recKind = if (!com.lumera.app.BuildConfig.NEON_OS) null
                                else if (LiveRecordings.has(channel.id, p.start)) osRecKind(channel.id, p)
                                else if (LiveRecordings.isKept(channel.id, p.start)) 'k' else null
                            if (recKind != null) {
                                OsRecMark(recKind, onPlate = onAt && litMostly)
                                Spacer(Modifier.width(5.dp))
                            }
                            if (reminded) {
                                androidx.compose.material3.Icon(
                                    Icons.Filled.Notifications,
                                    contentDescription = "Reminder set",
                                    tint = if (onAt && litMostly) com.lumera.app.os.OsOn.ink else com.lumera.app.os.OsOn.lit,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                            }
                            LitText(
                                if (onNow) leftOf(p.stop - now) else hhmm(p.start),
                                color = { lerp(Color.White.copy(alpha = 0.5f), Ink.copy(alpha = 0.78f), if (onAt) lit else 0f) },
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (lifted != null && liftW > 0.dp) {
                    Column(
                        Modifier
                            .offset(x = liftAt)
                            .width(liftW)
                            .fillMaxHeight()
                            // (floating over the block after it, on a soft shadow)
                            .graphicsLayer {
                                alpha = lit
                                shadowElevation = 10.dp.toPx() * lit
                                shape = RoundedCornerShape(10.dp)
                                clip = false
                            }
                            .background(Ice, RoundedCornerShape(10.dp))
                            // (a programme on now keeps its bar on the plate, as the wide blocks do:
                            // the lifted plate hid it, critic film round 19)
                            .drawBehind {
                                if (lifted.isOn(now) && lifted.stop > lifted.start) {
                                    val bar = 3.dp.toPx()
                                    val left = 12.dp.toPx()
                                    val right = size.width - 12.dp.toPx()
                                    val y = size.height - bar - 5.dp.toPx()
                                    if (right > left) {
                                        drawRoundRect(Ink.copy(alpha = 0.12f), topLeft = Offset(left, y), size = Size(right - left, bar), cornerRadius = CornerRadius(bar / 2))
                                        val share = ((now - lifted.start).toFloat() / (lifted.stop - lifted.start)).coerceIn(0f, 1f)
                                        drawRoundRect(Ink.copy(alpha = 0.55f), topLeft = Offset(left, y), size = Size((right - left) * share, bar), cornerRadius = CornerRadius(bar / 2))
                                    }
                                }
                            }
                            .padding(start = 12.dp, end = 12.dp, bottom = if (lifted.isOn(now)) 8.dp else 3.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        Text(
                            liftTitle.orEmpty(),
                            color = Ink,
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // (the plate in focus says it is being kept too: it hid the block's
                            // mark, critic film round 26)
                            val liftedKind = if (!com.lumera.app.BuildConfig.NEON_OS) null
                                else if (LiveRecordings.has(channel.id, lifted.start)) osRecKind(channel.id, lifted)
                                else if (LiveRecordings.isKept(channel.id, lifted.start)) 'k' else null
                            if (liftedKind != null) {
                                // (the kept mark in the plate's ink: white on the white plate it was
                                // gone, leaving the line under the name indented, critic film round 28)
                                OsRecMark(liftedKind, onPlate = true)
                                Spacer(Modifier.width(5.dp))
                            }
                            if (LiveReminders.has(channel.id, lifted.start)) {
                                androidx.compose.material3.Icon(
                                    Icons.Filled.Notifications,
                                    contentDescription = "Reminder set",
                                    tint = com.lumera.app.os.OsOn.ink,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                liftLine.orEmpty(),
                                color = Ink.copy(alpha = 0.78f),
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                if (shows.isEmpty()) Text(
                    "No guide",
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp)
                )
            }
        }
        // Every row ends on a small cell of its own with a chevron on to what comes later (round
        // 25: a chevron inside the last programme on some rows, in a sliver of its own on others)
        if (shows.isNotEmpty()) {
            // (a reminder set for a programme past the window's edge shows as a bell on this cell,
            // so the one just set is seen to have taken, critic film round 19)
            val laterBell = programmes.orEmpty().any { p -> p.start >= visibleEnd && LiveReminders.has(channel.id, p.start) }
            // (and a recording set past it as its red mark: the row of an airing set every time
            // for 02:40 ended bare, critic film round 27)
            val laterRec = if (!com.lumera.app.BuildConfig.NEON_OS) null
                else programmes.orEmpty().firstOrNull { p -> p.start >= visibleEnd && LiveRecordings.has(channel.id, p.start) }?.let { osRecKind(channel.id, it) }
            val marked = laterBell || laterRec != null
            // (when the first of them starts, for the chip that says so)
            val laterAt = if (!marked) 0L else programmes.orEmpty().filter { p ->
                p.start >= visibleEnd && (LiveReminders.has(channel.id, p.start) || (com.lumera.app.BuildConfig.NEON_OS && LiveRecordings.has(channel.id, p.start)))
            }.minOfOrNull { it.start } ?: 0L
            Spacer(Modifier.width(3.dp))
            Box(
                Modifier
                    // (a mark set later widens the row's own end cell to hold it and its time: a
                    // chip over the last programme hid that programme's time, critic film round 38)
                    .width(if (marked) 64.dp else 28.dp)
                    .fillMaxHeight()
                    .drawBehind {
                        drawRoundRect(
                            Color.White.copy(alpha = 0.05f + 0.04f * lit),
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(10.dp.toPx())
                        )
                        val cx = if (marked) size.width - 13.dp.toPx() else size.width / 2f + 1.dp.toPx()
                        val cy = size.height / 2f
                        val k = 4.5.dp.toPx()
                        val chevron = androidx.compose.ui.graphics.Path().apply {
                            moveTo(cx - k * 0.5f, cy - k)
                            lineTo(cx + k * 0.5f, cy)
                            lineTo(cx - k * 0.5f, cy + k)
                        }
                        drawPath(
                            chevron, Color.White.copy(alpha = 0.4f + 0.14f * lit),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                        )
                    }
            ) {
                // (a chip of its own at the end of the last cell seen, the mark and when, the
                // chevron's cell keeping the chevron alone: squeezed in over it, the bell and the
                // ring read as part of the way on, critic film round 36)
                // (now inside the cell, on its left, the mark over when, the chevron on its right)
                if (marked) Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(40.dp)
                ) {
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (laterRec != null) OsRecMark(laterRec)
                        if (laterBell) androidx.compose.material3.Icon(
                            Icons.Filled.Notifications,
                            contentDescription = "Reminder later",
                            tint = com.lumera.app.os.OsOn.lit,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    if (laterAt != 0L) {
                        Spacer(Modifier.height(3.dp))
                        Text(hhmm(laterAt), color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}


/** How a programme is being kept: 'r' recording now, 'e' set by an every-time rule, 's' set. */
internal fun osRecKind(channelId: String, p: Programme): Char = when {
    LiveRecordings.isRecording(channelId, p.start) -> 'r'
    LiveRecordings.follows(channelId, p.title) -> 'e'
    else -> 's'
}

/**
 * The guide's small red mark of a recording: a dot (now), a ring (set), a dot in a ring (every
 * time); 'k', a kept airing, the dot with a white tick in it.
 */
@Composable
internal fun OsRecMark(kind: Char, modifier: Modifier = Modifier, onPlate: Boolean = false) {
    // (kept: 13 dp in the red of the others: a 10 dp grey tray was unreadable at three metres
    // and unlike the row's own red marks, critic film round 31)
    androidx.compose.foundation.Canvas(modifier.size(if (kind == 'k') 12.dp else if (kind == 'e') 10.dp else 8.dp)) {
        val r = size.minDimension / 2f
        when (kind) {
            // (kept: a tray, what is in Recordings; a ▶ beside LIVE and LAST WATCHED read as
            // "playing here", and ▶ is Play's alone, critic film round 29)
            // (now the red dot of a recording with a white tick in it, recorded and kept: the tray
            // read as a battery or a stop sign, critic film rounds 33 and 34)
            'k' -> {
                drawCircle(OsRecRed, r)
                val st = 1.6.dp.toPx()
                drawPath(
                    androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width * 0.28f, size.height * 0.52f)
                        lineTo(size.width * 0.44f, size.height * 0.68f)
                        lineTo(size.width * 0.73f, size.height * 0.36f)
                    },
                    Color.White,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(st, join = androidx.compose.ui.graphics.StrokeJoin.Round, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }
            'r' -> drawCircle(OsRecRed, r)
            's' -> drawCircle(OsRecRed, r - 0.75.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            else -> {
                drawCircle(OsRecRed, r - 0.6.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                drawCircle(OsRecRed, r * 0.45f)
            }
        }
    }
}

/** "● REC" (being kept now) or "● SET" (to be kept), in the red of LIVE. */
@Composable
internal fun OsRecChip(now: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.RoundedCornerShape(50))
            .border(1.dp, OsRecRed.copy(alpha = 0.55f), androidx.compose.foundation.shape.RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(7.dp).background(OsRecRed, androidx.compose.foundation.shape.CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(if (now) "REC" else "SET", color = Color.White.copy(alpha = 0.92f), fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
    }
}

/** LIVE's red, for what is being recorded. */
internal val OsRecRed = Color(0xFFFF3B5C)

/**
 * Where a guide title cut to fit ends: on its last whole word with one "…" after it, never a
 * space and then the dots ("The …", "Paper …"); and when little more than a leading The, A or An
 * fits, the title without it ("Long…"), critic film rounds 23 and 43.
 */
internal fun osCutTitle(title: String, visible: Int): String? {
    if (visible >= title.length) return null
    val article = Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE).find(title)
    val kept = title.take(visible.coerceAtLeast(0)).trimEnd()
    // (under three letters of the title's own after the article, "The Lo…", the article goes)
    if (article != null && kept.length - article.value.length < 3) {
        val rest = title.substring(article.value.length)
        return osWholeWords(rest, visible.coerceAtLeast(1))?.let { it + "\u2026" }
    }
    val words = osWholeWords(title, visible) ?: return null
    // (a whole word that is the article alone gives way to the rest, "Long…")
    if (article != null && words.equals(article.value.trim(), ignoreCase = true)) {
        return osWholeWords(title.substring(article.value.length), visible)?.let { it + "\u2026" }
    }
    return words + "\u2026"
}

/**
 * The first [visible] letters of [text] back to its last whole word, as the multiview's captions
 * cut: "Ocean…", "Dune: Part…", not "Ocean D…" (critic film round 43), its dash or colon left off;
 * a single word too long for the room is cut inside it, else nothing would show.
 */
internal fun osWholeWords(text: String, visible: Int): String? {
    val kept = text.take(visible.coerceAtLeast(0)).trimEnd()
    if (kept.isEmpty()) return null
    val tail = charArrayOf('\u2013', '\u2014', '-', ':', ',', ';', '\u00B7', ' ')
    val atBoundary = visible >= text.length || text[visible].isWhitespace() || text.getOrNull(visible - 1)?.isWhitespace() == true
    if (atBoundary) return kept.trimEnd(*tail).ifEmpty { kept }
    val space = kept.lastIndexOf(' ')
    if (space > 0) {
        val whole = kept.substring(0, space).trimEnd(*tail)
        if (whole.count { it.isLetterOrDigit() } >= 3) return whole
    }
    return kept
}

/**
 * Words whose [color] is asked for each time they are drawn: one that fades (a row's light coming
 * and going) draws them anew, never composes them. Else as `Text`.
 */
@Composable
internal fun LitText(
    text: String,
    color: () -> Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    letterSpacing: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
    onTextLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null
) {
    val style = androidx.compose.material3.LocalTextStyle.current
        .merge(fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight, letterSpacing = letterSpacing)
    androidx.compose.foundation.text.BasicText(
        text, modifier, style, onTextLayout, overflow, softWrap, maxLines, 1,
        androidx.compose.ui.graphics.ColorProducer { color() }
    )
}

/** A guide block's one-line title, cut by [osCutTitle] instead of the platform's dots. */
@Composable
internal fun OsGuideTitle(
    title: String,
    color: () -> Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    lineHeight: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier
) {
    var cut by remember(title) { mutableStateOf<String?>(null) }
    // (the width it was cut for: a block that grew once it had settled kept "Studio: Ma…" where
    // the whole name now fitted, critic film round 24)
    var cutFor by remember(title) { mutableStateOf(-1) }
    LitText(
        cut ?: title,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
        onTextLayout = { r ->
            val room = r.layoutInput.constraints.maxWidth
            if (cut != null && room != cutFor) cut = null
            else if (cut == null && r.isLineEllipsized(0)) {
                cut = osCutTitle(title, r.getLineEnd(0, visibleEnd = true))
                cutFor = room
            }
        }
    )
}

