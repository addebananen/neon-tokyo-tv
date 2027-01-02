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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
    val latest: String?,
    /** In January: what the year just begun holds so far, its first plot beside the city. */
    val next: OsYearMonth? = null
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
    var begun = emptyList<WatchHistoryEntity>()
    val seen = rows.mapNotNull { r ->
        if (!r.watched && r.progress() < 0.25f) return@mapNotNull null
        val at = java.time.Instant.ofEpochMilli(r.lastWatched - NIGHT_MS).atZone(zone)
        if (at.year == year + 1) begun = begun + r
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
    val first = java.time.Instant.ofEpochMilli(now - NIGHT_MS).atZone(zone).takeIf { it.year == year + 1 && it.monthValue == 1 }?.let {
        OsYearMonth(begun.count { it.type != "series" }, begun.count { it.type == "series" }, emptyList())
    }
    return OsYear(year, seen.count { it.first.type != "series" }, seen.count { it.first.type == "series" }, hours, months, most, latest, first)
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

    /** How tall [floors] of [floor] each stand, the roof's own wall with them. */
    fun height(floors: Int, floor: Float): Float = floors * floor + floor * 0.9f

    /** A floor's height where the year's tallest, [floors] of them, is to stand [tall]; a quiet year's are no taller than [most]. */
    fun floor(floors: Int, tall: Float, most: Float): Float = (tall / (floors + 0.9f)).coerceAtMost(most)

    /** The city behind: buildings side by side across [width], each its left edge, its width and its height as shares of 1. */
    fun behind(): List<Triple<Float, Float, Float>> {
        val out = mutableListOf<Triple<Float, Float, Float>>()
        var x = -0.02f
        var h = 0x51ED27
        while (x < 1.04f) {
            h = h * 1103515245 + 12345
            val w = 0.022f + ((h ushr 16) and 0xFF) / 255f * 0.034f
            h = h * 1103515245 + 12345
            val t = 0.3f + ((h ushr 16) and 0xFF) / 255f * 0.7f
            out += Triple(x, w, t)
            x += w + 0.002f
        }
        return out
    }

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

private fun towersOf(year: OsYear): List<Tower> = year.months.mapIndexed { m, month -> towerOf(m, month) }

private fun towerOf(m: Int, month: OsYearMonth): Tower {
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
    return Tower(floors, OsYearCity.order(m, floors).take(lights).mapIndexed { n, at ->
        val film = left > 0 && (n % step == 0 || lights - n <= left)
        if (film) left--
        at to OsYearWindow(n, film, (if (film) filmOf.getOrNull(f++) else episodeOf.getOrNull(e++)) ?: -1)
    }.toMap(), lights)
}

/**
 * [tower] standing on [ground] at [x], [w] wide; [near] 0 to 1 how much it is the one looked at.
 * [roof] is which of five it carries: twelve flat boxes in a row were a bar chart, not a city
 * (whole-OS critic round 63).
 */
private fun DrawScope.tower(tower: Tower, x: Float, ground: Float, w: Float, floor: Float, near: Float, lights: Float, beacon: Boolean, only: Int = -1, roof: Int = 0, /** The last one lit since it was last seen, how far on it is (0 to 1); null for none. */ newest: Float? = null) {
    val h = OsYearCity.height(tower.floors, floor)
    val top = ground - h
    val stone = lerp(Color(0xFF16294A), Color(0xFF25477A), near)
    val rise = floor.coerceAtMost(14.dp.toPx())
    val sky = Color.White.copy(alpha = 0.14f + 0.2f * near)
    when (roof % 5) {
        // a step back, and a smaller one on it
        1 -> {
            drawRect(stone, Offset(x + w * 0.16f, top - rise * 0.6f), Size(w * 0.68f, rise * 0.6f + 1f))
            drawRect(sky, Offset(x + w * 0.16f, top - rise * 0.6f), Size(w * 0.68f, 1.dp.toPx()))
            drawRect(stone, Offset(x + w * 0.32f, top - rise * 1.1f), Size(w * 0.36f, rise * 0.5f + 1f))
        }
        // two masts
        2 -> {
            drawLine(stone, Offset(x + w * 0.3f, top), Offset(x + w * 0.3f, top - rise * 1.3f), 1.5.dp.toPx())
            drawLine(stone, Offset(x + w * 0.42f, top), Offset(x + w * 0.42f, top - rise * 0.8f), 1.5.dp.toPx())
        }
        // cut on the slant
        3 -> {
            val slant = androidx.compose.ui.graphics.Path().apply { moveTo(x, top + 1f); lineTo(x + w, top - rise * 1.1f); lineTo(x + w, top + 1f); close() }
            drawPath(slant, stone)
            drawLine(sky, Offset(x, top), Offset(x + w, top - rise * 1.1f), 1.dp.toPx())
        }
        // a water tank on its legs
        4 -> {
            drawRect(stone, Offset(x + w * 0.58f, top - rise * 0.95f), Size(w * 0.26f, rise * 0.62f))
            drawLine(stone, Offset(x + w * 0.62f, top), Offset(x + w * 0.62f, top - rise * 0.4f), 1.dp.toPx())
            drawLine(stone, Offset(x + w * 0.8f, top), Offset(x + w * 0.8f, top - rise * 0.4f), 1.dp.toPx())
        }
    }
    drawRect(
        Brush.verticalGradient(listOf(stone, Color(0xFF0A1530)), startY = top, endY = ground),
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
        val comes = if (light != null && light.n == tower.lights - 1) newest else null
        val on = if (light == null) 0f else ((lights * (tower.lights + 4) - light.n) / 4f).coerceIn(0f, 1f) * (comes ?: 1f)
        if (on < 1f) drawRect(Color.White.copy(alpha = 0.05f), Offset(wx, wy), Size(ww, wh))
        if (on > 0f) {
            val c = if (light!!.film) FilmLight else EpisodeLight
            // (a title in focus: its own windows full, the month's others down, so a window says which
            // evening it was, critic film round 67)
            val its = only < 0 || light.title == only
            val a = if (only < 0) on * (0.5f + 0.5f * near) else if (its) on else on * 0.2f
            if (near > 0f && its) drawRect(c.copy(alpha = 0.16f * on * near), Offset(wx - gap / 2, wy - gap / 2), Size(ww + gap, wh + gap))
            drawRect(c.copy(alpha = a), Offset(wx, wy), Size(ww, wh))
            // (its light falls out over the street as it comes on, then stays a glow round it)
            if (comes != null) {
                val mid = Offset(wx + ww / 2, wy + wh / 2)
                val far = (9.dp.toPx() + 26.dp.toPx() * (1f - (2f * comes - 1f).let { it * it }))
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.75f * comes), c.copy(alpha = 0.22f * comes), Color.Transparent), center = mid, radius = far), far, mid)
                drawRect(Color.White.copy(alpha = 0.7f * comes), Offset(wx, wy), Size(ww, wh))
            }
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
internal fun OsYearCard(year: OsYear, profile: Int?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val lit = animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 180 else 150), label = "yearLit")
    val towers = remember(year) { towersOf(year) }
    val busiest = year.busiest
    // What was seen since the row was last looked at has one window more in the city: it comes on by
    // itself as one looks, and the card says so till the next time
    val context = androidx.compose.ui.platform.LocalContext.current
    val newest = remember(year, profile) { OsYearSeen.newest(context, profile, year) }
    val window = remember(year, profile) { Animatable(if (OsAccess.reduceMotion) 1f else 0f) }
    // (once it stands whole on the screen: under the fold it came on for no one)
    var whole by remember { mutableStateOf(false) }
    val screen = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(year, profile, whole) {
        if (newest == null || !whole) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        android.util.Log.i("NeonFilm", "year: a window lights in ${MONTHS[newest]}")
        window.animateTo(1f, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        OsYearSeen.seen(context, profile, year)
    }
    Box(
        modifier
            .width(236.dp)
            .height(OsTickets.HEIGHT)
            .graphicsLayer {
                val s = 1f + 0.045f * lit.value
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .onGloballyPositioned { c -> if (!whole && newest != null) { val b = c.boundsInWindow(); whole = b.height >= c.size.height * 0.98f && b.bottom <= screen.height } }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .osNeonRim(14.dp) { lit.value }
            .clip(RoundedCornerShape(14.dp))
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF0A1836), Color(0xFF1C2F66), Color(0xFF54346F))))
                val edge = 16.dp.toPx()
                val pitch = (size.width - 2 * edge) / 12f
                towers.forEachIndexed { m, t ->
                    tower(t, edge + m * pitch, size.height, pitch * 0.84f, 6.2.dp.toPx(), 0.45f + 0.55f * lit.value, 1f, m == busiest, roof = m * 2, newest = if (m == newest) window.value else null)
                }
                // (the words' own dark, from the top)
                drawRect(Brush.verticalGradient(listOf(Color(0xE6071024), Color(0x8C071024), Color.Transparent), endY = 74.dp.toPx()))
            }
            .padding(start = 16.dp, end = 14.dp, top = 15.dp)
    ) {
        Column {
            Text("YOUR ${year.year}", fontFamily = GlassFamily, fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), maxLines = 1)
            Spacer(Modifier.height(5.dp))
            Text(
                osYearWords(year.films, year.episodes, ", "),
                fontFamily = GlassFamily, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.96f), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (newest != null) Text(
                "A new light in ${MONTHS[newest]}",
                fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 17.sp, color = FilmLight, maxLines = 1,
                modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = window.value }
            )
        }
    }
}

/** How much of the year each profile has seen lit, so what is new to it can come on before its eyes. */
internal object OsYearSeen {
    private const val PREFS = "os_year_seen"
    private fun key(profile: Int?, year: OsYear) = "${profile ?: 0}|${year.year}"

    /** The month whose last window is new since [seen] was last called; null with nothing new. */
    fun newest(context: android.content.Context, profile: Int?, year: OsYear): Int? {
        val was = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt(key(profile, year), 0)
        return if (year.things > was) year.months.indexOfLast { it.things > 0 }.takeIf { it >= 0 } else null
    }

    fun seen(context: android.content.Context, profile: Int?, year: OsYear) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putInt(key(profile, year), year.things).apply()
    }
}

private val PITCH: Dp = 72.dp
/** With the new year's first plot beside December: thirteen in the same room. */
private val PITCH_NEXT: Dp = 66.4.dp
/** The ground the city stands on, from the screen's top, and how tall its tallest stands. */
private val GROUND: Dp = 462.dp
private val TALLEST: Dp = 188.dp
private val FLOOR_MOST: Dp = 34.dp
private val POSTER_W: Dp = 78.dp
private val POSTER_H: Dp = 117.dp
private val POSTER_GAP: Dp = 12.dp
/** The posters never stand higher than this: the words are above it. */
private val POSTER_TOP: Dp = 112.dp
private const val POSTERS = 6

/** Where [month]'s posters begin, [wide] in all: over its tower, within the page's margins. */
private fun androidx.compose.ui.unit.Density.signsLeft(month: Int, wide: Float, pitch: Dp): Float =
    (48.dp.toPx() + (month + 0.5f) * pitch.toPx() - wide / 2).coerceAtMost(912.dp.toPx() - wide).coerceAtLeast(48.dp.toPx())

/** A month's tower: its width, and with it the room it leaves its neighbours. */
private fun towerWide(m: Int): Dp = when (m % 4) { 0 -> 54.dp; 1 -> 48.dp; 2 -> 58.dp; else -> 51.dp }

/**
 * Neon Tokyo OS: "Your 2026": the year's evenings as a city at night, a tower for each month and a
 * lit window for each film and episode seen, coming on one by one as it opens (Adrian, 30 Dec: a
 * system of one's own, with the things one does not expect). Left and Right walk the months, Up
 * goes to a month's titles, which stand over its roof, OK opens one. A second city lies behind and
 * moves a little as one walks. Made from this box's own history, shown to no one else.
 */
@Composable
internal fun OsYearPage(
    year: OsYear,
    name: String,
    profile: Int?,
    /** The month and title it was left on, for the way back from a title's page. */
    at: Pair<Int, Int>?,
    onOpen: (MetaItem, month: Int, title: Int) -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = remember { FocusRequester() }
        val towers = remember(year) { towersOf(year) }
        val busiest = remember(year) { year.busiest }
        val plot = if (year.next == null) PITCH else PITCH_NEXT
        val first = remember(year) { year.next?.takeIf { it.things > 0 }?.let { towerOf(12, it) } }
        val context = androidx.compose.ui.platform.LocalContext.current
        val words = remember(year, profile) { year.months.flatMap { it.titles }.associate { it.item.id to OsStamps.of(context, profile, it.item.id) } }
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
        val behind = remember { OsYearCity.behind() }
        val most = remember(year) { towers.maxOf { it.floors } }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = come.value }
                .background(Brush.verticalGradient(0f to Color(0xFF040A18), 0.45f to Color(0xFF0B1A3D), 0.84f to Color(0xFF432C6B), 0.86f to Color(0xFF070D1E), 1f to Color(0xFF050914)))
                .drawBehind {
                    val ground = GROUND.toPx()
                    val floor = OsYearCity.floor(most, TALLEST.toPx(), FLOOR_MOST.toPx())
                    val at0 = where.value
                    // the city behind, in the evening's haze, a few of its windows lit
                    val deep = 210.dp.toPx()
                    val drift = -at0 * 1.4.dp.toPx()
                    behind.forEachIndexed { i, (bx, bw, bt) ->
                        val h = deep * bt
                        val x = bx * size.width + drift
                        val w = bw * size.width
                        drawRect(
                            Brush.verticalGradient(listOf(Color(0xFF1B2B57), Color(0xFF352A63)), startY = ground - h, endY = ground),
                            Offset(x, ground - h), Size(w, h)
                        )
                        val step = 11.dp.toPx()
                        var wy = ground - h + 7.dp.toPx()
                        var n = i
                        while (wy < ground - 10.dp.toPx()) {
                            n = n * 31 + 17
                            val k = (n ushr 3) and 15
                            if (k < 5) drawRect(
                                (if (k == 0) FilmLight else Color(0xFF9CB6FF)).copy(alpha = 0.2f),
                                Offset(x + w * (0.18f + 0.14f * k), wy), Size(2.5.dp.toPx(), 3.dp.toPx())
                            )
                            wy += step
                        }
                    }
                    // (and the haze between it and the year's own)
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99432C6B)), startY = ground - deep * 0.7f, endY = ground), Offset(0f, ground - deep * 0.7f), Size(size.width, deep * 0.7f))
                    val pitch = plot.toPx()
                    val left = 48.dp.toPx()
                    val e = evening.value
                    fun x(m: Int) = left + m * pitch + (pitch - towerWide(m).toPx()) / 2
                    towers.forEachIndexed { m, t ->
                        val near = (1f - kotlin.math.abs(at0 - m)).coerceIn(0f, 1f) * (0.55f + 0.45f * onCity.value)
                        // (the lights come on from January on, one month a step behind the other)
                        val lights = ((e * (1f + 11 * 0.09f) - m * 0.09f)).coerceIn(0f, 1f)
                        tower(t, x(m), ground, towerWide(m).toPx(), floor, near, lights, m == busiest, only = if (m == month) pick else -1, roof = if (m == busiest) 0 else m * 2)
                    }
                    // January: the new year's city is one plot, staked out beside December until its first
                    // evening has been seen to its end (critic film round 72)
                    if (year.next != null) {
                        val w = 44.dp.toPx()
                        val nx = left + 12 * pitch + (pitch - w) / 2
                        val comes = ((e * 2f) - 1f).coerceIn(0f, 1f)
                        if (first != null) tower(first, nx, ground, w, floor, 0.35f, comes, false, roof = 1)
                        else {
                            val h = OsYearCity.height(2, floor)
                            drawRect(
                                Color.White.copy(alpha = 0.34f * comes), Offset(nx, ground - h), Size(w, h),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                            )
                            // (the one window that waits)
                            // (a light behind the glass, not an empty box: that read as a missing letter, critic
                            // film round 73)
                            val ww = w * 0.13f
                            val wh = floor * 0.56f
                            val wc = Offset(nx + w / 2, ground - h * 0.55f + wh / 2)
                            drawCircle(Brush.radialGradient(listOf(FilmLight.copy(alpha = 0.34f * comes), Color.Transparent), wc, w * 0.42f), w * 0.42f, wc)
                            drawRect(FilmLight.copy(alpha = 0.78f * comes), Offset(wc.x - ww / 2, wc.y - wh / 2), Size(ww, wh))
                        }
                    }
                    // the bay the city stands on
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, NeonPalette.Cyan.copy(alpha = 0.7f), Color(0xFFFF7AC8).copy(alpha = 0.7f), Color.Transparent)),
                        topLeft = Offset(0f, ground), size = Size(size.width, 1.5.dp.toPx())
                    )
                    // the light round the month looked at goes with it from tower to tower
                    val a = at0.toInt().coerceIn(0, 11)
                    val b = (a + 1).coerceAtMost(11)
                    val f = at0 - a
                    fun between(of: (Int) -> Float) = of(a) + (of(b) - of(a)) * f
                    val h = between { OsYearCity.height(towers[it].floors, floor) }
                    val pad = 5.dp.toPx()
                    osNeonRimAt(
                        Offset(between { x(it) } - pad, ground - h - pad), Size(between { towerWide(it).toPx() } + 2 * pad, h + pad + 1.dp.toPx()),
                        8.dp.toPx(), 2.5.dp.toPx(), onCity.value
                    )
                }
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
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 34.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        (if (name.isBlank()) "YOUR ${year.year}" else "${name.trim()}  \u00B7  ${year.year}").uppercase(),
                        fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp,
                        // (the ticket's own blue: "YOUR 2026" stood in cyan beside "ADMIT ADRIAN", round 70)
                        color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                    NeonText(osYearWords(year.films, year.episodes), style = NeonType.headline(32.sp, glow = NeonPalette.Cyan), color = Color.White, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOfNotNull(
                            year.hours?.let { if (it == 1) "1 hour" else "$it hours" },
                            year.most?.let { (t, n) -> "Most of all $t, $n episodes" },
                            year.latest?.let { "Latest night $it" }
                        ).joinToString("  \u00B7  "),
                        fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(24.dp))
                // (the month looked at, or the title: level with the year's own words)
                // (a title's name ends where the last of its posters does: at the margin it stood 124 px
                // past the one it named, critic film round 70)
                Column(
                    Modifier.width(250.dp).padding(top = 20.dp).offset {
                        val shown = here.titles.size.coerceAtMost(POSTERS)
                        if (shown == 0) androidx.compose.ui.unit.IntOffset.Zero
                        else {
                            val wide = shown * POSTER_W.toPx() + (shown - 1) * POSTER_GAP.toPx()
                            // (never into the year's own words)
                            androidx.compose.ui.unit.IntOffset((signsLeft(month, wide, plot) + wide - 912.dp.toPx()).coerceIn(-120.dp.toPx(), 0f).toInt(), 0)
                        }
                    },
                    horizontalAlignment = Alignment.End
                ) {
                    val picked = here.titles.getOrNull(pick)
                    Text(
                        picked?.item?.name ?: MONTHS[month], fontFamily = GlassFamily, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.96f), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        when {
                            picked != null -> listOfNotNull(
                                if (picked.item.type == "series") osYearWords(0, picked.things) else "Film",
                                // (the word its ticket is stamped with, else the month)
                                words[picked.item.id] ?: if (picked.item.type == "series") null else MONTHS[month]
                            ).joinToString("  \u00B7  ")
                            here.things == 0 -> "Nothing watched here"
                            else -> osYearWords(here.films, here.episodes, ", ")
                        },
                        fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // (the month's posters, hung over every roof they reach across: over the month's own alone,
            // December's covered October's tower, the year's tallest, critic film rounds 68 and 69.
            // Further ones come in from the right as they are walked to)
            val from = (pick - (POSTERS - 1)).coerceAtLeast(0)
            val signs = here.titles.drop(from).take(POSTERS)
            key(month) {
                val up = remember { Animatable(if (at != null && at.first == month) 1f else 0f) }
                LaunchedEffect(Unit) { up.animateTo(1f, tween(160)) }
                Row(
                    Modifier
                        .offset {
                            val floor = OsYearCity.floor(most, TALLEST.toPx(), FLOOR_MOST.toPx())
                            val wide = signs.size * POSTER_W.toPx() + (signs.size - 1) * POSTER_GAP.toPx()
                            val left = signsLeft(month, wide, plot)
                            val roof = (0..11).filter { m ->
                                val x = 48.dp.toPx() + (m + 0.5f) * plot.toPx()
                                x + towerWide(m).toPx() / 2 > left && x - towerWide(m).toPx() / 2 < left + wide
                            }.minOfOrNull { m ->
                                GROUND.toPx() - OsYearCity.height(towers[m].floors, floor) - (if (m == busiest) floor * 1.1f + 12.dp.toPx() else 26.dp.toPx())
                            } ?: GROUND.toPx()
                            androidx.compose.ui.unit.IntOffset(left.toInt(), (roof - POSTER_H.toPx()).coerceAtLeast(POSTER_TOP.toPx()).toInt())
                        }
                        .graphicsLayer { alpha = up.value; translationY = (1f - up.value) * 10.dp.toPx() },
                    horizontalArrangement = Arrangement.spacedBy(POSTER_GAP)
                ) {
                    signs.forEachIndexed { i, t -> key(t.item.id) { YearPoster(t, focused = from + i == pick) } }
                }
            }
            Row(Modifier.offset(x = 48.dp, y = GROUND + 9.dp)) {
                MONTHS.forEachIndexed { m, word ->
                    Text(
                        word.take(3), Modifier.width(plot), fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 17.sp,
                        fontWeight = if (m == month) FontWeight.SemiBold else FontWeight.Normal,
                        color = Color.White.copy(alpha = if (m == month) 0.96f else if (year.months[m].things == 0) 0.36f else 0.6f),
                        textAlign = TextAlign.Center, maxLines = 1
                    )
                }
                if (year.next != null) Text(
                    "${year.year + 1}", Modifier.width(plot), fontFamily = GlassFamily, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                    color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f), textAlign = TextAlign.Center, maxLines = 1
                )
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 22.dp), verticalAlignment = Alignment.CenterVertically) {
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
