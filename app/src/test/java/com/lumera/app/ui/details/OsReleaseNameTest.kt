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
}
