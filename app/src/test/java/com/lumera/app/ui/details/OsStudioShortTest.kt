package com.lumera.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class OsStudioShortTest {
    @Test
    fun `trade words come off the end`() {
        assertEquals("Michael De Luca", osStudioShort("Michael De Luca Productions"))
        assertEquals("Warner Bros.", osStudioShort("Warner Bros. Pictures"))
        assertEquals("Legendary", osStudioShort("Legendary Entertainment"))
        assertEquals("Lucasfilm", osStudioShort("Lucasfilm Ltd."))
        assertEquals("Annapurna", osStudioShort("Annapurna Pictures, Inc."))
    }

    @Test
    fun `a name with no trade words, or only them, stays`() {
        assertEquals("Gate 34", osStudioShort("Gate 34"))
        assertEquals("Pictures", osStudioShort("Pictures"))
        assertEquals("Film4", osStudioShort("Film4"))
    }
}
