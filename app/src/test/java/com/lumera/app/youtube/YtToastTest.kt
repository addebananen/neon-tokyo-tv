package com.lumera.app.youtube

import com.lumera.app.youtube.ui.toastMs
import com.lumera.app.youtube.ui.toastRefuses
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words over a page: long enough to be read, and marked when something didn't go through. */
class YtToastTest {
    @Test fun whatDidntGoThroughIsMarked() {
        listOf("YouTube didn't take it, try again", "YouTube didn\u2019t take the name, try again", "Couldn\u2019t tell whose this is", "Not renamed, try again").forEach { assertTrue(it, toastRefuses(it)) }
        listOf("Saved to Watch later", "Got it: Mira Vale won't be recommended. Undo in Library", "Renamed", "Added to queue").forEach { assertFalse(it, toastRefuses(it)) }
    }

    @Test fun longWordsStandLonger() {
        assertEquals(2_500L, toastMs("Renamed"))
        assertEquals(4_000L, toastMs("Not renamed, try again"))
        assertEquals(6_000L, toastMs("x".repeat(200)))
        assertTrue(toastMs("Got it: Mira Vale won't be recommended. Undo in Library") in 4_000L..4_500L)
    }
}
