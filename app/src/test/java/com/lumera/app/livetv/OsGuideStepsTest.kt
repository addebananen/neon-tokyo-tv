package com.lumera.app.livetv

import com.lumera.app.ui.player.os.OsFilmPrints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Right and Left in the guide go programme by programme, and the line moves only when it has to. */
class OsGuideStepsTest {
    private val min = 60_000L
    private val h = 60 * min
    // (on a whole hour in every zone with whole hours)
    private val t0 = 1_767_200_400_000L / h * h
    private val now = t0 + 20 * min
    private fun p(from: Long, to: Long) = Programme(t0 + from * min, t0 + to * min, "$from")
    private val row = listOf(p(0, 60), p(60, 90), p(90, 150), p(150, 330), p(330, 360))
    private val span = 2 * h

    @Test fun rightLightsTheNextWhereItStands() {
        val (shift, look) = guideRight(row, now, 0L, 0L, span)
        assertEquals(0L, shift)
        assertTrue(row[1].isOn(guideAt(now, shift, look)))
    }

    @Test fun everyPressLandsOneFurtherAndTheLineFollows() {
        var at = 0L to 0L
        for (i in 1..4) {
            at = guideRight(row, now, at.first, at.second, span)
            val lit = guideAt(now, at.first, at.second)
            assertTrue("press $i", row[i].isOn(lit))
            assertTrue("in sight $i", lit in guideFrom(now, at.first) until guideFrom(now, at.first) + span)
        }
        assertTrue(at.first > 0L)
    }

    @Test fun leftGoesBackTheSameWayAndThenOut() {
        var at = 0L to 0L
        repeat(4) { at = guideRight(row, now, at.first, at.second, span) }
        for (i in 3 downTo 1) {
            at = guideLeft(row, now, at.first, at.second)!!
            assertTrue("back at $i", row[i].isOn(guideAt(now, at.first, at.second)))
        }
        at = guideLeft(row, now, at.first, at.second)!!
        assertEquals(now, guideAt(now, at.first, at.second))
        assertNull(guideLeft(row, now, at.first, at.second))
    }

    @Test fun aLeapLandsOnTheFirstThatBeginsThere() {
        val shift = 2 * GUIDE_SHIFT_STEP
        val lit = guideAt(now, shift, guideOnto(row, now, shift, span))
        val first = row.first { it.start >= guideFrom(now, shift) }
        assertTrue(first.isOn(lit))
        // (home again: what is on now)
        assertEquals(now, guideAt(now, 0L, guideOnto(row, now, 0L, span)))
        assertEquals(0L, guideOnto(emptyList(), now, shift, span))
    }

    @Test fun aRowWithNoGuideStillMovesTheLine() {
        assertEquals(GUIDE_SHIFT_STEP to 0L, guideRight(emptyList(), now, 0L, 0L, span))
        assertEquals(0L to 0L, guideLeft(emptyList(), now, GUIDE_SHIFT_STEP, 0L))
        assertEquals(GUIDE_SHIFT_MAX, guideRight(emptyList(), now, GUIDE_SHIFT_MAX, 0L, span).first)
    }

    @Test fun printsOfAFilmLatestFirst() {
        var w: String? = null
        for (i in 1..10) w = OsFilmPrints.with("p$i", i * 1000L, w)
        val all = OsFilmPrints.read(w)
        assertEquals(8, all.size)
        assertEquals("p10" to 10_000L, all.first())
        assertEquals("p9" to 99L, OsFilmPrints.read(OsFilmPrints.with("p9", 99L, w)).first())
        assertEquals(emptyList<Pair<String, Long>>(), OsFilmPrints.read(",x@,@5,y@0"))
    }
}
