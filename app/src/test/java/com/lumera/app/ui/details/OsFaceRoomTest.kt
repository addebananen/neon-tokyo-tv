package com.lumera.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsFaceRoomTest {
    @Test fun aPictureWithNobodyInTheWordsStandsStill() {
        assertEquals(0f, OsFaceRoom.shift(null), 0f)
        assertEquals(0f, OsFaceRoom.shift(floatArrayOf(0.78f, 0.3f, 0.05f)), 0f)
        // (under the buttons, and far off in a crowd)
        assertEquals(0f, OsFaceRoom.shift(floatArrayOf(0.2f, 0.98f, 0.03f)), 0f)
        assertEquals(0f, OsFaceRoom.shift(floatArrayOf(0.3f, 0.4f, 0.01f)), 0f)
    }

    @Test fun aFaceUnderTheWordsIsClearOfThem() {
        // (Home Alone: the boy under the logo, a burglar at the right edge)
        val s = OsFaceRoom.shift(floatArrayOf(0.91f, 0.55f, 0.03f, 0.48f, 0.24f, 0.06f))
        assertTrue("$s", 0.48f - 0.075f + s > 0.53f && s <= OsFaceRoom.MOST)
    }

    @Test fun oneFarToTheLeftIsNotChased() {
        // (no step reaches it: the picture stays rather than move for nothing)
        assertTrue(OsFaceRoom.shift(floatArrayOf(0.12f, 0.4f, 0.05f)) < 0.02f)
    }
}
