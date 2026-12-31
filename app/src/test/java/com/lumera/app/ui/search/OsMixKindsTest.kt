package com.lumera.app.ui.search

import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class OsMixKindsTest {

    private fun film(name: String, poster: String? = "p", rating: String? = "7.0") = MetaItem(id = "f:$name", type = "movie", name = name, poster = poster, imdbRating = rating)
    private fun show(name: String, poster: String? = "p", rating: String? = "7.0") = MetaItem(id = "s:$name", type = "series", name = name, poster = poster, imdbRating = rating)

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

    @Test
    fun theTitleOfThatNameStandsOverOneWithoutTheWord() {
        val found = listOf(film("Mutiny"), show("Zenith"), film("Zen Dog"), film("Zen", rating = null))
        assertEquals("Zen", osMixKinds(found, "zen").first().name)
        assertEquals("Zen Dog", osMixKinds(found.dropLast(1), "zen").first().name)
        assertEquals("Zenith", osMixKinds(found.take(2), "zen").first().name)
        // (one that has the word stays, rated or not)
        assertEquals("Enter Zen", osMixKinds(listOf(film("Enter Zen"), film("Zen", rating = null)), "zen").first().name)
        // (the person of that name still stands over it: osPersonFirst is given rated titles alone)
        assertEquals(false, osRated(film("Zen", rating = null)))
        assertEquals(false, osRated(show("Zendaya", rating = "0.0")))
        assertEquals(true, osRated(show("Euphoria", rating = "8.3")))
    }

    @Test
    fun laterTitlesGoInAfterThoseThatStand() {
        val shown = listOf(film("Dune: Part Two"), show("Dune: Prophecy"))
        // another source names one of them again under its own id, and brings one more
        val more = listOf(film("Dune Drifter"), film("Dune: Part Two").copy(id = "tmdb:1", releaseInfo = "2024"), show("Dune: Prophecy"))
        val grown = osGrown(shown.map { it.copy(releaseInfo = "2024") }, more)
        assertEquals(listOf("Dune: Part Two", "Dune: Prophecy", "Dune Drifter"), grown.map { it.name })
        assertEquals(more, osGrown(emptyList(), more))
    }
}
