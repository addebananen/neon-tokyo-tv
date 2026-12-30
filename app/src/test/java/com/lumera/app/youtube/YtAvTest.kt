package com.lumera.app.youtube

import com.lumera.app.os.HdmiModeOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class YtAvTest {
    @Test fun hdrFromYouTubesCodecStrings() {
        assertTrue(YtAv.isHdr("vp09.02.51.10.01.09.16.09.00"))
        assertTrue(YtAv.isHdr("av01.0.13M.10.0.110.09.16.09.0"))
        assertTrue(YtAv.isHdr("vp09.02.51.10.01.09.18.09.00")) // HLG
        assertFalse(YtAv.isHdr("vp9"))
        assertFalse(YtAv.isHdr("vp09.00.51.08"))
        assertFalse(YtAv.isHdr("vp09.00.51.08.01.01.01.01.00"))
        assertFalse(YtAv.isHdr("av01.0.08M.08"))
        assertFalse(YtAv.isHdr("av01.0.12M.10.0.110.01.01.01.0"))
        assertFalse(YtAv.isHdr("avc1.640028"))
        assertFalse(YtAv.isHdr(null))
    }

    private val sdr = "vp09.00.51.08"
    private val hdr = "vp09.02.51.10.01.09.16.09.00"
    private val vp9 = "video/x-vnd.on2.vp9"
    private val set = listOf(
        YtAv.Stream(0, 0, sdr, vp9), YtAv.Stream(0, 1, sdr, vp9),
        YtAv.Stream(0, 2, hdr, vp9), YtAv.Stream(0, 3, hdr, vp9),
        YtAv.Stream(1, 0, "avc1.640028", "video/avc")
    )

    @Test fun anHdrTvGetsOnlyHdrFromASetThatHasIt() {
        val keep = YtAv.keepStreams(set) { it == vp9 }!!
        assertEquals(setOf(set[2], set[3], set[4]), keep)
    }

    @Test fun anSdrTvNeverGetsHdr() {
        val keep = YtAv.keepStreams(set) { false }!!
        assertEquals(setOf(set[0], set[1], set[4]), keep)
    }

    @Test fun aVideoWithoutHdrIsLeftAlone() {
        assertNull(YtAv.keepStreams(set.filterNot { YtAv.isHdr(it.codecs) }) { true })
    }

    @Test fun hdrOnlyIsKeptWhenNothingElseIsThere() {
        val only = listOf(YtAv.Stream(0, 0, hdr, vp9))
        assertNull(YtAv.keepStreams(only) { false })
    }

    @Test fun loudVideosAreTurnedDownQuietOnesLeft() {
        // the engine's level for a loudness, as MediaItemFormatInfo writes it
        fun level(db: Float): Float {
            var normal = Math.pow(10.0, db / 20.0).toFloat()
            if (normal > 1.95f) normal = 1.5f
            return (2f - normal) / 2f
        }
        assertEquals(1f, YtAv.volumeOf(0.5f), 0.001f)
        assertEquals(0.708f, YtAv.volumeOf(level(3f)), 0.01f)
        assertEquals(1f, YtAv.volumeOf(level(-5f)), 0.001f)
        // the engine stops at +3.5 dB for the loudest ones
        assertEquals(0.667f, YtAv.volumeOf(level(9f)), 0.01f)
        assertEquals(1f, YtAv.volumeOf(Float.NaN), 0.001f)
        assertEquals(3f, YtAv.loudnessDbOf(level(3f)), 0.05f)
        // quiet ones are lifted, never by more than 6 dB, and what is a hair off not at all
        assertEquals(4f, YtAv.raiseDbOf(level(-4f)), 0.05f)
        assertEquals(6f, YtAv.raiseDbOf(level(-14f)), 0.001f)
        assertEquals(0f, YtAv.raiseDbOf(level(-0.5f)), 0.001f)
        assertEquals(0f, YtAv.raiseDbOf(level(3f)), 0.001f)
        assertEquals(0f, YtAv.raiseDbOf(0.5f), 0.001f)
        assertEquals(0f, YtAv.raiseDbOf(Float.NaN), 0.001f)
    }

    /** Frames of a [real] fps video with [msOnly] timestamps (WebM), over the measuring time. */
    private fun measure(real: Double, said: Float, msOnly: Boolean = true, startUs: Long = 1_234_567L): Float {
        val stepUs = 1_000_000.0 / real
        var k = 0
        while (true) {
            val t = startUs + k * stepUs
            val ts = if (msOnly) ((t / 1000.0).roundToLong() * 1000) else t.roundToLong()
            val first = if (msOnly) ((startUs / 1000.0).roundToLong() * 1000) else startUs
            YtAv.measuredFps(ts - first, said)?.let { return HdmiModeOwner.snap(it) }
            k++
        }
    }

    @Test fun frameRateTellsFilmFromTwentyFour() {
        assertEquals(24000f / 1001f, measure(24000.0 / 1001.0, 24f), 0.0005f)
        assertEquals(24f, measure(24.0, 24f), 0.0005f)
        assertEquals(30000f / 1001f, measure(30000.0 / 1001.0, 30f), 0.0005f)
        assertEquals(30f, measure(30.0, 30f), 0.0005f)
        assertEquals(60000f / 1001f, measure(60000.0 / 1001.0, 60f), 0.0005f)
        assertEquals(60f, measure(60.0, 60f), 0.0005f)
        assertEquals(25f, measure(25.0, 25f), 0.0005f)
        assertEquals(50f, measure(50.0, 50f), 0.0005f)
        assertEquals(24000f / 1001f, measure(24000.0 / 1001.0, 24f, msOnly = false), 0.0005f)
    }

    @Test fun tooShortARunTellsNothing() {
        assertNull(YtAv.measuredFps(1_000_000L, 24f))
        assertNull(YtAv.measuredFps(5_000_000L, 0f))
    }

    @Test fun soundTracksInWords() {
        val en = YtAv.track("en (original)")
        assertEquals("English", en.label)
        assertEquals("Original", en.note)
        assertTrue(en.original)
        val sv = YtAv.track("sv (dubbed-auto)")
        assertEquals("Swedish", sv.label)
        assertEquals("Dubbed by YouTube", sv.note)
        assertFalse(sv.original)
        assertEquals("German (Germany)", YtAv.track("de\u2010de (dubbed)").label)
        assertEquals("en (original)", YtAv.originalOf(listOf("sv (dubbed-auto)", "en (original)")))
        assertNull(YtAv.originalOf(listOf("sv (dubbed-auto)")))
    }
}
