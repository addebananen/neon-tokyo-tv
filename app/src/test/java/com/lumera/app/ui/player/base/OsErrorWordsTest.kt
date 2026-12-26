package com.lumera.app.ui.player.base

import org.junit.Assert.assertEquals
import org.junit.Test

class OsErrorWordsTest {

    @Test
    fun theCodeNameIsLeftOut() {
        assertEquals(
            "Playback stopped. Try another source.",
            osErrorWords("Playback stopped (failed runtime check). Try another source.", otherSources = true)
        )
    }

    @Test
    fun withOneSourceItSaysSoInsteadOfPointingAtAnother() {
        assertEquals(
            "This source\u2019s file is gone. It\u2019s the only source found for it.",
            osErrorWords("This source's file is gone. Try another source.", otherSources = false)
        )
        assertEquals(
            "The sound wouldn\u2019t start. Try another audio track.",
            osErrorWords("The sound wouldn't start. Try another audio track or source.", otherSources = false)
        )
    }

    @Test
    fun otherWordsStandAsTheyAre() {
        assertEquals(
            "This video is copy protected and can\u2019t be played here.",
            osErrorWords("This video is copy protected and can't be played here.", otherSources = false)
        )
    }
}
