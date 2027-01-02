package com.lumera.app.launcher

import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lumera.app.assist.AssistDemo
import com.lumera.app.assist.AssistTimers
import com.lumera.app.assist.AssistWords
import com.lumera.app.assist.Calendars
import com.lumera.app.assist.Event
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Something that comes, from whichever place it was written down in. */
internal data class Coming(val title: String, val at: ZonedDateTime, val day: Boolean, val own: Boolean)

/** All that is planned on this box in one line, whatever it came from: the calendars linked, and what the assistant was asked to remember. */
internal object Agenda {
    val Calm = Color(0xFF8FC7FF)

    /** From [now] on, the nearest first. [events]: the calendars'; [own]: reminders and alarms. */
    fun of(events: List<Event>, own: List<AssistTimers.One>, now: ZonedDateTime, /** What the widgets were asked to tell of: a call, a game. */ calls: List<HomeCalls.Call> = emptyList()): List<Coming> =
        (events.filter { if (it.day) it.to.isAfter(now) else it.from.isAfter(now.minusMinutes(5)) && !it.free }.map { Coming(it.title, if (it.day && it.from.isBefore(now)) now.toLocalDate().atStartOfDay(now.zone) else it.from, it.day, false) } +
            calls.filter { it.starts > now.toInstant().toEpochMilli() }.map { c ->
                // (at its own hour, not at the one the box speaks up; one that comes back says so)
                Instant.ofEpochMilli(c.starts).atZone(now.zone).let { at -> Coming(if (c.every) "${c.title}, every ${at.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH))}" else c.title, at, false, true) }
            } +
            own.filter { it.kind != AssistTimers.Kind.Timer }.map { t ->
                Coming(t.label?.let { AssistWords.up(it) } ?: "Alarm", Instant.ofEpochMilli(t.at).atZone(now.zone), false, true)
            }).sortedWith(compareBy({ it.at.toLocalDate() }, { !it.day }, { it.at.toEpochSecond() }))

    /** How it is said on a widget: what is left while it is near, else its hour, and its day when that is not today. */
    fun left(c: Coming, now: ZonedDateTime): String {
        val min = java.time.Duration.between(now, c.at).plusSeconds(59).toMinutes()
        return when {
            c.day -> dayWord(c.at.toLocalDate(), now.toLocalDate())
            min <= 0 -> "Now"
            min < 90 -> "$min min"
            else -> AssistWords.clock(c.at)
        }
    }

    fun dayWord(d: LocalDate, today: LocalDate): String = when (java.time.temporal.ChronoUnit.DAYS.between(today, d)) {
        0L -> "Today"
        1L -> "Tomorrow"
        in 2L..6L -> d.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))
        else -> d.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
    }
}

@Composable
private fun coming(sample: Boolean, minute: Long): List<Coming> {
    val context = LocalContext.current
    val told by HomeCalls.version.collectAsState()
    val calls = remember(told) { HomeCalls.all(context) }
    val now = remember(minute) { Instant.ofEpochMilli(minute).atZone(ZoneId.systemDefault()) }
    val events = Calendars.events; val own = AssistTimers.all
    return remember(events, own, now, sample, calls) { Agenda.of(if (events.isEmpty() && own.isEmpty() && sample) AssistDemo.day(now, 42) else events, own, now, calls) }
}

@Composable
internal fun agendaFact(room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val minute = rememberMinute()
    LaunchedEffect(room.profile.id) { AssistTimers.load(context); Calendars.refresh(context, room.profile.id) }
    val all = coming(room.sample || HomeBoard.demo, minute)
    val linked = remember(Calendars.readAt, room.profile.id) { Calendars.any(context, room.profile.id) }
    return BoardFact(Agenda.Calm, "What comes", act = { if (linked || all.isNotEmpty()) room.open(BoardPanel.Agenda) else HomePanelAsk.want = "settings:Voice" }) { size, _ ->
        val now = remember(minute) { Instant.ofEpochMilli(minute).atZone(ZoneId.systemDefault()) }
        if (all.isNotEmpty()) AgendaFace(all, now, size)
        else if (linked) BoardHush(Glyph.Calendar, if (size == BoardSize.Small) "All clear" else "Nothing planned", if (size == BoardSize.Small) null else "The days ahead are yours", size)
        else BoardHush(Glyph.Calendar, if (size == BoardSize.Small) "Your calendar" else "Link your calendar", if (size == BoardSize.Small) "OK links it" else "Outlook, Google or iCloud. OK shows how", size)
    }
}

/** The hours left until [c], as water in a glass: full two hours before, empty as it begins. */
@Composable
private fun Glass(c: Coming, now: ZonedDateTime, modifier: Modifier) {
    val share = (java.time.Duration.between(now, c.at).toMinutes() / 120f).coerceIn(0f, 1f)
    val fill by animateFloatAsState(share, tween(800), label = "glass")
    val text = LocalHomeLook.current.text
    Box(modifier.clip(CircleShape).background(text.copy(alpha = 0.12f)).drawBehind {
        val t = size.height * (1f - fill)
        drawRect(Agenda.Calm.copy(alpha = 0.9f), Offset(0f, t), Size(size.width, size.height - t))
    })
}

@Composable
private fun BoxScope.AgendaFace(all: List<Coming>, now: ZonedDateTime, size: BoardSize) {
    val first = all.first()
    val today = now.toLocalDate()
    fun under(c: Coming) = if (c.day || c.at.toLocalDate() == today) c.title else c.title
    fun whenOf(c: Coming) = listOfNotNull(Agenda.dayWord(c.at.toLocalDate(), today).takeIf { c.at.toLocalDate() != today || c.day }, if (c.day) null else AssistWords.clock(c.at)).joinToString(" ")
    when (size) {
        BoardSize.Small -> Row(Modifier.fillMaxSize().padding(start = 14.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Glass(first, now, Modifier.width(7.dp).height(44.dp))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                BoardWords(Agenda.left(first, now), if (first.day) 19f else 24f, bold = true)
                BoardWords((Agenda.dayWord(first.at.toLocalDate(), today) + ", ").takeIf { !first.day && first.at.toLocalDate() != today }.orEmpty() + first.title, 13.5f, alpha = 0.82f)
            }
        }
        BoardSize.Wide -> Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Glass(first, now, Modifier.width(7.dp).height(48.dp))
            Column(Modifier.padding(start = 13.dp).weight(1f)) {
                BoardWords(Agenda.left(first, now), if (first.day) 20f else 26f, bold = true)
                BoardWords((Agenda.dayWord(first.at.toLocalDate(), today) + ", ").takeIf { !first.day && first.at.toLocalDate() != today }.orEmpty() + under(first), 14f, alpha = 0.84f)
            }
            Column(Modifier.padding(start = 14.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                all.drop(1).take(2).forEach { c ->
                    Column {
                        BoardWords(whenOf(c), 13f, alpha = 0.7f)
                        BoardWords(c.title, 14f, bold = true)
                    }
                }
            }
        }
        BoardSize.Large -> Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glass(first, now, Modifier.width(8.dp).height(54.dp))
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    BoardWords(Agenda.left(first, now), 29f, bold = true)
                    BoardWords((Agenda.dayWord(first.at.toLocalDate(), today) + ", ").takeIf { !first.day && first.at.toLocalDate() != today }.orEmpty() + first.title, 15.5f, alpha = 0.86f)
                }
            }
            Box(Modifier.padding(top = 11.dp, bottom = 7.dp).fillMaxWidth().height(1.dp).background(LocalHomeLook.current.text.copy(alpha = 0.16f)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                all.drop(1).take(4).forEach { c ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BoardWords(whenOf(c), 13.5f, Modifier.width(112.dp), alpha = 0.74f)
                        BoardWords(c.title, 14.5f, Modifier.weight(1f), bold = true)
                    }
                }
            }
        }
    }
}

/**
 * The week ahead: seven days across, each with a mark for everything it holds at its own hour,
 * and the chosen day's things in words under them. Left and right go through the days.
 */
@Composable
internal fun AgendaPage(onClose: () -> Unit) {
    val minute = rememberMinute()
    val all = coming(HomeBoard.demo, minute)
    val now = remember(minute) { Instant.ofEpochMilli(minute).atZone(ZoneId.systemDefault()) }
    val today = now.toLocalDate()
    val days = remember(today) { (0L..6L).map { today.plusDays(it) } }
    fun of(d: LocalDate) = all.filter { it.at.toLocalDate() == d }
    // (on the first day that has something: an empty today is not what one came for)
    var at by remember { mutableStateOf(days.indexOfFirst { of(it).isNotEmpty() }.coerceAtLeast(0)) }
    BoardPage("What comes", onClose, onKey = { e, down ->
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { if (down) at = (at - 1).coerceAtLeast(0); true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down) at = (at + 1).coerceAtMost(6); true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (!down) onClose(); true }
            else -> false
        }
    }) {
        BoardTitle("What comes")
        Column(Modifier.align(Alignment.TopCenter).padding(top = 84.dp).width(820.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                days.forEachIndexed { i, d ->
                    val on by animateFloatAsState(if (i == at) 1f else 0f, tween(170), label = "day")
                    val things = of(d)
                    val text = LocalHomeLook.current.text
                    Column(
                        Modifier.weight(1f).height(152.dp).clip(RoundedCornerShape(22.dp)).background(text.copy(alpha = 0.07f + 0.13f * on)).drawBehind {
                            // (today's hours that have gone stand as water: what is left is over it)
                            if (i == 0) { val gone = now.hour * 60 + now.minute; val h = size.height * gone / 1440f; drawRect(Agenda.Calm.copy(alpha = 0.10f + 0.08f * on), Offset(0f, 0f), Size(size.width, h)) }
                        }.padding(top = 11.dp, bottom = 9.dp), horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BoardWords(if (i == 0) "Today" else d.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)), 13.5f, alpha = 0.7f + 0.3f * on)
                        BoardWords("${d.dayOfMonth}", 23f, bold = true, alpha = if (things.isEmpty()) 0.55f + 0.3f * on else 1f)
                        // from six in the morning to midnight
                        Box(Modifier.padding(top = 5.dp).fillMaxWidth().weight(1f).drawBehind {
                            things.forEach { c ->
                                val y = if (c.day) 0f else ((c.at.hour * 60 + c.at.minute - 360) / 1080f).coerceIn(0.04f, 0.96f) * size.height
                                val w = if (c.day) size.width * 0.72f else 26.dp.toPx()
                                drawRoundRect(lerp(Agenda.Calm, Color.White, 0.25f * on).copy(alpha = 0.6f + 0.4f * on), Offset((size.width - w) / 2f, y - 2.dp.toPx()), Size(w, 4.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                            }
                        })
                    }
                }
            }
            AnimatedContent(at, Modifier.padding(top = 26.dp), transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(90)) }, label = "theDay") { i ->
                val things = of(days[i])
                Column(Modifier.width(620.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    if (things.isEmpty()) BoardWords("Nothing planned", 19f, Modifier.align(Alignment.CenterHorizontally), alpha = 0.7f)
                    things.take(6).forEach { c ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            BoardWords(if (c.day) "All day" else AssistWords.clock(c.at), 17f, Modifier.width(92.dp), alpha = 0.78f)
                            BoardWords(c.title, 20f, Modifier.weight(1f), bold = true)
                            val left = java.time.Duration.between(now, c.at).toMillis()
                            if (!c.day && left in 1..12 * 3_600_000L) BoardWords("in ${AssistWords.short(left)}", 15f, Modifier.padding(start = 12.dp), alpha = 0.72f)
                            if (c.own) NeonGlyph(Glyph.Bell, LocalHomeLook.current.text.copy(alpha = 0.6f), Modifier.padding(start = 10.dp).size(16.dp), plain = true)
                        }
                    }
                    if (things.size > 6) BoardWords("and ${things.size - 6} more", 15f, alpha = 0.7f)
                }
            }
        }
    }
}
