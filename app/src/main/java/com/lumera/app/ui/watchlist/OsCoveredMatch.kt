package com.lumera.app.ui.watchlist

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lumera.app.launcher.BoardWords
import com.lumera.app.launcher.HomeProfile
import com.lumera.app.launcher.HomeWatchingEntryPoint
import com.lumera.app.launcher.HomeWatchingSource
import com.lumera.app.launcher.HomeBoard
import com.lumera.app.launcher.LocalHomeLook
import com.lumera.app.launcher.NeonTile
import com.lumera.app.launcher.TodayExtra
import com.lumera.app.launcher.teamColour
import com.lumera.app.livetv.OsLiveScore
import com.lumera.app.livetv.OsMatchArt
import com.lumera.app.livetv.OsMatchSeen
import com.lumera.app.livetv.OsMatchTickets
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsOn
import dagger.hilt.android.EntryPointAccessors
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: the morning after a match one went to bed from, its ticket lies on Home with the
 * stub face down: that it has ended, not how (the film critic, round 71). OK turns it over. Whoever
 * would rather see it played never has to hear it from their own box.
 */
internal object OsCoveredMatch {
    private const val KEY = "match"

    data class Covered(val profileId: Int, val match: OsMatchSeen, val end: OsLiveScore.Score, val demo: Boolean)

    /** Of [seen], the match left midway last evening, in the morning only ([OsMorningStub.pick]'s own hours). */
    fun pick(seen: List<OsMatchSeen>, now: Long, zone: ZoneId = ZoneId.systemDefault()): OsMatchSeen? {
        val here = Instant.ofEpochMilli(now).atZone(zone)
        if (here.hour !in 5..11) return null
        val five = here.toLocalDate().atTime(5, 0).atZone(zone).toInstant().toEpochMilli()
        val evening = here.toLocalDate().minusDays(1).atTime(17, 0).atZone(zone).toInstant().toEpochMilli()
        return seen.filter { !it.done && it.at in evening until five }.maxByOrNull { it.at }
    }

    suspend fun look(context: Context, profile: HomeProfile) {
        val found = withContext(Dispatchers.IO) { runCatching { find(context, profile) }.onFailure { android.util.Log.w("NeonFilm", "covered match", it) }.getOrNull() }
        if (found == null) { away(); return }
        android.util.Log.i("NeonFilm", "covered match: ${found.match.name}")
        TodayExtra.put(TodayExtra.Card(KEY, "Last night\u2019s match") { m -> CoveredCard(found, m) })
    }

    fun away() = TodayExtra.remove(KEY)

    private suspend fun find(context: Context, profile: HomeProfile): Covered? {
        val demo = OsMorningStub.demo
        if (!demo && !HomeBoard.get(context, profile.id).inSight) return null
        val all = EntryPointAccessors.fromApplication(context.applicationContext, HomeWatchingEntryPoint::class.java).dao().getProfiles().first()
        val mine = HomeWatchingSource.match(profile.name, all) ?: all.firstOrNull().takeIf { demo } ?: return null
        OsMatchTickets.load(context, mine.id)
        val now = System.currentTimeMillis()
        val m = (if (demo) OsMatchTickets.list.firstOrNull { !it.done } else pick(OsMatchTickets.list, now)) ?: return null
        val end = OsMatchTickets.ended(m, OsLiveScore.games(context).orEmpty(), now) ?: (if (demo) OsLiveScore.Score(3, 2, live = false, extra = "OT") else return null)
        return Covered(mine.id, m, end, demo)
    }

    fun turned(context: Context, c: Covered) {
        android.util.Log.i("NeonFilm", "covered match: turned over")
        // (the ticket in Watched lately says it too from now on)
        OsMatchTickets.tell(context, c.profileId, c.match, OsLiveScore.seen)
    }
}

@Composable
private fun CoveredCard(c: OsCoveredMatch.Covered, modifier: Modifier) {
    val context = LocalContext.current
    val m = c.match
    var open by remember(m.id) { mutableStateOf(false) }
    val turn = remember(m.id) { Animatable(0f) }
    LaunchedEffect(open) { if (open) { if (OsAccess.reduceMotion) turn.snapTo(1f) else turn.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) } }
    val over by remember(m.id) { derivedStateOf { turn.value > 0.5f } }
    NeonTile(
        width = STUB_WIDE, height = STUB_HIGH, shape = RoundedCornerShape(LocalHomeLook.current.corner), color = OsOn.light,
        // (once to turn it, and once more to put it away)
        onClick = { if (!open) { open = true; OsCoveredMatch.turned(context, c) } else OsCoveredMatch.away() },
        onFocus = {},
        modifier = modifier,
        onGlass = { Row(Modifier.fillMaxSize().clip(RoundedCornerShape(LocalHomeLook.current.corner))) { Box(Modifier.width(64.dp).fillMaxHeight()) { OsMatchArt(m.first, m.second, small = true) }; Spacer(Modifier.weight(1f)) } }
    ) { _ ->
        Column(Modifier.fillMaxSize().padding(start = 78.dp, end = STUB_OFF + 12.dp), verticalArrangement = Arrangement.Center) {
            BoardWords(if (open) "HOW IT ENDED" else "IT HAS ENDED", 10.5f, alpha = 0.72f, bold = true, spaced = true)
            Spacer(Modifier.height(1.dp))
            BoardWords(m.name, 19f, bold = true)
            Spacer(Modifier.height(1.dp))
            val left = m.score?.takeIf { !OsLiveScore.hidden }?.let { "You left at ${it.words}" }
            BoardWords(if (open) listOfNotNull(left, "OK puts it away").joinToString("  \u00B7  ") else "OK turns the result over", 12.5f, alpha = 0.74f)
        }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .offset(x = (-11).dp)
                .size(width = 66.dp, height = 62.dp)
                .graphicsLayer {
                    rotationZ = 5.5f
                    // (past the middle its other side, never mirrored)
                    rotationY = if (turn.value <= 0.5f) 180f * turn.value else 180f * turn.value - 180f
                    cameraDistance = 14f * density
                }
                .drawBehind {
                    drawStub(m.id)
                    if (!over) {
                        // (its back: the two sides' colours as a printer's bands, and nothing to read)
                        val w = 5.dp.toPx()
                        listOf(m.first, m.second).forEachIndexed { i, t ->
                            drawRect(teamColour(t.code).copy(alpha = 0.85f), Offset(size.width * 0.4f + i * (w + 3.dp.toPx()), 9.dp.toPx()), Size(w, size.height - 18.dp.toPx()))
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (over) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 5.dp)) {
                BoardWords(c.end.words, 17f, bold = true, color = Color(0xFF0A1530))
                BoardWords(c.end.extra ?: "FULL TIME", 7.5f, alpha = 0.66f, bold = true, color = Color(0xFF0A1530))
            }
        }
    }
}
