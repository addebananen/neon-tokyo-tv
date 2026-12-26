package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YtMarksTest {
    private val songs = (1..12).map { "song$it" }
    private fun at(n: Int) = YtMarks.Mark(n, 12, "song$n", 1L)

    @Test fun aRecordLeftPartwayKeepsItsPlace() {
        assertEquals(YtMarks.Mark(7, 12, "song7", 5L), YtMarks.moved(at(6), songs, 6, 5, false, 5L))
        assertEquals(YtMarks.Mark(4, 12, "song4", 5L), YtMarks.moved(null, songs, 3, null, true, 5L))
    }

    @Test fun heardToItsEndOrBegunAgainItHasNone() {
        assertNull(YtMarks.moved(at(11), songs, 11, 10, false, 5L))
        assertNull(YtMarks.moved(null, songs, 0, null, true, 5L))
    }

    @Test fun oneSongFromBeforeTheMarkLeavesIt() {
        assertEquals(at(7), YtMarks.moved(at(7), songs, 1, null, true, 5L))
        assertEquals(at(7), YtMarks.moved(at(7), songs, 0, 6, true, 5L))
        // (two in a row are the record gone back in)
        assertEquals(3, YtMarks.moved(at(7), songs, 2, 1, false, 5L)?.at)
    }

    @Test fun oneMetInARadioIsNoWayIntoTheRecord() {
        assertNull(YtMarks.moved(null, songs, 5, null, false, 5L))
        assertEquals(at(7), YtMarks.moved(at(7), songs, 9, 6, false, 5L))
        assertEquals(at(7), YtMarks.moved(at(7), songs, 11, null, true, 5L))
        // (begun from the page further in, it is where one is)
        assertEquals(10, YtMarks.moved(at(7), songs, 9, null, true, 5L)?.at)
    }

    @Test fun aSingleHasNoPlaceToKeep() {
        assertNull(YtMarks.moved(null, listOf("a", "b", "c"), 1, 0, true, 5L))
    }
}
