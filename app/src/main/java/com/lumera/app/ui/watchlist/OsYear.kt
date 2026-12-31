package com.lumera.app.ui.watchlist

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsKeyHint
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.motion.osNeonRim
import com.lumera.app.ui.motion.osNeonRimAt
import com.lumera.app.ui.theme.GlassFamily

/** One title in a month of the year: how many times it stands there (a series' episodes). */
internal data class OsYearTitle(val item: MetaItem, val things: Int)

internal data class OsYearMonth(val films: Int, val episodes: Int, val titles: List<OsYearTitle>) {
    val things: Int get() = films + episodes
}

/** What one profile saw in a year, from this box's own history alone. */
internal data class OsYear(
    val year: Int,
    val films: Int,
    val episodes: Int,
    /** Whole hours seen; null where too many lengths are unknown to say. */
    val hours: Int?,
    val months: List<OsYearMonth>,
    /** The series most of the evenings went to, and its episodes. */
    val most: Pair<String, Int>?,
    /** How late it got at the latest, "02:41". */
    val latest: String?
) {
    val things: Int get() = films + episodes
    val busiest: Int get() = months.indices.maxByOrNull { months[it].things } ?: 0
}

/** The year to look back on: in January the one that just ended. */
internal fun osYearNow(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Int =
    java.time.Instant.ofEpochMilli(now).atZone(zone).let { if (it.monthValue == 1) it.year - 1 else it.year }

/** December and January: the year stands first in its row, the rest of the year last. */
internal fun osYearLeads(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean =
    java.time.Instant.ofEpochMilli(now).atZone(zone).monthValue.let { it == 12 || it == 1 }

/** [rows] as a year; null with less in it than a year is worth looking back on. */
internal fun osYearOf(rows: List<WatchHistoryEntity>, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): OsYear? {
    val year = osYearNow(now, zone)
    // (one begun and left after a few minutes was not seen; the night belongs to the evening before)
    val seen = rows.mapNotNull { r ->
        if (!r.watched && r.progress() < 0.25f) return@mapNotNull null
        val at = java.time.Instant.ofEpochMilli(r.lastWatched - NIGHT_MS).atZone(zone)
        if (at.year != year) null else r to at
    }
    if (seen.size < 5) return null
    fun base(r: WatchHistoryEntity) = r.id.split(":").let { if (it.size >= 3) it.first() else r.id }
    val months = (1..12).map { m ->
        val here = seen.filter { it.second.monthValue == m }.map { it.first }
        OsYearMonth(
            films = here.count { it.type != "series" }, episodes = here.count { it.type == "series" },
            titles = here.groupBy(::base).map { (id, all) ->
                val last = all.maxByOrNull { it.lastWatched }!!
                OsYearTitle(MetaItem(id = id, type = last.type, name = last.title, poster = all.firstNotNullOfOrNull { it.poster?.takeIf { p -> p.isNotBlank() } }), all.size) to last.lastWatched
            }.sortedByDescending { it.second }.map { it.first }
        )
    }
    val known = seen.filter { it.first.duration > 0L && !it.first.isShare }
    val hours = if (known.size * 10 < seen.size * 8) null
        else (known.sumOf { (r, _) -> if (r.watched) r.duration else r.position.coerceAtMost(r.duration) } / 3_600_000L).toInt().takeIf { it > 0 }
    val most = seen.filter { it.first.type == "series" }.groupBy { base(it.first) }
        .maxByOrNull { it.value.size }?.value?.takeIf { it.size >= 3 }?.let { it.last().first.title to it.size }
    // (in the evening's own count 23:00 is 18 h in: before that no night was late)
    val latest = seen.maxByOrNull { it.second.toLocalTime().toSecondOfDay() }
        ?.takeIf { it.second.hour >= 18 }?.second?.plusHours(NIGHT_MS / 3_600_000L)
        ?.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    return OsYear(year, seen.count { it.first.type != "series" }, seen.count { it.first.type == "series" }, hours, months, most, latest)
}

private const val NIGHT_MS = 5L * 3_600_000L

/** "14 films and 52 episodes", a kind with none left out. */
internal fun osYearWords(films: Int, episodes: Int, and: String = " and "): String = listOfNotNull(
    if (films > 0) (if (films == 1) "1 film" else "$films films") else null,
    if (episodes > 0) (if (episodes == 1) "1 episode" else "$episodes episodes") else null
).joinToString(and)

/** The city one's year is: a tower a month, a lit window a film or an episode. */
internal object OsYearCity {
    const val ACROSS = 5
    const val MOST_ROWS = 12

    /** How many floors a month of [things] has: about three windows in five lit, so it reads as a city. */
    fun floors(things: Int): Int = ((things + 2) / 3).coerceIn(2, MOST_ROWS)

    /** Month [m]'s windows in the order they are lit, the same city every time it is seen. */
    fun order(m: Int, floors: Int): List<Int> = (0 until floors * ACROSS).sortedBy { i ->
        var h = (m + 1) * 0x2C1B3C6D + i * 0x9E3779B1.toInt()
        h = h xor (h ushr 15)
        h *= 0x5BD1E995
        h xor (h ushr 13)
    }
}

private val FilmLight = Color(0xFFFFD79A)
private val EpisodeLight = Color(0xFF7FE6FF)
private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

/** A lit window: the how-manieth to come on, a film's or an episode's, and which of the month's titles it is. */
internal class OsYearWindow(val n: Int, val film: Boolean, val title: Int)

private class Tower(val floors: Int, val lit: Map<Int, OsYearWindow>, val lights: Int)

/** Which title each of [month]'s windows stands for, films' and episodes' apart, in the row's order. */
internal fun osYearWindowTitles(month: OsYearMonth, film: Boolean): List<Int> =
    month.titles.flatMapIndexed { i, t -> if ((t.item.type != "series") == film) List(t.things) { i } else emptyList() }

private fun towersOf(year: OsYear): List<Tower> = year.months.mapIndexed { m, month ->
    val floors = OsYearCity.floors(month.things)
    val lights = month.things.coerceAtMost(floors * OsYearCity.ACROSS)
    // (films spread among the episodes, so neither fills one end)
    val films = if (month.things == 0) 0 else (month.films.toFloat() / month.things * lights).let { kotlin.math.ceil(it).toInt() }
    val step = if (films == 0) Int.MAX_VALUE else (lights / films).coerceAtLeast(1)
    var left = films
    val filmOf = osYearWindowTitles(month, film = true)
    val episodeOf = osYearWindowTitles(month, film = false)
    var f = 0
    var e = 0
    Tower(floors, OsYearCity.order(m, floors).take(lights).mapIndexed { n, at ->
        val film = left > 0 && (n % step == 0 || lights - n <= left)
        if (film) left--
        at to OsYearWindow(n, film, (if (film) filmOf.getOrNull(f++) else episodeOf.getOrNull(e++)) ?: -1)
    }.toMap(), lights)
}

/** [tower] standing on [ground] at [x], [w] wide; [near] 0 to 1 how much it is the one looked at. */
private fun DrawScope.tower(tower: Tower, x: Float, ground: Float, w: Float, floor: Float, near: Float, lights: Float, beacon: Boolean, only: Int = -1) {
    val h = tower.floors * floor + floor * 0.9f
    val top = ground - h
    drawRect(
        Brush.verticalGradient(listOf(lerp(Color(0xFF16294A), Color(0xFF25477A), near), Color(0xFF0A1530)), startY = top, endY = ground),
        topLeft = Offset(x, top), size = Size(w, h)
    )
    // the edge the sky catches
    drawRect(Color.White.copy(alpha = 0.14f + 0.2f * near), topLeft = Offset(x, top), size = Size(w, 1.dp.toPx()))
    val gap = w * 0.085f
    val side = w * 0.1f
    val ww = (w - 2 * side - (OsYearCity.ACROSS - 1) * gap) / OsYearCity.ACROSS
    val wh = floor * 0.56f
    for (i in 0 until tower.floors * OsYearCity.ACROSS) {
        val wx = x + side + (i % OsYearCity.ACROSS) * (ww + gap)
        val wy = top + floor * 0.62f + (i / OsYearCity.ACROSS) * floor
        val light = tower.lit[i]
        // (each window comes on by itself, the last just as the evening's done)
        val on = if (light == null) 0f else ((lights * (tower.lights + 4) - light.n) / 4f).coerceIn(0f, 1f)
        if (on < 1f) drawRect(Color.White.copy(alpha = 0.05f), Offset(wx, wy), Size(ww, wh))
        if (on > 0f) {
            val c = if (light!!.film) FilmLight else EpisodeLight
            // (a title in focus: its own windows full, the month's others down, so a window says which
            // evening it was, critic film round 67)
            val its = only < 0 || light.title == only
            val a = if (only < 0) on * (0.5f + 0.5f * near) else if (its) on else on * 0.2f
            if (near > 0f && its) drawRect(c.copy(alpha = 0.16f * on * near), Offset(wx - gap / 2, wy - gap / 2), Size(ww + gap, wh + gap))
            drawRect(c.copy(alpha = a), Offset(wx, wy), Size(ww, wh))
        }
    }
    // the year's tallest carries the red light every tall roof in Tokyo has
    if (beacon) {
        val cx = x + w / 2
        val mast = floor * 1.1f
        drawLine(Color(0xFF3B5682), Offset(cx, top), Offset(cx, top - mast), strokeWidth = 1.5.dp.toPx())
        drawCircle(Color(0xFFFF4A5E).copy(alpha = 0.26f), 5.dp.toPx(), Offset(cx, top - mast))
        drawCircle(Color(0xFFFF6A78), 2.dp.toPx(), Offset(cx, top - mast))
    }
}

/** The year in its row, a ticket's height: the city small, and what it holds. OK opens it. */
@Composable
internal fun OsYearCard(year: OsYear, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val lit = animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 180 else 150), label = "yearLit")
    val towers = remember(year) { towersOf(year) }
    val busiest = year.busiest
    Box(
        modifier
            .width(236.dp)
            .height(OsTickets.HEIGHT)
            .graphicsLayer {
                val s = 1f + 0.045f * lit.value
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .osNeonRim(14.dp) { lit.value }
            .clip(RoundedCornerShape(14.dp))
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF0A1836), Color(0xFF1C2F66), Color(0xFF54346F))))
                val edge = 16.dp.toPx()
                val pitch = (size.width - 2 * edge) / 12f
                towers.forEachIndexed { m, t ->
                    tower(t, edge + m * pitch, size.height, pitch * 0.84f, 6.2.dp.toPx(), 0.45f + 0.55f * lit.value, 1f, m == busiest)
                }
                // (the words' own dark, from the top)
                drawRect(Brush.verticalGradient(listOf(Color(0xE6071024), Color(0x8C071024), Color.Transparent), endY = 74.dp.toPx()))
            }
            .padding(start = 16.dp, end = 14.dp, top = 15.dp)
    ) {
        Column {
            Text("YOUR ${year.year}", fontFamily = GlassFamily, fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = NeonPalette.Cyan.copy(alpha = 0.92f), maxLines = 1)
            Spacer(Modifier.height(5.dp))
            Text(
                osYearWords(year.films, year.episodes, ", "),
                fontFamily = GlassFamily, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.96f), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private val PITCH: Dp = 72.dp
private val TOWER: Dp = 52.dp
private val FLOOR: Dp = 10.dp
private val CITY: Dp = 141.dp
private val POSTER_W: Dp = 90.dp
private val POSTER_H: Dp = 135.dp
private const val POSTERS = 8

/**
 * Neon Tokyo OS: "Your 2026": the year's evenings as a city at night, a tower for each month and a
 * lit window for each film and episode seen, coming on one by one as it opens (Adrian, 30 Dec: a
 * system of one's own, with the things one does not expect). Left and Right walk the months, Up
 * goes to a month's titles, OK opens one. Made from this box's own history, shown to no one else.
 */
@Composable
internal fun OsYearPage(
    year: OsYear,
    name: String,
    /** The month and title it was left on, for the way back from a title's page. */
    at: Pair<Int, Int>?,
    onOpen: (MetaItem, month: Int, title: Int) -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = remember { FocusRequester() }
        val towers = remember(year) { towersOf(year) }
        val busiest = remember(year) { year.busiest }
        var month by remember { mutableIntStateOf(at?.first ?: year.months.indexOfLast { it.things > 0 }.coerceAtLeast(0)) }
        // (-1: the city has the focus, else the title in the month's row)
        var pick by remember { mutableIntStateOf(at?.second ?: -1) }
        // (the evening falls once; back from a title the city is as it was left)
        val evening = remember { Animatable(if (at != null || OsAccess.reduceMotion) 1f else 0f) }
        val come = remember { Animatable(if (at != null) 1f else 0f) }
        LaunchedEffect(Unit) {
            runCatching { focus.requestFocus() }
            android.util.Log.i("NeonFilm", "year: ${year.year}, ${year.films} films, ${year.episodes} episodes, ${year.hours} h")
            come.animateTo(1f, tween(200))
        }
        LaunchedEffect(Unit) { evening.animateTo(1f, tween(EVENING_MS, easing = LinearEasing)) }
        val where = animateFloatAsState(month.toFloat(), tween(170), label = "yearMonth")
        val onCity = animateFloatAsState(if (pick < 0) 1f else 0f, tween(150), label = "yearCity")
        val here = year.months[month]
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = come.value }
                .background(Brush.verticalGradient(0f to Color(0xFF040A18), 0.5f to Color(0xFF0B1A3D), 0.86f to Color(0xFF3A2A62), 1f to Color(0xFF0A1024)))
                .focusRequester(focus)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> { if (pick > 0) pick-- else if (pick < 0 && month > 0) month--; true }
                        Key.DirectionRight -> { if (pick in 0 until here.titles.lastIndex) pick++ else if (pick < 0 && month < 11) month++; true }
                        Key.DirectionUp -> { if (pick < 0 && here.titles.isNotEmpty()) pick = 0; true }
                        Key.DirectionDown -> { pick = -1; true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (e.nativeKeyEvent.repeatCount == 0) {
                                if (pick < 0) { if (here.titles.isNotEmpty()) pick = 0 } else here.titles.getOrNull(pick)?.let { onOpen(it.item, month, pick) }
                            }
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                .padding(start = 48.dp, end = 48.dp, top = 34.dp)
        ) {
            Text(
                (if (name.isBlank()) "YOUR ${year.year}" else "${name.trim()}  \u00B7  ${year.year}").uppercase(),
                fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp,
                color = NeonPalette.Cyan.copy(alpha = 0.92f), maxLines = 1
            )
            Spacer(Modifier.height(4.dp))
            NeonText(osYearWords(year.films, year.episodes), style = NeonType.headline(34.sp, glow = NeonPalette.Cyan), color = Color.White, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(
                listOfNotNull(
                    year.hours?.let { if (it == 1) "1 hour" else "$it hours" },
                    year.most?.let { (t, n) -> "Most of all $t, $n episodes" },
                    year.latest?.let { "Latest night $it" }
                ).joinToString("  \u00B7  "),
                fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(MONTHS[month], fontFamily = GlassFamily, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.95f))
                Spacer(Modifier.width(14.dp))
                val picked = here.titles.getOrNull(pick)
                Text(
                    when {
                        picked != null -> picked.item.name + if (picked.item.type == "series") "  \u00B7  " + osYearWords(0, picked.things) else ""
                        here.things == 0 -> "Nothing watched here"
                        else -> osYearWords(here.films, here.episodes, ", ")
                    },
                    fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(10.dp))
            // (the month's posters, eight across; further ones come in from the right as they are walked to)
            val from = (pick - (POSTERS - 1)).coerceAtLeast(0)
            Row(Modifier.fillMaxWidth().height(POSTER_H), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                here.titles.drop(from).take(POSTERS).forEachIndexed { i, t ->
                    key(month, t.item.id) { YearPoster(t, focused = from + i == pick) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().height(CITY).drawBehind {
                    val pitch = PITCH.toPx()
                    val w = TOWER.toPx()
                    val floor = FLOOR.toPx()
                    val inset = (pitch - w) / 2
                    val at0 = where.value
                    val e = evening.value
                    towers.forEachIndexed { m, t ->
                        val near = (1f - kotlin.math.abs(at0 - m)).coerceIn(0f, 1f) * (0.55f + 0.45f * onCity.value)
                        // (the lights come on from January on, one month a step behind the other)
                        val lights = ((e * (1f + 11 * 0.09f) - m * 0.09f)).coerceIn(0f, 1f)
                        tower(t, m * pitch + inset, size.height, w, floor, near, lights, m == busiest, only = if (m == month) pick else -1)
                    }
                    // the bay the city stands on
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, NeonPalette.Cyan.copy(alpha = 0.7f), Color(0xFFFF7AC8).copy(alpha = 0.7f), Color.Transparent)),
                        topLeft = Offset(0f, size.height), size = Size(size.width, 1.5.dp.toPx())
                    )
                    // the light round the month looked at goes with it from tower to tower
                    val a = at0.toInt().coerceIn(0, 11)
                    val b = (a + 1).coerceAtMost(11)
                    val f = at0 - a
                    fun tall(m: Int) = towers[m].floors * floor + floor * 0.9f
                    val h = tall(a) + (tall(b) - tall(a)) * f
                    val pad = 5.dp.toPx()
                    osNeonRimAt(
                        Offset(at0 * pitch + inset - pad, size.height - h - pad), Size(w + 2 * pad, h + pad + 1.dp.toPx()),
                        8.dp.toPx(), 2.5.dp.toPx(), onCity.value
                    )
                }
            )
            Spacer(Modifier.height(8.dp))
            Row {
                MONTHS.forEachIndexed { m, word ->
                    Text(
                        word.take(3), Modifier.width(PITCH), fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 17.sp,
                        fontWeight = if (m == month) FontWeight.SemiBold else FontWeight.Normal,
                        color = Color.White.copy(alpha = if (m == month) 0.96f else if (year.months[m].things == 0) 0.36f else 0.6f),
                        textAlign = TextAlign.Center, maxLines = 1
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LightKey("Film", FilmLight)
                Spacer(Modifier.width(18.dp))
                LightKey("Episode", EpisodeLight)
                Spacer(Modifier.weight(1f))
                val quiet = Color.White.copy(alpha = 0.62f)
                if (pick < 0) {
                    if (here.titles.isNotEmpty()) { OsKeyHint("OK", "Choose a title", wordColor = quiet, small = true); Spacer(Modifier.width(18.dp)) }
                } else {
                    OsKeyHint("OK", "Open", wordColor = quiet, small = true)
                    Spacer(Modifier.width(18.dp))
                    OsKeyHint("\u25BC", "Months", wordColor = quiet, small = true)
                    Spacer(Modifier.width(18.dp))
                }
                OsKeyHint("Back", "Close", wordColor = quiet, small = true)
            }
        }
    }
}

private const val EVENING_MS = 1500

/** What a window's light means. */
@Composable
private fun LightKey(word: String, light: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 6.dp, height = 7.dp).background(light, RoundedCornerShape(1.dp)))
        Spacer(Modifier.width(8.dp))
        Text(word, fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 16.sp, color = Color.White.copy(alpha = 0.62f))
    }
}

@Composable
private fun YearPoster(title: OsYearTitle, focused: Boolean) {
    val item = title.item
    val lit = animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 170 else 140), label = "yearPoster")
    Box(
        Modifier
            .size(POSTER_W, POSTER_H)
            .graphicsLayer { val s = 1f + 0.07f * lit.value; scaleX = s; scaleY = s }
            .osNeonRim(8.dp) { lit.value }
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF274B78), Color(0xFF0B1530)))),
        contentAlignment = Alignment.Center
    ) {
        Text(item.name.trim().take(1).uppercase(), fontFamily = GlassFamily, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.3f))
        if (!item.poster.isNullOrBlank()) AsyncImage(model = item.poster, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        // (a series: how many evenings went to it, October's 21 stood there as one small poster,
        // critic film round 67)
        if (title.things > 1) Text(
            if (item.type == "series") osYearWords(0, title.things) else "${title.things} times",
            fontFamily = GlassFamily, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.95f), maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9060E20), Color(0xF2060E20))))
                .padding(top = 14.dp, bottom = 6.dp)
        )
    }
}
