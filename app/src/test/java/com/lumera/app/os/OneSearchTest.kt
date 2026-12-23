package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OneSearchTest {
    @Test fun startOfTheNameFitsBest() {
        assertEquals(0, OneSearch.fit("YouTube", "you"))
        assertEquals(0, OneSearch.fit("Super Mario World", "super mario"))
    }

    @Test fun wordsTypedStartWordsOfTheName() {
        assertEquals(1, OneSearch.fit("Super Mario World", "mario"))
        assertEquals(1, OneSearch.fit("The Legend of Zelda: A Link to the Past", "zelda link"))
        assertNull(OneSearch.fit("The Legend of Zelda: A Link to the Past", "link zelda"))
    }

    @Test fun accentsCaseAndMarksDontCount() {
        assertEquals(0, OneSearch.fit("Pokémon Emerald", "POKEMON"))
        assertEquals(1, OneSearch.fit("Mario Kart: Double Dash!!", "double dash"))
        assertEquals(0, OneSearch.fit("Spider-Man 2", "spider man"))
    }

    @Test fun theMiddleOfAWordFindsNothing() {
        assertNull(OneSearch.fit("Metroid Fusion", "troid"))
        assertNull(OneSearch.fit("Netflix", "flix"))
    }

    @Test fun tooShortFitsNothing() {
        assertNull(OneSearch.fit("Netflix", "n"))
        assertNull(OneSearch.fit("Netflix", "  "))
    }

    @Test fun bestOrdersAndTrims() {
        val names = listOf("Super Mario World", "Mario Kart 64", "Super Mario 64", "Dr. Mario", "Zelda", "Mario Kart 64")
        assertEquals(listOf("Mario Kart 64", "Dr. Mario", "Super Mario 64"), OneSearch.best(names, "mario", 3) { it })
    }

    @Test fun oneSlipInALongWordStillFinds() {
        assertEquals(2, OneSearch.fit("Netflix", "netflx"))          // a letter missed
        assertEquals(2, OneSearch.fit("Mario Kart 64", "mraio kart"))  // two swapped
        assertEquals(2, OneSearch.fit("Spotify", "spotofy"))         // a letter wrong
        assertEquals(2, OneSearch.fit("YouTube Music", "youttube"))  // a letter added
        // (short words must be right: four letters are too few to guess from)
        assertNull(OneSearch.fit("Fife", "fifa"))
        // (two slips are another word)
        assertNull(OneSearch.fit("Netflix", "netlfx"))
        // (a slip never beats the real thing)
        val names = listOf("Spotfy Clone", "Spotify")
        assertEquals(listOf("Spotify", "Spotfy Clone"), OneSearch.best(names, "spotify", 2) { it })
    }

    @Test fun aNewerLetterEndsTheOldPass() {
        val names = (1..1000).map { "Mario Party $it" }
        // (asked every 256 names: a pass whose letter is old gives nothing back)
        assertEquals(emptyList<String>(), OneSearch.best(names, "mario", 4, alive = { false }) { it })
        assertEquals(4, OneSearch.best(names, "mario", 4) { it }.size)
        // (the same name folded once, the same answer the second time)
        assertEquals(OneSearch.best(names, "party 12", 4) { it }, OneSearch.best(names, "party 12", 4) { it })
    }
}
