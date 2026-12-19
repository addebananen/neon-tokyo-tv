package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SteamArtTest {

    @Test
    fun theGameItselfIsPickedNotASequelOrASoundtrack() {
        val hits = listOf("Hades II Soundtrack" to 3, "Hades" to 1145360, "Hades II" to 1145350)
        assertEquals(1145350, SteamArt.pick("Hades II", hits))
        assertEquals(1145360, SteamArt.pick("Hades", listOf("Hades II" to 1145350, "Hades" to 1145360)))
        // never the next number of a series
        assertNull(SteamArt.pick("Forza Horizon", listOf("Forza Horizon 5" to 1551360)))
        // a longer store name that is the same game
        assertEquals(1091500, SteamArt.pick("Cyberpunk 2077", listOf("Cyberpunk 2077: Ultimate Edition" to 1091500)))
        assertEquals(1086940, SteamArt.pick("Baldurs Gate 3", listOf("Baldur's Gate 3" to 1086940)))
        assertNull(SteamArt.pick("Desktop", emptyList()))
    }

    @Test
    fun storeAssetsBecomeAddresses() {
        val urls = SteamArt.assetUrls(
            mapOf(
                "asset_url_format" to "steam/apps/1551360/\${FILENAME}?t=1",
                "library_capsule" to "library_600x900.jpg",
                "library_capsule_2x" to "library_600x900_2x.jpg",
                "library_hero" to "abc/library_hero.jpg"
            )
        )!!
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1551360/library_600x900_2x.jpg?t=1", urls["cover"])
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1551360/abc/library_hero.jpg?t=1", urls["hero"])
        assertNull(urls["logo"])
        assertNull(SteamArt.assetUrls(mapOf("header" to "header.jpg")))
    }

    @Test
    fun namesAreComparedAsSteamWritesThem() {
        assertEquals("ittakestwo", SteamArt.norm("It Takes Two™"))
        assertEquals("rockandroll", SteamArt.norm("Rock & Roll"))
    }
}
