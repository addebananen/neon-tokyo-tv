package com.lumera.app.data.tmdb

import org.junit.Assert.assertEquals
import org.junit.Test

class OsServiceNameTest {

    @Test
    fun servicesByTheirAppsNames() {
        assertEquals("Netflix", osServiceName("Netflix"))
        assertEquals("Netflix", osServiceName("Netflix basic with Ads"))
        assertEquals("Netflix", osServiceName("Netflix Kids"))
        assertEquals("Disney+", osServiceName("Disney Plus"))
        assertEquals("Apple TV+", osServiceName("Apple TV Plus"))
        assertEquals("Prime Video", osServiceName("Amazon Prime Video"))
        assertEquals("SVT Play", osServiceName("SVT Play"))
        assertEquals("Max", osServiceName("Max"))
    }
}
