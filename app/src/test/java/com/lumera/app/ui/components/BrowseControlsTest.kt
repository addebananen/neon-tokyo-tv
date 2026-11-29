package com.lumera.app.ui.components

import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseControlsTest {

    private val films = listOf(
        MetaItem(id = "a", name = "The Zebra", releaseInfo = "1994", imdbRating = "8.1", runtime = "2h 10m", genres = listOf("Drama")),
        MetaItem(id = "b", name = "Apple", releaseInfo = "2021–2023", imdbRating = "6.4", runtime = "95 min", genres = listOf("Comedy")),
        MetaItem(id = "c", name = "Moon", releaseInfo = null, imdbRating = null, runtime = null),
        MetaItem(id = "d", name = "Kite", releaseInfo = "2015-03-01", imdbRating = "7,2", runtime = "88", genres = listOf("comedy"))
    )

    @Test
    fun popularKeepsCatalogOrder() {
        assertEquals(films, films.sortedFor(BrowseSort.POPULAR))
    }

    @Test
    fun sortsWithUnknownsLast() {
        assertEquals(listOf("b", "d", "a", "c"), films.sortedFor(BrowseSort.NEWEST).map { it.id })
        assertEquals(listOf("a", "d", "b", "c"), films.sortedFor(BrowseSort.RATING).map { it.id })
        assertEquals(listOf("d", "b", "a", "c"), films.sortedFor(BrowseSort.SHORTEST).map { it.id })
        // "The Zebra" files under Z
        assertEquals(listOf("b", "d", "c", "a"), films.sortedFor(BrowseSort.AZ).map { it.id })
    }

    @Test
    fun filtersNarrow() {
        assertEquals(listOf("a"), films.filteredFor(decade = BrowseDecade.D1990).map { it.id })
        assertEquals(listOf("a", "d"), films.filteredFor(minRating = 7f).map { it.id })
        assertEquals(listOf("b", "d"), films.filteredFor(genre = "Comedy").map { it.id })
        assertEquals(listOf("a", "c", "d"), films.filteredFor(hideIds = setOf("b")).map { it.id })
    }

    @Test
    fun cyclesWrapAround() {
        assertEquals(BrowseSort.POPULAR, BrowseSort.SHORTEST.next())
        assertEquals(BrowseDecade.ANY, BrowseDecade.OLDER.next())
    }
}
