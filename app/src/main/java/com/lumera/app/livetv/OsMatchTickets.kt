package com.lumera.app.livetv

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.lumera.app.launcher.HockeyGame
import com.lumera.app.launcher.HockeyTeam
import com.lumera.app.launcher.HomeHockey
import com.lumera.app.launcher.TeamBadge
import com.lumera.app.launcher.teamColour
import org.json.JSONArray
import org.json.JSONObject

/** A match of the household's team as it was seen: its ticket says what was on the picture, and no more. */
internal data class OsMatchSeen(
    val title: String,
    /** The two sides as the title names them, and as SHL's own list has them (their crest and colour). */
    val first: HockeyTeam, val second: HockeyTeam,
    val start: Long, val stop: Long,
    /** When it was last on the screen, and for how long in all. */
    val at: Long, val seenMs: Long,
    val channel: String,
    /** The score as it stood on the picture then; null where none was known. */
    val score: OsLiveScore.Score? = null,
    /** The goals seen, as a share of the airing, and whose (0 the first side, 1 the other). */
    val goals: List<Pair<Float, Int>> = emptyList(),
    /** The viewer asked how one left midway ended: [score] is that one. */
    val told: Boolean = false
) {
    val id: String get() = "match|$start|${first.short}|${second.short}"
    val name: String get() = "${first.short} \u2013 ${second.short}"
    /** "SHL" out of "SHL: Luleå – Frölunda". */
    val league: String? get() = title.substringBefore(": ", "").trim().takeIf { it.length in 1..24 }
    /** Seen to its end: the score on the picture was the last one, or the airing was all but over. */
    val done: Boolean get() = told || score?.live == false || at >= stop - 5 * 60_000L || at - start >= OVER_MS

    companion object {
        /** Three periods and two breaks are over by now. */
        const val OVER_MS = 140 * 60_000L
    }
}

/**
 * Neon Tokyo OS: a match of one's own team leaves a ticket, as a film does (the film critic, round
 * 70: films left tickets and prints, a match left nothing). In the two teams' colours, with the
 * goals one saw marked along its foot. Left midway it keeps its stub with the score as it stood, and
 * never tells how it ended unless it is asked.
 */
internal object OsMatchTickets {
    private const val PREFS = "os_match_tickets"
    private const val KEPT = 12
    /** Seen for this long it was watched, not zapped past. */
    private const val LEAST_MS = 10 * 60_000L

    var list by mutableStateOf<List<OsMatchSeen>>(emptyList())
        private set
    private var of: Int? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reads [profile]'s: off the main thread. */
    fun load(context: Context, profile: Int) {
        if (of == profile) return
        list = read(prefs(context).getString("$profile", null))
        of = profile
    }

    private fun keep(context: Context, profile: Int, all: List<OsMatchSeen>) {
        list = all
        of = profile
        prefs(context).edit().putString("$profile", words(all)).apply()
    }

    /**
     * [programme], a match on [channel], has been on the screen [ms] more. [score] is null while the
     * picture is behind live: what it shows is not what the score says.
     */
    fun seen(context: Context, profile: Int, programme: Programme, channel: IptvChannel, ms: Long, score: OsLiveScore.Score?, now: Long = System.currentTimeMillis()) {
        load(context, profile)
        val sides = OsTeams.teamsOf(programme.title)
        if (sides.size != 2) return
        val (a, b) = sides.map { team(it) }
        val fresh = OsMatchSeen(programme.title, a, b, programme.start, programme.stop, now, 0L, channel.id)
        val before = list.firstOrNull { it.id == fresh.id } ?: pending?.takeIf { it.id == fresh.id } ?: fresh
        val goals = if (score == null) before.goals else OsLiveScore.marks(programme.title, programme.start, programme.stop).mapNotNull { g ->
            val by = g.by ?: return@mapNotNull null
            val side = if (OsLiveScore.named(by, sides[0])) 0 else 1
            ((g.at - programme.start).toFloat() / (programme.stop - programme.start)).coerceIn(0f, 1f) to side
        }.ifEmpty { before.goals }
        val next = before.copy(
            at = maxOf(before.at, now), seenMs = before.seenMs + ms, channel = channel.id,
            score = score ?: before.score, goals = goals,
            first = a.takeIf { it.icon != null } ?: before.first, second = b.takeIf { it.icon != null } ?: before.second
        )
        if (next.seenMs < (if (OsLiveScore.fake != null) 3_000L else LEAST_MS)) { pending = next; return }
        if (list.none { it.id == next.id }) Log.i("NeonLive", "match ticket: ${next.name}")
        pending = null
        keep(context, profile, (listOf(next) + list.filter { it.id != next.id }).take(KEPT))
    }

    private var pending: OsMatchSeen? = null

    /** The airing on [channel] a ticket is of, at [at]: the guide may no longer reach back to it. */
    fun airing(channel: String, at: Long): Programme? =
        list.firstOrNull { it.channel == channel && at >= it.start && at < it.stop }?.let { Programme(it.start, it.stop, it.title) }

    /** The CI's OS pass: one left midway, a few days ago. */
    fun made(context: Context, profile: Int, now: Long) {
        val start = now - 75 * 3_600_000L
        OsLiveScore.made = HockeyGame(
            id = "ci-made", start = start, state = "post-game", home = team("Luleå"), away = team("Skellefteå"),
            homeScore = 3, awayScore = 2, overtime = true, shootout = false, venue = null, round = null
        )
        keep(context, profile, listOf(OsMatchSeen(
            "SHL: Luleå \u2013 Skellefteå", team("Luleå"), team("Skellefteå"), start, start + 150 * 60_000L, start + 96 * 60_000L, 82 * 60_000L, "ci",
            score = OsLiveScore.Score(2, 1, live = true), goals = listOf(0.19f to 1, 0.33f to 0, 0.58f to 0)
        )))
    }

    fun tell(context: Context, profile: Int, m: OsMatchSeen, games: List<HockeyGame>) {
        val last = ended(m, games, System.currentTimeMillis()) ?: return
        keep(context, profile, list.map { if (it.id == m.id) it.copy(told = true, score = last) else it })
    }
    fun forget(context: Context, profile: Int, id: String) = keep(context, profile, list.filter { it.id != id })
    fun putBack(context: Context, profile: Int, m: OsMatchSeen) = keep(context, profile, (list.filter { it.id != m.id } + m).sortedByDescending { it.at })

    /** The side a title calls [name], as SHL has it: its code, crest and colour. */
    private fun team(name: String): HockeyTeam {
        val known = OsLiveScore.seen.asSequence().flatMap { sequenceOf(it.home, it.away) }.firstOrNull { OsLiveScore.named(it, name) }
        val code = HomeHockey.teams.firstOrNull { (c, long) -> OsLiveScore.named(HockeyTeam(c, long.substringBefore(' '), long, null), name) }?.first
        return HockeyTeam(code ?: known?.code ?: name.take(3).uppercase(), name, known?.long ?: name, known?.icon)
    }

    /** How [m] ended, once SHL's list says so; null while it doesn't. */
    fun ended(m: OsMatchSeen, games: List<HockeyGame>, now: Long): OsLiveScore.Score? =
        OsLiveScore.of(m.title, games, now, m.start, m.stop)?.takeIf { !it.live }

    /** Its foot: the match from its start to its end, what was seen of it faint, each goal seen a mark in its side's colour. */
    fun foot(m: OsMatchSeen, hidden: Boolean): ImageBitmap {
        val n = 160
        val px = IntArray(n)
        val to = if (m.done) n else (((m.at - m.start).toFloat() / (m.stop - m.start)).coerceIn(0.02f, 1f) * n).toInt()
        val from = (to - (m.seenMs.toFloat() / (m.stop - m.start) * n).toInt()).coerceIn(0, to)
        for (i in from until to) px[i] = 0x477FA6D8
        // (two close together stand side by side: a green and a red that touched read as one, critic film round 72)
        var last = -4
        if (!hidden) for ((share, side) in m.goals.sortedBy { it.first }) {
            val c = bright(teamColour((if (side == 0) m.first else m.second).code)).toArgb()
            val at = maxOf((share * n).toInt(), last + 4).coerceIn(1, n - 3)
            last = at
            for (i in at - 1..at + 1) px[i] = c
        }
        // (and those that fell before one looked on, fainter, together where one came in: "3 – 1" stood
        // over a single mark, critic film round 71)
        if (!hidden) m.score?.let { s ->
            var x = (from - 3).coerceAtLeast(1)
            val before = before(m, s)
            if (before.size * 4 > x) x = (before.size * 4).coerceAtMost(n - 3)
            for (side in before.asReversed()) {
                if (x < 1) break
                val c = bright(teamColour((if (side == 0) m.first else m.second).code)).copy(alpha = 0.55f).toArgb()
                for (i in x..x + 1) px[i] = c
                x -= 4
            }
        }
        return Bitmap.createBitmap(px, n, 1, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    /** Whose the goals were that stood on the board before the first one seen (0 the first side, 1 the other). */
    internal fun before(m: OsMatchSeen, s: OsLiveScore.Score): List<Int> =
        List((s.first - m.goals.count { it.second == 0 }).coerceIn(0, 12)) { 0 } + List((s.second - m.goals.count { it.second == 1 }).coerceIn(0, 12)) { 1 }

    private fun bright(c: Color): Color = lerp(c, Color.White, 0.22f)

    internal fun words(all: List<OsMatchSeen>): String = JSONArray().apply {
        all.forEach { m ->
            fun team(t: HockeyTeam) = JSONObject().put("c", t.code).put("s", t.short).put("l", t.long).put("i", t.icon ?: "")
            put(JSONObject().put("t", m.title).put("a", team(m.first)).put("b", team(m.second)).put("from", m.start).put("to", m.stop)
                .put("at", m.at).put("ms", m.seenMs).put("ch", m.channel).put("told", m.told)
                .put("g", JSONArray().apply { m.goals.forEach { (s, k) -> put(s.toDouble()); put(k) } })
                .apply { m.score?.let { put("s1", it.first); put("s2", it.second); put("live", it.live); put("x", it.extra ?: "") } })
        }
    }.toString()

    internal fun read(words: String?): List<OsMatchSeen> = runCatching {
        val a = JSONArray(words ?: return emptyList())
        List(a.length()) { a.getJSONObject(it) }.map { o ->
            fun team(k: String) = o.getJSONObject(k).let { HockeyTeam(it.getString("c"), it.getString("s"), it.getString("l"), it.optString("i").ifBlank { null }) }
            val g = o.optJSONArray("g") ?: JSONArray()
            OsMatchSeen(
                o.getString("t"), team("a"), team("b"), o.getLong("from"), o.getLong("to"), o.getLong("at"), o.getLong("ms"), o.getString("ch"),
                score = if (o.has("s1")) OsLiveScore.Score(o.getInt("s1"), o.getInt("s2"), o.optBoolean("live"), o.optString("x").ifBlank { null }) else null,
                goals = List(g.length() / 2) { g.getDouble(it * 2).toFloat() to g.getInt(it * 2 + 1) },
                told = o.optBoolean("told")
            )
        }
    }.getOrDefault(emptyList())
}

/** The ticket's art: the two sides' colours met along a slant of light, a crest (or its letter) on each. */
@Composable
internal fun OsMatchArt(first: HockeyTeam, second: HockeyTeam, modifier: Modifier = Modifier, small: Boolean = false) {
    val crest = if (small) 26.dp else 36.dp
    val edgeX = if (small) 7.dp else 13.dp
    val edgeY = if (small) 8.dp else 15.dp
    val a = teamColour(first.code)
    val b = teamColour(second.code)
    Box(
        modifier.fillMaxSize().background(Color(0xFF0B1530)).drawBehind {
            val high = size.height * 0.60f
            val low = size.height * 0.40f
            val top = Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, low); lineTo(0f, high); close() }
            val foot = Path().apply { moveTo(0f, high); lineTo(size.width, low); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(top, Brush.linearGradient(listOf(lerp(a, Color.White, 0.10f), lerp(a, Color.Black, 0.42f)), Offset.Zero, Offset(size.width * 0.4f, high)))
            drawPath(foot, Brush.linearGradient(listOf(lerp(b, Color.Black, 0.46f), lerp(b, Color.White, 0.06f)), Offset(size.width * 0.4f, low), Offset(size.width, size.height)))
            drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, high), Offset(size.width, low), 7.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.92f), Offset(0f, high), Offset(size.width, low), 1.5.dp.toPx())
        }
    ) {
        TeamBadge(first, Modifier.align(Alignment.TopStart).offset(edgeX, edgeY).size(crest))
        TeamBadge(second, Modifier.align(Alignment.BottomEnd).offset(-edgeX, -edgeY).size(crest))
    }
}
