package com.lumera.app.overlay

import com.lumera.app.launcher.clipClock
import com.lumera.app.launcher.clipLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Instant replay's memory: what it keeps of a game, and how a clip's length is said. */
class GameClipsTest {
    private fun picture(us: Long, whole: Boolean = false) = Sample(Sample.VIDEO, ByteArray(1), us, whole)
    private fun sound(us: Long) = Sample(Sample.AUDIO, ByteArray(1), us, true)

    @Test
    fun keepsTheLastHalfMinuteFromAWholePicture() {
        val ring = ReplayRing(keepUs = 30_000_000L)
        // A minute of play: ten pictures a second, a whole one every second, sound between them
        for (ms in 0 until 60_000 step 100) {
            ring.add(picture(ms * 1_000L, whole = ms % 1_000 == 0))
            ring.add(sound(ms * 1_000L + 50_000L))
        }
        val kept = ring.snapshot()
        val first = kept.first()
        // It starts on a whole picture (a clip can't begin half drawn) ...
        assertTrue(first.track == Sample.VIDEO && first.key)
        // ... the last one at or before half a minute and a second before the newest whole picture (59 s)
        assertEquals(28_000_000L, first.ptsUs)
        // and nothing after the newest is lost
        assertEquals(59_950_000L, kept.last().ptsUs)
    }

    @Test
    fun aShortGameKeepsAllItHas() {
        val ring = ReplayRing(keepUs = 30_000_000L)
        for (ms in 0 until 5_000 step 100) ring.add(picture(ms * 1_000L, whole = ms % 1_000 == 0))
        assertEquals(50, ring.snapshot().size)
        assertEquals(0L, ring.snapshot().first().ptsUs)
    }

    @Test
    fun aClipsLengthIsSaidAsMinutesAndSeconds() {
        assertEquals("0:30", clipLength(29_600L))
        assertEquals("1:05", clipLength(65_000L))
        assertEquals("0:01", clipLength(200L))
    }

    @Test
    fun aClipSaysWhereItIsToTheSecondReached() {
        assertEquals("0:00", clipClock(0))
        assertEquals("0:05", clipClock(5_900))
        assertEquals("1:02", clipClock(62_100))
    }
}
