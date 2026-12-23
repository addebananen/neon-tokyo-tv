package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameFindTest {
    private val games = listOf(
        "Super Mario World", "Super Mario 64", "The Legend of Zelda: A Link to the Past", "Mario Kart 8 Deluxe",
        "Pokémon Emerald", "Metroid Fusion", "Hades II", "Paper Mario"
    )

    @Test
    fun aNameThatStartsSoComesFirst() {
        assertEquals(listOf("Mario Kart 8 Deluxe", "Paper Mario", "Super Mario 64", "Super Mario World"), GameFind.find(games, "mario") { it })
        assertEquals(listOf("Super Mario 64", "Super Mario World"), GameFind.find(games, "super mar") { it })
    }

    @Test
    fun wordsInitialsAndAccents() {
        assertEquals(listOf("The Legend of Zelda: A Link to the Past"), GameFind.find(games, "zelda link") { it })
        assertEquals(listOf("Super Mario World"), GameFind.find(games, "smw") { it })
        assertEquals(listOf("The Legend of Zelda: A Link to the Past"), GameFind.find(games, "loz") { it })
        assertEquals(listOf("Pokémon Emerald"), GameFind.find(games, "Pokemon") { it })
        assertEquals("pokemon red", GameFind.plain("Pokémon: Red"))
        assertNull(GameFind.rank("Hades II", "zelda"))
    }

    @Test
    fun nothingTypedIsEveryGameByName() {
        assertEquals(games.sortedBy { GameFind.plain(it) }, GameFind.find(games, "  ") { it })
    }
}
