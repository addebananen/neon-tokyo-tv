package com.lumera.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsSourceNewsTest {

    @Test
    fun gradesPictureThenHdrThenAtmos() {
        val hd = OsSourceNews.grade(listOf("1080p", "DD+ 5.1", "8.2 GB", "Instant"))
        val uhd = OsSourceNews.grade(listOf("4K", "HDR", "Atmos 7.1"))
        assertEquals(OsSourceNews.Grade(3, 0, 0), hd)
        assertEquals(OsSourceNews.Grade(4, 1, 1), uhd)
        assertEquals(-1, OsSourceNews.grade(listOf("Instant")).tier)
    }

    @Test
    fun betterOnlyWhenThePictureOrSoundIs() {
        val hd = OsSourceNews.grade(listOf("1080p"))
        val hdHdr = OsSourceNews.grade(listOf("1080p", "HDR"))
        val uhd = OsSourceNews.grade(listOf("4K"))
        assertTrue(OsSourceNews.better(hd, uhd))
        assertTrue(OsSourceNews.better(hd, hdHdr))
        assertFalse(OsSourceNews.better(uhd, hdHdr))
        assertFalse(OsSourceNews.better(hd, hd))
        // (an unknown resolution, before or now, is never news)
        assertFalse(OsSourceNews.better(OsSourceNews.grade(listOf("Instant")), hd))
        assertFalse(OsSourceNews.better(hd, OsSourceNews.grade(listOf("Atmos"))))
    }

    @Test
    fun newChipsNameWhatGotBetter() {
        assertEquals(setOf("4K", "Dolby Vision"), OsSourceNews.newChips(listOf("1080p", "HDR", "DD+ 5.1"), listOf("4K", "Dolby Vision", "DD+ 5.1")))
        assertEquals(setOf("Atmos 7.1"), OsSourceNews.newChips(listOf("4K", "HDR", "DD+ 5.1"), listOf("4K", "HDR", "Atmos 7.1")))
        assertEquals(emptySet<String>(), OsSourceNews.newChips(listOf("4K"), listOf("4K", "12 GB")))
    }

    @Test
    fun packsAndUnpacks() {
        val saved = OsSourceNews.pack(listOf("4K", "HDR"), 1_700_000_000_000L)
        assertEquals(1_700_000_000_000L to listOf("4K", "HDR"), OsSourceNews.unpack(saved))
        assertNull(OsSourceNews.unpack(null))
        assertNull(OsSourceNews.unpack("nonsense"))
    }
}
