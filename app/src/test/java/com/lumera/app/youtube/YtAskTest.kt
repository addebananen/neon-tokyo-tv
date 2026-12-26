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
        read("ishockey fr\u00E5n idag", "ishockey", SO.UPLOAD_DATE_TODAY)
        read("otter videos today", "otter videos", SO.UPLOAD_DATE_TODAY)
        read("tech news this week.", "tech news", SO.UPLOAD_DATE_THIS_WEEK)
        read("senaste videorna", "senaste videorna", SO.SORT_BY_UPLOAD_DATE)
        read("Show me a long video about trains", "trains", SO.DURATION_OVER_20)
        read("den senaste videon fr\u00E5n Ola Berg", "Ola Berg", SO.SORT_BY_UPLOAD_DATE)
        read("visa mig n\u00E5got l\u00E5ngt klipp om b\u00E5tar", "b\u00E5tar", SO.DURATION_OVER_20)
        read("sailing videos longer than an hour", "sailing videos", SO.DURATION_OVER_20)
        read("segling \u00F6ver 45 minuter", "segling", SO.DURATION_OVER_20)
        read("sailing over 10 minutes", "sailing over 10 minutes")
        read("I want to watch something new about space", "space", SO.SORT_BY_UPLOAD_DATE)
        read("jag vill se n\u00E5got l\u00E5ngt om rymden", "rymden", SO.DURATION_OVER_20)
        read("senaste videor om segling", "segling", SO.SORT_BY_UPLOAD_DATE)
        read("mountains in 4K", "mountains", SO.FEATURE_4K)
        read("channels about woodwork", "woodwork", SO.TYPE_CHANNEL)
        read("spellistor med pianomusik", "pianomusik", SO.TYPE_PLAYLIST)
        read("s\u00F6k efter korta klipp om b\u00F6tning", "b\u00F6tning", SO.DURATION_UNDER_4)
    }

    @Test fun `some minutes are the length between short and long`() {
        read("something about ten minutes about harbours", "harbours", SO.DURATION_BETWEEN_4_20)
        read("a ten minute video about boats", "boats", SO.DURATION_BETWEEN_4_20)
        read("woodwork videos under 15 minutes", "woodwork videos", SO.DURATION_BETWEEN_4_20)
        read("n\u00E5got ungef\u00E4r tio minuter om b\u00E5tar", "b\u00E5tar", SO.DURATION_BETWEEN_4_20)
        read("segling kortare \u00E4n 15 minuter", "segling", SO.DURATION_BETWEEN_4_20)
        read("sailing about 12 minutes", "sailing", SO.DURATION_BETWEEN_4_20)
        // (a name with minutes in it is a name, and fifty minutes are not fifteen)
        read("fifteen minutes to the harbour", "fifteen minutes to the harbour")
        read("sailing under 4 minutes", "sailing", SO.DURATION_UNDER_4)
        read("sailing under five minutes", "sailing", SO.DURATION_UNDER_4)
        read("sailing over 50 minutes", "sailing", SO.DURATION_OVER_20)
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
        read("a good day today", "a good day today")
        read("play Harbour Days", "play Harbour Days")
        read("the long road", "the long road")
        read("today", "today")
        read("search for Harbour Days", "Harbour Days")
        assertEquals(YtAsk.Asked("songs from today", emptyList()), YtAsk.read("songs from today", music = true))
    }

    @Test fun `only how or when is still narrowed by it`() {
        read("live now", "live", SO.FEATURE_LIVE)
        read("what's live now", "live", SO.FEATURE_LIVE)
        read("vad \u00E4r nytt den h\u00E4r veckan", "vad \u00E4r nytt den h\u00E4r veckan", SO.UPLOAD_DATE_THIS_WEEK)
        read("long videos", "long videos", SO.DURATION_OVER_20)
        read("something new", "something new")
        read("a new day", "a new day")
    }

    @Test fun `what is said of the answer on the page narrows it`() {
        fun says(said: String, vararg filters: Int) = assertEquals(said, filters.toList(), YtAsk.narrows(said))
        says("only the long ones", SO.DURATION_OVER_20)
        says("bara de l\u00E5nga", SO.DURATION_OVER_20)
        says("longer", SO.DURATION_OVER_20)
        says("de nyaste", SO.SORT_BY_UPLOAD_DATE)
        says("just the newest ones please", SO.SORT_BY_UPLOAD_DATE)
        says("kortare", SO.DURATION_UNDER_4)
        says("something shorter", SO.DURATION_UNDER_4)
        says("over an hour", SO.DURATION_OVER_20)
        says("under fifteen minutes", SO.DURATION_BETWEEN_4_20)
        says("only live", SO.FEATURE_LIVE)
        says("live now", SO.FEATURE_LIVE)
        says("the long ones from this week", SO.DURATION_OVER_20, SO.UPLOAD_DATE_THIS_WEEK)
        says("visa de mest sedda", SO.SORT_BY_VIEW_COUNT)
        says("all of them", 0)
        says("visa alla", 0)
    }

    @Test fun `a new search is not taken for a word about the last one`() {
        for (said in listOf("live", "long", "popular", "today", "all", "everything", "the long road", "only the brave", "show me Harbour Days", "new songs for the harbour", "live at the harbour", "longer days in the harbour", "", "the"))
            assertNull(said, YtAsk.narrows(said))
    }

    @Test fun `links open what they are`() {
        assertEquals(YtAsk.Link.Video("abcdefghijk", false), YtAsk.link("https://youtu.be/abcdefghijk?si=x"))
        assertEquals(YtAsk.Link.Video("abcdefghijk", false), YtAsk.link("Look: www.youtube.com/watch?v=abcdefghijk&list=PL123"))
        assertEquals(YtAsk.Link.Video("abcdefghijk", true), YtAsk.link("https://music.youtube.com/watch?v=abcdefghijk"))
        assertEquals(YtAsk.Link.Playlist("PLabc_def-12345", false), YtAsk.link("https://www.youtube.com/playlist?list=PLabc_def-12345"))
        assertNull(YtAsk.link("youtube.com/playlist?list=PLabc"))
        assertEquals(YtAsk.Link.Channel("UC1234567890123456789012"), YtAsk.link("youtube.com/channel/UC1234567890123456789012"))
        assertEquals(YtAsk.Link.Handle("@olaberg"), YtAsk.link("https://www.youtube.com/@olaberg/videos"))
        assertNull(YtAsk.link("youtube music"))
        assertNull(YtAsk.link("https://example.com/watch?v=abcdefghijk"))
    }
}
