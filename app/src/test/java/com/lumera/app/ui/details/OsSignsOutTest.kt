package com.lumera.app.ui.details

import com.lumera.app.ui.components.osCurtainAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsSignsOutTest {

    @Test
    fun allLitAtRestAndOutAtTheEnd() {
        assertEquals(1f, OsSignsOut.light(0f), 0f)
        assertEquals(0f, OsSignsOut.light(1f), 0f)
        assertTrue(OsSignsOut.light(0.999f) < 0.02f)
    }

    @Test
    fun theCurtainReachesTheEdgesBeforeItThinsAndIsGoneAtTheEnd() {
        assertEquals(0.3f, osCurtainAt(0f).first, 0.001f)
        assertEquals(1f, osCurtainAt(170f).first, 0.001f)
        assertEquals(1f, osCurtainAt(140f).second, 0f)
        assertEquals(0f, osCurtainAt(420f).second, 0.001f)
    }
}
