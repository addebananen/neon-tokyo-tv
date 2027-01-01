package com.lumera.app.ui.cast

import org.junit.Assert.assertTrue
import org.junit.Test

class OsKnownForTest {
    @Test fun aLeadComesBeforeASmallPartInABiggerFilm() {
        val dune = osKnownFor(13_000, 0)
        val interstellar = osKnownFor(37_000, 12)
        assertTrue(dune > interstellar)
        // (and among leads the one most have seen)
        assertTrue(osKnownFor(13_000, 0) > osKnownFor(7_000, 0))
    }
}
