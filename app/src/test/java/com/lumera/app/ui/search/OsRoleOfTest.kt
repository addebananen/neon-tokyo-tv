package com.lumera.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsRoleOfTest {
    @Test
    fun `a department is said as what the person is`() {
        assertEquals("Actor", osRoleOf("Acting"))
        assertEquals("Director", osRoleOf(" Directing "))
        assertEquals("Writer", osRoleOf("Writing"))
    }

    @Test
    fun `an unknown department is kept and an empty one is nothing`() {
        assertEquals("Visual Effects", osRoleOf("Visual Effects"))
        assertNull(osRoleOf(null))
        assertNull(osRoleOf("  "))
    }
}
