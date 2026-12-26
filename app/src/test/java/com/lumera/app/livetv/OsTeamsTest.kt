package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsTeamsTest {
    @Test fun aLeagueMatchHasTwoSides() {
        assertEquals(listOf("Luleå", "Frölunda"), OsTeams.teamsOf("SHL: Luleå – Frölunda"))
        assertEquals(listOf("Arsenal", "Chelsea"), OsTeams.teamsOf("Premier League: Arsenal - Chelsea"))
    }

    @Test fun versusNeedsNoLeague() =
        assertEquals(listOf("Real Madrid", "Barcelona"), OsTeams.teamsOf("Real Madrid vs Barcelona"))

    @Test fun notEveryDashIsAMatch() {
        assertEquals(emptyList<String>(), OsTeams.teamsOf("Rock - The Movie"))
        assertEquals(emptyList<String>(), OsTeams.teamsOf("Studio: Matchday"))
        assertEquals(emptyList<String>(), OsTeams.teamsOf("Football Tonight"))
        assertEquals(emptyList<String>(), OsTeams.teamsOf("SHL Studio"))
    }

    @Test fun aTeamPlaysInItsMatchesOnly() {
        assertTrue(OsTeams.plays("SHL: Frölunda – Luleå", "luleå"))
        assertFalse(OsTeams.plays("SHL: Skellefteå – Frölunda", "Luleå"))
    }

    @Test fun theGuideGivesOneReminderAMatch() {
        val now = 1_000_000_000_000L
        val a = IptvChannel(id = "a", name = "Hockey Live", group = "Sport", logo = "", url = "http://x/a.ts", epgId = "a", number = 1)
        val b = IptvChannel(id = "b", name = "Sport 2", group = "Sport", logo = "", url = "http://x/b.ts", epgId = "b", number = 2)
        val h = 3_600_000L
        val guide = mapOf(
            "a" to listOf(Programme(now - h, now + h, "SHL: Luleå – Frölunda"), Programme(now + 2 * h, now + 4 * h, "SHL: Frölunda – Luleå")),
            "b" to listOf(Programme(now + 2 * h, now + 4 * h, "SHL: Frölunda – Luleå"), Programme(now + 5 * h, now + 6 * h, "SHL: HV71 – Brynäs"))
        )
        val found = OsTeams.matches(listOf(a, b), guide, now, teams = listOf("Luleå"))
        assertEquals(1, found.size)
        assertEquals("a", found[0].channelId)
    }
}
