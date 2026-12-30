package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtRatesTest {
    @Test fun aNamedRateIsReadTheWayCamerasCount() {
        assertEquals(23.976f, YtRates.foretell(24f, null)!!.fps, 0.001f)
        assertEquals(29.97f, YtRates.foretell(30f, null)!!.fps, 0.001f)
        assertEquals(59.94f, YtRates.foretell(60f, null)!!.fps, 0.001f)
        assertFalse(YtRates.foretell(24f, null)!!.learned)
    }

    @Test fun aRateWithNoOtherCountStaysAsNamed() {
        assertEquals(25f, YtRates.foretell(25f, null)!!.fps, 0f)
        assertEquals(50f, YtRates.foretell(50f, null)!!.fps, 0f)
        assertEquals(12f, YtRates.foretell(12f, null)!!.fps, 0f)
        assertNull(YtRates.foretell(0f, null))
    }

    @Test fun theChannelsOwnMeasureWinsForItsOwnNameOnly() {
        val told = YtRates.foretell(24f, 24f)!!
        assertEquals(24f, told.fps, 0f)
        assertTrue(told.learned)
        // a channel's 60 says nothing of its 24
        assertEquals(23.976f, YtRates.foretell(24f, 60f)!!.fps, 0.001f)
    }

    @Test fun aTvThatShowsItEvenlyIsLeftAlone() {
        assertTrue(YtRates.fits(60f, 29.97f))
        assertTrue(YtRates.fits(59.94f, 60f))
        assertTrue(YtRates.fits(60f, 30f))
        assertTrue(YtRates.fits(120f, 24f))
        assertTrue(YtRates.fits(50f, 25f))
        assertFalse(YtRates.fits(60f, 23.976f))
        assertFalse(YtRates.fits(60f, 25f))
        assertFalse(YtRates.fits(60f, 50f))
        assertFalse(YtRates.fits(0f, 25f))
    }

    @Test fun aMeasureIsPutDownAsTheRateItStandsFor() {
        assertEquals(24000f / 1001f, YtRates.real(23.9765f), 0f)
        assertEquals(24f, YtRates.real(23.9995f), 0f)
        assertEquals(30f, YtRates.real(30.003f), 0f)
        assertEquals(15f, YtRates.real(15f), 0f)
    }
}
