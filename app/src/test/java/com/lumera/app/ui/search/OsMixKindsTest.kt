package com.lumera.app.ui.search

import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class OsMixKindsTest {

    private fun film(name: String) = MetaItem(id = "f:$name", type = "movie", name = name)
    private fun show(name: String) = MetaItem(id = "s:$name", type = "series", name = name)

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
}
