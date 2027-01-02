package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitcherRulesTest {

    @Test
    fun anAppThatComesToTheFrontGoesFirstOnce() {
        val before = listOf(RecentApp("a", 1), RecentApp("b", 2), RecentApp("c", 3))
        assertEquals(listOf("b", "a", "c"), SwitcherRules.touch(before, "b", 9).map { it.packageName })
        assertEquals(9L, SwitcherRules.touch(before, "b", 9).first().at)
    }

    @Test
    fun theOldestDropOffPastTheMost() {
        val many = (1..SwitcherRules.MAX).map { RecentApp("p$it", it.toLong()) }
        val after = SwitcherRules.touch(many, "new", 99)
        assertEquals(SwitcherRules.MAX, after.size)
        assertEquals("new", after.first().packageName)
        assertTrue(after.none { it.packageName == "p${SwitcherRules.MAX}" })
    }

    @Test
    fun theListSurvivesBeingSaved() {
        val list = listOf(RecentApp("com.netflix.ninja", 5), RecentApp("com.neontokyo.tv", 3))
        assertEquals(list, SwitcherRules.decode(SwitcherRules.encode(list)))
        assertEquals(emptyList<RecentApp>(), SwitcherRules.decode(null))
        assertEquals(listOf(RecentApp("a", 0)), SwitcherRules.decode("a\n\na nonsense"))
    }

    @Test
    fun theNewestIsOnTheRightWhereTheFocusStarts() {
        val list = listOf(RecentApp("newest", 3), RecentApp("older", 2), RecentApp("oldest", 1))
        assertEquals(listOf("oldest", "older", "newest"), SwitcherRules.onScreen(list).map { it.packageName })
    }

    @Test
    fun closingTheCardInFrontHandsTheFocusToItsLeftNeighbour() {
        assertEquals(1, SwitcherRules.afterClose(2, 3))
        // The oldest has nothing on its left: the next one along comes
        assertEquals(0, SwitcherRules.afterClose(0, 3))
        assertEquals(0, SwitcherRules.afterClose(0, 1))
    }

    @Test
    fun theCardInFrontIsWholeAndTheOthersStepBack() {
        val front = SwitcherRules.pose(0f)
        assertEquals(0f, front.x, 0.0001f)
        assertEquals(1f, front.scale, 0.0001f)
        assertEquals(0f, front.shade, 0.0001f)
        // The next one peeks in from the right, past a gap
        assertEquals(1f + SwitcherRules.GAP, SwitcherRules.pose(1f).x, 0.0001f)
        // The older ones lie stacked a little to the left, smaller, darker and behind
        val back1 = SwitcherRules.pose(-1f)
        val back2 = SwitcherRules.pose(-2f)
        assertEquals(-SwitcherRules.STACK, back1.x, 0.0001f)
        assertTrue(back2.x < back1.x && back2.x > back1.x - SwitcherRules.STACK)
        assertTrue(back2.scale < back1.scale && back1.scale < 1f)
        assertTrue(back2.z < back1.z && back1.z < front.z)
        assertTrue(back1.shade > 0f)
        // Far back they have faded away
        assertEquals(0f, SwitcherRules.pose(-SwitcherRules.DEEP).alpha, 0.0001f)
    }

    @Test
    fun theOsStackGoesDarkBehindTheFirstCardOnly() {
        assertEquals(0f, SwitcherRules.osShade(0f), 0.0001f)
        // Beside the front: still readable
        assertTrue(SwitcherRules.osShade(-1f) < 0.4f)
        assertTrue(SwitcherRules.osShade(1f) < 0.4f)
        // Further back: into the night, so its strip's words don't jumble with the next card's
        assertTrue(SwitcherRules.osShade(-2f) > 0.5f)
        // Without a jump on the way
        var d = -3f
        var last = SwitcherRules.osShade(d)
        while (d < 2f) {
            d += 0.01f
            val now = SwitcherRules.osShade(d)
            assertTrue("shade jumps at $d", kotlin.math.abs(now - last) < 0.01f)
            last = now
        }
    }

    @Test
    fun aCardGlidesWithoutJumpsBetweenPlaces() {
        var d = -3f
        var last = SwitcherRules.pose(d)
        while (d < 2f) {
            d += 0.01f
            val now = SwitcherRules.pose(d)
            assertTrue("x jumps at $d", kotlin.math.abs(now.x - last.x) < 0.03f)
            assertTrue("scale jumps at $d", kotlin.math.abs(now.scale - last.scale) < 0.01f)
            last = now
        }
    }

    @Test
    fun theOsShowsOnlyAppsThatRunNewestFirst() {
        val recents = """
          * Recent #0: Task{a1 #31 type=standard A=10101:com.google.android.youtube.tv U=0}
            realActivity=com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity
          * Recent #1: Task{b2 #30 type=home A=10090:com.neontokyo.os U=0}
            realActivity=com.neontokyo.os/com.lumera.app.launcher.NeonHomeActivity
          * Recent #2: Task{c3 #22 type=standard A=10120:com.spotify.tv.android U=0}
            realActivity={com.spotify.tv.android/com.spotify.tv.android.SpotifyTVActivity}
          * Recent #3: Task{d4 #12 type=standard A=10130:com.stremio.one U=0}
            realActivity=com.stremio.one/com.stremio.one.MainActivity
        """.trimIndent()
        val ps = "NAME\ncom.google.android.youtube.tv\ncom.spotify.tv.android:service\ncom.neontokyo.os\nsystem_server\n"
        // Stremio's task is still listed but its app no longer runs: left out
        assertEquals(
            listOf("com.google.android.youtube.tv", "com.neontokyo.os", "com.spotify.tv.android"),
            SwitcherRules.systemRunning(recents, ps)
        )
    }

    @Test
    fun theOsOwnYouTubeIsACardOfItsOwn() {
        val recents = """
          * Recent #0: Task{a1 #41 type=standard A=10090:com.neontokyo.tv.youtube U=0}
            realActivity=com.neontokyo.os/com.lumera.app.youtube.YouTubeActivity
          * Recent #1: Task{b2 #30 type=home A=10090:com.neontokyo.os U=0}
            realActivity=com.neontokyo.os/com.lumera.app.launcher.NeonHomeActivity
          * Recent #2: Task{c3 #22 type=standard A=10120:com.spotify.tv.android U=0}
            realActivity={com.spotify.tv.android/com.spotify.tv.android.SpotifyTVActivity}
        """.trimIndent()
        val ps = "NAME\ncom.spotify.tv.android\ncom.neontokyo.os\n"
        assertEquals(
            listOf(SwitcherRules.NEON_YOUTUBE, "com.neontokyo.os", "com.spotify.tv.android"),
            SwitcherRules.systemRunning(recents, ps, "com.neontokyo.os")
        )
        // Without the OS, all of Neon Tokyo is one card, as before
        assertEquals(listOf("com.neontokyo.os", "com.spotify.tv.android"), SwitcherRules.systemRunning(recents, ps))
    }

    @Test
    fun anAppInsideNeonTokyoIsACardOfItsOwn() {
        val recents = """
          * Recent #0: Task{a1 #51 type=standard A=10090:com.neontokyo.os.dojo U=0}
            realActivity={com.neontokyo.os/com.lumera.app.dojo.DojoActivity}
          * Recent #1: Task{b2 #30 type=home A=10090:com.neontokyo.os U=0}
            realActivity=com.neontokyo.os/com.lumera.app.launcher.NeonHomeActivity
          * Recent #2: Task{c3 #41 type=standard A=10090:com.neontokyo.tv.youtube U=0}
            realActivity=com.neontokyo.os/com.lumera.app.youtube.YouTubeActivity
        """.trimIndent()
        val ps = "NAME\ncom.neontokyo.os\n"
        val extras = mapOf("com.lumera.app.dojo.DojoActivity" to "neon.dojo")
        assertEquals(
            listOf("neon.dojo", "com.neontokyo.os", SwitcherRules.NEON_YOUTUBE),
            SwitcherRules.systemRunning(recents, ps, "com.neontokyo.os", extras)
        )
        // (written short by the system, inside the package's own name: the same card)
        val short = recents.replace("com.neontokyo.os/com.lumera.app.dojo.DojoActivity", "com.neontokyo.os/.dojo.DojoActivity")
        assertEquals(
            listOf("neon.dojo", "com.neontokyo.os", SwitcherRules.NEON_YOUTUBE),
            SwitcherRules.systemRunning(short, ps, "com.neontokyo.os", mapOf("com.neontokyo.os.dojo.DojoActivity" to "neon.dojo"))
        )
        // Without the OS, it is Neon Tokyo's own window, as before
        assertEquals(listOf("com.neontokyo.os"), SwitcherRules.systemRunning(recents, ps, null, extras))
    }

    @Test
    fun neonTokyoKeepsItsPlaceAmongTheSystemsApps() {
        val before = listOf(RecentApp("yt", 3), RecentApp("own", 2), RecentApp("spotify", 1))
        assertEquals(listOf("yt", "own", "spotify"), SwitcherRules.withOwn(listOf("yt", "spotify"), before, "own"))
        assertEquals(listOf("yt", "spotify"), SwitcherRules.withOwn(listOf("yt", "spotify"), listOf(RecentApp("yt", 1)), "own"))
        assertEquals(listOf("own", "yt"), SwitcherRules.withOwn(listOf("yt"), listOf(RecentApp("own", 2), RecentApp("old", 1)), "own"))
    }

    @Test
    fun whatPlaysBelongsToItsOwnCard() {
        val own = "com.neontokyo.os"
        // the OS's own YouTube plays inside Neon Tokyo, under its own card
        assertEquals(true, SwitcherRules.plays(SwitcherRules.NEON_YOUTUBE, own, "neon-youtube", own))
        assertEquals(false, SwitcherRules.plays(own, own, "neon-youtube", own))
        // a film in Neon Tokyo's own player is Neon Tokyo's
        assertEquals(true, SwitcherRules.plays(own, own, "neon-film", own))
        assertEquals(false, SwitcherRules.plays(SwitcherRules.NEON_YOUTUBE, own, "neon-film", own))
        assertEquals(true, SwitcherRules.plays("com.spotify.tv.android", "com.spotify.tv.android", null, own))
        assertEquals(false, SwitcherRules.plays("com.spotify.tv.android", own, null, own))
        assertEquals("Paused \u00b7 Dune", SwitcherRules.nowLine(false, "Dune"))
        assertEquals("Dune", SwitcherRules.nowLine(true, "Dune", os = true))
    }

    @Test
    fun `a long title is cut at a word's end`() {
        val t = "Tokyo after midnight: a walk through Shinjuku in the rain"
        assertEquals("Tokyo after midnight: a walk", SwitcherRules.cutAt(t, 32))
        // (at a word's end already, or no space near enough: by the letter)
        assertEquals("Tokyo after", SwitcherRules.cutAt(t, 11))
        assertEquals("Tokyo after midnight", SwitcherRules.cutAt(t, 22))
        assertEquals("Supercalifragilistic", SwitcherRules.cutAt("Supercalifragilisticexpialidocious", 20))
    }

    @Test
    fun `a film's card says how long it has left`() {
        assertEquals("28 min left", SwitcherRules.left(47L * 60_000L, 19L * 60_000L))
        assertEquals("1 h 12 min left", SwitcherRules.left(2L * 3_600_000L, 48L * 60_000L))
        assertEquals("2 h left", SwitcherRules.left(2L * 3_600_000L, 0L))
        // (a part of a minute counts as one)
        assertEquals("1 min left", SwitcherRules.left(20L * 60_000L, 20L * 60_000L - 5_000L))
        // a song, an unknown place or length, the end: nothing
        assertNull(SwitcherRules.left(214_000L, 60_000L))
        assertNull(SwitcherRules.left(47L * 60_000L, -1L))
        assertNull(SwitcherRules.left(0L, 0L))
        assertNull(SwitcherRules.left(47L * 60_000L, 47L * 60_000L))
    }

    @Test
    fun `a station says when its app was last open, in a few letters`() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        // (Saturday 2 January 2027, 12:00)
        val now = 1_798_891_200_000L
        fun ago(minutes: Long) = LineRules.since(now - minutes * 60_000L, now, utc)
        assertEquals("Now", ago(1))
        assertEquals("24 min", ago(24))
        assertEquals("3 h", ago(200))
        assertEquals("Today", ago(8 * 60))
        assertEquals("Yesterday", ago(20 * 60))
        assertEquals("Wednesday", ago(3 * 24 * 60))
        assertEquals("Last week", ago(9 * 24 * 60))
        assertEquals("Earlier", LineRules.since(null, now, utc))
    }

    @Test
    fun `the track is longer where more time went by, and no two stations stand on each other`() {
        val now = 100L * 24 * 3_600_000L
        val p = LineRules.places(listOf(now - 3 * 24 * 3_600_000L, now - 30 * 60_000L, now - 20 * 60_000L, now), now)
        assertEquals(0f, p.first(), 0.001f)
        assertEquals(1f, p.last(), 0.001f)
        assertTrue(p[1] - p[0] > 3 * (p[2] - p[1]))
        assertTrue(p.zipWithNext { a, b -> b - a }.all { it > 0.11f })
        assertEquals(listOf(0f), LineRules.places(listOf(now), now))
    }
}
