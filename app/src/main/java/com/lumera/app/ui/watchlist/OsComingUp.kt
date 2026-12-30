package com.lumera.app.ui.watchlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.livetv.LiveRecordings
import com.lumera.app.livetv.LiveReminders
import com.lumera.app.os.OsComingSoon
import java.time.LocalDate
import java.time.ZoneId

/**
 * Neon Tokyo OS: one thing coming up for the household, as Plex's and Trakt's calendars list them:
 * a programme set to record (or recording now), a reminder set on one, a film or episode waited
 * for on its day out.
 */
internal data class OsUpcoming(
    val key: String,
    val kind: Kind,
    val title: String,
    val at: Long,
    val where: String,
    val channelId: String? = null,
    val id: String? = null,
    val type: String? = null,
    /** Where it ends, for an airing that knows it: said as a range, "Tonight 19:52 – 20:37". */
    val stop: Long? = null
) {
    enum class Kind { RECORDING, RECORD, REMIND, OUT }
}

/**
 * What is coming up, soonest first: recordings set (or running) and reminders on programmes still
 * to come, and the days out waited for from today; a reminder on a programme also set to record
 * is said once, as the recording. At most [max].
 */
internal fun osUpcoming(
    recordings: List<LiveRecordings.Recording>,
    reminders: List<LiveReminders.Reminder>,
    waits: List<OsComingSoon.Wait>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    max: Int = 12
): List<OsUpcoming> {
    val out = ArrayList<OsUpcoming>()
    recordings.filter { (it.state == LiveRecordings.SCHEDULED || it.state == LiveRecordings.RECORDING) && it.stop > now }.forEach { r ->
        out += OsUpcoming(
            "rec:${r.id}", if (r.state == LiveRecordings.RECORDING) OsUpcoming.Kind.RECORDING else OsUpcoming.Kind.RECORD,
            r.title, r.start, r.channelName, channelId = r.channelId, stop = r.stop
        )
    }
    val recorded = recordings.map { it.channelId to it.start }.toSet()
    reminders.filter { it.start > now - 5 * 60_000L && (it.channelId to it.start) !in recorded }.forEach { m ->
        out += OsUpcoming("rem:${m.channelId}@${m.start}", OsUpcoming.Kind.REMIND, m.title, m.start, m.channelName, channelId = m.channelId)
    }
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    waits.forEach { w ->
        val day = runCatching { LocalDate.parse(w.date.take(10)) }.getOrNull() ?: return@forEach
        if (day.isBefore(today)) return@forEach
        out += OsUpcoming(
            "out:${w.id}", OsUpcoming.Kind.OUT, w.name, day.atStartOfDay(zone).toInstant().toEpochMilli(),
            when {
                w.what.isNotBlank() -> w.what
                w.home -> "Out at home"
                w.cinema -> "In cinemas"
                else -> if (w.type == "series") "New season" else "Out"
            },
            id = w.id, type = w.type
        )
    }
    return out.sortedBy { it.at }.take(max)
}

/** "Now", "Today 15:23", "Tomorrow 20:00", "Fri 21:00"; a day out by its day alone, "Fri 8 Jan". */
internal fun osUpcomingWhen(u: OsUpcoming, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (u.kind == OsUpcoming.Kind.RECORDING) return "Recording now"
    val at = java.time.Instant.ofEpochMilli(u.at).atZone(zone)
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val gap = java.time.temporal.ChronoUnit.DAYS.between(today, at.toLocalDate())
    // (an airing in the TV day's words the Recordings list and the guide use, "Tonight 01:08"
    // past midnight too: the calendar said "Today 01:08" there, critic film round 42)
    val day = if (u.kind != OsUpcoming.Kind.OUT) com.lumera.app.livetv.osDayWord(
        u.at, now, java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH), java.util.TimeZone.getTimeZone(zone)
    ) else when (gap) {
        0L -> "Today"
        1L -> "Tomorrow"
        in 2L..6L -> at.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)
        else -> at.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH))
    }
    if (u.kind == OsUpcoming.Kind.OUT) return day
    val hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT)
    // (with its end where it is known, as the Recordings list says the same airing: the tile gave
    // the start alone, critic film round 54)
    val end = u.stop?.takeIf { it > u.at }?.let { " \u2013 " + java.time.Instant.ofEpochMilli(it).atZone(zone).format(hm) } ?: ""
    return "$day ${at.format(hm)}$end"
}

/**
 * Neon Tokyo OS: "Coming up" on the Watchlist, a row of what the household has set going: what
 * records, what it is reminded of, what it waits for, each on a glass tile with its day and time
 * and where (critic film rounds 35-36: no calendar of what is coming). OK goes to the channel (or
 * the title's page); OK held takes the recording or the reminder back.
 */
@Composable
internal fun OsComingUpRow(
    list: List<OsUpcoming>,
    startPadding: Dp,
    drawerRequester: FocusRequester,
    entryRequester: FocusRequester?,
    /** The first tile's, always: where the focus goes when the row under it empties. */
    firstRequester: FocusRequester? = null,
    onTune: (String) -> Unit,
    onOpen: (OsUpcoming) -> Unit,
    onCancel: (OsUpcoming) -> Unit,
    /** Another row's first card, where the focus goes when the last tile here is taken off. */
    elsewhere: FocusRequester? = null,
    /** No hold hint: a hold does nothing while the Watchlist's Undo notice stands (critic film round 48). */
    holdsOff: Boolean = false
) {
    if (list.isEmpty()) return
    val now = remember(list) { System.currentTimeMillis() }
    var focusedAt by remember { mutableIntStateOf(-1) }
    // (as Watched lately has it: the tile dims while it is held and goes when the key comes up, and
    // the rest of the hold belongs to no other tile. Taken off at once, the focus went to the next
    // one with the key still down and cancelled that too, and with none left it fell to the rail's
    // profile; the speed critic, round 22)
    var refocus by remember { mutableStateOf<Int?>(null) }
    val requesters = remember(list.size) { List(list.size) { FocusRequester() } }
    var swallowUntilUp by remember { mutableStateOf(false) }
    var going by remember { mutableStateOf<OsUpcoming?>(null) }
    LaunchedEffect(list) {
        val at = refocus ?: return@LaunchedEffect
        if (going != null) return@LaunchedEffect
        refocus = null
        runCatching { requesters[at.coerceIn(0, requesters.lastIndex)].requestFocus() }
    }
    Column(Modifier.padding(top = 10.dp, bottom = 8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = startPadding, bottom = 14.dp).height(28.dp)
        ) {
            Text(
                "Coming up",
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.9f)
            )
            val f = list.getOrNull(focusedAt)
            if (f != null && f.kind != OsUpcoming.Kind.OUT && !holdsOff) {
                Spacer(Modifier.width(18.dp))
                com.lumera.app.os.OsHoldHint(if (f.kind == OsUpcoming.Kind.REMIND) "Hold to cancel the reminder" else if (f.kind == OsUpcoming.Kind.RECORDING) "Hold to stop recording" else "Hold to cancel the recording")
            }
        }
        LazyRow(
            contentPadding = PaddingValues(start = startPadding, end = 160.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            itemsIndexed(list, key = { _, u -> u.key }) { i, u ->
                ComingUpTile(
                    u, osUpcomingWhen(u, now), first = i == 0,
                    dimmed = going?.key == u.key,
                    modifier = Modifier
                        .focusRequester(requesters[i])
                        .then(if (i == 0) Modifier.focusProperties { left = drawerRequester } else Modifier)
                        .then(if (i == 0 && entryRequester != null) Modifier.focusRequester(entryRequester) else Modifier)
                        .then(if (i == 0 && firstRequester != null) Modifier.focusRequester(firstRequester) else Modifier)
                        .onFocusChanged { s -> if (s.isFocused) focusedAt = i else if (focusedAt == i) focusedAt = -1 }
                        .onPreviewKeyEvent { e ->
                            val n = e.nativeKeyEvent
                            val ok = n.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || n.keyCode == android.view.KeyEvent.KEYCODE_ENTER
                            when {
                                !ok -> false
                                swallowUntilUp -> {
                                    if (n.action == android.view.KeyEvent.ACTION_UP) {
                                        swallowUntilUp = false
                                        going?.let { g ->
                                            going = null
                                            // (the last one: the focus to another row, or this page's
                                            // place in the rail, before the row goes)
                                            if (list.size <= 1) {
                                                val moved = elsewhere?.let { r -> runCatching { r.requestFocus() }.isSuccess } == true
                                                if (!moved) runCatching { drawerRequester.requestFocus() }
                                            }
                                            android.util.Log.i("NeonFilm", "coming up: cancel ${g.title} (${g.kind})")
                                            onCancel(g)
                                        }
                                    }
                                    true
                                }
                                // (held some 0.8 s: the key's repeats have begun)
                                u.kind != OsUpcoming.Kind.OUT && n.action == android.view.KeyEvent.ACTION_DOWN && n.repeatCount >= 6 -> {
                                    swallowUntilUp = true
                                    refocus = i
                                    going = u
                                    true
                                }
                                else -> false
                            }
                        },
                    onClick = {
                        android.util.Log.i("NeonFilm", "coming up: open ${u.title} (${u.kind})")
                        val c = u.channelId
                        if (c != null) onTune(c) else onOpen(u)
                    }
                )
            }
        }
    }
}

@Composable
private fun ComingUpTile(
    u: OsUpcoming,
    whenWords: String,
    first: Boolean,
    /** Held: it goes when the key comes up. */
    dimmed: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val lift by animateFloatAsState(if (focused) 1.06f else 1f, label = "comingLift")
    val plate by animateColorAsState(if (focused) Color(0xFFEEF3FA) else Color.White.copy(alpha = 0.08f), label = "comingPlate")
    val ink = if (focused) Color(0xFF0A1426) else Color.White
    val shape = RoundedCornerShape(14.dp)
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
            // (wide enough for the whole airing, "Tonight 18:22 – 19:52 · Cinema Blue · in 1 h 6
            // min": at 250 dp "in …" never fitted and the row stood half empty, critic film round 54)
            .width(344.dp)
            .height(96.dp)
            .graphicsLayer {
                scaleX = lift; scaleY = lift
                alpha = if (dimmed) 0.35f else 1f
                if (first) transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .background(plate, shape)
            .border(1.dp, Color.White.copy(alpha = if (focused) 0f else 0.14f), shape)
            .clickable(interactionSource = source, indication = null) { onClick() }
            .focusable(interactionSource = source)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // (a record-every rule says so on its line, as Recordings says it, critic film round 39)
        val every = u.kind == OsUpcoming.Kind.RECORD && u.channelId != null && com.lumera.app.livetv.LiveRecordings.follows(u.channelId, u.title)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (u.kind) {
                    // (the guide's own red marks: a dot while it records, a ring when set, a dot in
                    // a ring for a record-every rule; a dot for "WILL RECORD" said "recording now"
                    // in the guide's words, critic film round 37)
                    OsUpcoming.Kind.RECORDING -> com.lumera.app.livetv.OsRecMark('r')
                    OsUpcoming.Kind.RECORD -> com.lumera.app.livetv.OsRecMark(if (every) 'e' else 's')
                    OsUpcoming.Kind.REMIND ->
                        Icon(Icons.Outlined.NotificationsActive, null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
                    OsUpcoming.Kind.OUT ->
                        Icon(Icons.Outlined.CalendarMonth, null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    when (u.kind) {
                        OsUpcoming.Kind.RECORDING -> "RECORDING"
                        // (a rule says so in the head, which has the room: "· every time" on the
                        // line under it was cut to "· ev…", critic film round 40)
                        OsUpcoming.Kind.RECORD -> if (every) "WILL RECORD  \u00B7  EVERY TIME" else "WILL RECORD"
                        OsUpcoming.Kind.REMIND -> "REMINDER"
                        OsUpcoming.Kind.OUT -> "OUT"
                    },
                    fontFamily = com.lumera.app.ui.theme.GlassFamily,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    color = ink.copy(alpha = 0.6f),
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                u.title,
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            // (and how soon, where it fits: "· in 38 min", as every airing line in Live TV says it,
            // critic film round 53; dropped again when it would cut the channel's name)
            val soon = remember(u.key, u.at) {
                // (minutes under an hour, halves above it, "in 2½ h", as Recordings and the Live TV
                // menus give the same airing, critic film round 60)
                if (u.kind == OsUpcoming.Kind.RECORD || u.kind == OsUpcoming.Kind.REMIND) com.lumera.app.livetv.osStartsInHalf(u.at, System.currentTimeMillis()) else null
            }
            var soonFits by remember(u.key, soon) { androidx.compose.runtime.mutableStateOf(soon != null) }
            Text(
                "$whenWords  \u00B7  ${u.where}" + (if (soonFits && soon != null) "  \u00B7  $soon" else ""),
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = ink.copy(alpha = if (focused) 0.7f else 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (soonFits && it.hasVisualOverflow) soonFits = false }
            )
        }
    }
}
