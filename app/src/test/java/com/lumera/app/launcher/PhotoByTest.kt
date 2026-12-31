package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/** Whose picture hangs on Home: said the evening it was sent, until five in the morning after. */
class PhotoByTest {
    private fun at(day: Int, hour: Int, minute: Int = 0) = Calendar.getInstance().apply { clear(); set(2026, Calendar.JUNE, day, hour, minute) }.timeInMillis
    private fun said(at: Long, name: String = "Adrian", seat: Int = 2) = "abc|$seat|$at|$name"

    @Test
    fun itStandsThroughTheNight() {
        val sent = said(at(10, 21, 30))
        assertEquals("Adrian" to 2, PhotoArrival.read(sent, "abc", at(10, 21, 31)))
        assertEquals("Adrian" to 2, PhotoArrival.read(sent, "abc", at(11, 4, 59)))
        assertNull(PhotoArrival.read(sent, "abc", at(11, 5, 1)))
    }

    @Test
    fun oneSentAfterMidnightEndsTheSameMorning() {
        assertNull(PhotoArrival.read(said(at(11, 1)), "abc", at(11, 5, 1)))
        assertEquals("Adrian" to 2, PhotoArrival.read(said(at(11, 1)), "abc", at(11, 2)))
    }

    @Test
    fun anotherPictureIsNobodys() {
        assertNull(PhotoArrival.read(said(at(10, 21)), "def", at(10, 22)))
        assertNull(PhotoArrival.read(said(at(10, 21)), null, at(10, 22)))
        assertNull(PhotoArrival.read(null, "abc", at(10, 22)))
        assertEquals("A|B" to null, PhotoArrival.read(said(at(10, 21), "A|B", -1), "abc", at(10, 22)))
    }
}
