package com.lumera.app.youtube

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LocalResume's lists are read on every box: no call may reach a collection method that only newer
 * Java (and Android 15) has. Run 615's Library closed the app on a LinkedHashSet's own reversed()
 * (Android 15's SequencedSet), which a JDK 17 run of these tests throws on too.
 */
class LocalResumeTest {
    @Test
    fun historyAndWatchingReadWithoutNewerCollectionMethods() {
        assertTrue(LocalResume.history().isEmpty())
        assertTrue(LocalResume.watching().isEmpty())
    }

    /** "Clear History on this TV" lets go of the videos watched and where each was left (function critic round 21). */
    @Test
    fun clearHistoryLetsGoOfWatchedAndPlaces() {
        val v = YtVideo("abcdefghijk", "A video", "", "Someone", null, null, 600_000L, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
        LocalResume.put(v, 120_000L, 40_000L)
        assertTrue(LocalResume.history().any { it.id == v.id })
        LocalResume.clearHistory()
        assertTrue(LocalResume.history().isEmpty())
        assertTrue(LocalResume.watching().isEmpty())
        assertTrue(LocalResume.get(v.id) == null)
    }

    /** History goes by time really played: a place past 30 s reached by a seek alone is not in it, a short video half watched is (function critic rounds 37 and 38). */
    @Test
    fun historyGoesByTimePlayed() {
        LocalResume.clearHistory()
        val long = YtVideo("bcdefghijkl", "A long video", "", "Someone", null, null, 600_000L, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
        LocalResume.put(long, 300_000L, 5_000L)
        assertTrue(LocalResume.history().none { it.id == long.id })
        val short = YtVideo("cdefghijklm", "A short video", "", "Someone", null, null, 40_000L, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
        LocalResume.put(short, 10_000L, 21_000L)
        assertTrue(LocalResume.history().any { it.id == short.id })
        LocalResume.clearHistory()
    }

    /** A look-in neither adds a card to Continue watching nor moves one to its front (function critic round 39). */
    @Test
    fun aLookInLeavesContinueWatchingsOrder() {
        LocalResume.clearHistory()
        val a = YtVideo("defghijklmn", "First video", "", "Someone", null, null, 600_000L, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
        val b = YtVideo("efghijklmno", "Second video", "", "Someone", null, null, 600_000L, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
        val c = YtVideo("fghijklmnop", "Third video", "", "Someone", null, null, 600_000L, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
        LocalResume.put(a, 120_000L, 40_000L)
        LocalResume.put(b, 120_000L, 40_000L)
        assertTrue(LocalResume.watching().map { it.id } == listOf(b.id, a.id))
        LocalResume.put(a, 125_000L, 3_000L)
        assertTrue(LocalResume.watching().map { it.id } == listOf(b.id, a.id))
        LocalResume.put(c, 300_000L, 4_000L)
        assertTrue(LocalResume.watching().none { it.id == c.id })
        LocalResume.clearHistory()
    }
}
