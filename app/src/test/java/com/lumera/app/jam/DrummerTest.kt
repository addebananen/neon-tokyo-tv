package com.lumera.app.jam

import org.junit.Assert.assertEquals
import org.junit.Test

/** What the panel reads out of the drummer's numbers (how he hears and plays is tested in native/neon-jam). */
class DrummerTest {
    private val beat = 48_000.0 * 60 / 100
    private val look = DrumLook(DrumMood.Playing, 4, beat, 1_000.0, 0b110001, 1)

    @Test fun tempoFromFrames() {
        assertEquals(100, look.bpm(48_000f))
        assertEquals(0, DrumLook().bpm(48_000f))
    }

    @Test fun countsInUntilHisBar() {
        // his first bar is bar 1: beats 0 to 3 are the count
        assertEquals(4, look.countIn(1_000L))
        assertEquals(1, look.countIn((1_000 + 3.5 * beat).toLong()))
        assertEquals(0, look.countIn((1_000 + 4.01 * beat).toLong()))
        assertEquals(0, look.copy(mood = DrumMood.Ready).countIn(1_000L))
    }

    @Test fun wordsSayHowManyNotesAreLeft() {
        assertEquals("Play four even notes", Drummer.words(DrumLook(DrumMood.Waiting)))
        assertEquals("2 more", Drummer.words(DrumLook(DrumMood.Hearing, 2)))
        assertEquals("Counts in", Drummer.words(look.copy(counting = true)))
        assertEquals("Waits for your next note", Drummer.words(look.copy(mood = DrumMood.Ready)))
    }
}
