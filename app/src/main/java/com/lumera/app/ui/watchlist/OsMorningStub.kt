package com.lumera.app.ui.watchlist

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.launcher.BoardWords
import com.lumera.app.domain.ContinueEntry
import com.lumera.app.launcher.HomeBoard
import com.lumera.app.launcher.HomeProfile
import com.lumera.app.launcher.HomeWatchingEntryPoint
import com.lumera.app.launcher.HomeWatchingSource
import com.lumera.app.launcher.LocalHomeLook
import com.lumera.app.launcher.NeonTile
import com.lumera.app.launcher.TodayExtra
import com.lumera.app.domain.continueWatching
import com.lumera.app.os.OsOn
import com.lumera.app.ui.player.os.OsFilmColours
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Neon Tokyo OS: the morning after a film its ticket lies on Home, torn, as one finds it in the
 * coat's pocket (whole-OS critic, round 64). A guest on the board ([TodayExtra], agreed with Home):
 * it comes by itself between five and noon, for the profile that saw something to its end the
 * evening before and keeps its widgets in sight, and is gone once it has been pressed. OK opens the
 * title's page, where it can be rated.
 */
internal object OsMorningStub {
    private const val KEY = "stub"
    private const val PREFS = "os_morning_stub"
    private const val HOUR = 3_600_000L

    /** The CI's OS pass ("nt_stub"): the last ticket of the history, whatever the hour. */
    var demo by mutableStateOf(false)

    data class Stub(val profileId: Int, val row: WatchHistoryEntity, val entry: ContinueEntry, val admit: String, val with: String?, val colours: IntArray?)

    /**
     * Which of [rows] (one profile's, any order) has its ticket on Home at [now]: the last thing seen
     * to its end between 17:00 the day before and 05:00; null outside the morning.
     */
    fun pick(rows: List<WatchHistoryEntity>, now: Long, zone: ZoneId = ZoneId.systemDefault()): WatchHistoryEntity? {
        val here = Instant.ofEpochMilli(now).atZone(zone)
        if (here.hour !in 5..11) return null
        val five = here.toLocalDate().atTime(5, 0).atZone(zone).toInstant().toEpochMilli()
        val evening = here.toLocalDate().minusDays(1).atTime(17, 0).atZone(zone).toInstant().toEpochMilli()
        // (played here: a title marked as watched, or one from another service, has no place in it)
        return rows.filter { it.watched && it.position > 0L && it.duration > 0L && it.lastWatched in evening until five }
            .maxByOrNull { it.lastWatched }
    }

    /** Looks for [profile]'s ticket as Home comes up and as the morning begins and ends. */
    @Composable
    fun Watch(profile: HomeProfile) {
        if (!com.lumera.app.os.NeonOs.box) return
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(profile.id, demo) {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val stub = withContext(Dispatchers.IO) { runCatching { find(context, profile) }.onFailure { android.util.Log.w("NeonFilm", "morning stub", it) }.getOrNull() }
                    show(context, stub)
                    OsCoveredMatch.look(context, profile)
                    // (to the next turn, five or noon, so nobody's board moves under them in between)
                    delay(untilTurn(ZonedDateTime.now()))
                }
            }
        }
        // (what nobody had yet and was asked for: the sources again, a few times a day)
        LaunchedEffect(profile.id) {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // (Home comes up first)
                delay(4_000L)
                while (true) OsTellHere.rest(OsTellHere.look(context, profile))
            }
        }
        // (one list for the whole box: another profile's ticket is not theirs)
        DisposableEffect(profile.id) { onDispose { TodayExtra.remove(KEY); OsCoveredMatch.away(); OsTellHere.away() } }
    }

    fun untilTurn(now: ZonedDateTime): Long {
        val next = listOf(5, 12, 29).map { now.toLocalDate().plusDays((it / 24).toLong()).atTime(it % 24, 0).atZone(now.zone) }.first { it.isAfter(now) }
        return (java.time.Duration.between(now, next).toMillis() + 2_000L).coerceAtLeast(60_000L)
    }

    private suspend fun find(context: Context, profile: HomeProfile): Stub? {
        if (!demo && !HomeBoard.get(context, profile.id).inSight) return null
        val dao = EntryPointAccessors.fromApplication(context.applicationContext, HomeWatchingEntryPoint::class.java).dao()
        val all = dao.getProfiles().first()
        val mine = HomeWatchingSource.match(profile.name, all) ?: all.firstOrNull().takeIf { demo } ?: return null
        val now = System.currentTimeMillis()
        val rows = dao.getSeenSince(mine.id, if (demo) 0L else now - 48 * HOUR)
        val row = (if (demo) rows.firstOrNull { it.position > 0L } else pick(rows, now)) ?: return null
        if (!demo && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("done", null) == doneKey(row)) return null
        val entry = continueWatching(listOf(row.copy(watched = false))).firstOrNull() ?: return null
        return Stub(mine.id, row, entry, profile.name, OsTickets.with(context, mine.id, entry.id), OsFilmColours.of(context, mine.id, row.id))
    }

    private fun doneKey(row: WatchHistoryEntity) = "${row.profileId}|${row.id}|${row.lastWatched / HOUR}"

    private fun show(context: Context, stub: Stub?) {
        if (stub == null) { TodayExtra.remove(KEY); return }
        android.util.Log.i("NeonFilm", "morning stub: ${stub.row.title}")
        TodayExtra.put(TodayExtra.Card(KEY, "Last night\u2019s ticket") { m -> StubCard(stub, m) })
    }

    fun opened(context: Context, stub: Stub) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("done", doneKey(stub.row)).apply()
        android.util.Log.i("NeonFilm", "morning stub: open ${stub.row.title}")
        HomeWatchingSource.open(context, stub.profileId, stub.entry)
        // (gone when they come back, not under the press)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ TodayExtra.remove(KEY) }, 900L)
    }
}

/**
 * The ticket on Home's own glass: the poster, what it was and for whom, the film's colours along
 * its foot, and the stub torn off, lying a little askew beside it with the hour the film ended.
 */
@Composable
private fun StubCard(s: OsMorningStub.Stub, modifier: Modifier) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val shape = RoundedCornerShape(look.corner)
    val ended = remember(s) { Instant.ofEpochMilli(s.row.lastWatched).atZone(ZoneId.systemDefault()) }
    val band = remember(s) { s.colours?.let { OsFilmColours.picture(it) } }
    NeonTile(
        width = STUB_WIDE, height = STUB_HIGH, shape = shape, color = OsOn.light,
        onClick = { OsMorningStub.opened(context, s) },
        onFocus = {},
        modifier = modifier,
        onGlass = {
            // (in the card's own shape: its corners stood out past the focus's white rim, critic film round 72)
            Row(Modifier.fillMaxSize().clip(shape)) {
                Box(Modifier.width(64.dp).fillMaxHeight().background(Brush.verticalGradient(listOf(Color(0xFF274B78), Color(0xFF0B1530))))) {
                    if (!s.entry.poster.isNullOrBlank()) AsyncImage(
                        model = s.entry.poster, contentDescription = null, contentScale = ContentScale.Crop,
                        alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f), modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.weight(1f))
            }
            if (band != null) Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 64.dp, end = STUB_OFF)) {
                Image(band, null, Modifier.fillMaxWidth().height(6.dp), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None)
            }
        }
    ) { _ ->
        Column(
            Modifier.fillMaxSize().padding(start = 78.dp, end = STUB_OFF + 12.dp, bottom = if (band != null) 5.dp else 0.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            BoardWords(if (ended.hour in 5..16) "SEEN" else "LAST NIGHT", 10.5f, alpha = 0.72f, bold = true, spaced = true)
            Spacer(Modifier.height(1.dp))
            BoardWords(s.entry.name, 19f, bold = true)
            Spacer(Modifier.height(1.dp))
            // (in the ticket's own words: "ADMIT NEON AND SARA" here was "ADMIT TWO" over "NEON + SARA"
            // in the wallet, critic film round 73)
            val admit = OsTickets.admit(s.admit, s.with)
            BoardWords(listOfNotNull(OsTickets.episode(s.row.id), if (admit.second == null) admit.first else "${admit.first} \u00B7 ${admit.second}").joinToString("  \u00B7  "), 12.5f, alpha = 0.74f)
        }
        // (the stub: its own piece of the paper, torn along the same edge)
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .offset(x = (-11).dp)
                .size(width = 66.dp, height = 62.dp)
                .graphicsLayer { rotationZ = 5.5f }
                .drawBehind { drawStub(s.row.id) },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 5.dp)) {
                BoardWords(ended.format(DateTimeFormatter.ofPattern("HH:mm")), 16f, bold = true, color = Color(0xFF0A1530))
                BoardWords("THE END", 7.5f, alpha = 0.66f, bold = true, color = Color(0xFF0A1530))
            }
        }
    }
}

internal val STUB_WIDE = 417.5.dp
internal val STUB_HIGH = 84.dp
internal val STUB_OFF = 92.dp

/** The torn stub's paper: a ragged edge at the left, [id]'s own tear, round corners at the right. */
internal fun DrawScope.drawStub(id: String) {
    val r = 6.dp.toPx()
    val bite = 4.dp.toPx()
    val teeth = 9
    val p = Path().apply {
        moveTo(bite * OsTickets.tooth(id, 0), 0f)
        lineTo(size.width - r, 0f)
        quadraticTo(size.width, 0f, size.width, r)
        lineTo(size.width, size.height - r)
        quadraticTo(size.width, size.height, size.width - r, size.height)
        lineTo(bite * OsTickets.tooth(id, teeth), size.height)
        for (i in teeth - 1 downTo 1) lineTo(bite * OsTickets.tooth(id, i), size.height * i / teeth)
        close()
    }
    for (i in 3 downTo 1) drawPath(p, Color.Black, alpha = 0.07f, style = Stroke(i * 5.dp.toPx()))
    drawPath(p, Color(0xFFF1F6FB))
    clipPath(p) {
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.14f), Color.Transparent), endX = size.width * 0.35f), Offset.Zero, Size(size.width, size.height))
    }
}
