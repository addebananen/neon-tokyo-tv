package com.lumera.app.data

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A file is written whole or left as it was (a power cut in the middle of it leaves the old one). */
class WholeFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aFileComesWholeAndNothingIsLeftBesideIt() {
        val f = File(folder.root, "deep/names.txt")
        WholeFile.text(f, "smw\tSuper Mario World")
        WholeFile.text(f, "smw\tSuper Mario World (USA)")
        assertEquals("smw\tSuper Mario World (USA)", f.readText())
        assertEquals(listOf("names.txt"), f.parentFile!!.list()!!.toList())
    }

    @Test
    fun oneThatFailsHalfWayLeavesTheOldOne() {
        val f = File(folder.root, "list")
        WholeFile.text(f, "whole")
        val failed = runCatching {
            WholeFile.write(f) {
                it.write("ha".toByteArray())
                throw IOException("the power went")
            }
        }
        assertTrue(failed.isFailure)
        assertEquals("whole", f.readText())
        assertFalse(File(folder.root, "list.part").exists())
    }
}
