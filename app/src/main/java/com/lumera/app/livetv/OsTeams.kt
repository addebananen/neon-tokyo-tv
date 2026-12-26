package com.lumera.app.livetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: a team followed in the guide, as YouTube TV follows one: hold OK on a channel
 * showing "SHL: Luleå – Frölunda" and "Remind me of every Luleå match" sets a reminder on every
 * match of theirs the guide has, on any channel, and on each one the guide brings later (critic
 * film round 27). "Stop reminding me of every Luleå match" takes the rule and its reminders back.
 */
object OsTeams {
    private const val PREFS = "neon_live_teams"
    private const val TAG = "NeonLive"
    /** How far ahead the guide's matches get their reminders. */
    private const val AHEAD_MS = 7 * 24 * 60 * 60_000L

    /** The teams followed, as the titles name them ("Luleå"); read in composition. */
    var followed by mutableStateOf<List<String>>(emptyList())
        private set
    private var loaded = false

    /**
     * The teams whose every match is recorded ("Record every Luleå match", critic film round 57): a
     * rule on a match's title recorded its two replays of the same night again, as a film's did.
     */
    var recorded by mutableStateOf<List<String>>(emptyList())
        private set

    fun records(team: String): Boolean = recorded.any { it.equals(team, ignoreCase = true) }

    private val sides = Regex("\\s+(?:\u2013|\u2014|-|vs\\.?|v)\\s+", RegexOption.IGNORE_CASE)

    /**
     * The two sides of a match a programme's title names: "SHL: Luleå – Frölunda" and "Real
     * Madrid vs Barcelona" have two, "Studio: Matchday" and "Football Tonight" none. A plain
     * "A – B" with no league before it ("Rock - The Movie") is not taken for a match.
     */
    fun teamsOf(title: String): List<String> {
        val league = title.indexOf(": ")
        val body = (if (league in 1..24) title.substring(league + 2) else title).substringBefore(" (").trim()
        val split = sides.findAll(body).toList()
        if (split.size != 1) return emptyList()
        val versus = split[0].value.trim().lowercase().startsWith("v")
        if (league !in 1..24 && !versus) return emptyList()
        val two = listOf(body.substring(0, split[0].range.first), body.substring(split[0].range.last + 1)).map { it.trim() }
        return two.takeIf { t -> t.all { it.length in 2..32 && it.any(Char::isLetter) } } ?: emptyList()
    }

    /** Whether [title] is a match [team] plays in. */
    fun plays(title: String, team: String): Boolean = teamsOf(title).any { it.equals(team, ignoreCase = true) }

    fun follows(team: String): Boolean = followed.any { it.equals(team, ignoreCase = true) }

    @Synchronized fun load(context: Context) {
        if (loaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        followed = prefs.getString("teams", null).orEmpty().split('\n').filter { it.isNotBlank() }
        recorded = prefs.getString("record_teams", null).orEmpty().split('\n').filter { it.isNotBlank() }
        loaded = true
    }

    /**
     * Records every match [team] plays from now on (each set from [guide] at once, and from each
     * guide that comes in), or stops: the ones still to come are taken off, the kept ones stay.
     */
    fun recordEvery(context: Context, team: String, on: Boolean, channels: List<IptvChannel>, guide: Map<String, List<Programme>>) {
        load(context)
        recorded = if (on) (recorded.filterNot { it.equals(team, true) } + team) else recorded.filterNot { it.equals(team, true) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("record_teams", recorded.joinToString("\n")).apply()
        if (on) scope.launch {
            val n = recordAll(context, channels, guide, System.currentTimeMillis(), listOf(team))
            android.util.Log.i(TAG, "teams: record $team, $n to record")
        } else {
            val now = System.currentTimeMillis()
            val gone = LiveRecordings.list.filter { it.state == LiveRecordings.SCHEDULED && it.start > now && plays(it.title, team) }
            gone.forEach { LiveRecordings.cancel(it.id) }
            android.util.Log.i(TAG, "teams: stop recording $team, ${gone.size} off")
        }
    }

    /**
     * Sets a recording on each match of [teams] the guide has from now on: its first airing only
     * (the same title later that night is its replay), and none for a match already kept or set
     * under any title's airing. The number set.
     */
    fun recordAll(context: Context, channels: List<IptvChannel>, guide: Map<String, List<Programme>>, now: Long, teams: List<String> = recorded): Int {
        if (teams.isEmpty()) return 0
        val first = HashMap<String, Pair<IptvChannel, Programme>>()
        channels.forEach { c ->
            guide[c.epgId].orEmpty().forEach { p ->
                if (p.stop <= now || p.start > now + AHEAD_MS) return@forEach
                if (teams.none { plays(p.title, it) }) return@forEach
                val key = p.title.lowercase()
                val had = first[key]
                if (had == null || p.start < had.second.start) first[key] = c to p
            }
        }
        var n = 0
        first.values.sortedBy { it.second.start }.forEach { (c, p) ->
            val kept = LiveRecordings.list.any { it.title.equals(p.title, ignoreCase = true) && it.state != LiveRecordings.FAILED && kotlin.math.abs(it.start - p.start) < 18 * 3_600_000L }
            // (nor one taken off by hand: the rule set it again with the next guide)
            if (!kept && !LiveRecordings.leftOut(c.id, p.start) && LiveRecordings.record(context, c, p)) n++
        }
        return n
    }

    /** Follows [team] (its reminders set from [guide] at once) or stops (its reminders taken off). */
    fun follow(context: Context, team: String, on: Boolean, channels: List<IptvChannel>, guide: Map<String, List<Programme>>) {
        load(context)
        followed = if (on) (followed.filterNot { it.equals(team, true) } + team) else followed.filterNot { it.equals(team, true) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("teams", followed.joinToString("\n")).apply()
        if (on) scope.launch {
            // (a big service's whole guide is gone through: away from the main thread)
            val found = matches(channels, guide, System.currentTimeMillis())
            withContext(Dispatchers.Main) {
                if (follows(team)) android.util.Log.i(TAG, "teams: follow $team, ${remind(found)} reminders")
            }
        } else {
            val now = System.currentTimeMillis()
            val gone = LiveReminders.removeIf { it.start > now && plays(it.title, team) }
            android.util.Log.i(TAG, "teams: stop $team, $gone reminders off")
        }
    }

    /**
     * The reminders every match of a followed team the guide has from now on would take (one
     * channel each when a match is on several), not yet set. Reads only: safe off the main thread.
     */
    fun matches(channels: List<IptvChannel>, guide: Map<String, List<Programme>>, now: Long, teams: List<String> = followed): List<LiveReminders.Reminder> {
        if (teams.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<LiveReminders.Reminder>()
        channels.forEach { c ->
            guide[c.epgId].orEmpty().forEach { p ->
                if (p.start <= now || p.start > now + AHEAD_MS) return@forEach
                if (teams.none { plays(p.title, it) }) return@forEach
                if (!seen.add("${p.title.lowercase()}@${p.start}")) return@forEach
                out += LiveReminders.Reminder(c.id, c.name, p.title, p.start)
            }
        }
        return out
    }

    /** Sets [found] that are not set yet (on the main thread: the reminders are read in composition); the number set. */
    fun remind(found: List<LiveReminders.Reminder>): Int {
        return LiveReminders.addAll(found)
    }

    /** A team has its matches reminded of or recorded: the guide is worth reading for it with Live TV closed. */
    val any: Boolean get() = followed.isNotEmpty() || recorded.isNotEmpty()

    // (made when first used: the rules for reading titles above are tested without Android)
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default + com.lumera.app.os.OsHealth.guard("a followed team")) }
}
