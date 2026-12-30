package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class TodayExtraTest {
    private fun card(key: String, byChoice: Boolean) = TodayExtra.Card(key, key, byChoice = byChoice) { }

    @Test
    fun `a card a person adds stays out of the row until they have`() {
        val cards = listOf(card("mode", false), card("dojo", true))
        assertEquals(listOf("mode"), TodayExtra.shown(cards, emptySet()).map { it.key })
        assertEquals(listOf("mode", "dojo"), TodayExtra.shown(cards, setOf("dojo", "gone")).map { it.key })
    }
}
