package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DropResumeTest {
    private val mb = 1024L * 1024

    @Test
    fun aCutOffDiscGoesOnFromWhatCame() {
        val disc = 4_400L * mb
        assertEquals(3_960L * mb, DropResume.from(disc, keptTotal = disc, onDisk = 3_960L * mb))
    }

    @Test
    fun anotherFileOfTheSameNameIsSentWhole() {
        // (a part kept of a 700 MB file says nothing of a 900 MB one picked under the same name)
        assertEquals(0L, DropResume.from(900L * mb, keptTotal = 700L * mb, onDisk = 600L * mb))
        assertEquals(0L, DropResume.from(900L * mb, keptTotal = null, onDisk = 600L * mb))
    }

    @Test
    fun aTinyOrAWholePartIsNotGoneOnFrom() {
        assertEquals(0L, DropResume.from(64L * mb, keptTotal = 64L * mb, onDisk = mb))
        assertEquals(0L, DropResume.from(64L * mb, keptTotal = 64L * mb, onDisk = 64L * mb))
        assertEquals(0L, DropResume.from(0L, keptTotal = 0L, onDisk = 0L))
    }

    @Test
    fun onlyWhatStoppedArrivingIsKept() {
        assertTrue(DropResume.worthKeeping(written = 300L * mb, total = 1_400L * mb, cutOff = true))
        // (the box failing to write it, its storage full say, keeps nothing)
        assertFalse(DropResume.worthKeeping(written = 300L * mb, total = 1_400L * mb, cutOff = false))
        assertFalse(DropResume.worthKeeping(written = mb, total = 1_400L * mb, cutOff = true))
        assertFalse(DropResume.worthKeeping(written = 1_400L * mb, total = 1_400L * mb, cutOff = true))
    }

    @Test
    fun aSendGoingOnMustMakeTheWholeFile() {
        val total = 1_400L * mb
        assertTrue(DropResume.fits(from = 500L * mb, rest = 900L * mb, keptTotal = total, onDisk = 520L * mb))
        // (told to go on from further than the box has)
        assertFalse(DropResume.fits(from = 530L * mb, rest = 870L * mb, keptTotal = total, onDisk = 520L * mb))
        // (the two halves not making the file)
        assertFalse(DropResume.fits(from = 500L * mb, rest = 800L * mb, keptTotal = total, onDisk = 520L * mb))
        assertFalse(DropResume.fits(from = 0L, rest = total, keptTotal = total, onDisk = 0L))
    }
}
