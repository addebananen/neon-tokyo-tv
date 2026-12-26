package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The music read ahead to the disk: one sound, one name, whatever address YouTube gives it. */
class YtAheadTest {
    private fun key(id: String, vararg p: Pair<String, String>) = YtAhead.keyOf(id) { p.toMap()[it] }

    @Test
    fun aNewAddressIsTheSameSound() {
        val first = key("song0000001", "itag" to "251", "lmt" to "17", "expire" to "100", "ip" to "a")
        assertEquals(first, key("song0000001", "itag" to "251", "lmt" to "17", "expire" to "900", "ip" to "b"))
        assertNotEquals(first, key("song0000001", "itag" to "140", "lmt" to "17"))
        assertNotEquals(first, key("song0000002", "itag" to "251", "lmt" to "17"))
        // (a dub of it is another sound)
        assertNotEquals(first, key("song0000001", "itag" to "251", "lmt" to "17", "xtags" to "acont=dubbed:lang=sv"))
    }

    @Test
    fun onlySongsAreReadAhead() {
        assertTrue(YtAhead.fits(4 * 60_000L))
        assertTrue(YtAhead.fits(0L))
        assertFalse(YtAhead.fits(60 * 60_000L))
    }
}
