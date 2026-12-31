package com.lumera.app.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a phone hands over: its picture only from the two places the page has them from. */
class HandedTest {
    @Test
    fun itsPictureIsAskedForLarger() {
        assertEquals(
            "https://wsrv.nl/?url=images.metahub.space%2Fposter%2Fsmall%2Ftt0816692%2Fimg&w=400&output=jpg",
            Handed.art("https://wsrv.nl/?url=images.metahub.space%2Fposter%2Fsmall%2Ftt0816692%2Fimg&w=200&output=jpg", "stremio:///detail/movie/tt0816692")
        )
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg", Handed.art("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg", "https://youtu.be/dQw4w9WgXcQ"))
    }

    @Test
    fun noOtherPlaceIsRead() {
        assertNull(Handed.art("http://192.168.1.1/admin.jpg", "https://youtu.be/dQw4w9WgXcQ"))
        assertNull(Handed.art("https://wsrv.nl/?url=192.168.1.1", "x"))
        assertNull(Handed.art("https://wsrv.nl.example.com/?url=images.metahub.space%2Fposter%2F", "x"))
        assertNull(Handed.art(null, "x"))
    }

    @Test
    fun aNameIsOneShortLine() {
        assertEquals("Mum", Handed.name("  Mum \n"))
        assertEquals(18, Handed.name("a".repeat(60)).length)
        assertEquals("From your phone", Handed(0, "", "Dune", null).from)
        assertEquals("From Mum", Handed(0, "Mum", "Dune", null).from)
    }
}
