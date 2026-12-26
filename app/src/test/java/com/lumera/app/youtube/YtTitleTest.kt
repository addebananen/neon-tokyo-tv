package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

/** The titles as the cards say them. */
class YtTitleTest {
    @Test
    fun tagsGoAndNumbersStay() {
        assertEquals("A walk by the harbour", osTitle("A walk by the harbour #calm #sea2024"))
        assertEquals("Harbour Days #2", osTitle("Harbour Days #2"))
        assertEquals("Retro Mix, Harbour Hits", osTitle("Retro Mix , Harbour Hits"))
        assertEquals("#calm #sea", osTitle("#calm #sea"))
    }

    @Test
    fun capitalsSetApartReadAsTheirWord() {
        assertEquals("HARBOUR 1984 - an evening", osTitle("H A R B O U R\u3000 1 9 8 4 - an evening"))
        assertEquals("PAPER LANTERNS", osTitle("P A P E R  L A N T E R N S"))
        assertEquals("1 2 3 4", osTitle("1 2 3 4"))
        assertEquals("Vitamins A B C", osTitle("Vitamins A B C"))
        assertEquals("Plan A Works", osTitle("Plan A Works"))
        // thirteen or more in one run: where its words part can't be told, so it stays as it came
        val long = "A B C D E F G H I J K L M N"
        assertEquals(long, osTitle(long))
    }
}
