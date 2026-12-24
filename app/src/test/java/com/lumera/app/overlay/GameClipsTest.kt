package com.lumera.app.overlay

import com.lumera.app.launcher.clipClock
import com.lumera.app.launcher.clipLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Instant replay's memory: what it keeps of a game, and how a clip's length is said. */
class GameClipsTest {
    private fun ReplayRing.picture(us: Long, whole: Boolean = false, size: Int = 1) =
        add(Sample.VIDEO, java.nio.ByteBuffer.wrap(ByteArray(size) { (us / 1_000L).toByte() }), us, whole)
    private fun ReplayRing.sound(us: Long) = add(Sample.AUDIO, java.nio.ByteBuffer.wrap(ByteArray(1)), us, true)

    @Test
    fun keepsTheLastHalfMinuteFromAWholePicture() {
        val ring = ReplayRing(keepUs = 30_000_000L)
        // A minute of play: ten pictures a second, a whole one every second, sound between them
        for (ms in 0 until 60_000 step 100) {
            ring.picture(ms * 1_000L, whole = ms % 1_000 == 0)
            ring.sound(ms * 1_000L + 50_000L)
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
        for (ms in 0 until 5_000 step 100) ring.picture(ms * 1_000L, whole = ms % 1_000 == 0)
        assertEquals(50, ring.snapshot().size)
        assertEquals(0L, ring.snapshot().first().ptsUs)
    }

    @Test
    fun aFullStoreLetsTheOldestGoAndKeepsEveryByteOfTheRest() {
        // Room for about 25 pictures of 1000 bytes: written round and round for 100 of them
        val ring = ReplayRing(keepUs = 30_000_000L, store = HeapStore(25_500))
        for (i in 0 until 100) ring.picture(i * 100_000L, whole = i % 10 == 0, size = 1_000)
        val kept = ring.snapshot()
        // the newest are all there, in order, none overlapping, each with its own bytes
        assertEquals(99 * 100_000L, kept.last().ptsUs)
        assertTrue(kept.size in 20..25)
        assertTrue(kept.zipWithNext().all { (a, b) -> a.ptsUs < b.ptsUs })
        for (x in kept) assertTrue(ring.bytesOf(x).all { it == (x.ptsUs / 1_000L).toByte() })
        // copied out into a store of their own, one after another, the bytes the same
        val (moved, store) = ring.copyOut({ it.ptsUs >= 90 * 100_000L }) { HeapStore(it) }!!
        assertEquals(10, moved.size)
        assertEquals(10_000, store.bytes.capacity())
        assertEquals(0, moved.first().at)
        for (x in moved) {
            val b = ByteArray(x.size)
            store.bytes.duplicate().apply { clear(); position(x.at) }.get(b)
            assertTrue(b.all { it == (x.ptsUs / 1_000L).toByte() })
        }
        // let go, nothing is kept or copied after
        ring.release()
        ring.picture(100 * 100_000L, whole = true)
        assertEquals(null, ring.copyOut({ true }) { HeapStore(it) })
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
