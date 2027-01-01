package com.lumera.app.ui.watchlist

import com.lumera.app.launcher.HockeyTeam
import com.lumera.app.livetv.OsLiveScore
import com.lumera.app.livetv.OsMatchSeen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsMatchTicketTest {
    private val min = 60_000L
    private fun match(at: Long, score: OsLiveScore.Score?) = OsMatchSeen(
        "SHL: Luleå \u2013 Frölunda", HockeyTeam("LHF", "Luleå", "Luleå Hockey", null), HockeyTeam("FHC", "Frölunda", "Frölunda HC", null),
        start = 0L, stop = 150 * min, at = at, seenMs = 40 * min, channel = "1", score = score
    )

    @Test fun leftMidwayItKeepsItsStubWithTheScoreAsItStood() {
        val w = osMatchWatched(match(70 * min, OsLiveScore.Score(2, 1, live = true)), hidden = false, now = 80 * min)
        assertFalse(w.done)
        assertEquals("2 \u2013 1" to "SO FAR", w.left)
        assertEquals("SHL", w.episode)
        // (days later nothing is "so far" any more)
        assertEquals("2 \u2013 1" to "WHEN\nYOU LEFT", osMatchWatched(match(70 * min, OsLiveScore.Score(2, 1, live = true)), hidden = false, now = 9_000 * min).left)
        assertEquals("Luleå \u2013 Frölunda", w.item.name)
    }

    @Test fun seenToItsEndItIsTornAndSaysTheResult() {
        val w = osMatchWatched(match(148 * min, OsLiveScore.Score(3, 2, live = false, extra = "OT")), hidden = false)
        assertTrue(w.done)
        assertNull(w.left)
        assertEquals("3 \u2013 2 OT  \u00B7  SHL", w.episode)
    }

    @Test fun hiddenScoresStayHidden() {
        assertEquals("40 min" to "SEEN", osMatchWatched(match(70 * min, OsLiveScore.Score(2, 1, live = true)), hidden = true).left)
        assertEquals("SHL", osMatchWatched(match(148 * min, OsLiveScore.Score(3, 2, live = false)), hidden = true).episode)
    }

    @Test fun goalsFromBeforeOneLookedOnAreCountedToo() {
        val s = OsLiveScore.Score(3, 1, live = true)
        assertEquals(listOf(0, 0, 1), com.lumera.app.livetv.OsMatchTickets.before(match(70 * min, s).copy(goals = listOf(0.4f to 0)), s))
        assertEquals(emptyList<Int>(), com.lumera.app.livetv.OsMatchTickets.before(match(70 * min, s).copy(goals = listOf(0.1f to 0, 0.2f to 0, 0.3f to 1, 0.4f to 0)), s))
    }

    @Test fun keptAndReadAgainItIsTheSame() {
        val m = match(70 * min, OsLiveScore.Score(2, 1, live = true)).copy(goals = listOf(0.25f to 1, 0.5f to 0))
        assertEquals(listOf(m), com.lumera.app.livetv.OsMatchTickets.read(com.lumera.app.livetv.OsMatchTickets.words(listOf(m))))
        assertEquals(emptyList<OsMatchSeen>(), com.lumera.app.livetv.OsMatchTickets.read("not it"))
    }

    @Test fun theCoveredMatchIsLastNightsLeftMidway() {
        val zone = java.time.ZoneId.of("Europe/Stockholm")
        fun at(day: Int, hour: Int) = java.time.ZonedDateTime.of(2027, 1, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
        fun left(day: Int, hour: Int) = match(0L, OsLiveScore.Score(2, 1, live = true)).copy(start = at(day, hour) - 60 * min, stop = at(day, hour) + 90 * min, at = at(day, hour))
        val m = left(5, 21)
        assertEquals(m, OsCoveredMatch.pick(listOf(left(3, 21), m), at(6, 8), zone))
        // (not in the evening, not one seen to its end, not one told of)
        assertNull(OsCoveredMatch.pick(listOf(m), at(6, 13), zone))
        assertNull(OsCoveredMatch.pick(listOf(m.copy(score = OsLiveScore.Score(3, 2, live = false))), at(6, 8), zone))
        assertNull(OsCoveredMatch.pick(listOf(m.copy(told = true)), at(6, 8), zone))
    }
}
