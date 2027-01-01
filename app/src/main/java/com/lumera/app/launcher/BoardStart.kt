package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 * A Home of one's own from three questions: what the evenings are for, who is far away, and what is
 * waited for. The board stands over them and is made anew at every answer, from what is really on
 * the box: the photos sent to it, the people who live there.
 */

internal enum class StartEvenings(val title: String) { Films("Films and series"), Both("Films and music"), Music("Mostly music"), /** What the last weeks went to, once they say enough. */ Lived("What my week says") }

/** A day to wait for: the next one everybody waits for ([feast]), one of them by name, or a day of one's own ([own]). */
internal data class StartDay(val title: String, val opts: Map<String, String>, val own: Boolean = false)

internal object BoardStart {
    fun days(today: Long): List<StartDay> = Countdown.feasts(today).mapIndexed { i, (name, day) ->
        // (the next one goes on to the one after it by itself; Midsummer's Eve moves with its Friday)
        StartDay(name, if (i == 0) emptyMap() else mapOf("name" to name, "day" to "$day", "since" to "$today") + (if (name == "Midsummer") emptyMap() else mapOf("yearly" to "1")))
    } + StartDay("A day of my own", emptyMap(), own = true)

    /**
     * The board the answers make. Its first row is always full, so nothing at rest looks missing;
     * under it what the box has to show: photos, a note and everyone's last where more than one lives here.
     */
    fun of(evenings: StartEvenings, city: BoardCity?, day: StartDay?, photos: Boolean, people: Int, week: List<WeekBit>? = null): List<BoardItem> {
        if (evenings == StartEvenings.Lived) return WeekRules.board(week.orEmpty(), photos, people, lights = false, day = day?.opts.orEmpty(), city = city)
        val out = ArrayList<BoardItem>()
        fun add(kind: BoardKind, size: BoardSize = kind.first, opts: Map<String, String> = emptyMap()) {
            val item = HomeBoard.fresh(out, kind, opts).copy(size = size)
            if (BoardRules.fits(out + item)) out.add(item)
        }
        if (evenings == StartEvenings.Music) add(BoardKind.Music) else add(BoardKind.Tonight)
        if (evenings == StartEvenings.Both) add(BoardKind.Music)
        if (city != null) add(BoardKind.City, BoardSize.Small, mapOf("city" to city.key))
        if (day != null) add(BoardKind.Countdown, BoardSize.Small, day.opts)
        // (one question answered with nobody or nothing: the sky takes the place beside the other)
        add(BoardKind.Sky, if ((city == null) != (day == null)) BoardSize.Small else BoardSize.Wide)
        if (evenings == StartEvenings.Music) add(BoardKind.Tonight)
        if (photos) { add(BoardKind.Photo); if (out.none { it.kind == BoardKind.Photo }) add(BoardKind.Photo, BoardSize.Wide) }
        if (people > 1) { add(BoardKind.Household); add(BoardKind.Note) }
        return out
    }
}

private const val SCALE = 0.72f
/** A board of two rows has the room of three: it stands larger, in the middle of it. */
private const val SCALE_TWO = 0.86f

@Composable
internal fun StartPage(room: BoardRoom, photos: Boolean, people: Int, week: List<WeekBit>? = null, onDone: (List<BoardItem>, own: Boolean, far: Boolean) -> Unit, onOne: () -> Unit, onClose: () -> Unit) {
    val days = remember { BoardStart.days(dayOf(System.currentTimeMillis())) }
    // (what the week says first, once it says something)
    val ways = remember(week != null) { if (week == null) StartEvenings.entries - StartEvenings.Lived else listOf(StartEvenings.Lived) + (StartEvenings.entries - StartEvenings.Lived) }
    var evenings by remember { mutableIntStateOf(0) }
    // (a city turned to means somebody there: who it is is asked next)
    var far by remember { mutableStateOf(false) }
    // (nobody last, so the first thing seen is a city and not a gap; the same for the day)
    var city by remember { mutableIntStateOf(0) }
    var day by remember { mutableIntStateOf(0) }
    var at by remember { mutableIntStateOf(0) }
    val cities = remember { BoardCity.entries.toList<BoardCity?>() + null }
    val waits = remember(days) { days.toList<StartDay?>() + null }
    val made = remember(evenings, city, day, photos, people) { BoardStart.of(ways[evenings], cities[city], waits[day], photos, people, week) }
    val sample = remember(room) { BoardRoom(room.profile, room.watching, room.sea, room.hockey, sample = true) }
    val armed = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) { Log.i("HomeBoard", "start, ${made.joinToString { it.id }}") }
    fun turn(step: Int) {
        when (at) {
            0 -> evenings = Math.floorMod(evenings + step, ways.size)
            1 -> { city = Math.floorMod(city + step, cities.size); far = true }
            2 -> day = Math.floorMod(day + step, waits.size)
            else -> { OsSounds.play(OsSounds.Kind.Edge); return }
        }
        OsSounds.play(OsSounds.Kind.Move)
    }
    BoardPage("Make Home yours", onClose, onKey = { e, down ->
        val code = e.keyCode
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val to = at + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    if (to in 0..4) { at = to; OsSounds.play(OsSounds.Kind.Move) } else OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) turn(if (code == KeyEvent.KEYCODE_DPAD_UP) 1 else -1); true }
            code in GalleryOk -> {
                if (down && e.repeatCount == 0) armed[0] = true
                else if (!down && armed[0]) {
                    armed[0] = false
                    OsSounds.play(OsSounds.Kind.Select)
                    // (an answer given: on to the next question)
                    if (at < 3) at += 1 else if (at == 4) onOne() else onDone(made, waits[day]?.own == true, far && cities[city] != null)
                }
                true
            }
            else -> false
        }
    }) {
        BoardTitle("Make Home yours")
        val places = remember(made) { BoardRules.lay(made).orEmpty() }
        val (wide, tall) = (BoardCell * 4 + BoardGap * 3) to boardHeight(BoardRules.ROWS)
        val rows = places.maxOfOrNull { it.row + it.size.rows } ?: 0
        val few by animateFloatAsState(if (rows <= 2) 1f else 0f, if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 320f), label = "StartFew")
        Box(Modifier.align(Alignment.TopCenter).padding(top = 72.dp).requiredSize(wide, tall).graphicsLayer {
            val k = SCALE + (SCALE_TWO - SCALE) * few
            scaleX = k
            scaleY = k
            transformOrigin = TransformOrigin(0.5f, 0f)
            translationY = few * (tall.toPx() * SCALE - boardHeight(2).toPx() * SCALE_TWO) / 2f
        }) {
            made.zip(places).forEach { (item, place) ->
                key(item.id) {
                    val to = with(LocalDensity.current) { Offset((BoardCell + BoardGap).toPx() * place.col, (BoardRowHeight + BoardGap).toPx() * place.row) }
                    val spot = remember { Animatable(to, Offset.VectorConverter) }
                    val here = remember { Animatable(0f) }
                    LaunchedEffect(to) { if (spot.value != to) { if (OsAccess.still) spot.snapTo(to) else spot.animateTo(to, spring(dampingRatio = 0.86f, stiffness = 380f)) } }
                    // (one after another as they first come, by where they stand)
                    LaunchedEffect(Unit) { delay(if (OsAccess.still) 0L else 40L * (place.row * 2 + place.col / 2)); here.animateTo(1f, tween(220)) }
                    Box(
                        Modifier.offset { IntOffset(spot.value.x.roundToInt(), spot.value.y.roundToInt()) }
                            .graphicsLayer { alpha = here.value }
                    ) { BoardStand(item, sample) }
                }
            }
        }
        Row(Modifier.align(Alignment.TopCenter).padding(top = 322.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageDial("Evenings are for", ways[evenings].title, at == 0, turns = true, all = ways.map { it.title }, tight = true)
            PageDial("Someone far away", cities[city]?.title ?: "Nobody", at == 1, turns = true, all = cities.map { it?.title ?: "Nobody" }, tight = true)
            PageDial("Waiting for", waits[day]?.title ?: "Nothing", at == 2, turns = true, all = waits.map { it?.title ?: "Nothing" }, tight = true)
            PageDial(null, "Use this Home", at == 3, tight = true)
            PageDial(null, "One by one", at == 4, tight = true)
        }
        BoardWords(
            when (at) {
                0 -> "What stands first when you sit down"
                1 -> "Their time and their light, and when to call"
                2 -> if (waits[day]?.own == true) "You choose the day next" else "The days left, one stop at a time"
                4 -> "Choose the widgets yourself, one at a time"
                else -> "Every widget can be moved, sized or taken away afterwards"
            }, 16f, Modifier.align(Alignment.TopCenter).padding(top = 404.dp), alpha = 0.82f
        )
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            SheetHint("\u25C0 \u25B6", "Choose")
            if (at < 3) SheetHint("\u25B2 \u25BC", "Turn")
            SheetHint("OK", if (at < 3) "Next" else if (at == 4) "Open" else "Use it")
            SheetHint("Back", "Cancel")
        }
    }
}
