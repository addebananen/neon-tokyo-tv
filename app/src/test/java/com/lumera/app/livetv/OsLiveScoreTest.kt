package com.lumera.app.livetv

import com.lumera.app.launcher.HockeyGame
import com.lumera.app.launcher.HockeyTeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsLiveScoreTest {
    private val hour = 60 * 60_000L
    private val now = 1_800_000_000_000L
    private val lulea = HockeyTeam("LHF", "Luleå", "Luleå Hockey", null)
    private val frolunda = HockeyTeam("FHC", "Frölunda", "Frölunda HC", null)

    private fun game(home: HockeyTeam, away: HockeyTeam, h: Int?, a: Int?, state: String, start: Long = now - hour / 2, ot: Boolean = false) =
        HockeyGame("g", start, state, home, away, h, a, ot, false, null, null)

    @Test fun theSidesStandInTheTitlesOrder() {
        // Frölunda at home, 1-2: the title names Luleå first, so Luleå's 2 comes first
        val g = game(frolunda, lulea, 1, 2, "live")
        val s = OsLiveScore.of("SHL: Luleå – Frölunda", listOf(g), now, now - hour, now + 2 * hour)!!
        assertEquals(2, s.first)
        assertEquals(1, s.second)
        assertTrue(s.live)
        assertEquals("2 \u2013 1", s.words)
    }

    @Test fun namesWithoutMarksOrWithTheClubsWholeName() {
        assertTrue(OsLiveScore.named(lulea, "Lulea"))
        assertTrue(OsLiveScore.named(lulea, "Luleå Hockey"))
        assertTrue(OsLiveScore.named(frolunda, "Frölunda"))
        assertTrue(OsLiveScore.named(lulea, "LHF"))
        assertFalse(OsLiveScore.named(lulea, "Lu"))
        assertFalse(OsLiveScore.named(frolunda, "Färjestad"))
    }

    @Test fun overWithOvertimeSaysSo() {
        val g = game(lulea, frolunda, 3, 2, "post-game", start = now - 3 * hour, ot = true)
        val s = OsLiveScore.of("SHL: Luleå – Frölunda", listOf(g), now, now - 3 * hour - hour / 2, now)!!
        assertFalse(s.live)
        assertEquals("OT", s.extra)
    }

    @Test fun notBeforeThePuckDropsNorAnotherDaysGame() {
        val coming = game(lulea, frolunda, null, null, "pre-game", start = now + hour)
        assertNull(OsLiveScore.of("SHL: Luleå – Frölunda", listOf(coming), now, now - hour / 2, now + 3 * hour))
        val lastWeek = game(lulea, frolunda, 4, 0, "post-game", start = now - 7 * 24 * hour)
        assertNull(OsLiveScore.of("SHL: Luleå – Frölunda", listOf(lastWeek), now, now - hour, now + 2 * hour))
        assertNull(OsLiveScore.of("Hockey Tonight", listOf(game(lulea, frolunda, 1, 0, "live")), now, now - hour, now + hour))
    }

    @Test fun aGoalNamesWhoScored() {
        val was = OsLiveScore.Score(2, 1, true)
        assertEquals("Goal for Frölunda  \u00B7  2 \u2013 2", OsLiveScore.goal("SHL: Luleå – Frölunda", was, OsLiveScore.Score(2, 2, true)))
        assertNull(OsLiveScore.goal("SHL: Luleå – Frölunda", was, was))
        assertNull(OsLiveScore.goal("SHL: Luleå – Frölunda", null, was))
    }

    @Test fun theCisMadeUpGame() {
        val g = OsLiveScore.fakeGame("Luleå 2–1 Frölunda", now)!!
        val s = OsLiveScore.of("SHL: Luleå – Frölunda", listOf(g), now, now - hour, now + 2 * hour)!!
        assertEquals("2 \u2013 1", s.words)
        assertTrue(s.live)
    }

    @Test
    fun theScorerIsReadFromTheNotice() {
        org.junit.Assert.assertEquals("Luleå", OsLiveScore.scorer("Goal for Luleå  \u00B7  3 \u2013 1"))
        org.junit.Assert.assertNull(OsLiveScore.scorer("Something else"))
    }

    @Test
    fun aGoalSeenIsMarkedOnceAndManyAtOnceAreNot() {
        val before = listOf(game(lulea, frolunda, 1, 1, "live"))
        val after = listOf(game(lulea, frolunda, 2, 1, "live"))
        val seen = OsLiveScore.newGoals(before, after, now)
        assertEquals(1, seen.size)
        assertEquals(now, seen[0].at)
        // (whose it was, for its light's colour)
        assertEquals(lulea, seen[0].by)
        assertTrue(OsLiveScore.newGoals(after, after, now).isEmpty())
        // (nothing known before, the final score, or a box that was away: no telling when)
        assertTrue(OsLiveScore.newGoals(emptyList(), after, now).isEmpty())
        assertTrue(OsLiveScore.newGoals(before, listOf(game(lulea, frolunda, 2, 1, "post-game")), now).isEmpty())
        assertTrue(OsLiveScore.newGoals(before, listOf(game(lulea, frolunda, 4, 1, "live")), now).isEmpty())
    }

    @Test fun aStepBackStopsBeforeTheGoalOnTheWay() {
        val goals = listOf(90_000L, 400_000L).map { OsLiveScore.Goal(lulea, frolunda, now - it, lulea) }
        // from live, 120 s back: the nearer goal, 20 s before its mark
        assertEquals(110_000L, OsLiveScore.goalOnTheWay(goals, 0L, 120_000L, now, now, lead = 20_000L)!!.second)
        // none within the step
        assertNull(OsLiveScore.goalOnTheWay(goals, 0L, 30_000L, now, now, lead = 20_000L))
        // standing at it, the next step leaves it
        assertNull(OsLiveScore.goalOnTheWay(goals, 110_000L, 140_000L, now, now, lead = 20_000L))
    }

    @Test fun aStepOnNeverStopsAtAGoalNotSeenYet() {
        val goals = listOf(90_000L, 400_000L).map { OsLiveScore.Goal(lulea, frolunda, now - it, lulea) }
        // the picture has only been as far as 300 s behind live: the later goal is kept quiet
        assertNull(OsLiveScore.goalOnTheWay(goals, 130_000L, 100_000L, now, now - 300_000L, lead = 20_000L))
        assertEquals(110_000L, OsLiveScore.goalOnTheWay(goals, 130_000L, 100_000L, now, now, lead = 20_000L)!!.second)
    }

    @Test fun aSideIsSpeltAsTheGuideSpellsIt() {
        val lulea = OsLiveScore.fakeGame("Lulea 2-1 Frolunda", 0L)!!
        assertEquals("Lule\u00E5", OsLiveScore.spelt(lulea.home, "SHL: Lule\u00E5 \u2013 Fr\u00F6lunda"))
        assertEquals("Fr\u00F6lunda", OsLiveScore.spelt(lulea.away, "SHL: Lule\u00E5 \u2013 Fr\u00F6lunda"))
        assertEquals("Lulea", OsLiveScore.spelt(lulea.home, "SHL Studio"))
    }
}
