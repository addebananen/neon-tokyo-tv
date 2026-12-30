package com.lumera.app.ui.home

import com.lumera.app.domain.CategoryRow
import com.lumera.app.domain.HomeRowItem
import com.lumera.app.domain.HubGroupRow
import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class KeepToFocusTest {
    private fun row(id: String): HomeRowItem = CategoryRow(id = id, title = id, order = 0, items = emptyList())
    private fun hub(id: String): HomeRowItem = HubGroupRow(id = id, title = id, order = 0, items = emptyList())
    private fun ids(rows: List<HomeRowItem>) = rows.joinToString(" ") { it.id }

    @Test
    fun `a late row above the focus goes in under it`() {
        val shown = listOf(row("a"), row("c"), row("e"))
        val next = listOf(row("a"), row("b"), row("c"), row("d"), row("e"))
        assertEquals("a c b d e", ids(keepToFocus(shown, next, "1_tt1_4")))
    }

    @Test
    fun `with the focus above every row, or nowhere, they come in their order`() {
        val shown = listOf(row("b"))
        val next = listOf(row("a"), row("b"))
        assertEquals("a b", ids(keepToFocus(shown, next, null)))
        assertEquals("a b", ids(keepToFocus(shown, next, "-1_tt1_0")))
        assertEquals("a b", ids(keepToFocus(shown, next, "hero_tt1")))
        // (a key of a page that had more rows)
        assertEquals("a b", ids(keepToFocus(shown, next, "7_tt1_0")))
    }

    @Test
    fun `a folder row keeps its place too`() {
        val shown = listOf(row("a"), hub("genres"), row("c"))
        val next = listOf(row("a"), row("b"), hub("genres"), row("c"))
        assertEquals("a genres b c", ids(keepToFocus(shown, next, "hub_genres_2")))
    }

    private fun titles(vararg ids: String) = ids.map { MetaItem(id = it, type = "movie", name = it, poster = null) }

    @Test
    fun `rows over the focus take their new titles, the one in focus only if its card stays put`() {
        val shown = listOf(CategoryRow("up", "up", 0, titles("a")), CategoryRow("on", "on", 1, titles("x", "y")))
        val moved = listOf(CategoryRow("up", "up", 0, titles("b")), CategoryRow("on", "on", 1, titles("y", "x")))
        val kept = keepToFocus(shown, moved, "1_y_1").map { (it as CategoryRow).items.map { t -> t.id } }
        assertEquals(listOf(listOf("b"), listOf("x", "y")), kept)
        val same = listOf(shown[0], CategoryRow("on", "on", 1, titles("z", "y", "x")))
        assertEquals(listOf("z", "y", "x"), (keepToFocus(shown, same, "1_y_1")[1] as CategoryRow).items.map { it.id })
    }
}
