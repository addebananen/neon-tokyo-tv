package com.lumera.app.livetv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.ui.components.NeonPalette

/** The night under the OS player's words, the same blue as the film player's shade. */
private val Night = Color(0xFF050B1E)

/** The keyline of the OS's player screens (Home's 55 dp). */
private val Edge = 55.dp

private val Lift = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 12f)

/**
 * Neon Tokyo OS: what is on a channel, along the foot of the picture, in the words of the guide's
 * own hero above its rows, so a channel reads the same in the guide and on the whole screen: the
 * channel in small cyan capitals, the programme as the title, its times with the line of how far
 * it has come and what is left, then what comes next. The logo sits on a plain plate of frost, and
 * the keys are said as every hint in the OS says them, the key in its chip and then the word.
 */
@Composable
internal fun OsLiveBanner(
    channel: IptvChannel,
    programmes: List<Programme>?,
    now: Long,
    favourite: Boolean,
    problem: String?,
    position: Int,
    count: Int,
    /** OK would play what is on from its start (the provider keeps the channel's past). */
    startOver: Boolean = false,
    /** Played from its start: the programme's start, and how far behind live the picture is. */
    fromStart: Long = 0L,
    behindMs: Long = 0L,
    /** Right on the banner looks ahead: 0 what is on, 1 what comes next, 2 the one after... */
    ahead: Int = 0,
    reminded: (Programme) -> Boolean = { false },
    /** A channel number being typed: OK tunes it now, and the keys say so. */
    typed: String = "",
    /** In the channel's past by rewind's steps (instant replay), not from a programme's start. */
    replay: Boolean = false,
    /** The channel keeps its past: rewind steps back along it. */
    replayable: Boolean = false,
    /** Catch-up: 1 OK would play on at 1.25x until live, 2 it is doing so (OK: normal speed). */
    catchUp: Int = 0,
    /** The score of the match on now, from SHL (only while the picture is live). */
    score: OsLiveScore.Score? = null,
    /** A goal just scored, by this side: the chip says it for a few seconds. */
    goalBy: String? = null,
    /** A match whose score is known while the picture is behind live: "SCORE HIDDEN" instead. */
    scoreHeld: Boolean = false,
    /** The goal the picture stands just before: its mark is on the line though it lies ahead. */
    before: OsLiveScore.Goal? = null,
    /** Goals of this match have been seen: OK held lists them. */
    goalsSeen: Boolean = false
) {
    val nowNext = remember(programmes, now) { programmes?.nowNext(now) }
    // (played off the archive: the programme playing, which may be over on live already)
    val played = remember(programmes, fromStart) { if (fromStart != 0L) programmes?.firstOrNull { it.start == fromStart } else null }
    val earlier = played != null && played.stop <= now
    val on = played ?: nowNext?.now
    val next = if (earlier) null else nowNext?.next
    val upcoming = remember(programmes, now) { programmes.orEmpty().filter { it.start > now }.sortedBy { it.start } }
    val later = if (ahead > 0 && problem == null) upcoming.getOrNull(ahead - 1) else null
    // The keys are said on the first few banners only; after that the clock and the place in the
    // list stand alone (critic round 3: three hint chips on every banner)
    val hints = remember { bannersShown++ < 3 }
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                // (deeper over the words: the cyan channel line over a bright orange band read at
                // 2.5:1, critic round 2)
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.25f to Night.copy(alpha = 0.2f),
                    0.55f to Night.copy(alpha = 0.6f),
                    1f to Night.copy(alpha = 0.9f)
                )
            )
            .padding(start = Edge, end = Edge, top = 140.dp, bottom = 44.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            // The plate and the words as one block on the foot: the plate level with the channel
            // line (critic round 3: at the foot it hung below the words; film round 6: tied to the
            // top of the key column, it floated 110 px over a short banner)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            LogoPlate(channel, Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(28.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    buildString {
                        append("${channel.number}  ·  ${channel.said}".uppercase())
                        if (favourite) append("  ·  ★")
                        if (later != null) append(if (ahead == 1) "  ·  NEXT" else "  ·  LATER")
                        if (later != null && reminded(later)) append("  ·  REMINDER SET")
                        // (the speed up here while catching up: on the line by the bar
                        // "Catching up at 1.25× · 58 s behind" ran past the key column and lost
                        // "behind", batch 83 shots)
                        if (later == null && fromStart != 0L) append(if (catchUp == 2) "  ·  CATCHING UP AT 1.25\u00D7" else if (replay) "  ·  REPLAY" else if (earlier) "  ·  FROM EARLIER" else "  ·  FROM THE START")
                    },
                    style = words(13.sp, com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), FontWeight.SemiBold).copy(letterSpacing = 1.4.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        later?.title ?: on?.title ?: channel.name,
                        style = words(30.sp, Color.White, FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    // (a match on now: its score beside its name, as live sport on Apple TV shows it)
                    if (score != null && later == null && on != null && problem == null) {
                        Spacer(Modifier.width(16.dp))
                        OsScoreChip(score, goalBy = goalBy)
                    } else if (com.lumera.app.os.NeonOs.active && score == null && scoreHeld && later == null && on != null && problem == null) {
                        // (behind live a match keeps its chip, its numbers held back as the
                        // guide's "SCORE HIDDEN": they would tell what is still to come)
                        Spacer(Modifier.width(16.dp))
                        OsScoreHiddenChip(live = false)
                    }
                    // (OS on the box: a programme being kept, or set to be, says so beside its name)
                    val kept = later ?: on
                    if (com.lumera.app.BuildConfig.NEON_OS && kept != null && LiveRecordings.has(channel.id, kept.start)) {
                        Spacer(Modifier.width(14.dp))
                        OsRecChip(LiveRecordings.isRecording(channel.id, kept.start))
                    }
                }
                Spacer(Modifier.height(8.dp))
                when {
                    // What is wrong in words, then why and the way on, quieter (critic film round 6:
                    // "Your provider refused this channel (404)" read as a code, with no way on)
                    problem != null -> {
                        Text("This channel isn\u2019t available right now", style = words(15.sp, Color(0xFFFFB4C8), FontWeight.Medium), maxLines = 1)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            liveProblemWhy(problem) + if (count > 1) "  \u00B7  \u25B2 \u25BC for another channel" else "",
                            style = words(14.sp, Color.White.copy(alpha = 0.6f)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // Looking ahead: when it is on, how long until, and what it is
                    later != null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // (with its day, "Tonight 02:42 – 04:12", as the guide's head and its
                            // menu say it, critic film round 44)
                            val dayWord = osDayWord(later.start, now, java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH))
                            Text("$dayWord ${hhmm(later.start)} – ${hhmm(later.stop)}", style = words(15.sp, Color.White.copy(alpha = 0.8f)))
                            Spacer(Modifier.width(14.dp))
                            Text(startsIn(later.start - now), style = words(15.sp, com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), FontWeight.Medium))
                        }
                        later.description.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                it,
                                // (balanced lines, and on to the key column's room: "test." stood
                                // alone on its second line, critic film round 12)
                                style = words(14.sp, Color.White.copy(alpha = 0.62f)).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(0.92f)
                            )
                        }
                    }
                    on != null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${hhmm(on.start)} – ${hhmm(on.stop)}", style = words(15.sp, Color.White.copy(alpha = 0.8f)))
                            Spacer(Modifier.width(14.dp))
                            if (fromStart != 0L && on.start == fromStart) {
                                // (played from its start: the white mark where the picture is, the
                                // cyan to where live is)
                                // (cyan as far as the picture is, the stretch on to live a quieter
                                // white with a cyan tick at live: cyan ahead of the mark read as
                                // already watched, critic film round 7)
                                // (longer, so the way from the start to live reads: at a fifth of
                                // the banner it was a stub, critic film round 29)
                                // (up to 260 dp, short of it where "1 h 4 min behind live" needs
                                // the room beside it on one line: "live" stood alone under "26
                                // min behind", critic film round 30)
                                // (one width in every state, the words after it: as wide as
                                // the words left it, the bar ended 67 px apart between "26 min
                                // behind live" and "Catching up · 58 s behind", critic film
                                // round 32)
                                androidx.compose.foundation.layout.BoxWithConstraints(
                                    Modifier.width(180.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    val barW = maxWidth
                                    val at = on.progress(now - behindMs)
                                    val live = on.progress(now)
                                    Progress(at, Modifier.fillMaxWidth())
                                    // (none ahead of the picture: they would tell what is to come)
                                    OsGoalMarks(on, upTo = if (behindMs <= 0L) Long.MAX_VALUE else now - behindMs, modifier = Modifier.fillMaxWidth(), before = before)
                                    if (live > at) Box(
                                        Modifier
                                            .offset(x = barW * at)
                                            .size(width = barW * (live - at), height = 3.dp)
                                            .background(Color.White.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
                                    )
                                    if (live < 1f) Box(
                                        Modifier
                                            .offset(x = barW * live - 1.dp)
                                            .size(width = 2.dp, height = 10.dp)
                                            .background(com.lumera.app.os.OsOn.lit, RoundedCornerShape(1.dp))
                                    )
                                    Box(
                                        Modifier
                                            .offset(x = barW * at - 5.dp)
                                            .size(10.dp)
                                            .background(Color.White, androidx.compose.foundation.shape.CircleShape)
                                    )
                                }
                            } else Box(Modifier.width(180.dp), contentAlignment = Alignment.CenterStart) {
                                Progress(on.progress(now), Modifier.fillMaxWidth())
                                OsGoalMarks(on, upTo = Long.MAX_VALUE, modifier = Modifier.fillMaxWidth())
                            }
                            Spacer(Modifier.width(14.dp))
                            // (played off the archive: how far behind live the picture is, beside the
                            // bar that shows it, where the pill far up in the corner said it alone,
                            // critic film round 10; live, what is left of it)
                            // (catching up, said so here too and down to the last seconds: under a
                            // minute it fell back to "1 h 4 min left" while still behind, batch 69)
                            if (fromStart != 0L && on.start == fromStart && (behindMs >= 60_000L || catchUp == 2)) androidx.compose.foundation.layout.BoxWithConstraints {
                                val far = if (catchUp == 2) "${osBehindShort(behindMs)} behind live" else "${behindOf(behindMs)} behind live"
                                // (never a time before the programme began: a stream's own start is a little early)
                                val placed = if (catchUp == 2) null else hhmm(now - behindMs).takeIf { now - behindMs >= on.start + 60_000L && it != hhmm(on.start) }?.let { "At $it  \u00B7  $far" }
                                val style = words(15.sp, com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), FontWeight.Medium)
                                val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                                // (the time first to go where both don't fit: "57 min behind liv" was cut,
                                // critic film round 68)
                                val fits = placed != null && measurer.measure(placed, style, softWrap = false, maxLines = 1).size.width <= constraints.maxWidth
                                Text(
                                // (where the picture is, in the match's own time, beside how far behind: in a pill
                                // over the mark it stood on the title's letters, critic film round 67)
                                if (fits && placed != null) placed else far,
                                style = style,
                                maxLines = 1,
                                softWrap = false
                            ) } else Text(leftOf(on.stop - now), style = words(15.sp, Color.White.copy(alpha = 0.8f)))
                        }
                        // What follows on a line of its own, whole (beside the times it was cut to
                        // "Next 09:44 H…", critic round 1)
                        if (next != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Next ${hhmm(next.start)}  ·  ${next.title}",
                                style = words(15.sp, Color.White.copy(alpha = 0.66f)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(0.78f)
                            )
                        }
                        on.description.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                it,
                                // (balanced lines, and on to the key column's room: "test." stood
                                // alone on its second line, critic film round 12)
                                style = words(14.sp, Color.White.copy(alpha = 0.62f)).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(0.92f)
                            )
                        }
                    }
                    next != null -> Text(
                        "Next ${hhmm(next.start)}  ·  ${next.title}",
                        style = words(15.sp, Color.White.copy(alpha = 0.7f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    else -> Text(
                        channel.group.ifBlank { "No guide for this channel" },
                        style = words(15.sp, Color.White.copy(alpha = 0.6f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            }
            Spacer(Modifier.width(32.dp))
            // The time now and where in the list, then the keys, their chips on one left line
            // (critic round 1: no clock, and the right-aligned hints made a ragged column; film
            // round 7: as wide as its words, it stood at another x on every banner)
            // (264 dp left the longest hint some 70 dp short of the screen's right line, the pill and
            // the digits' edge, critic film round 10)
            // (as tall as the clock and three keys, its keys hung from the top: the clock stood at
            // another height for every count of keys, 144 px apart, critic film round 16)
            // (208 dp: the column as wide as its likeliest longest key, "What's on later", so its words end
            // near the right line the digits and the player's buttons keep; at 244 they ended 60 dp
            // short of it, critic film round 17)
            // (as wide as its longest line and set against the screen's right line, so the clock
            // and the longest key end where the digits and the player's buttons do: in 208 dp
            // they stood as a block centred some 140 px short of it, whole-OS round 56; the keys
            // still start on one line inside it)
            Column(
                Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max).widthIn(min = 150.dp).heightIn(min = 136.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Top)
            ) {
                // (the clock on the right line, where a TV keeps it, with "Channel 4 of 10" before
                // it; "4 of 10" alone read as a count of programmes, critic film round 14)
                // (the column as wide as the longest key this channel's banner can say in any of
                // its states, laid out unseen under the clock: as wide as the keys of the moment,
                // the key chips slid 25 px between "Catch up at 1.25×" and "Normal speed", and
                // again looking ahead, critic film round 31)
                // (catch-up said for any channel that can go behind live, not only once behind:
                // live, it was left out and the keys stood 5 px apart, critic film round 32)
                val behindable = catchUp != 0 || replayable || startOver
                val ghosts = remember(behindable, replayable, count > 1) {
                    buildList {
                        add("What\u2019s on later"); add("Cancel reminder"); if (com.lumera.app.os.NeonOs.box) add("Hold to record")
                        if (behindable) add("Catch up at 1.25\u00D7")
                        if (replayable) add("30 s back or ahead")
                        if (count > 1) add("Change channel")
                    }
                }
                Box(Modifier.align(Alignment.End), contentAlignment = Alignment.TopEnd) {
                    Column(Modifier.layout { m, c -> val p = m.measure(c); layout(p.width, 0) {} }) {
                        ghosts.forEach { KeyHint("OK", it) }
                        if (goalsSeen) KeyHint("Hold OK", "Goals so far")
                    }
                Row(verticalAlignment = Alignment.Bottom) {
                    // (with one channel there is nothing to count or change to, whole-OS round 54:
                    // "Channel 1 of 1" and "▲ ▼ Change channel")
                    if (count > 1) {
                        Text("Channel $position of $count", style = words(13.sp, Color.White.copy(alpha = 0.5f)), maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 2.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(hhmm(now), style = words(20.sp, Color.White, FontWeight.SemiBold), maxLines = 1, softWrap = false)
                }
                }
                if (typed.isNotEmpty()) {
                    // (round 8: "OK Start over" stood here while a number waited for OK; round 22:
                    // "OK Go to 4" here and "OK Go now" in the number's box were two keys for one
                    // thing: the box alone says it, the column keeps its height)
                } else if (later != null) {
                    // (looking ahead, the keys say what they do there)
                    KeyHint("OK", if (reminded(later)) "Cancel reminder" else "Remind me")
                    // (and held, Record or Remind, as the title page's On TV button: the hold said
                    // where Change channel stood, which the banner at rest says, critic film
                    // round 49)
                    // (in the keycap every other key of the column has, "Hold OK" as the banner at rest
                    // says it: a round OK under a square one were two marks for one key, whole-OS round 65)
                    // (the box: the Google TV app keeps no recordings)
                    if (com.lumera.app.os.NeonOs.box) KeyHint("Hold OK", "Record")
                    KeyHint("◀ ▶", "Earlier, later")
                } else {
                    // (said on every banner that can: it is the one way to it; then at most two more,
                    // the likeliest first: five keys outweighed the programme, critic film round 16)
                    val keys = buildList {
                        if (startOver) add("OK" to "Start over")
                        if (catchUp == 1) add("OK" to "Catch up at 1.25\u00D7")
                        else if (catchUp == 2) add("OK" to "Normal speed")
                        // (instant replay: said behind live, where it is the way about, and on the
                        // first banners; "30 s back, on" read as a riddle, critic film round 33)
                        // (one set in one order for a live programme, on every banner: OK, ◀◀, ▶,
                        // then ▲▼ where one of those is not; the first banners and the later ones
                        // gave the same match two sets, critic film round 43)
                        if (replayable && fromStart != 0L) add("◀◀ ▶▶" to "30 s back or ahead")
                        else if (replayable) add("◀◀" to "Replay 30 s")
                        // (behind live, Right goes back to it, and the key says so on every banner:
                        // catching up it went from the banner while the picture still ran behind,
                        // critic film batch 69 shots)
                        // (a match with goals behind it: how to come to them, in place of what is on later)
                        if (goalsSeen && fromStart == 0L && behindMs <= 1_000L) add("Hold OK" to "Goals so far")
                        add("▶" to if (fromStart != 0L || behindMs > 1_000L) "Back to live" else "What\u2019s on later")
                        if (count > 1) add("▲ ▼" to "Change channel")
                        if (hints) {
                            if (count > 1) add("◀" to "Channels")
                            if (!goalsSeen) add("Hold OK" to if (favourite) "Remove from favourites" else "Add to favourites")
                        }
                    }
                    // (three, the clock's height kept: a fourth key would grow the banner)
                    keys.take(3).forEach { (key, word) -> KeyHint(key, word) }
                }
            }
        }
    }
}

/** Why a channel isn't playing, as the banner's quieter second line says it. */
internal fun liveProblemWhy(problem: String): String {
    val code = Regex("\\((\\d{3})\\)").find(problem)?.groupValues?.get(1)
    return when {
        problem.startsWith("Your provider refused") ->
            "Your provider turned it away" + (code?.let { " (error $it)" } ?: "")
        else -> "Nothing is coming from it"
    }
}

/** How many channel banners have shown since the app started (their key hints go after three). */
private var bannersShown = 0

@Composable
private fun LogoPlate(channel: IptvChannel, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            // (smaller than the title beside it: at 120 dp the plate outweighed the programme's
            // name, critic film round 11)
            .size(width = 104.dp, height = 58.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.1f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (channel.logo.isNotBlank()) {
            AsyncImage(channel.logo, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
        } else {
            Text(
                osChannelLetters(channel.name).ifBlank { "${channel.number}" },
                style = words(19.sp, Color.White.copy(alpha = 0.86f), FontWeight.Bold).copy(letterSpacing = 1.sp)
            )
        }
    }
}

/** A key in its chip, then the word, as the OS writes every hint. */
@Composable
private fun KeyHint(key: String, word: String, column: Boolean = true) {
    // (in the banner's column every key chip is one width, so the words start on one line,
    // critic film round 5: x 1031 / 1048 / 1071; round 7: the OS's one keycap)
    com.lumera.app.os.OsKeyHint(key, word, shadow = true, slot = if (column) 76.dp else 0.dp)
}

/**
 * Neon Tokyo OS: a channel number being typed on the remote, large in the corner with a cursor
 * for the next digit, and the channel it will tune when the typing stops.
 */
@Composable
internal fun OsLiveDigits(
    typed: String,
    name: String?,
    modifier: Modifier = Modifier,
    on: String? = null,
    /** How long the typing waits before it tunes (the line under the number runs down over it). */
    waitMs: Int = 1_500,
    /** No longer number can match: it tunes in a moment, with no cursor and no key to press. */
    final: Boolean = false
) {
    val shape = RoundedCornerShape(18.dp)
    // (a line under the number that runs down while the box waits, and the key that goes at once,
    // in the box itself: the banner's hint behind it fades, critic film round 21)
    val drain = remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(typed) {
        drain.snapTo(1f)
        drain.animateTo(0f, tween(waitMs, easing = androidx.compose.animation.core.LinearEasing))
    }
    Column(
        modifier
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .clip(shape)
            .background(Night.copy(alpha = 0.82f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.End
    ) {
        Text(
            // (no cursor where no next digit can come: "4_" waited in a line-up of ten, critic
            // film round 32)
            typed + if (typed.length < 4 && !final) "_" else "",
            style = words(40.sp, Color.White, FontWeight.SemiBold),
            maxLines = 1
        )
        androidx.compose.foundation.layout.Box(
            Modifier
                .padding(top = 2.dp, bottom = 6.dp)
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind {
                    // (a white line at .4 shrinking to the right, no track: a cyan bar on its track
                    // looked just like the programme's progress bar below it, critic film round 27)
                    val w = size.width * drain.value
                    drawRoundRect(
                        Color.White.copy(alpha = 0.4f),
                        topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f),
                        size = androidx.compose.ui.geometry.Size(w, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    )
                }
        )
        Text(
            name ?: "No channel with that number yet",
            style = words(14.sp, Color.White.copy(alpha = if (name != null) 0.78f else 0.5f)),
            maxLines = 1
        )
        // (and what is on it, so the number is worth the wait, critic film round 10)
        if (name != null && on != null) Text(
            on,
            style = words(13.sp, Color.White.copy(alpha = 0.56f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 300.dp)
        )
        if (name != null && !final) {
            Spacer(Modifier.height(10.dp))
            com.lumera.app.os.OsKeyHint("OK", "Go now")
        }
    }
}

/**
 * Neon Tokyo OS: a programme the viewer asked to be reminded of is about to start (or has just):
 * what and where, and the keys, on the glass of the digits' chip.
 */
@Composable
internal fun OsLiveReminder(
    reminder: LiveReminders.Reminder,
    now: Long,
    canWatch: Boolean,
    modifier: Modifier = Modifier,
    inSlot: Boolean = false,
    /** Over the guide: Play/Pause tunes to it, as OK stays with the guide's rows. */
    playKey: Boolean = false
) {
    // (in the guide it takes the preview window's own place, filling it, so nothing of the
    // window shows round or through it, critic film round 4; over a channel it floats)
    val shape = RoundedCornerShape(if (inSlot) 12.dp else 18.dp)
    val wait = ((reminder.start - now) / 60_000L).coerceAtLeast(0L)
    Column(
        (if (inSlot) modifier else modifier.widthIn(max = 420.dp))
            .clip(shape)
            // (the navy glass of the OS's menus, its rim lit from above: near-black here read as a
            // hole over the preview, critic film round 11)
            .background(if (inSlot) Brush.verticalGradient(listOf(Color(0xFF142640), Color(0xFF0A1426))) else Brush.verticalGradient(listOf(Night.copy(alpha = 0.86f), Night.copy(alpha = 0.86f))))
            // (a notice, not a focus: a hairline rim, as the guide's rows keep the focus and OK; with
            // the white rim of a focus it took OK from the grid, so an OK meant for a channel tuned
            // the reminder's, critic film round 24)
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0.08f))), shape)
            .padding(horizontal = if (inSlot) 14.dp else 22.dp, vertical = if (inSlot) 9.dp else 16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        val when_ = if (reminder.start > now) (if (wait >= 1) startsIn(reminder.start - now) else "Starting now") else "On now"
        Text(
            // (as the guide writes it, "Starts in 1 h 19 min", not "1 H 19 MIN", critic film round 6;
            // in the guide's window the channel joins this line, so the keys fit under it whole)
            if (inSlot) "$when_  ·  ${reminder.channelName}" else when_,
            style = words(if (inSlot) 13.sp else 15.sp, com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(if (inSlot) 2.dp else 4.dp))
        Text(reminder.title, style = words(if (inSlot) 19.sp else 22.sp, Color.White, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!inSlot) {
            Spacer(Modifier.height(2.dp))
            Text("${hhmm(reminder.start)}  ·  ${reminder.channelName}", style = words(14.sp, Color.White.copy(alpha = 0.72f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(if (inSlot) 6.dp else 12.dp))
        // (in the guide's window the keys fit its width whole: "Dismiss" was cut to "Dismi",
        // critic film round 9)
        Row(horizontalArrangement = Arrangement.spacedBy(if (inSlot) 14.dp else 18.dp)) {
            if (canWatch) { if (playKey) PlayPauseHint("Watch") else KeyHint("OK", "Watch", column = false) }
            KeyHint("Back", "Close", column = false)
        }
    }
}

/**
 * A due reminder over the guide as one line at the head's far end, level with the group's name:
 * "Starts in 1 h 33 min · Hockey Live   Overtime   ▶❚❚ Watch   Back Close". Laid in the head's
 * info column it cut the programme's story and pushed "Next 22:53 · …" out (critic film round 25);
 * over the window it hid the channel looked at (round 19). A notice: a hairline, no focus.
 */
@Composable
internal fun OsLiveReminderLine(reminder: LiveReminders.Reminder, now: Long, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    val wait = ((reminder.start - now) / 60_000L).coerceAtLeast(0L)
    // ("Starts in", as the guide's hero and the menu say it: at the rows' foot now it has the
    // room the head line lacked, critic film round 30)
    val when_ = if (reminder.start > now) (if (wait >= 1) startsIn(reminder.start - now) else "Starting now") else "On now"
    Row(
        modifier
            .widthIn(max = 480.dp)
            .height(46.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF142640), Color(0xFF0A1426))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0.08f))), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(when_, style = words(13.sp, com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), FontWeight.SemiBold), maxLines = 1)
        Spacer(Modifier.width(10.dp))
        // (the programme, its channel on a grey line under it: on one line the channel was the
        // part that gave way, "Overtime · Hocke…", critic film round 31)
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                reminder.title,
                style = words(15.sp, Color.White, FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                reminder.channelName,
                style = words(12.sp, Color.White.copy(alpha = 0.6f)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(14.dp))
        PlayPauseHint("Watch")
        Spacer(Modifier.width(10.dp))
        KeyHint("Back", "Close", column = false)
    }
}

/**
 * The remote's Play/Pause key as the OS's keycap draws a key (28 dp, 8 dp round, the darker lip),
 * its mark drawn, a triangle and two bars, as no font of the box is sure to have them.
 */
@Composable
internal fun PlayPauseHint(word: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val shape = RoundedCornerShape(8.dp)
        Box(
            Modifier
                .height(28.dp)
                .width(42.dp)
                .drawBehind {
                    val r = 8.dp.toPx()
                    drawRoundRect(
                        Color(0xE6050912), topLeft = Offset(0f, 2.dp.toPx()), size = size,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
                    )
                }
                .background(Color(0xFF2B3446), shape)
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                .drawWithContent {
                    val ink = Color.White.copy(alpha = 0.92f)
                    val h = 10.dp.toPx()
                    val top = (size.height - h) / 2f
                    val x0 = (size.width - 20.dp.toPx()) / 2f
                    val tri = androidx.compose.ui.graphics.Path().apply {
                        moveTo(x0, top)
                        lineTo(x0 + 8.dp.toPx(), top + h / 2f)
                        lineTo(x0, top + h)
                        close()
                    }
                    drawPath(tri, ink)
                    val bar = androidx.compose.ui.geometry.Size(2.5.dp.toPx(), h)
                    drawRect(ink, topLeft = Offset(x0 + 12.dp.toPx(), top), size = bar)
                    drawRect(ink, topLeft = Offset(x0 + 17.5.dp.toPx(), top), size = bar)
                }
        )
        Spacer(Modifier.width(8.dp))
        Text(
            word,
            style = LocalTextStyle.current.merge(
                TextStyle(fontSize = 14.sp, color = Color.White.copy(alpha = 0.72f), shadow = Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 8f))
            ),
            maxLines = 1
        )
    }
}

/** A short notice along the top of the picture, on the glass the OS's other notices use. */
@Composable
internal fun OsLiveToast(text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(999.dp)
    Text(
        text,
        style = words(15.sp, Color.White, FontWeight.Medium),
        modifier = modifier
            .clip(shape)
            .background(Night.copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .padding(horizontal = 22.dp, vertical = 10.dp)
    )
}

/**
 * Neon Tokyo OS: a live channel held by Play/Pause, or playing on behind live: a pause mark (or
 * how far behind) and the key that goes back to now.
 */
@Composable
internal fun OsLiveBehind(
    paused: Boolean, behindMs: Long, modifier: Modifier = Modifier, key: Boolean = true, catching: Boolean = false,
    /** The goal the steps back stopped before: whose it is, in its colour. */
    goal: OsLiveScore.Goal? = null,
    /** The match's name in the guide, for the side as it is spelt there. */
    match: String = ""
) {
    val shape = RoundedCornerShape(999.dp)
    val s = (behindMs / 1000L).coerceAtLeast(0L)
    val time = "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    Row(
        modifier
            .clip(shape)
            .background(Night.copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (paused) {
            // two bars, the pause mark
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(width = 4.dp, height = 14.dp).background(Color.White, RoundedCornerShape(1.dp)))
                Box(Modifier.size(width = 4.dp, height = 14.dp).background(Color.White, RoundedCornerShape(1.dp)))
            }
            Spacer(Modifier.width(10.dp))
        }
        if (goal != null) {
            val side = goal.by?.short
            val c = side?.let { goalColour(it) } ?: com.lumera.app.os.OsOn.lit
            Box(
                Modifier.size(9.dp).drawBehind {
                    drawCircle(c.copy(alpha = 0.3f), size.minDimension)
                    drawCircle(c)
                }
            )
            Spacer(Modifier.width(12.dp))
            Text(
                if (goal.by == null) "Before the goal" else "Before ${OsLiveScore.spelt(goal.by, match)}\u2019s goal",
                style = words(15.sp, androidx.compose.ui.graphics.lerp(c, Color.White, 0.45f), FontWeight.SemiBold)
            )
            if (key || paused) Text("  ·  ", style = words(15.sp, Color.White.copy(alpha = 0.6f), FontWeight.Medium))
            else Spacer(Modifier.width(6.dp))
        }
        // (how far behind is the banner's to say while it is up: the two said it in two ways, critic film round 73)
        if (goal == null || key || paused) Text(
            if (paused) "Paused  ·  $time" else if (catching) "Catching up  ·  $time behind" else "$time behind live",
            style = words(15.sp, Color.White, FontWeight.Medium)
        )
        // (the key only while the banner, which says "▶ Back to live" itself, is away: the two
        // said it twice in other words, critic film round 7)
        // (it waits until the banner has left, so the two never show together while it fades)
        AnimatedVisibility(
            visible = key,
            enter = fadeIn(tween(220, delayMillis = 380)) + expandHorizontally(tween(260, delayMillis = 340)),
            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(14.dp))
                KeyHint("▶", "Back to live", column = false)
            }
        }
    }
}

/** "Starts in 25 min", "Starts in 1 h 10 min", as the guide's hero writes it. */
internal fun startsIn(ms: Long): String {
    // (whole minutes up, as [leftOf]: "39 min left" stood over a next one that "Starts in 38 min",
    // critic film round 67)
    val wait = ((ms + 59_999L) / 60_000L).coerceAtLeast(1)
    return if (wait >= 60) "Starts in ${wait / 60} h ${wait % 60} min".replace(" 0 min", "") else "Starts in $wait min"
}

/** "26 min", "1 h 4 min": how far behind live, as the guide writes a length. */
/** "58 s", "3 min", "1 h 4 min": how far behind live while catching up, seconds under a minute. */
internal fun osBehindShort(ms: Long): String = if (ms < 60_000L) "${(ms / 1000L).coerceAtLeast(1)} s" else behindOf(ms)

internal fun behindOf(ms: Long): String {
    val m = (ms / 60_000L).coerceAtLeast(1)
    return if (m >= 60) "${m / 60} h ${m % 60} min".replace(" 0 min", "") else "$m min"
}

/** "1 h 4 min left", "42 min left", as the Top Shelf and the guide write it. */
/**
 * The letters a channel with no logo of its own wears: its words' initials ("HL" for Hockey
 * Live), a one-word name's first three ("SPO" for Sportkanalen), or with a number in its name the
 * first letter and the number ("N24" for News 24), and never letters that read as a label.
 */
internal fun osChannelLetters(name: String): String {
    // (a number in words is a number: "Neon One" is "N1", as "Kanal 5" is "K5"; its initials "NO"
    // read as a word and fell back to "NEO", the one three-letter cut among two-letter ones,
    // critic film round 38)
    val words = name.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        .mapIndexed { i, w -> if (i > 0) NUMBER_WORDS[w.lowercase()] ?: w else w }
    if (words.isEmpty()) return ""
    val number = words.drop(1).firstOrNull { w -> w.all { it.isDigit() } }
    if (number != null && !words.first().all { it.isDigit() }) return (words.first().take(1) + number).take(4).uppercase()
    // (two words or more: their initials, "HL" for Hockey Live; three letters of the first read
    // as a cut-off word, "HOC", "DEE", "NOR", critic film round 37)
    if (words.size > 1) {
        val initials = words.take(3).joinToString("") { it.take(1) }.uppercase()
        if (initials !in LABEL_LETTERS) return initials
        return words.first().take(3).uppercase()
    }
    val one = words.first()
    return (if (one.length <= 4) one else one.take(3)).uppercase()
}

private val NUMBER_WORDS = mapOf(
    "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6",
    "seven" to "7", "eight" to "8", "nine" to "9", "ten" to "10",
    "ett" to "1", "tv\u00e5" to "2", "tre" to "3", "fyra" to "4", "fem" to "5"
)

private val LABEL_LETTERS = setOf("NEW", "TOP", "HOT", "ADS", "OFF", "BET", "NO", "OK", "ON", "GO", "UP", "AD")

internal fun leftOf(ms: Long): String {
    // (whole minutes up, so every place that says it, the banner, the digits box, the list and the
    // guide, agrees: one rounded down and one a clock tick behind said "1 h 2" and "1 h 3", round 12)
    val left = ((ms + 59_999L) / 60_000L).coerceAtLeast(1)
    return if (left >= 60) "${left / 60} h ${left % 60} min left".replace(" 0 min", "") else "$left min left"
}

/** The words of the screen in the face the theme gives every text, with a soft shade under them. */
@Composable
// (lines a third over their size: the theme's own spacing set a story's two lines 2.4 apart,
// critic film round 9)
private fun words(size: androidx.compose.ui.unit.TextUnit, color: Color, weight: FontWeight = FontWeight.Normal) =
    LocalTextStyle.current.merge(TextStyle(fontSize = size, lineHeight = size * 1.35f, color = color, fontWeight = weight, shadow = Lift))

/**
 * Neon Tokyo OS: the channels without leaving the picture. Left while a channel plays lays the
 * list along the left edge on a fall of night: each channel's number, logo, name and what is on
 * it with how far it has come. Up and down move the white plate (the OS's focus), OK tunes in,
 * Back or Right puts the list away. The channel playing carries a small cyan mark.
 */
@Composable
internal fun OsChannelList(
    channels: List<IptvChannel>,
    at: Int,
    playing: Int,
    guide: Map<String, List<Programme>>,
    now: Long,
    isFavourite: (IptvChannel) -> Boolean,
    modifier: Modifier = Modifier
) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (at - 3).coerceAtLeast(0))
    androidx.compose.runtime.LaunchedEffect(at) {
        // The plate keeps a few rows above it, so the list reads around it, not from its top edge
        val first = list.firstVisibleItemIndex
        val seen = list.layoutInfo.visibleItemsInfo.size.coerceAtLeast(6)
        if (at < first + 2 || at > first + seen - 3) list.animateScrollToItem((at - 3).coerceAtLeast(0))
    }
    // (a match on any channel listed: SHL asked for its score now and then, for its line)
    OsScoresWhileMatches(channels, guide, now)
    Box(
        modifier
            .fillMaxSize()
            .background(
                // Night under the whole list, rows' ends and bars included, softening only past
                // them (critic round 2: the bars at the rows' ends sat on the bare picture)
                Brush.horizontalGradient(
                    0f to Night.copy(alpha = 0.92f),
                    0.5f to Night.copy(alpha = 0.86f),
                    0.6f to Night.copy(alpha = 0.6f),
                    0.74f to Color.Transparent
                )
            )
    ) {
        // (the list ends above the key hints, its last row fading out: in the first CI shots the
        // rows ran on under "OK Watch")
        Column(Modifier.width(560.dp).fillMaxSize().padding(start = Edge, top = 48.dp, end = 24.dp, bottom = 88.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // (a section's heading in the OS's quiet small caps, as SUBTITLES and PICTURE & SOUND are)
                Text("CHANNELS", style = words(12.sp, Color.White.copy(alpha = 0.6f), FontWeight.Medium).copy(letterSpacing = 1.2.sp))
                Spacer(Modifier.weight(1f))
                // (in the banner's words, "Channel 3 of 10", critic film round 18)
                Text("Channel ${at + 1} of ${channels.size}", style = words(13.sp, Color.White.copy(alpha = 0.5f)))
            }
            Spacer(Modifier.height(14.dp))
            androidx.compose.foundation.lazy.LazyColumn(
                state = list,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
                userScrollEnabled = false,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(0.84f to Color.Black, 1f to Color.Transparent),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    }
            ) {
                items(channels.size, key = { channels[it].id + "#" + it }) { i ->
                    ChannelLine(channels[i], guide[channels[i].epgId], now, chosen = i == at, playing = i == playing, favourite = isFavourite(channels[i]))
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = Edge, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // (on the channel already playing OK only closes the list: it said "Watch", critic film
            // round 19)
            KeyHint("OK", if (at == playing) "Keep watching" else "Watch", column = false)
            KeyHint("Back", "Close", column = false)
        }
    }
}

@Composable
private fun ChannelLine(channel: IptvChannel, programmes: List<Programme>?, now: Long, chosen: Boolean, playing: Boolean, favourite: Boolean) {
    val nowNext = remember(programmes, now) { programmes?.nowNext(now) }
    val on = nowNext?.now
    // (the channel in focus says what comes next too, "Next 05:36 · Studio: Matchday", on a
    // taller plate: the list gave only what is on now, critic film round 19)
    val next = if (chosen) nowNext?.next else null
    val shape = RoundedCornerShape(14.dp)
    val ink = if (chosen) Color(0xFF0A1726) else Color.White
    Row(
        Modifier
            .fillMaxWidth()
            // (58 dp: seven channels show, not five, critic film round 5)
            .height(if (next != null) 76.dp else 58.dp)
            .clip(shape)
            .background(if (chosen) Color(0xF2F4F9FF) else Color.Transparent)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${channel.number}",
            style = words(15.sp, ink.copy(alpha = if (chosen) 0.78f else 0.5f), FontWeight.Medium).copy(shadow = null),
            modifier = Modifier.width(34.dp)
        )
        Box(
            Modifier
                .size(width = 56.dp, height = 32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (chosen) Color(0x140A1726) else Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            if (channel.logo.isNotBlank()) {
                AsyncImage(channel.logo, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(5.dp))
            } else {
                Text(
                    osChannelLetters(channel.name),
                    style = words(12.sp, ink.copy(alpha = 0.8f), FontWeight.Bold).copy(shadow = null)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    channel.said + if (favourite) "  ★" else "",
                    style = words(17.sp, ink, FontWeight.SemiBold).copy(shadow = null),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // (the household's own team on it, as the guide says it, critic film round 69)
                if (channel.id in OsMyTeam.led) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "YOUR TEAM",
                        style = words(10.sp, if (chosen) com.lumera.app.os.OsOn.ink else Color(0xFF7CC4FF), FontWeight.Bold).copy(letterSpacing = 1.sp, lineHeight = 10.sp, shadow = null),
                        maxLines = 1, softWrap = false
                    )
                }
                // the one on screen says so in a word (critic round 3: a bare cyan dot said nothing)
                if (playing) {
                    Spacer(Modifier.width(10.dp))
                    // a small chip, navy on the white focus and cyan on the glass, so the word
                    // reads at a glance on either (critic film round 5: teal on white was faint)
                    // (a fixed 18 dp, centred on the name: the words' own line height stood it 40 px
                    // tall from the plate's top edge, critic film round 6)
                    Box(
                        Modifier
                            .height(18.dp)
                            .background(if (chosen) Color(0xFF0A1F3A) else com.lumera.app.os.OsOn.lit, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "WATCHING",
                            style = words(10.sp, if (chosen) Color.White else Color(0xFF06223A), FontWeight.SemiBold).copy(letterSpacing = 1.2.sp, lineHeight = 10.sp, shadow = null),
                            maxLines = 1
                        )
                    }
                }
            }
            if (on != null) {
                Spacer(Modifier.height(1.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // (a match on: its score after its name, grey, where matches are compared,
                    // critic film round 38: only the banner had it)
                    val score = if (com.lumera.app.os.NeonOs.active && !OsLiveScore.hidden) OsLiveScore.of(on.title, OsLiveScore.seen, now, on.start, on.stop) else null
                    // (the bars in one column at the line's end: after each name they zig-zagged, round 3)
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            on.title,
                            style = words(13.sp, ink.copy(alpha = if (chosen) 0.82f else 0.6f)).copy(shadow = null),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        // (in the small pill the On TV now tiles have, its live dot first: bold
                        // "· 3 – 1" was the one score not in a pill, critic film round 41)
                        if (score != null) {
                            Spacer(Modifier.width(8.dp))
                            Row(
                                Modifier
                                    // (solid navy, as every other score pill: light slate glass
                                    // here, critic film round 45)
                                    .background(Color(0xE60A1426), RoundedCornerShape(50))
                                    .padding(horizontal = 8.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (score.live) {
                                    Box(Modifier.size(5.dp).background(OsRecRed, androidx.compose.foundation.shape.CircleShape))
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    score.words,
                                    style = words(12.sp, Color.White.copy(alpha = 0.94f), FontWeight.Bold).copy(shadow = null, fontFeatureSettings = "tnum"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    // what is left of it in words, then how far it has come, in the ink of the line
                    Text(
                        leftOf(on.stop - now),
                        style = words(12.sp, ink.copy(alpha = if (chosen) 0.78f else 0.5f)).copy(shadow = null),
                        maxLines = 1
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.width(48.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(ink.copy(alpha = 0.16f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(on.progress(now)).background(if (chosen) com.lumera.app.os.OsOn.ink else com.lumera.app.os.OsOn.lit))
                    }
                }
            }
            if (next != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "Next ${hhmm(next.start)}  ·  ${next.title}",
                    style = words(13.sp, ink.copy(alpha = 0.62f)).copy(shadow = null),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Where goals fell in a match on now, as a small light over its line in the scoring side's colour, as far as
 * [upTo]: how the match has gone at a glance, for one who comes in late (critic film round 65). Those
 * the box saw itself. (On the line, white dots read as its knob, and cyan ticks as the tick that says
 * where live is, critic film rounds 66 and 67: over it they are neither.)
 */
@Composable
private fun OsGoalMarks(on: Programme, upTo: Long, modifier: Modifier = Modifier, before: OsLiveScore.Goal? = null) {
    val marks = OsLiveScore.marks(on.title, on.start, on.stop).filter { it.at <= upTo || it == before }
    if (marks.isEmpty() || on.stop <= on.start) return
    val grown = androidx.compose.animation.core.animateFloatAsState(marks.size.toFloat(), tween(420), label = "goalMarks")
    Box(
        modifier.height(10.dp).drawBehind {
            val r = 2.5.dp.toPx()
            marks.forEachIndexed { i, goal ->
                val k = (grown.value - i).coerceIn(0f, 1f)
                if (k <= 0f) return@forEachIndexed
                val x = (size.width * (goal.at - on.start) / (on.stop - on.start)).coerceIn(r, size.width - r)
                // (clear of the line's own knob and its tick at live, whichever stands there)
                val at = androidx.compose.ui.geometry.Offset(x, size.height / 2f - 9.dp.toPx())
                val c = goal.by?.let { goalColour(it.short) } ?: com.lumera.app.os.OsOn.lit
                drawCircle(c.copy(alpha = 0.28f * k), r * 2f, at)
                drawCircle(c, r * k, at)
            }
        }
    )
}
