package com.lumera.app.ui.details

import com.lumera.app.ui.components.osCurtainAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsSignsOutTest {

    private val signs = OsSignsOut.ROWS..OsSignsOut.BUTTONS

    @Test
    fun allLitAtRestAndAllOutAtTheEnd() {
        signs.forEach {
            assertEquals(1f, OsSignsOut.light(0f, it), 0f)
            assertEquals(0f, OsSignsOut.light(1f, it), 0f)
            assertTrue(OsSignsOut.light(0.999f, it) < 0.02f)
        }
    }

    @Test
    fun theyGoOneAfterTheOtherThePlayButtonLast() {
        fun outAt(order: Int) = (0..1000).first { OsSignsOut.light(it / 1000f, order) <= 0.001f }
        signs.zipWithNext { a, b -> assertTrue("$a before $b", outAt(a) < outAt(b)) }
        // (the button pressed is still whole when the rows are well on their way)
        assertEquals(1f, OsSignsOut.light(0.3f, OsSignsOut.BUTTONS), 0f)
        assertTrue(OsSignsOut.light(0.3f, OsSignsOut.ROWS) < 0.15f)
    }

    @Test
    fun theCurtainReachesTheEdgesBeforeItThinsAndIsGoneAtTheEnd() {
        assertEquals(0.3f, osCurtainAt(0f).first, 0.001f)
        assertEquals(1f, osCurtainAt(170f).first, 0.001f)
        assertEquals(1f, osCurtainAt(140f).second, 0f)
        assertEquals(0f, osCurtainAt(420f).second, 0.001f)
    }
}
