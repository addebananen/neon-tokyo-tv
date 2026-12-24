package com.lumera.app.youtube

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
}
