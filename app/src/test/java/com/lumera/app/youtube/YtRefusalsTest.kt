package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtRefusalsTest {
    @Test fun aDeadSongIsItsOwnFault() {
        listOf("ERROR", "error", "AGE_CHECK_REQUIRED", "Video unavailable", "This video is private", "The uploader has not made this video available in your country").forEach {
            assertTrue(it, YtRefusals.own(it))
        }
        // (the name says little, the words tell: in the box's own language)
        assertTrue(YtRefusals.own("UNPLAYABLE", "The uploader has not made this video available in your country"))
        assertTrue(YtRefusals.own("LOGIN_REQUIRED", "Private video. Sign in if you've been granted access to this video"))
        assertTrue(YtRefusals.own("LOGIN_REQUIRED", "Logga in f\u00F6r att bekr\u00E4fta din \u00E5lder"))
        assertTrue(YtRefusals.own("UNPLAYABLE", "Videon \u00E4r inte tillg\u00E4nglig"))
    }

    @Test fun beingTurnedAwayIsNot() {
        listOf("", "LOGIN_REQUIRED", "Sign in to confirm you\u2019re not a bot", "This content isn't available, try again later", "LIVE_STREAM_OFFLINE").forEach {
            assertFalse(it, YtRefusals.own(it))
        }
        assertFalse(YtRefusals.own("UNPLAYABLE"))
        assertFalse(YtRefusals.own("LOGIN_REQUIRED", "Logga in f\u00F6r att bekr\u00E4fta att du inte \u00E4r en robot"))
        assertFalse(YtRefusals.own("UNPLAYABLE", "This content isn't available, try again later"))
    }

    /** Three dead songs in a list of sixty don't end the evening; three turned away do. */
    @Test fun whatStopsTheQueue() {
        assertEquals(listOf(false, false, true), listOf(YtRefusals.stops(0, 3), YtRefusals.stops(2, 11), YtRefusals.stops(3, 0)))
        assertTrue(YtRefusals.stops(0, 12))
    }

    /** A cover not found is looked for again after a month, and one with no day at once. */
    @Test fun noCoverIsNotForGood() {
        assertEquals("https://x/y.jpg", CoverArt.told("https://x/y.jpg", 20_000L))
        assertEquals("-", CoverArt.told("-19990", 20_000L))
        assertEquals(null, CoverArt.told("-19960", 20_000L))
        assertEquals(null, CoverArt.told("-", 20_000L))
        assertEquals("-", CoverArt.told("-20001", 20_000L))
    }
}
