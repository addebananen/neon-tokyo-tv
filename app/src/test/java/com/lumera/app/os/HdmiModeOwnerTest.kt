package com.lumera.app.os

import com.lumera.app.os.HdmiModeOwner.Mode
import org.junit.Assert.assertEquals
import org.junit.Test

class HdmiModeOwnerTest {
    // An SK3 on a 4K120 TV: 4K at 23.976 to 120, 1080p too
    private val modes = listOf(
        Mode(1, 3840, 2160, 60f), Mode(2, 3840, 2160, 59.94f), Mode(3, 3840, 2160, 50f),
        Mode(4, 3840, 2160, 30f), Mode(5, 3840, 2160, 25f), Mode(6, 3840, 2160, 24f),
        Mode(7, 3840, 2160, 23.976f), Mode(8, 3840, 2160, 120f), Mode(9, 3840, 2160, 119.88f),
        Mode(10, 1920, 1080, 60f), Mode(11, 1920, 1080, 24f),
    )
    private val ui get() = HdmiModeOwner.uiMode(modes)!!

    private fun film(fps: Float, dv: Boolean = false, list: List<Mode> = modes) =
        HdmiModeOwner.filmMode(list, HdmiModeOwner.uiMode(list)!!, fps, dv)!!.id

    @Test fun uiIs4k60() = assertEquals(1, ui.id)
    @Test fun filmGetsExactRate() {
        assertEquals(7, film(23.976f))
        assertEquals(6, film(24f))
        assertEquals(5, film(25f))
        assertEquals(3, film(50f))
        assertEquals(2, film(59.94f))
    }
    @Test fun containerRatesAreSnapped() = assertEquals(7, film(23.98f))
    @Test fun highFrameRateVideoMayUse120() = assertEquals(8, film(120f))
    @Test fun dolbyVisionNeverAbove60() = assertEquals(1, film(120f, dv = true))
    @Test fun noExactRateFallsToDoubleThenPulldown() {
        val few = listOf(Mode(1, 3840, 2160, 60f), Mode(2, 3840, 2160, 50f))
        assertEquals(2, film(25f, list = few))
        assertEquals(1, film(24f, list = few))
    }
    @Test fun aFilmUnder4kGoesOutAtItsOwnSizeForTheTvToUpscale() {
        // 1080p film: the TV's 1080p mode at the UI's rate; the frame rate then picks 24 Hz there
        val sized = HdmiModeOwner.sourceSized(modes, ui, 1920, 1080)!!
        assertEquals(10, sized.id)
        assertEquals(11, HdmiModeOwner.filmMode(modes, sized, 24f, false)!!.id)
        // a 720p film on a TV without a 720p mode goes out at 1080p; a scope film (1920x800) too
        assertEquals(10, HdmiModeOwner.sourceSized(modes, ui, 1280, 720)!!.id)
        assertEquals(10, HdmiModeOwner.sourceSized(modes, ui, 1920, 800)!!.id)
        val with720 = modes + Mode(12, 1280, 720, 60f)
        assertEquals(12, HdmiModeOwner.sourceSized(with720, ui, 1280, 720)!!.id)
        // a 4K film, an unknown size, or a TV with 4K modes only: the UI's mode stays
        assertEquals(null, HdmiModeOwner.sourceSized(modes, ui, 3840, 2160))
        assertEquals(null, HdmiModeOwner.sourceSized(modes, ui, 0, 0))
        assertEquals(null, HdmiModeOwner.sourceSized(modes.filter { it.height > 1080 }, ui, 1920, 1080))
    }
    @Test fun upscalingStepsThroughItsThreeChoices() {
        assertEquals("box", DisplayPrefs.nextUpscale("off"))
        assertEquals("tv", DisplayPrefs.nextUpscale("box"))
        assertEquals("off", DisplayPrefs.nextUpscale("tv"))
        assertEquals("By the TV", DisplayPrefs.upscaleName("tv"))
    }
    @Test fun pickedModeWinsWhileOffered() {
        val pick = DisplayPrefs.key(Mode(0, 1920, 1080, 60f))
        assertEquals(10, HdmiModeOwner.uiMode(modes, pick)!!.id)
        assertEquals(1, HdmiModeOwner.uiMode(modes.filter { it.height > 1080 }, pick)!!.id)
        assertEquals(1, HdmiModeOwner.uiMode(modes, "")!!.id)
    }
    @Test fun ratesReadAsATvNamesThem() {
        assertEquals("60 Hz", DisplayPrefs.hzName(60f))
        assertEquals("23.976 Hz", DisplayPrefs.hzName(23.976f))
        assertEquals("59.94 Hz", DisplayPrefs.hzName(59.94f))
        assertEquals("4K · 50 Hz", DisplayPrefs.name(Mode(3, 3840, 2160, 50f)))
    }
}
