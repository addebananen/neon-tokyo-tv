package com.lumera.app.youtube

import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions as SO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A search said aloud, and the links typed into one ([YtAsk]). */
class YtAskTest {
    private fun read(said: String, words: String, vararg filters: Int) = assertEquals(YtAsk.Asked(words, filters.toList()), YtAsk.read(said))

    @Test fun `what is said about length, time and kind becomes filters`() {
        read("long videos about trains", "trains", SO.DURATION_OVER_20)
        read("l\u00E5nga videor om t\u00E5g", "t\u00E5g", SO.DURATION_OVER_20)
        read("Show me short clips of otters", "otters", SO.DURATION_UNDER_4)
        read("jazz live nu", "jazz", SO.FEATURE_LIVE)
        read("ishockey idag", "ishockey", SO.UPLOAD_DATE_TODAY)
        read("tech news this week.", "tech news", SO.UPLOAD_DATE_THIS_WEEK)
        read("senaste videorna", "senaste videorna")
        read("senaste videor om segling", "segling", SO.SORT_BY_UPLOAD_DATE)
        read("mountains in 4K", "mountains", SO.FEATURE_4K)
        read("channels about woodwork", "woodwork", SO.TYPE_CHANNEL)
        read("spellistor med pianomusik", "pianomusik", SO.TYPE_PLAYLIST)
        read("s\u00F6k efter korta klipp om b\u00F6tning", "b\u00F6tning", SO.DURATION_UNDER_4)
    }

    @Test fun `several at once`() {
        read("long videos about trains in 4k", "trains", SO.DURATION_OVER_20, SO.FEATURE_4K)
        read("new videos about sailing over twenty minutes", "sailing", SO.DURATION_OVER_20, SO.SORT_BY_UPLOAD_DATE)
    }

    @Test fun `names keep their words`() {
        read("Mira Vale live at the harbour", "Mira Vale live at the harbour")
        read("a long way home", "a long way home")
        read("short film about paper lanterns", "short film about paper lanterns")
        read("show me Harbour Days", "show me Harbour Days")
        read("live now", "live now")
        read("search for Harbour Days", "Harbour Days")
        assertEquals(YtAsk.Asked("songs from today", emptyList()), YtAsk.read("songs from today", music = true))
    }

    @Test fun `links open what they are`() {
        assertEquals(YtAsk.Link.Video("abcdefghijk", false), YtAsk.link("https://youtu.be/abcdefghijk?si=x"))
        assertEquals(YtAsk.Link.Video("abcdefghijk", false), YtAsk.link("Look: www.youtube.com/watch?v=abcdefghijk&list=PL123"))
        assertEquals(YtAsk.Link.Video("abcdefghijk", true), YtAsk.link("https://music.youtube.com/watch?v=abcdefghijk"))
        assertEquals(YtAsk.Link.Playlist("PLabc_def-123", false), YtAsk.link("https://www.youtube.com/playlist?list=PLabc_def-123"))
        assertEquals(YtAsk.Link.Channel("UC1234567890123456789012"), YtAsk.link("youtube.com/channel/UC1234567890123456789012"))
        assertEquals(YtAsk.Link.Handle("@olaberg"), YtAsk.link("https://www.youtube.com/@olaberg/videos"))
        assertNull(YtAsk.link("youtube music"))
        assertNull(YtAsk.link("https://example.com/watch?v=abcdefghijk"))
    }
}
