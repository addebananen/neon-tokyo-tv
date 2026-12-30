package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsCreditsScenesTest {

    @Test
    fun readsTheScenesFromTmdbKeywords() {
        assertEquals("A scene after the credits", OsCreditsScenes.of(listOf(179431), emptyList()).line)
        assertEquals("A scene during the credits", OsCreditsScenes.of(emptyList(), listOf("duringcreditsstinger")).line)
        assertEquals(
            "Scenes during and after the credits",
            OsCreditsScenes.of(listOf(9715, 179430), listOf("superhero", "after credits stinger")).line
        )
    }

    @Test
    fun saysNothingForAFilmWithout() {
        assertNull(OsCreditsScenes.of(listOf(9715), listOf("superhero", "based on comic")).line)
        assertNull(OsCreditsScenes(during = false, after = false).line)
    }
}
