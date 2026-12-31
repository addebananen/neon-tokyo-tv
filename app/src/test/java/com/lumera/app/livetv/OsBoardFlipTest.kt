package com.lumera.app.livetv

import androidx.compose.ui.graphics.Color
import com.lumera.app.ui.components.NeonPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsBoardFlipTest {
    @Test fun `every flap is down when the board says it is done`() {
        for (row in 0..12) for (i in 0..16) assertEquals(1f, OsBoard.at(OsBoard.ALL_MS.toFloat(), i, row), 0f)
    }

    @Test fun `the wave goes from the left and from the top`() {
        assertTrue(OsBoard.at(60f, 0, 0) > OsBoard.at(60f, 4, 0))
        assertTrue(OsBoard.at(60f, 0, 0) > OsBoard.at(60f, 0, 3))
        // (a row scrolled above the first counts as the first)
        assertEquals(OsBoard.at(60f, 0, 0), OsBoard.at(60f, 0, -2), 0f)
    }

    @Test fun `a flap stands whole at both ends and on edge in the middle`() {
        assertEquals(1f, OsBoard.half(0f), 0.001f)
        assertEquals(0f, OsBoard.half(0.5f), 0.001f)
        assertEquals(1f, OsBoard.half(1f), 0.001f)
    }

    @Test fun `a row's flaps are its cells, whole and none a sliver`() {
        assertEquals(listOf(0f to 100f, 100f to 260f, 260f to 400f), boardCells(400f, listOf(260f, 100f, 100f, 104f, 396f)))
        assertEquals(listOf(0f to 400f), boardCells(400f, emptyList()))
    }

    @Test fun `the light turns for one's own side, or for any where one follows neither`() {
        val match = "SHL: Luleå – Frölunda"
        assertTrue(goalLights(match, "Frölunda", mine = { false }))
        assertTrue(goalLights(match, "Luleå", mine = { it == "Luleå" }))
        assertTrue(!goalLights(match, "Frölunda", mine = { it == "Luleå" }))
    }

    @Test fun `a goal is lit in its side's colour, and in cyan for a side with none known`() {
        assertEquals(NeonPalette.Cyan, goalColour("Somewhere Else"))
        val lulea = goalColour("Luleå")
        assertNotEquals(NeonPalette.Cyan, lulea)
        // (a tube, never a club's dark navy)
        for (c: Color in listOf(lulea, goalColour("Frölunda"))) assertTrue(maxOf(c.red, c.green, c.blue) > 0.98f)
    }
}
