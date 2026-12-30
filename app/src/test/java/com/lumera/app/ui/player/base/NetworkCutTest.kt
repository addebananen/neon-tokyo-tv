package com.lumera.app.ui.player.base

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkCutTest {
    @Test
    fun `the tries come further and further apart, up to half a minute`() {
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (0..5).map { NetworkCut.waitMs(it) })
    }
}
