package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroCoversTest {

    /** A slice of libretro's list of the Super Nintendo's games, as it names them. */
    private val snes = listOf(
        "Donkey Kong Country (Europe) (En,Fr,De)",
        "Donkey Kong Country (USA)",
        "Donkey Kong Country (USA) (Rev 1)",
        "Donkey Kong Country 2 - Diddy's Kong Quest (Europe) (En,Fr) (Rev 1)",
        "Donkey Kong Country 2 - Diddy's Kong Quest (USA) (En,Fr)",
        "Donkey Kong Country 2 - Diddy's Kong Quest (USA) (En,Fr) (Rev 1)",
        "Legend of Zelda, The - A Link to the Past (Europe)",
        "Legend of Zelda, The - A Link to the Past (USA)",
        "Legend of Zelda, The - A Link to the Past (USA, Europe) (Switch Online)",
        "Super Mario Kart (Europe)",
        "Super Mario Kart (Japan)",
        "Super Mario Kart (USA)",
        "Super Mario World (Europe)",
        "Super Mario World (Europe) (Rev 1)",
        "Super Mario World (Japan) (En) (Arcade)",
        "Super Mario World (USA)",
        "Super Mario World (USA, Europe) (Virtual Console, Classic Mini, Switch Online)",
        "Super Mario World (USA) (Beta)",
        "Super Mario World 2 - Yoshi's Island (Europe) (En,Fr,De)",
        "Super Mario World 2 - Yoshi's Island (USA)"
    )

    @Test
    fun aGameIsFoundUnderWhatItsOwnerCalledIt() {
        assertEquals("Super Mario World (USA)", RetroCovers.match("Super Mario World", snes).first())
        // old dumps' marks: the region is read, the rest is let be
        assertEquals("Super Mario World (USA)", RetroCovers.match("Super Mario World (U) [!]", snes).first())
        assertEquals("Super Mario World (Europe)", RetroCovers.match("Super Mario World (E)", snes).first())
        assertEquals("Super Mario Kart (Japan)", RetroCovers.match("Super Mario Kart (J)", snes).first())
        assertEquals("Super Mario Kart (USA)", RetroCovers.match("super_mario_kart", snes).first())
        // the catalogue's article at the back, the owner's at the front or left out
        assertEquals("Legend of Zelda, The - A Link to the Past (USA)", RetroCovers.match("The Legend of Zelda - A Link to the Past", snes).first())
        assertEquals("Legend of Zelda, The - A Link to the Past (USA)", RetroCovers.match("Zelda - A Link to the Past", snes).first())
        // a name without its subtitle
        assertEquals("Donkey Kong Country 2 - Diddy's Kong Quest (USA) (En,Fr)", RetroCovers.match("Donkey Kong Country 2", snes).first())
        assertEquals("Super Mario World 2 - Yoshi's Island (USA)", RetroCovers.match("Super Mario World 2 - Yoshis Island", snes).first())
    }

    @Test
    fun neverAnotherGameOfTheSeriesNorAGuessAmongSeveral() {
        assertEquals("Donkey Kong Country (USA)", RetroCovers.match("Donkey Kong Country", snes).first())
        assertTrue(RetroCovers.match("Super Mario World", snes, most = 9).none { "Yoshi" in it })
        assertEquals("Super Mario World (USA) (Beta)", RetroCovers.match("Super Mario World", snes, most = 9).last())
        assertTrue(RetroCovers.match("Mario", snes).isEmpty())
        assertTrue(RetroCovers.match("Super Mario", snes).isEmpty())
        assertTrue(RetroCovers.match("My Own Homebrew Game", snes).isEmpty())
        assertTrue(RetroCovers.match("(Unknown)", snes).isEmpty())
    }

    @Test
    fun theGameAsSoldComesBeforeACopy() {
        val gba = listOf(
            "Pokemon - Fire Red (USA) (Pirate)",
            "Pokemon - FireRed Version (USA, Europe)",
            "Pokemon - FireRed Version (USA, Europe) (Rev 1)",
            "Pokemon - Emerald Version (USA, Europe)",
            "Pokemon - LeafGreen Version (USA, Europe)"
        )
        assertEquals("Pokemon - FireRed Version (USA, Europe)", RetroCovers.match("Pokémon Fire Red", gba).first())
        assertEquals("Pokemon - Emerald Version (USA, Europe)", RetroCovers.match("Pokemon Emerald", gba).first())
        // several games begin "Pokemon": none is guessed
        assertTrue(RetroCovers.match("Pokemon", gba).isEmpty())
    }

    @Test
    fun namesAreComparedWithoutTheirMarks() {
        assertEquals("Super Mario World", RetroCovers.base("Super Mario World (USA) [!]"))
        assertEquals(RetroCovers.key("Legend of Zelda, The - A Link to the Past (USA)"), RetroCovers.key("the legend of zelda: a link to the past"))
        assertEquals("rockandrollracing", RetroCovers.key("Rock & Roll Racing (Europe)"))
        assertEquals("", RetroCovers.key("[BIOS]"))
    }

    @Test
    fun libretrosListIsReadForItsGamesNames() {
        val dat = """
            clrmamepro (
            	name "Nintendo - Game Boy Advance"
            	description "Nintendo - Game Boy Advance"
            )

            game (
            	name "007 - NightFire (USA, Europe) (En,Fr,De)"
            	region "USA / Europe"
            	rom ( name "007 - NightFire (USA, Europe) (En,Fr,De).gba" size 8388608 crc 56C83C16 )
            )
            game (
            	name "Advance Wars (USA)"
            	rom ( name "Advance Wars (USA).gba" size 4194304 crc 26FD0FC9 )
            )
        """.trimIndent()
        assertEquals(listOf("007 - NightFire (USA, Europe) (En,Fr,De)", "Advance Wars (USA)"), RetroCovers.listNames(dat))
    }

    @Test
    fun libretrosListIsReadForEachDumpsCrc() {
        val dat = """
            clrmamepro (
            	name "Nintendo - Nintendo Entertainment System"
            )

            game (
            	name "Super Mario Bros. (World)"
            	region "World"
            	rom ( name "Super Mario Bros. (World).nes" size 40976 crc 393A432F md5 F94BB9BB55F325D9AF8A0FFF80B9376D )
            )
            game (
            	name "Super Mario Bros. (World)"
            	rom ( name "Super Mario Bros. (World).unh" size 40960 crc d445f698 )
            )
            game (
            	name "Tetris (USA)"
            	rom ( name "Tetris (USA).nes" size 49168 crc 1394F57E )
            )
        """.trimIndent()
        val crcs = RetroCovers.listCrcs(dat)
        assertEquals("Super Mario Bros. (World)", crcs["393A432F"])
        assertEquals("Super Mario Bros. (World)", crcs["D445F698"])
        assertEquals("Tetris (USA)", crcs["1394F57E"])
        assertEquals(3, crcs.size)
    }
}
