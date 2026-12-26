package com.lumera.app.ui.player.base

import com.lumera.app.overlay.PlayingSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsNowPlayingLineTest {

    @Test
    fun aFilmOnTheTestBox() {
        val s = PlayingSignal(width = 1920, height = 1080, videoCodec = "H.264", audioCodec = "AAC", audioChannels = 2, since = 0L)
        assertEquals("1080p \u00B7 SDR \u00B7 H.264 \u00B7 AAC stereo", osNowPlayingLine(s))
    }

    @Test
    fun fourKWithTheSoundToTheSoundbar() {
        val s = PlayingSignal(width = 3840, height = 1600, hdr = "HDR10", videoCodec = "HEVC", audioCodec = "Dolby TrueHD", audioChannels = 8, audioPassthrough = true, since = 0L)
        assertEquals("2160p \u00B7 HDR10 \u00B7 HEVC \u00B7 Dolby TrueHD 7.1 to the soundbar", osNowPlayingLine(s))
    }

    @Test
    fun nothingBeforeThePicture() {
        assertNull(osNowPlayingLine(null))
        assertNull(osNowPlayingLine(PlayingSignal(since = 0L)))
    }
}
