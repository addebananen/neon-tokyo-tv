package com.lumera.app.livetv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.lumera.app.launcher.HockeyGame
import com.lumera.app.launcher.HockeyTeam
import com.lumera.app.launcher.HomeHockey
import java.text.Normalizer

/**
 * Neon Tokyo OS: the score of an SHL match on a channel, beside its name on the channel's banner,
 * from SHL's own open schedule (the one the Today row's hockey card reads), as Apple TV's and
 * YouTube TV's live sport show it: "SHL: Luleå – Frölunda" with "● 2 – 1" while it is on and
 * "FINAL 3 – 2" once it is over. The sides stand in the title's own order, whoever is at home.
 * Never while the picture is behind live (from the start, rewound, paused): the score would tell
 * what the picture has yet to show.
 */
object OsLiveScore {
    /** The CI's OS pass: a made-up game on now, "Luleå 2–1 Frölunda" (nt_score). */
    @Volatile var fake: String? = null
    /** And one played out, for a ticket left midway. */
    @Volatile var made: HockeyGame? = null

    /** A match's score, its first number the side the title names first. */
    data class Score(val first: Int, val second: Int, val live: Boolean, val extra: String? = null) {
        val words: String get() = "$first \u2013 $second"
    }

    /** How often a match on now asks for the score again (SHL's own cache turns each minute). */
    val everyMs: Long get() = if (fake != null) 4_000L else HomeHockey.LIVE_FRESH_MS

    /**
     * Scores kept hidden, for every match, everywhere (the banner's chip says "Score hidden", the
     * lines that carry a score leave it out, a goal says nothing), until shown again: set from a
     * match's channel menu, kept on the box. Read once with the first [games], so it holds before
     * any score can be shown.
     */
    // (a match to watch later unspoilt, as YouTube TV's "Hide scores": critic film round 38)
    var hidden by androidx.compose.runtime.mutableStateOf(false)
        private set
    @Volatile private var hiddenRead = false

    fun setHidden(context: Context, on: Boolean) {
        hidden = on
        hiddenRead = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(HIDDEN_KEY, on).apply()
    }

    private fun readHidden(context: Context) {
        if (hiddenRead) return
        hiddenRead = true
        hidden = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(HIDDEN_KEY, false)
    }

    private const val PREFS = "neon_os_live"
    private const val HIDDEN_KEY = "scores_hidden"

    /** The games the score can come from: the followed team's season (or the CI's made-up one). */
    suspend fun games(context: Context, now: Long = System.currentTimeMillis()): List<HockeyGame>? {
        readHidden(context)
        val got = (fake?.let { f -> listOfNotNull(fakeGame(f, now)) } ?: HomeHockey.games(context, now)).let { all -> made?.let { all.orEmpty() + it } ?: all }
        if (got != null) {
            val fresh = newGoals(seen, got, if (fake != null) now else now - SEEN_LATE_MS)
            if (fresh.isNotEmpty()) goals = (goals + fresh).takeLast(60)
            seen = got
        }
        return got
    }

    /** A goal the box saw fall in a match on now: who played, and about when. */
    data class Goal(val home: HockeyTeam, val away: HockeyTeam, val at: Long, val by: HockeyTeam? = null)

    /** The goals seen while the box looked on, for the marks on a match's line (critic film round 65). */
    var goals by androidx.compose.runtime.mutableStateOf<List<Goal>>(emptyList())
        private set

    // (SHL's own schedule turns each minute, and the box asks each minute: a goal is some way back
    // by the time its number comes)
    private const val SEEN_LATE_MS = 60_000L

    /** What fell between two readings of the schedule: one mark a goal, both sides', at [at]. */
    internal fun newGoals(was: List<HockeyGame>, now: List<HockeyGame>, at: Long): List<Goal> = now.flatMap { g ->
        val before = was.firstOrNull { it.home.code == g.home.code && it.away.code == g.away.code && kotlin.math.abs(it.start - g.start) < 6 * 60 * 60_000L }
        if (before == null || g.played) return@flatMap emptyList()
        val home = ((g.homeScore ?: 0) - (before.homeScore ?: 0)).coerceAtLeast(0)
        val away = ((g.awayScore ?: 0) - (before.awayScore ?: 0)).coerceAtLeast(0)
        val n = home + away
        // (more at once than fall in a few minutes: the box was away, and knows not when)
        if (n == 0 || n > 2) emptyList() else listOf(Goal(g.home, g.away, at, if (away == 0) g.home else if (home == 0) g.away else null))
    }

    /** When goals fell in the match [title] names, within its airing; none while scores are hidden. */
    fun marks(title: String, start: Long, stop: Long): List<Goal> {
        if (hidden || goals.isEmpty()) return emptyList()
        val two = OsTeams.teamsOf(title)
        if (two.size != 2) return emptyList()
        return goals.filter { g ->
            g.at in start..stop && ((named(g.home, two[0]) && named(g.away, two[1])) || (named(g.home, two[1]) && named(g.away, two[0])))
        }
    }

    /**
     * The goal a step along the channel's past comes to first, and how far behind live to stand for it:
     * from [from] behind live towards [to] (further back when larger), as of [now]. Forward only goals
     * already passed once ([seenTo], the furthest moment that has been on the screen): one still to come
     * is not given away. Null when none lies on the way.
     */
    internal fun goalOnTheWay(goals: List<Goal>, from: Long, to: Long, now: Long, seenTo: Long, lead: Long = goalLeadMs): Pair<Goal, Long>? {
        val at = goals.map { it to (now - it.at + lead) }
        return if (to > from) at.filter { (_, b) -> b > from + 2_000L && b <= to }.minByOrNull { it.second }
        else at.filter { (g, b) -> b < from - 2_000L && b >= to && b > 0L && g.at <= seenTo }.maxByOrNull { it.second }
    }

    /** How long before its mark a goal is looked at from: SHL's list says it up to a minute either way. */
    val goalLeadMs: Long get() = if (fake != null) 20_000L else 75_000L

    /** The games last asked for, by any page: the guide's head and the film home's tiles read them. */
    var seen by androidx.compose.runtime.mutableStateOf<List<HockeyGame>>(emptyList())
        private set

    /**
     * The score of the match [title] names, airing [start] to [stop], from [games]: null when the
     * title names no match, SHL has no such game around the airing, or it has not begun.
     */
    fun of(title: String, games: List<HockeyGame>, now: Long, start: Long, stop: Long): Score? {
        val two = OsTeams.teamsOf(title)
        if (two.size != 2) return null
        val game = games.firstOrNull { g ->
            // (the game within the airing, with room for a studio hour before the puck drops)
            g.start in (start - 2 * 60 * 60_000L)..stop &&
                ((named(g.home, two[0]) && named(g.away, two[1])) || (named(g.home, two[1]) && named(g.away, two[0])))
        } ?: return null
        val live = game.live(now)
        if (!live && !game.played) return null
        val h = game.homeScore ?: if (live) 0 else return null
        val a = game.awayScore ?: if (live) 0 else return null
        val homeFirst = named(game.home, two[0])
        val extra = when {
            !game.played -> null
            game.shootout -> "SO"
            game.overtime -> "OT"
            else -> null
        }
        return Score(if (homeFirst) h else a, if (homeFirst) a else h, live, extra)
    }

    /** Whether a title's [name] for a side ("Luleå", "Lulea", "Luleå Hockey", "LHF") is [team]. */
    fun named(team: HockeyTeam, name: String): Boolean {
        val n = plain(name)
        if (n.length < 2) return false
        val names = listOf(team.code, team.short, team.long).map(::plain).filter { it.isNotEmpty() }
        return names.any { it == n } ||
            // (a provider's "Frölunda" for SHL's "Frölunda HC", or "Malmö Redhawks" for "Malmö")
            names.any { it.length >= 3 && n.length >= 3 && (it.startsWith("$n ") || n.startsWith("$it ")) }
    }

    /** [team] as [title] spells it ("Lule\u00E5" where the league's list says "Lulea"), else by its short name. */
    fun spelt(team: HockeyTeam, title: String): String = OsTeams.teamsOf(title).firstOrNull { named(team, it) } ?: team.short

    /** Lower case, without the marks on å, ä, ö, é: "Luleå" and "Lulea" read the same. */
    internal fun plain(s: String): String =
        Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ")

    private val fakeLine = Regex("^(.+?)\\s+(\\d{1,2})\\s*[\u2013\u2014-]\\s*(\\d{1,2})\\s+(.+)$")

    /** "Luleå 2–1 Frölunda": a game on since half an hour, the first side at home. */
    internal fun fakeGame(line: String, now: Long): HockeyGame? {
        val m = fakeLine.find(line.trim()) ?: return null
        fun side(name: String) = HockeyTeam(code = name.take(3).uppercase(), short = name, long = name, icon = null)
        return HockeyGame(
            id = "ci-$line", start = now - 30 * 60_000L, state = "live",
            home = side(m.groupValues[1].trim()), away = side(m.groupValues[4].trim()),
            homeScore = m.groupValues[2].toInt(), awayScore = m.groupValues[3].toInt(),
            overtime = false, shootout = false, venue = null, round = null
        )
    }

    /**
     * The goal a new score brings, for the notice along the top: the side that scored and the score
     * after it ("Goal for Luleå  ·  3 – 1"); null when nothing was scored between [was] and [now].
     */
    fun goal(title: String, was: Score?, now: Score?): String? {
        if (was == null || now == null || !now.live) return null
        val two = OsTeams.teamsOf(title)
        if (two.size != 2) return null
        val who = when {
            now.first > was.first && now.second == was.second -> two[0]
            now.second > was.second && now.first == was.first -> two[1]
            else -> return null
        }
        return "Goal for $who  \u00B7  ${now.words}"
    }

    /** Who a goal notice from [goal] names: "Luleå" from "Goal for Luleå  ·  3 – 1". */
    fun scorer(notice: String): String? = notice.removePrefix("Goal for ").substringBefore("  \u00B7  ").takeIf { notice.startsWith("Goal for ") && it.isNotBlank() }
}

/**
 * A match's chip with no numbers, "SCORE HIDDEN": scores hidden, or the picture behind live, where
 * the live score would tell what is still to come (behind live the chip went without a word,
 * critic film round 49).
 */
@Composable
internal fun OsScoreHiddenChip(live: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .background(Color.Black.copy(alpha = 0.45f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (live) {
            Box(Modifier.size(8.dp).background(OsRecRed, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            "SCORE HIDDEN",
            color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, lineHeight = 13.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp
        )
    }
}

/**
 * The score beside a match's name on the banner: a red live dot and the score while it is on,
 * "FINAL" (and OT or SO) quieter once it is over. Digits of one width, so "1 – 1" turning "2 – 1"
 * does not shift the chip.
 */
@Composable
internal fun OsScoreChip(score: OsLiveScore.Score, modifier: Modifier = Modifier, goalBy: String? = null) {
    val shape = RoundedCornerShape(50)
    // (scores hidden: the chip stays, so the match still reads as one on now, without its numbers)
    if (OsLiveScore.hidden) {
        OsScoreHiddenChip(score.live, modifier)
        return
    }
    // (a goal just scored: for a few seconds the chip itself says so, cyan with "GOAL · Luleå",
    // where the eye already is; a notice at the top was gone before it was read, critic film
    // round 37)
    if (goalBy != null && score.live) {
        val navy = Color(0xFF0A1426)
        Row(
            modifier
                // (the side's own colour, as the light round the screen and its mark on the line:
                // cyan here beside a red light were two goals, critic film round 67)
                .background(androidx.compose.ui.graphics.lerp(goalColour(goalBy), Color.White, 0.12f), shape)
                .padding(horizontal = 12.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "GOAL  \u00b7  ${goalBy.uppercase()}",
                color = navy, fontSize = 11.sp, lineHeight = 13.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp
            )
            Spacer(Modifier.width(10.dp))
            Text(
                score.words,
                color = navy, fontSize = 18.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
        }
        return
    }
    Row(
        modifier
            .background(Color.Black.copy(alpha = 0.45f), shape)
            .border(1.dp, Color.White.copy(alpha = if (score.live) 0.28f else 0.16f), shape)
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (score.live) {
            Box(Modifier.size(8.dp).background(OsRecRed, CircleShape))
            Spacer(Modifier.width(8.dp))
        } else {
            Text(
                "FINAL" + (score.extra?.let { " $it" } ?: ""),
                color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, lineHeight = 13.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            score.words,
            color = Color.White.copy(alpha = if (score.live) 0.96f else 0.8f), fontSize = 18.sp, lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

/**
 * Asks SHL for the scores now and then while any of [titles] (the programmes on now on a page's
 * channels) names a match, so the page's lines can carry them; nothing when none does.
 */
@Composable
internal fun OsScoresWhileMatches(titles: List<String>, now: Long) {
    if (!com.lumera.app.os.NeonOs.active) return
    AskScores(androidx.compose.runtime.remember(titles, now / 60_000L) { titles.any { OsTeams.teamsOf(it).size == 2 } })
}

/** The same for a whole line-up, looked through off the main thread: fifteen thousand of them at every press down the list was the press's wait (speed critic, round 30). */
@Composable
internal fun OsScoresWhileMatches(channels: List<IptvChannel>, guide: Map<String, List<Programme>>, now: Long) {
    if (!com.lumera.app.os.NeonOs.active) return
    val any by androidx.compose.runtime.produceState(false, channels, guide, now / 60_000L) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            channels.any { c -> guide[c.epgId]?.firstOrNull { it.isOn(now) }?.title?.let { OsTeams.teamsOf(it).size == 2 } == true }
        }
    }
    AskScores(any)
}

@Composable
private fun AskScores(any: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(any) {
        if (!any) return@LaunchedEffect
        while (true) {
            OsLiveScore.games(context)
            kotlinx.coroutines.delay(OsLiveScore.everyMs.coerceAtLeast(30_000L))
        }
    }
}
