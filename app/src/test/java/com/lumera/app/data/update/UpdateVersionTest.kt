package com.lumera.app.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {
    @Test
    fun newerBuildIsOffered() {
        assertTrue(isNewerVersion("v0.2.0-nt.80", "0.2.0-nt.75"))
        assertTrue(isNewerVersion("v0.2.0-nt.100", "0.2.0-nt.99"))
        assertTrue(isNewerVersion("v0.3.0-nt.1", "0.2.0-nt.75"))
    }

    @Test
    fun sameOrOlderIsNot() {
        assertFalse(isNewerVersion("v0.2.0-nt.75", "0.2.0-nt.75"))
        assertFalse(isNewerVersion("v0.2.0-nt.65", "0.2.0-nt.75"))
        assertFalse(isNewerVersion("v0.1.9", "0.2.0-nt.75"))
        assertFalse(isNewerVersion("latest", "0.2.0-nt.75"))
    }

    @Test
    fun theInstallQuestionNeverComesOverWhatIsWatched() {
        val own = "com.neontokyo.os"
        fun held(front: String?, screen: String?, film: Boolean = false, channel: Boolean = false, video: Boolean = false) =
            coversSomething(front, screen, own, film, channel, video)
        assertFalse(held(own, "com.lumera.app.launcher.NeonHomeActivity"))
        // (a film left paused behind Home is not on the screen)
        assertFalse(held(own, "com.lumera.app.launcher.NeonHomeActivity", film = true, video = true))
        assertFalse(held(own, "com.lumera.app.MainActivity"))
        assertTrue(held(own, "com.lumera.app.MainActivity", film = true))
        assertTrue(held(own, "com.lumera.app.MainActivity", channel = true))
        assertTrue(held(own, "com.lumera.app.youtube.YouTubeActivity", video = true))
        assertFalse(held(own, "com.lumera.app.youtube.YouTubeActivity", film = true))
        assertTrue(held(own, "com.lumera.app.launcher.ScreenShareActivity"))
        // (a game, or any other app)
        assertTrue(held("com.retroarch.aarch64", null))
        // (what is in front isn't known: the players say)
        assertFalse(held(null, null))
        assertTrue(held(null, null, film = true))
    }
}
