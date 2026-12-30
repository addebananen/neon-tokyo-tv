package com.lumera.app.os

import com.lumera.app.os.GameThemeMatch.Hit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameThemeMatchTest {
    private var n = 0
    private fun v(title: String, by: String = "Some Channel", s: Int = 150, line: String = "", song: Boolean = false) = Hit("id${n++}", title, by, line, s * 1000L, song)
    private fun picked(game: String, console: String?, vararg h: Hit) = GameThemeMatch.pick(game, console, h.toList())?.hit?.title

    @Test fun theGamesOwnThemeIsPicked() {
        assertEquals(
            "Super Mario World Music - Overworld",
            picked(
                "Super Mario World", "Super Nintendo",
                v("Super Mario World - Overworld Theme (Piano Tutorial)"),
                v("Super Mario World 2: Yoshi's Island - Overworld"),
                v("Super Mario World Music - Overworld"),
                v("Super Mario World Overworld but it's lofi")
            )
        )
        assertEquals("Title Theme - The Legend of Zelda: Ocarina of Time", picked("Legend of Zelda, The - Ocarina of Time (USA)", "Nintendo 64", v("Zelda Main Theme (Orchestra)"), v("Title Theme - The Legend of Zelda: Ocarina of Time")))
        assertEquals("Cyberpunk 2077 — The Rebel Path", picked("Cyberpunk 2077", null, v("Cyberpunk 2077 Official Trailer"), v("Cyberpunk 2077 — The Rebel Path", "P.T. Adamczyk")))
    }

    @Test fun aSequelsOrAnotherGamesIsNot() {
        assertNull(picked("Super Mario Bros.", "NES", v("Super Mario Bros. 3 - Overworld Theme"), v("Super Mario Bros 2 Overworld")))
        assertNull(picked("Mario Kart 64", "Nintendo 64", v("Mario Kart 8 Main Theme"), v("Mario Kart Wii - Main Theme")))
        assertNull(picked("Hades II", null, v("Hades - No Escape (Main Theme)")))
        assertNull(picked("Hades", null, v("Hades II - Main Theme OST")))
        assertNull(picked("The Legend of Zelda", "NES", v("The Legend of Zelda: Breath of the Wild Champions Ballad Vah Medoh - Theme")))
    }

    @Test fun someoneElsesTakeIsNot() {
        for (t in listOf("Elden Ring Main Theme Epic Metal Cover", "Elden Ring - Main Theme (Piano)", "Elden Ring Main Theme Remix", "Elden Ring Main Theme 8 Bit", "Elden Ring main theme slowed + reverb"))
            assertNull(t, picked("ELDEN RING", null, v(t)))
        assertEquals("Elden Ring - Main Theme", picked("ELDEN RING", null, v("Elden Ring - Main Theme")))
    }

    @Test fun aSoundtrackAlbumsSongSaysTheGameBesideIt() {
        assertNotNull(picked("Hollow Knight", null, v("Hollow Knight", "Christopher Larkin", 118, "Song • Christopher Larkin • Hollow Knight (Original Soundtrack)", true)))
        assertNotNull(picked("It Takes Two", null, v("Main Theme", "Gustaf Grefberg", 130, "Song • It Takes Two (Original Game Soundtrack)", true)))
        assertNull(picked("Rocket League", null, v("Main Theme", "Hans Zimmer", 200, "Song • The Rock", true)))
    }

    @Test fun oneCommonWordNeedsTheGameSaid() {
        assertNull(picked("Journey", null, v("Journey - Theme", "Rock Radio")))
        assertNotNull(picked("Journey", null, v("Journey OST - Main Theme", "Austin Wintory")))
    }

    @Test fun namesReadTheSameHoweverTheyAreWritten() {
        assertEquals(GameThemeMatch.keyOf("Final Fantasy VII"), GameThemeMatch.keyOf("FINAL FANTASY 7"))
        assertEquals("pokemon red", GameThemeMatch.keyOf("Pokémon Red (USA, Europe) (SGB Enhanced)"))
        assertEquals("grand theft auto 5", GameThemeMatch.keyOf("Grand Theft Auto V"))
        assertEquals("mega man x", GameThemeMatch.keyOf("Mega Man X"))
        assertEquals("elder scrolls 5 skyrim", GameThemeMatch.keyOf("The Elder Scrolls V: Skyrim Special Edition"))
        assertEquals("last us part 1", GameThemeMatch.keyOf("The Last of Us™ Part I"))
        assertTrue(GameThemeMatch.known("The Witcher 3: Wild Hunt - Complete Edition").isNotEmpty())
        assertTrue(GameThemeMatch.known("Sonic the Hedgehog 2").isNotEmpty())
        assertTrue(GameThemeMatch.known("Final Fantasy X").isNotEmpty())
    }

    @Test fun veryShortAndVeryLongAreNot() {
        assertNull(picked("Hollow Knight", null, v("Hollow Knight Title Theme OST", s = 8)))
        assertNull(picked("Hollow Knight", null, v("Hollow Knight Title Theme OST", s = 3600)))
    }

    @Test
    fun aThemeIsSaidByItsOwnName() {
        fun said(hit: String, game: String) = GameThemeMatch.shown(hit, game)
        assertEquals("Overworld Theme", said("Super Mario World OST - Overworld Theme (HD)", "Super Mario World"))
        assertEquals("Overworld Theme", said("Super Mario World Overworld Theme", "Super Mario World"))
        assertEquals("Title Theme", said("Sonic The Hedgehog 2 OST - Title Theme", "Sonic the Hedgehog 2"))
        assertEquals("Green Hill Zone", said("Green Hill Zone", "Sonic the Hedgehog"))
        assertEquals("Main theme", said("Halo", "Halo"))
        assertEquals("Main Theme", said("Baldur's Gate 3 | Main Theme | Official Soundtrack", "Baldur's Gate 3"))
    }

    /** What YouTube really answered on the CI's first look (30 December), and who must not win. */
    @Test
    fun otherPeoplesRecordsLose() {
        fun song(id: String, t: String, by: String, line: String = "") = Hit(id, t, by, line, 150_000L, true)
        fun video(id: String, t: String, by: String) = Hit(id, t, by, "", 150_000L, false)
        assertEquals("Super Mario World - Overworld Theme", picked("Super Mario World", "SNES",
            song("a", "Overworld (from Super Mario World)", "Lullaby Legends"), song("b", "Super Mario World Overworld", "Kiseki"),
            song("c", "Super Mario World Overworld (From \"Super Mario World\")", "Ludopatas"), video("d", "Super Mario World - Overworld Theme", "SNESMusic")))
        assertEquals("The Rebel Path (Cyberpunk 2077 OST)", picked("Cyberpunk 2077", null,
            song("a", "The Rebel Path (Cyberpunk 2077 Soundtrack)", "Peaches Lamb"), song("b", "The Rebel Path (Cyberpunk 2077 OST)", "P.T. Adamczyk")))
        assertEquals(null, picked("Halo: Combat Evolved", null, song("a", "Halo Theme (From \"Halo: Combat Evolved\")", "Shane Steward")))
        assertEquals(null, picked("The Legend of Zelda: Ocarina of Time", "N64", video("a", "Title Theme - The Legend of Zelda: Ocarina of Time", "SiIvaGunner")))
        assertEquals("Minecraft", picked("Minecraft", null, video("x", "Minecraft gameplay part 1", "Someone"), song("a", "Minecraft", "C418", "C418 \u2022 Minecraft - Volume Alpha")))
    }

    /** The CI's second look (30 December): what stood beside the right ones, with how many had heard them. */
    @Test
    fun theOneEverybodyKnowsWins() {
        fun video(t: String, by: String, line: String) = Hit(t, t, by, line, 150_000L, false)
        assertEquals("The Elder Scrolls V Skyrim Main theme: Dragonborn", picked("The Elder Scrolls V: Skyrim", null,
            video("The Elder Scrolls V: Skyrim - Dragonborn OST 12 Exploring 09", "Tiger Claws", "144K views \u2022 13 years ago"),
            video("The Elder Scrolls V Skyrim Main theme: Dragonborn", "AMRDYS", "124K views \u2022 14 years ago"), video("The Elder Scrolls V: Skyrim Title Music", "Embedded", "34 views \u2022 3 years ago")))
        assertEquals("Coral Crown is a song of its own", null, picked("Hades II", null, video("Hades II - Coral Crown, A Cappella!", "Supergiant Games", "359K views \u2022 8 months ago")))
        assertEquals("Super Mario 64 OST - Title Theme", picked("Super Mario 64", "N64",
            video("Super Mario 64 OST - Super Mario 64 Main Theme", "Toadbeats", "262 views \u2022 4 months ago"), video("Super Mario 64 OST - Title Theme", "Mario's Castle", "213K views \u2022 14 years ago")))
        assertEquals("Mario Kart 64 OST - Title Screen", picked("Mario Kart 64", "N64",
            video("Mario Kart 64 - Main Theme", "Kyle Athayde", "1.7M views \u2022 10 years ago"), video("Mario Kart 64 OST - Title Screen", "Neutri Bros.", "737K views \u2022 8 years ago")))
    }

    /** Games as ROM lists name them, and other consoles' music (function critic 15). */
    @Test
    fun romNamesAndOtherConsoles() {
        fun video(t: String, by: String = "Someone") = Hit(t, t, by, "90K views \u2022 9 years ago", 150_000L, false)
        for ((rom, console, t) in listOf(
            Triple("Pokemon - Red Version", "Game Boy", "Pokemon Red - Title Theme"),
            Triple("Donkey Kong Country 2 - Diddy's Kong Quest", "SNES", "Donkey Kong Country 2 OST - Stickerbush Symphony"),
            Triple("Super Mario World 2 - Yoshi's Island", "SNES", "Yoshi's Island OST - Athletic Theme"),
            Triple("Castlevania III - Dracula's Curse", "NES", "Castlevania III OST - Beginning"),
            Triple("Legend of Zelda, The - Ocarina of Time", "N64", "Ocarina of Time OST - Title Theme"),
            Triple("Final Fantasy III", "SNES", "Final Fantasy VI OST - Terra's Theme")
        )) assertEquals(rom, t, picked(rom, console, video(t)))
        assertEquals(null, picked("Aladdin", "SNES", video("Aladdin (Sega Genesis) OST - Main Theme")))
        assertEquals(null, picked("Tetris", "NES", video("Tetris (Game Boy) OST - Type A")))
        assertEquals(null, picked("GoldenEye 007", "N64", video("GoldenEye 007 (Wii) OST - Main Theme")))
        assertEquals(null, picked("Super Mario Bros.", "NES", video("New Super Mario Bros. OST - Overworld Theme")))
        assertEquals(null, picked("Donkey Kong Country", "SNES", video("Donkey Kong Country Returns OST - DK Island Swing")))
        // (a sister game's own take on it, named beside it)
        assertEquals(null, picked("Mario Kart 64", "N64", video("Title Theme (Mario Kart 64) - Mario Kart World (OST)")))
        for ((g, t) in listOf("Super Mario 64" to "Super Mario 64 OST - Super Mario 64 Main Theme", "Mario Kart 64" to "Title Screen - Mario Kart 64 OST", "Final Fantasy VII" to "Final Fantasy VII OST - Final Fantasy Opening Theme"))
            assertEquals(t, picked(g, null, video(t)))
        assertTrue(!GameThemeMatch.maker("Nintendo Metalheads") && GameThemeMatch.maker("Nintendo Music") && GameThemeMatch.maker("C418"))
        assertTrue(GameThemeMatch.asks("Legend of Zelda, The - Ocarina of Time", "N64").first().contains("title theme"))
    }

    /** Games sold in pairs, a family's first game, and names that only look like an edition (function critic 16). */
    @Test
    fun pairsAndFamilies() {
        fun video(t: String, by: String = "Someone", line: String = "200K views \u2022 9 years ago") = Hit(t, t, by, line, 120_000L, false)
        assertEquals("pokemon gold", GameThemeMatch.keyOf("Pokemon - Gold").replace(" version", ""))
        assertEquals("super smash bros ultimate", GameThemeMatch.keyOf("Super Smash Bros. Ultimate"))
        assertEquals("elder scrolls 5 skyrim", GameThemeMatch.keyOf("The Elder Scrolls V: Skyrim Special Edition"))
        assertTrue(GameThemeMatch.known("Pokemon - Gold Version", "GB Color").contains("new bark town"))
        assertNotNull(picked("Pokemon - Blue Version", "Game Boy", video("Pokemon Red & Blue - Title Screen")))
        assertNotNull(picked("Pokemon - Silver Version", "GB Color", video("Pokemon Gold & Silver - Title Screen")))
        assertNotNull(picked("Pokemon - Sapphire Version", "GBA", video("Pok\u00e9mon Ruby and Sapphire Version - Title Screen")))
        assertNull(picked("Pokemon - Gold Version", "GB Color", video("Pokemon Crystal - Title Screen")))
        for ((game, console, t) in listOf(
            Triple("Donkey Kong", "NES", "Donkey Kong 64 - Main Theme OST"), Triple("Donkey Kong", "NES", "Donkey Kong Country - Theme"), Triple("Final Fantasy", "NES", "Final Fantasy X-2 - Main Theme"),
            Triple("Final Fantasy", "NES", "Final Fantasy Tactics - Main Theme OST"), Triple("The Legend of Zelda", "NES", "The Legend of Zelda: Breath of the Wild - Main Theme"),
            Triple("The Legend of Zelda", "NES", "Main Theme - The Legend of Zelda: Skyward Sword OST"), Triple("Super Smash Bros.", "N64", "Super Smash Bros. Brawl - Main Theme"), Triple("Wii Sports", "Wii", "Wii Sports Resort - Title Theme")
        )) assertNull(t, picked(game, console, video(t)))
        for ((game, console, t) in listOf(
            Triple("The Legend of Zelda", "NES", "The Legend of Zelda (NES) - Overworld Theme"), Triple("The Legend of Zelda", "NES", "The Legend of Zelda Overworld Theme"), Triple("Super Smash Bros.", "N64", "Super Smash Bros. - Opening Theme"),
            Triple("Final Fantasy", "NES", "Final Fantasy I - Main Theme"), Triple("Halo", null, "Halo: Combat Evolved OST - Halo Theme"), Triple("The Witcher 3: Wild Hunt", null, "The Witcher 3: Wild Hunt OST - Main Theme"),
            Triple("Donkey Kong", "NES", "Donkey Kong (NES) Music - Title Theme"), Triple("Elder Scrolls V, The - Skyrim", null, "The Elder Scrolls V: Skyrim OST - Main Theme")
        )) assertNotNull(t, picked(game, console, video(t)))
    }
}
