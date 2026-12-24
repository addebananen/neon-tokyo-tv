package com.lumera.app.ui.player.os

import com.lumera.app.ui.player.base.PlayerTrackOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsSeriesTracksTest {
    @Test fun anEpisodeIsOfItsSeries() {
        assertEquals("tt0903747", OsSeriesTracks.seriesOf("tt0903747:1:2"))
        assertEquals("tmdb:1396", OsSeriesTracks.seriesOf("tmdb:1396:3:10"))
    }

    @Test fun aFilmHasNoSeries() {
        assertNull(OsSeriesTracks.seriesOf("tt1160419"))
        assertNull(OsSeriesTracks.seriesOf("tmdb:693134"))
        assertNull(OsSeriesTracks.seriesOf(null))
    }

    @Test fun languagesReadAlike() {
        assertEquals("en", OsSeriesTracks.langKey("eng"))
        assertEquals("en", OsSeriesTracks.langKey("en-US"))
        assertEquals("ja", OsSeriesTracks.langKey("jpn"))
        assertEquals("de", OsSeriesTracks.langKey("ger"))
        assertEquals("sv", OsSeriesTracks.langKey("SV"))
        assertNull(OsSeriesTracks.langKey("und"))
        assertNull(OsSeriesTracks.langKey("1x"))
    }

    @Test fun theTrackInTheKeptLanguage() {
        val tracks = listOf(
            PlayerTrackOption(id = "a1", label = "English 5.1", language = "eng"),
            PlayerTrackOption(id = "a2", label = "Japanese", language = "jpn")
        )
        assertEquals("a2", OsSeriesTracks.match(tracks, "ja")?.id)
        assertNull(OsSeriesTracks.match(tracks, "sv"))
    }
}
