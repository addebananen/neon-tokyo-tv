package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsNoteTest {
    @Test fun `what did not go through is told apart`() {
        listOf("Kitchen didn't answer", "Couldn\u2019t open it", "Nothing on this TV can open that", "That app is no longer on the TV", "Plex could not open").forEach { assertTrue(it, OsNote.refuses(it)) }
        listOf("Do Not Disturb on", "Sleep timer off", "Every phone is forgotten: connect each with the code again").forEach { assertFalse(it, OsNote.refuses(it)) }
    }

    @Test fun `it stands as long as it takes to read`() {
        assertEquals(2_500L, OsNote.standsMs("Sleep timer off", false))
        assertEquals(4_000L, OsNote.standsMs("Couldn't open it", false))
        assertEquals(4_000L, OsNote.standsMs("Pick it here", true))
        assertEquals(6_000L, OsNote.standsMs("a".repeat(200), false))
    }
}
