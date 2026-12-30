package com.lumera.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Test

class OsReleaseNameTest {
    @Test fun dropsTheIconLines() {
        assertEquals(
            "Dune Part Two 2024 2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1",
            osReleaseName("Dune Part Two 2024 2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1\n\uD83D\uDCBE 62.4 GB")
        )
        assertEquals(
            "Dune.Part.Two.2024.2160p.WEB-DL",
            osReleaseName("Dune.Part.Two.2024.2160p.WEB-DL\n\uD83D\uDC64 34 \uD83D\uDCBE 18.1 GB \u2699\uFE0F ThePirateBay")
        )
    }

    @Test fun keepsTextThatIsAllIcons() {
        assertEquals("\uD83D\uDCBE 2 GB", osReleaseName("\uD83D\uDCBE 2 GB"))
    }

    @Test fun leavesOutTheTitleTheSheetSays() {
        assertEquals(
            "2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1",
            osReleaseShort("Dune Part Two 2024 2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1", "Dune: Part Two")
        )
        assertEquals(
            "2160p WEB-DL DDP5.1 Atmos H.265-GRP",
            osReleaseShort("Dune.Part.Two.2024.2160p.WEB-DL.DDP5.1.Atmos.H.265-GRP", "Dune: Part Two")
        )
        assertEquals("1080p", osReleaseShort("Dune: Part Two (2024) 1080p", "Dune: Part Two"))
    }

    @Test fun onlySpacesANameThatIsNotTheTitles() {
        assertEquals("Shogun S01E03 1080p", osReleaseShort("Shogun.S01E03.1080p", "Anjin"))
        assertEquals("Other Film 2024 720p", osReleaseShort("Other Film 2024 720p", "Dune: Part Two"))
        assertEquals("Dune Part Two", osReleaseShort("Dune Part Two", "Dune: Part Two"))
    }

    @Test
    fun `chips the release line already says go, the rest stay`() {
        assertEquals(
            listOf("62 GB", "Instant"),
            osChipsBeside(listOf("4K", "HDR", "Atmos 7.1", "62 GB", "Instant"), "2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1")
        )
        assertEquals(
            listOf("31 GB", "Instant"),
            osChipsBeside(listOf("1080p", "DTS-HD MA 7.1", "31 GB", "Instant"), "1080p Remux AVC DTS-HD MA 7.1")
        )
        assertEquals(
            listOf("Atmos 5.1", "18 GB"),
            osChipsBeside(listOf("4K", "Atmos 5.1", "18 GB"), "2160p WEB-DL DDP5.1 H.265")
        )
    }

    @Test
    fun `with no release line every chip stays`() {
        assertEquals(listOf("4K", "HDR"), osChipsBeside(listOf("4K", "HDR"), " "))
    }
    @Test
    fun `a source in a viewer's words from the ranker's labels and its kind`() {
        assertEquals(
            "4K  ·  HDR  ·  Atmos 7.1  ·  Remux",
            osSourceHeadline("2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1", listOf("4K", "HDR", "Atmos 7.1", "62 GB", "Instant"))
        )
        assertEquals("720p  ·  Web", osSourceHeadline("720p WEB-DL AAC2.0 H.264", listOf("720p", "2.3 GB")))
    }

    @Test
    fun `with no labels the name is read`() {
        assertEquals("4K  ·  Dolby Vision  ·  Atmos 7.1  ·  Remux", osSourceHeadline("2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1"))
        assertEquals("1080p  ·  DTS-HD 7.1  ·  Remux", osSourceHeadline("1080p Remux AVC DTS-HD MA 7.1"))
        assertEquals("720p  ·  Stereo  ·  Web", osSourceHeadline("720p WEB-DL AAC2.0 H.264"))
        assertEquals(null, osSourceHeadline("Some Film"))
    }

    @Test
    fun `size, Instant and seeds are chips, not what it is`() {
        assertEquals(true, osSourceChipOnly("62 GB"))
        assertEquals(true, osSourceChipOnly("Instant"))
        assertEquals(true, osSourceChipOnly("40 seeds"))
        assertEquals(false, osSourceChipOnly("Atmos 7.1"))
    }

    @Test
    fun `what a source speaks, from its name`() {
        assertEquals("Multi-audio", osSourceLanguages("Dune.Part.Two.2024.MULTi.2160p.WEB-DL"))
        assertEquals("Swedish, Nordic subs", osSourceLanguages("Dune Part Two 2024 SWEDiSH NORDiC 1080p"))
        assertEquals(null, osSourceLanguages("Dune Part Two 2024 2160p UHD Remux"))
        // (a word that only holds the letters is not a language)
        assertEquals(null, osSourceLanguages("Sweeney Todd 2007 Multitude 1080p"))
        // (access: subtitles for the hard of hearing, a described track)
        assertEquals("Multi-audio, SDH", osSourceLanguages("Dune.Part.Two.2024.MULTi.SDH.1080p"))
        assertEquals("Audio description", osSourceLanguages("Dune Part Two 2024 Audio.Description 1080p"))
        assertEquals(null, osSourceLanguages("Shadhavar 2019 1080p"))
        assertEquals("4K  ·  Web  ·  Multi-audio", osSourceHeadline("Dune.2024.MULTi.2160p.WEB-DL", listOf("4K", "18 GB")))
    }
}
