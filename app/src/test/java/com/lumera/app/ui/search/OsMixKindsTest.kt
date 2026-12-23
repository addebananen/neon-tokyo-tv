package com.lumera.app.ui.search

import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class OsMixKindsTest {

    private fun film(name: String, poster: String? = "p") = MetaItem(id = "f:$name", type = "movie", name = name, poster = poster)
    private fun show(name: String, poster: String? = "p") = MetaItem(id = "s:$name", type = "series", name = name, poster = poster)

    @Test
    fun twoFilmsForEachSeries() {
        val found = listOf(film("Dune: Part Two"), film("Dune Drifter"), film("Dune Warriors"), film("Jodorowsky's Dune"), show("Dune: Prophecy"), show("Frank Herbert's Dune"))
        assertEquals(
            listOf("Dune: Part Two", "Dune Drifter", "Dune: Prophecy", "Dune Warriors", "Jodorowsky's Dune", "Frank Herbert's Dune"),
            osMixKinds(found, "dune").map { it.name }
        )
    }

    @Test
    fun aTitleOfThatNameStandsFirstWhateverItsKind() {
        val found = listOf(film("El Camino: A Breaking Bad Movie"), show("Breaking Bad"))
        assertEquals(listOf("Breaking Bad", "El Camino: A Breaking Bad Movie"), osMixKinds(found, "breaking bad").map { it.name })
    }

    @Test
    fun nothingIsLost() {
        val found = listOf(show("A"), show("B"), show("C"), film("D"), MetaItem(id = "x", type = "channel", name = "E"))
        assertEquals(listOf("D", "A", "B", "C", "E"), osMixKinds(found, "zzz").map { it.name })
    }

    @Test
    fun onlyOneOfThatNameGoesFirst() {
        val found = listOf(film("Dune"), film("Dune: Part Two"), film("Dune", poster = null), film("Dune"), show("Dune: Prophecy"))
        assertEquals(listOf("f:Dune", "f:Dune: Part Two", "f:Dune", "s:Dune: Prophecy", "f:Dune"), osMixKinds(found, "dune").map { it.id })
    }

    @Test
    fun aPosterlessTitleOfThatNameIsNotCrowned() {
        val found = listOf(film("Challengers"), show("Zendaya", poster = null))
        assertEquals(listOf("Challengers", "Zendaya"), osMixKinds(found, "zendaya").map { it.name })
    }
}
