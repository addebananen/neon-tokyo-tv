package com.lumera.app.livetv

import android.content.Context
import com.lumera.app.launcher.HockeyTeam
import com.lumera.app.launcher.HomeHockey

/**
 * Neon Tokyo OS: the household's own team leads. When a team followed in the guide, or the hockey
 * team Home keeps, plays, its channel stands first in the guide and in the film home's "On TV now",
 * unasked (the whole-OS critic, round 64). Only the order on the page: a channel keeps its number,
 * and channel up and down go by the numbers as before.
 */
internal object OsMyTeam {
    /** A match this near its start leads already: people sit down before the first drop. */
    private const val SOON_MS = 30 * 60_000L

    /** Whose matches lead: the [followed] names as titles write them, and Home's [hockey] team. */
    data class Mine(val followed: List<String> = emptyList(), val hockey: HockeyTeam? = null) {
        val any: Boolean get() = followed.isNotEmpty() || hockey != null

        /** Whether [title] is a match of one of them. */
        fun plays(title: String): Boolean {
            val sides = OsTeams.teamsOf(title)
            if (sides.size != 2) return false
            if (followed.any { f -> sides.any { it.equals(f, ignoreCase = true) } }) return true
            val home = hockey ?: return false
            // (Home's is a hockey team: "Allsvenskan: Malmö – AIK" is football)
            if (with(SportChannels) { football.matches(title) }) return false
            return sides.any { OsLiveScore.named(home, it) }
        }
    }

    /** Reads what the household follows. Reads preferences: off the main thread. */
    fun mine(context: Context): Mine {
        OsTeams.load(context)
        val code = HomeHockey.team(context)
        val long = HomeHockey.teams.firstOrNull { it.first == code }?.second
        return Mine(OsTeams.followed, long?.let { HockeyTeam(code, it.substringBefore(' '), it, null) })
    }

    /** The channels of [channels] with one of [mine]'s matches on, or starting within half an hour, in their order. */
    fun on(channels: List<IptvChannel>, guide: Map<String, List<Programme>>, now: Long, mine: Mine): List<IptvChannel> {
        if (!mine.any || guide.isEmpty()) return emptyList()
        // (many channels of a big service share a guide, and most titles name no two sides)
        val guides = HashMap<String, Boolean>()
        return channels.filter { c ->
            c.epgId.isNotEmpty() && guides.getOrPut(c.epgId) {
                guide[c.epgId].orEmpty().any { p -> p.stop > now && p.start <= now + SOON_MS && mine.plays(p.title) }
            }
        }
    }

    /** At most this many lead: a service with the match on twenty channels keeps its guide. */
    const val MOST = 3

    /** [list] with the channels of [first] (their ids) at its head. */
    fun lead(list: List<IptvChannel>, first: List<String>): List<IptvChannel> {
        if (first.isEmpty()) return list
        val head = first.mapNotNull { id -> list.firstOrNull { it.id == id } }
        if (head.isEmpty()) return list
        val ids = head.mapTo(HashSet()) { it.id }
        return head + list.filter { it.id !in ids }
    }

    /** Which led last: the guide opens in that order at once, and is looked at again behind it. */
    @Volatile var led: List<String> = emptyList()
}
