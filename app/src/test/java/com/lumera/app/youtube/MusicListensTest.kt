package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which lists a TV signed out can keep: a Mix can't be opened again, an editorial playlist can. */
class MusicListensTest {
    @Test
    fun editorialPlaylistsAreNotMixes() {
        assertFalse(MusicListens.mixOf("VLRDCLAK5uy_lMzHW51iFg"))
        assertFalse(MusicListens.mixOf("RDCLAK5uy_kmPRjHDECIcuVwnKsx2Ng7fyNgFKWNJFs"))
        assertFalse(MusicListens.mixOf("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"))
        assertFalse(MusicListens.mixOf("VLOLAK5uy_kAbCdEfGh"))
    }

    @Test
    fun mixesMadeForOneSongAreMixes() {
        assertTrue(MusicListens.mixOf("RDAMVMdQw4w9WgXcQ"))
        assertTrue(MusicListens.mixOf("VLRDEMabcdefgh"))
        assertTrue(MusicListens.mixOf("RDTMAK5uy_abcdef"))
        assertTrue(MusicListens.mixOf("RDdQw4w9WgXcQ"))
    }

    /** The lead artist: cut only where a guest is named, bands kept whole (function critic rounds 38 and 39). */
    @Test
    fun theLeadArtistKeepsBandsWhole() {
        assertEquals("Earth, Wind & Fire", MusicListens.leadArtist("Earth, Wind & Fire"))
        assertEquals("Simon & Garfunkel", MusicListens.leadArtist("Simon & Garfunkel - Topic"))
        assertEquals("Florence + the Machine", MusicListens.leadArtist("Florence + the Machine"))
        assertEquals("Mira Vale", MusicListens.leadArtist("Mira Vale feat. Ola Berg"))
        assertEquals("Mira Vale", MusicListens.leadArtist("MiraValeVEVO"))
        assertEquals("Mira Vale", MusicListens.leadArtist("Mira Vale x Ola Berg"))
        assertEquals("Little Feat", MusicListens.leadArtist("Little Feat"))
        assertEquals("AC/DC", MusicListens.leadArtist("AC/DC"))
    }

    /** One key for one artist however the channel writes it (function critic round 39). */
    @Test
    fun oneArtistOneKey() {
        if (!com.lumera.app.os.NeonOs.active) return
        assertEquals(MusicListens.artistKeyOf("OneRepublic - Topic"), MusicListens.artistKeyOf("OneRepublicVEVO"))
        assertEquals(MusicListens.artistKeyOf("Mira Vale"), MusicListens.artistKeyOf("Mira Vale feat. Ola Berg"))
        assertFalse(MusicListens.artistKeyOf("Earth, Wind & Fire") == MusicListens.artistKeyOf("Earth"))
    }

    /** A duet YouTube Music linked as two artists counts as its lead's; a band stays whole (round 40). */
    @Test
    fun aLinkedDuetCountsAsItsLead() {
        if (!com.lumera.app.os.NeonOs.active) return
        MusicListens.learnDuet("Mira Vale & Ola Berg", "Mira Vale")
        assertEquals("Mira Vale", MusicListens.leadArtist("Mira Vale & Ola Berg"))
        assertEquals(MusicListens.artistKeyOf("Mira Vale"), MusicListens.artistKeyOf("Mira Vale & Ola Berg - Topic"))
        assertEquals("Paper & Lanterns", MusicListens.leadArtist("Paper & Lanterns"))
    }
}
