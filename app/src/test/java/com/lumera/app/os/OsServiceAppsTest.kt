package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsServiceAppsTest {
    @Test
    fun namesAreMatchedAsTheLauncherWritesThem() {
        assertEquals("disneyplus", OsServiceApps.norm("Disney+"))
        assertEquals("svtplay", OsServiceApps.norm("SVT Play"))
        assertTrue("max" in OsServiceApps.keysOf("HBO Max"))
        assertTrue("primevideo" in OsServiceApps.keysOf("Prime Video"))
        assertTrue("appletv" in OsServiceApps.keysOf("Apple TV+"))
        assertEquals(setOf("netflix"), OsServiceApps.keysOf("Netflix"))
    }
}
