package com.lumera.app.launcher

import androidx.compose.ui.graphics.Color
import com.lumera.app.os.PcLibrary
import com.lumera.app.os.RetroLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AllGamesTest {
    private fun pc(title: String, id: String) =
        AnyGame("pc:U/$id", title, Shelf.Pc, "Gaming PC", Color.Blue, pc = PcLibrary.Game("p", "U", "Gaming PC", id, title, null))

    private fun classic(label: String, path: String) =
        AnyGame("classic:$path", label, Shelf.Classic, "Super Nintendo", Color.Magenta, classic = RetroLibrary.Game(label, path, null, "Nintendo - Super Nintendo Entertainment System", "r"))

    @Test
    fun theGamesPlayedLastComeFirstWhereverTheyPlay() {
        val games = listOf(pc("Elden Ring", "1"), pc("Hades II", "2"), pc("Desktop", "3"), classic("Super Mario World (USA)", "/a"), classic("F-Zero (USA)", "/b"), classic("Never Played (USA)", "/c"))
        val at = mapOf("pc:U/2" to 5_000_000L, "pc:U/3" to 9_000_000L, "classic:/a" to 7_000_000L)
        val lately = playedLately(games, classicRecent = listOf("/a", "/b"), at = { at[it.key] ?: 0L })
        // newest first; the PC's desktop is a way in, not a game; a classic game without a time of
        // its own follows in RetroArch's order; one never played is left out
        assertEquals(listOf("Super Mario World (USA)", "Hades II", "F-Zero (USA)"), lately.map { it.title })
        assertTrue(lately.all { it.group == LATELY && it.key.startsWith("lately:") })
    }

    @Test
    fun oneGamePlayedIsNoGroup() {
        val games = listOf(pc("Elden Ring", "1"), pc("Hades II", "2"))
        assertEquals(emptyList<AnyGame>(), playedLately(games, emptyList(), at = { if (it.key == "pc:U/1") 5L else 0L }))
    }

    @Test
    fun whenAGameWasPlayedIsSaidInDays() {
        val day = 86_400_000L
        val now = 100 * day
        assertNull(playedWords(0L, now))
        assertEquals("Played today", playedWords(now - 3_600_000L, now))
        assertEquals("Played yesterday", playedWords(now - day - 1, now))
        assertEquals("Played 3 days ago", playedWords(now - 3 * day, now))
        assertEquals("Played a week ago", playedWords(now - 8 * day, now))
        assertEquals("Played 3 weeks ago", playedWords(now - 22 * day, now))
        assertEquals("Played a while ago", playedWords(now - 90 * day, now))
    }
}
