package com.lumera.app.ui.search

import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class OsSearchAirsTest {
    @Test
    fun noChannelsSayNothing() {
        val items = listOf(MetaItem(id = "tt1", type = "movie", name = "Dune: Part Two"))
        assertEquals(emptyMap<String, String>(), OsSearchAirs.of(items, emptyList(), emptyMap(), 0L))
    }
}
