package com.lumera.app.handoff

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioWatchSyncTest {
    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L

    private fun news(at: Long, seen: Set<String>?, since: Long = now) = StremioWatchSync.isNews("tt1", at, since, seen)

    @Test
    fun aFilmStoppedJustBeforeTheLastSyncStillComesIn() {
        // The phone saved 23:59:58 and sent it at 00:00:03, between two syncs
        assertTrue(news(now - 2_000, seen = emptySet()))
        assertTrue(news(now - 30 * hour, seen = setOf(StremioWatchSync.seenMark("tt1", now - 80 * hour))))
    }

    @Test
    fun whatTheLastSyncSawIsNoNews() {
        val at = now - 2_000
        assertFalse(news(at, seen = setOf(StremioWatchSync.seenMark("tt1", at))))
        // (a phone whose clock runs ahead)
        assertFalse(news(now + hour, seen = setOf(StremioWatchSync.seenMark("tt1", now + hour))))
    }

    @Test
    fun olderThanAWeekBeforeTheLastSyncStaysOut() {
        assertFalse(news(now - 8 * 24 * hour, seen = emptySet()))
    }

    @Test
    fun beforeAnythingWasSeenTheTimeAloneDecides() {
        assertTrue(news(now + 1, seen = null))
        assertFalse(news(now - 1, seen = null))
        assertTrue(news(now - 40 * 24 * hour, seen = null, since = 0L))
    }
}
