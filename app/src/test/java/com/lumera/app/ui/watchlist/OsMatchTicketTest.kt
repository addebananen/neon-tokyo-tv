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
        val w = osMatchWatched(match(70 * min, OsLiveScore.Score(2, 1, live = true)), hidden = false)
        assertFalse(w.done)
        assertEquals("2 \u2013 1" to "SO FAR", w.left)
        assertEquals("SHL", w.episode)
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

    @Test fun keptAndReadAgainItIsTheSame() {
        val m = match(70 * min, OsLiveScore.Score(2, 1, live = true)).copy(goals = listOf(0.25f to 1, 0.5f to 0))
        assertEquals(listOf(m), com.lumera.app.livetv.OsMatchTickets.read(com.lumera.app.livetv.OsMatchTickets.words(listOf(m))))
        assertEquals(emptyList<OsMatchSeen>(), com.lumera.app.livetv.OsMatchTickets.read("not it"))
    }
}
