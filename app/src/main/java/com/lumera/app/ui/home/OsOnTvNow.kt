package com.lumera.app.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.lumera.app.livetv.IptvChannel
import com.lumera.app.livetv.OsMyTeam
import com.lumera.app.livetv.OsTeams
import com.lumera.app.livetv.Programme
import com.lumera.app.livetv.hhmm
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.motion.osNeonRim
import com.lumera.app.ui.theme.GlassFamily
import com.lumera.app.ui.theme.themed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A programme on now on one of the household's channels, and the one after it. */
internal data class OsLiveNow(val channel: IptvChannel, val show: Programme, val next: Programme?, /** The household's own team plays. */ val mine: Boolean = false)

/** Not for a film home: an adult channel or one with nothing named on. */
private val osHiddenGroups = Regex("(?i)adult|xxx|18\\+|porn")

/**
 * Neon Tokyo OS: what is on now across the household's channels, for the film home's "On TV now"
 * row (Google TV and YouTube TV put live programmes beside the catalog, critic film round 36):
 * the household's own team first ([OsMyTeam]), then other matches (a programme naming two sides,
 * "SHL: Luleå – Frölunda"), then by channel number.
 */
internal fun osOnTvNow(
    channels: List<IptvChannel>,
    guide: Map<String, List<Programme>>,
    now: Long,
    max: Int = 10,
    mine: OsMyTeam.Mine = OsMyTeam.Mine()
): List<OsLiveNow> {
    val on = ArrayList<OsLiveNow>()
    for (c in channels.sortedBy { it.number }) {
        if (osHiddenGroups.containsMatchIn(c.group) || osHiddenGroups.containsMatchIn(c.name)) continue
        val shows = guide[c.epgId] ?: continue
        val at = shows.indexOfFirst { it.isOn(now) }
        if (at < 0) continue
        val show = shows[at]
        if (show.title.isBlank() || show.title.length < 2) continue
        on += OsLiveNow(c, show, shows.getOrNull(at + 1), mine = mine.any && mine.plays(show.title))
    }
    val (matches, rest) = on.partition { OsTeams.teamsOf(it.show.title).isNotEmpty() }
    return (matches.sortedByDescending { it.mine } + rest).take(max)
}

/**
 * [osOnTvNow] for the film home, looked at again each minute. Worked out away from the main thread:
 * every channel of the service is gone through (fifteen thousand with a big one), which stopped the
 * page once a minute (the speed critic, round 22).
 */
@Composable
internal fun rememberOnTvNow(minute: Long): List<OsLiveNow> {
    val context = androidx.compose.ui.platform.LocalContext.current
    val live = com.lumera.app.livetv.LiveTv
    val state by live.state.collectAsState()
    val guide = com.lumera.app.livetv.seenGuide(afterMs = 2_500L)
    LaunchedEffect(Unit) {
        delay(2_500)
        if (live.state.value !is com.lumera.app.livetv.LiveTv.State.Ready && withContext(Dispatchers.IO) { live.source(context) } != null) {
            runCatching { live.load(context) }
        }
    }
    val channels = when (val l = state) {
        is com.lumera.app.livetv.LiveTv.State.Ready -> l.channels
        is com.lumera.app.livetv.LiveTv.State.Failed -> l.channels
        else -> emptyList()
    }
    // (back from a channel or a title: the row at once as it stood, the focus finds its tile there)
    val on by androidx.compose.runtime.produceState(lastOnTv.second.takeIf { minute - lastOnTv.first in 0..2 }.orEmpty(), channels, guide, minute) {
        // (the guide let go of behind Home, on its way back: the row stays as it stood)
        if (guide.isEmpty() && live.guideLetGo) return@produceState
        value = if (channels.isEmpty() || guide.isEmpty()) emptyList()
        else withContext(Dispatchers.Default) { osOnTvNow(channels, guide, System.currentTimeMillis(), mine = OsMyTeam.mine(context)) }
        lastOnTv = minute to value
    }
    return on
}

/** The row as last worked out, and in which minute. */
private var lastOnTv: Pair<Long, List<OsLiveNow>> = 0L to emptyList()

/** "5 min left", "1 h 12 min left": the end of a programme on now, as the guide says it. */
internal fun osLeftWords(stop: Long, now: Long): String {
    val min = ((stop - now + 59_999L) / 60_000L).coerceAtLeast(1L)
    return if (min < 60L) "$min min left" else if (min % 60L == 0L) "${min / 60L} h left" else "${min / 60L} h ${min % 60L} min left"
}

/** The tile in focus, for the hero: the programme it shows. */
internal object OsOnTvFocus {
    var live by mutableStateOf<OsLiveNow?>(null)
    const val ROW_ID = "os_on_tv_now"

    /** The score of [l]'s match, live or just over, or null. */
    fun scoreOf(l: OsLiveNow, now: Long): com.lumera.app.livetv.OsLiveScore.Score? =
        com.lumera.app.livetv.OsLiveScore.of(l.show.title, com.lumera.app.livetv.OsLiveScore.seen, now, l.show.start, l.show.stop)
}

/**
 * A match's score in a tile's own size and ink: "2 – 1" in a small pill after its name (the banner
 * alone had it, critic film round 37).
 */
@Composable
private fun TileScore(score: com.lumera.app.livetv.OsLiveScore.Score, ink: Color, size: Int = 14) {
    Row(
        Modifier
            // (navy, as every other score pill, focused or not: slate glass here and pale grey on
            // the white plate, the red dot lost on both, critic film round 44)
            .background(Color(0xE60A1426), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (the live dot the banner's chip has, critic film round 38: one chip, two looks)
        if (score.live) {
            Box(Modifier.size(6.dp).background(com.lumera.app.livetv.OsRecRed, CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            score.words,
            fontFamily = GlassFamily,
            fontSize = size.sp,
            lineHeight = (size + 4).sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

/**
 * The film home's "On TV now": a glass tile per programme on now, its channel, name, times and
 * how far it has run; in focus a white plate, as the Watchlist's tiles. OK tunes the channel.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun OsOnTvNowRow(
    list: List<OsLiveNow>,
    startPadding: Dp,
    drawerRequester: FocusRequester,
    now: Long,
    onFocused: (OsLiveNow) -> Unit,
    onTune: (OsLiveNow) -> Unit,
    /** The page's way in, when this row had the focus last: the tile it was on takes it. */
    entry: FocusRequester? = null
) {
    if (list.isEmpty()) return
    val entryAt = remember(list, entry) { list.indexOfFirst { it.channel.id == OsOnTvFocus.live?.channel?.id }.coerceAtLeast(0) }
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = if (entry != null) entryAt else 0)
    // (a match on: SHL asked for its score now and then, as the banner does)
    val context = androidx.compose.ui.platform.LocalContext.current
    val anyMatch = remember(list) { list.any { OsTeams.teamsOf(it.show.title).size == 2 } }
    androidx.compose.runtime.LaunchedEffect(anyMatch) {
        if (!anyMatch) return@LaunchedEffect
        while (true) {
            com.lumera.app.livetv.OsLiveScore.games(context)
            kotlinx.coroutines.delay(com.lumera.app.livetv.OsLiveScore.everyMs.coerceAtLeast(30_000L))
        }
    }
    Column(Modifier.graphicsLayer { clip = false }) {
        Text(
            "On TV now",
            color = Color.White.copy(0.9f),
            style = com.lumera.app.ui.components.NeonType.rowTitle().themed(),
            modifier = Modifier.padding(start = startPadding, bottom = 18.dp)
        )
        // (the tile in focus comes to rest on the row's keyline, as every other row's poster does:
        // under the list's own vertical pivot the first tile slid in behind the rail's shade, CI
        // run 663)
        val keylinePx = with(androidx.compose.ui.platform.LocalDensity.current) { startPadding.toPx() }
        val pivot = remember(keylinePx) { FocusPivotSpec(customOffset = keylinePx, stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(start = startPadding, end = 160.dp, top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            itemsIndexed(list, key = { _, l -> l.channel.id }) { i, l ->
                OnTvTile(
                    l, now, first = i == 0,
                    modifier = Modifier
                        .then(if (i == 0) Modifier.focusProperties { left = drawerRequester } else Modifier)
                        .then(if (entry != null && i == entryAt) Modifier.focusRequester(entry) else Modifier)
                        .onFocusChanged { s ->
                            if (s.isFocused) {
                                android.util.Log.i("NeonFilm", "on tv now: focus ${l.show.title} on ${l.channel.name}")
                                onFocused(l)
                            }
                        },
                    onClick = {
                        android.util.Log.i("NeonFilm", "on tv now: tune ${l.channel.name}")
                        onTune(l)
                    }
                )
            }
        }
        }
    }
}

@Composable
private fun OnTvTile(l: OsLiveNow, now: Long, first: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val lift by animateFloatAsState(if (focused) 1.06f else 1f, label = "onTvLift")
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 180 else 140), label = "onTvGlow")
    val plate by animateColorAsState(if (focused) Color(0xFFEEF3FA) else Color.White.copy(alpha = 0.08f), label = "onTvPlate")
    val ink = if (focused) Color(0xFF0A1426) else Color.White
    val shape = RoundedCornerShape(14.dp)
    val run = l.show.progress(now)
    Box(
        modifier
            // (room kept for the lift, so the tiles beside it move aside and every gap stays
            // whole, as the title page's buttons do: a tile grown into the gap left 5 px, critic
            // film round 37)
            .layout { m, c ->
                val p = m.measure(c)
                val extra = kotlin.math.round(p.width * (lift - 1f)).toInt().coerceAtLeast(0)
                layout(p.width + extra, p.height) { p.place(if (first) 0 else extra / 2, 0) }
            }
            // (300 dp, so the third tile runs on past the screen's edge and the row says there are
            // more channels: three whole tiles ending 12 px short of it read as all there was,
            // critic film round 38)
            // (and as tall as the page has room for: nearly 50 dp of it lay empty under them, critic film
            // round 69)
            .width(312.dp)
            .height(152.dp)
            .graphicsLayer {
                scaleX = lift; scaleY = lift
                if (first) transformOrigin = TransformOrigin(0f, 0.5f)
            }
            // (the one soft light every thing in focus has, critic film round 67)
            .osNeonRim(14.dp, thick = 2.dp) { glow }
            .background(plate, shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0f else 0.14f), shape)
            .clickable(interactionSource = source, indication = null) { onClick() }
            .focusable(interactionSource = source)
            // (how far it has run, a line along the foot as the guide's now line: cyan on glass,
            // navy on the white plate)
            .drawBehind {
                val inset = 16.dp.toPx()
                val y = size.height - 13.dp.toPx()
                val w = (size.width - inset * 2f).coerceAtLeast(0f)
                drawLine(ink.copy(alpha = 0.16f), Offset(inset, y), Offset(inset + w, y), 3.dp.toPx(), StrokeCap.Round)
                drawLine(if (focused) Color(0xFF0A1426) else com.lumera.app.os.OsOn.lit, Offset(inset, y), Offset(inset + w * run, y), 3.dp.toPx(), StrokeCap.Round)
            }
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(com.lumera.app.livetv.OsRecRed, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(
                    (if (l.mine && !focused) "YOUR TEAM  \u00B7  " else "") + "${l.channel.number}  \u00B7  ${l.channel.name.uppercase()}",
                    fontFamily = GlassFamily,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    color = ink.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(9.dp))
            // (scores hidden: the tile leaves it out, the hero's chip says so)
            // (in focus the hero over it says the score, how long is left and whose team it is, larger:
            // the tile leaves them to it and says when the last goal fell, critic film round 70)
            val score = OsOnTvFocus.scoreOf(l, now)?.takeIf { !com.lumera.app.livetv.OsLiveScore.hidden && !focused }
            val lastGoal = if (focused) com.lumera.app.livetv.OsLiveScore.marks(l.show.title, l.show.start, l.show.stop).maxByOrNull { it.at } else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    // (the hero over it has the name, in letters three times as large: with a goal to tell of
                    // the tile tells of that, critic film round 71)
                    if (lastGoal != null) "Last goal  \u00B7  ${listOfNotNull(lastGoal.by?.let { com.lumera.app.livetv.OsLiveScore.spelt(it, l.show.title) }, hhmm(lastGoal.at)).joinToString(" ")}"
                    // (and with none, when it runs: the name stood twice, critic film round 72)
                    // (words, not two clock times: critic film round 73)
                    // (then what comes after: "On until 13:58" over "Next 13:58" said one time twice, critic film round 74)
                    else if (focused) l.next?.let { "Then ${it.title}" } ?: "On until ${hhmm(l.show.stop)}"
                    else l.show.title,
                    fontFamily = GlassFamily,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (score != null) {
                    Spacer(Modifier.width(8.dp))
                    TileScore(score, ink)
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                when {
                    !focused -> "${hhmm(l.show.start)} \u2013 ${hhmm(l.show.stop)}  \u00B7  ${osLeftWords(l.show.stop, now)}"
                    lastGoal != null -> "${hhmm(l.show.start)} \u2013 ${hhmm(l.show.stop)}"
                    l.next != null -> "${hhmm(l.next.start)}  \u00B7  in ${osLeftWords(l.show.stop, now).removeSuffix(" left")}"
                    else -> "Began ${hhmm(l.show.start)}  \u00B7  ${com.lumera.app.livetv.behindOf(now - l.show.start)} ago"
                },
                fontFamily = GlassFamily,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = ink.copy(alpha = if (focused) 0.7f else 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // (and what is on after it: the tiles were half a line of facts over a hole, and the
            // next programme was said for the one in focus alone, critic film round 67)
            l.next?.let { n ->
                Spacer(Modifier.height(12.dp))
                Text(
                    if (focused && lastGoal == null) "Began ${hhmm(l.show.start)}  \u00B7  ${com.lumera.app.livetv.behindOf(now - l.show.start)} ago"
                    else "Next ${hhmm(n.start)}  \u00B7  ${n.title}",
                    fontFamily = GlassFamily,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = ink.copy(alpha = if (focused) 0.56f else 0.46f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** How wide the On TV hero's words run, as far as the other heroes' words. */
private val ON_TV_HERO_TEXT: Dp = 488.dp

/** The hero over "On TV now": the programme in focus, where it is, until when and what comes next. */
@Composable
internal fun OsOnTvHero(l: OsLiveNow, now: Long, modifier: Modifier = Modifier) {
    androidx.compose.runtime.LaunchedEffect(l.channel.id) { android.util.Log.i("NeonFilm", "on tv now: hero ${l.show.title}") }
    // (a film in the corner beside it: smaller, so the name ends clear of it)
    val beside = com.lumera.app.ui.player.os.OsMini.on
    Column(modifier.padding(top = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(com.lumera.app.livetv.OsRecRed, CircleShape))
            Spacer(Modifier.width(9.dp))
            // (the channel stands on the tile in focus right under it, critic film round 70)
            com.lumera.app.ui.components.NeonText(
                if (l.mine) "YOUR TEAM IS ON" else "ON TV NOW",
                style = com.lumera.app.ui.components.NeonType.eyebrow(13.sp).themed()
            )
        }
        Spacer(Modifier.height(8.dp))
        com.lumera.app.ui.components.NeonText(
            text = l.show.title,
            style = com.lumera.app.ui.components.NeonType.display(if (beside) 38.sp else 48.sp).themed(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // (clear of the live window at the right, OsOnTvBackdrop)
            modifier = Modifier.widthIn(max = (if (beside) 448.dp else ON_TV_HERO_TEXT))
        )
        Spacer(Modifier.height(10.dp))
        // (a match on: its score as the banner's chip shows it, at the head of the times line; on
        // a line of its own it pushed the story down onto the row's head, CI run 674)
        Row(Modifier.widthIn(max = (if (beside) 448.dp else ON_TV_HERO_TEXT)), verticalAlignment = Alignment.CenterVertically) {
            OsOnTvFocus.scoreOf(l, now)?.let { score ->
                com.lumera.app.livetv.OsScoreChip(score)
                Spacer(Modifier.width(14.dp))
            }
            Text(
                listOfNotNull(
                    // (no range: the tile in focus under it gives it, and with the score the
                    // line ran out at "SHL Stu…", critic film round 40)
                    // (what comes next stands on each channel's own tile, critic film round 67)
                    osLeftWords(l.show.stop, now)
                ).joinToString("  \u00B7  "),
                fontFamily = GlassFamily,
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        val story = l.show.description.trim()
        if (story.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                story,
                fontFamily = GlassFamily,
                fontSize = 14.sp,
                lineHeight = 17.sp,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(400.dp)
            )
        }
    }
}

/**
 * Behind the hero over "On TV now": the film backdrop that was showing gives way to the night, a
 * glow in the look's light, and the channel in focus playing live and silent in a window at the
 * right where a film's picture stands, as the guide's window does (its logo, or its name, until the
 * first frame; "No picture" for a channel that doesn't play). The window waits for the focus to
 * rest a moment on a tile, so walking along the row tunes nothing, and lets its decoder go once the
 * row is left.
 */
// (an empty gradient beside the words was the only Home hero with nothing at its right, critic film
// round 38: the window is the guide's own, OsGuidePreview, at 288 x 162 dp)
@Composable
internal fun OsOnTvBackdrop(l: OsLiveNow) {
    val night = androidx.compose.material3.MaterialTheme.colorScheme.background
    val light = androidx.tv.material3.MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize()) {
        // (the live picture itself is the backdrop, edge to edge under the hero's fades, as every
        // other hero's still is: a framed window on flat teal read as a widget, critic film round
        // 56; the label over the words carries the live dot, so the window's LIVE chip went too)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(0.65f)
                .fillMaxHeight(0.65f)
                // (faded at its left and foot as the backdrop it covers is, never a dark box)
                .backdropFades(night, mask = true)
                .drawBehind {
                    drawRect(night.copy(alpha = 0.94f))
                    // (a light behind it while the picture comes, so it never stands on black)
                    drawRect(
                        androidx.compose.ui.graphics.Brush.radialGradient(
                            listOf(light.copy(alpha = 0.22f), light.copy(alpha = 0.06f), Color.Transparent),
                            center = Offset(size.width * 0.70f, size.height * 0.39f),
                            radius = size.width * 0.5f
                        )
                    )
                }
        ) {
            com.lumera.app.livetv.OsGuidePreview(
                l.channel,
                active = true,
                big = true,
                bleed = true,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
