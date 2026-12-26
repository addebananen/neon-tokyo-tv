package com.lumera.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsAudioLanguagesTest {
    @Test
    fun madeInThenWhatTheSourcesSay() {
        assertEquals(
            "English (original)  \u00B7  Multi-audio in 2 of 3 sources  \u00B7  Swedish in 1 of 3 sources",
            osAudioLanguages(
                "English",
                listOf(
                    "Dune.Part.Two.2024.2160p.MULTi.HDR.DV.H.265",
                    "Dune.Part.Two.2024.1080p.MULTi.SWEDiSH.x264",
                    "Dune.Part.Two.2024.1080p.WEB-DL.NORDiC.SDH"
                )
            )
        )
    }

    @Test
    fun subtitlesLeftToTheirOwnLine() {
        assertEquals("Swedish (original)", osAudioLanguages("Swedish", listOf("Film.2020.1080p.NORDiC.SDH")))
    }

    @Test
    fun nothingToSay() {
        assertNull(osAudioLanguages(null, listOf("Film.2020.1080p.x264")))
    }
}
