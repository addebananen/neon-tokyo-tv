package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What was saved on the TV before the sign-in, in the order it goes to the account, and in words (critic of the signed-in evening, 25 Dec). */
class YtMoveInTest {
    private fun v(id: String, thumb: String? = "https://pictures/$id") =
        YtVideo(id, "t$id", "", "", null, thumb, 0, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)
    private val saved = YtMoveIn.Saved(
        later = listOf(v("l3"), v("l2"), v("l1")), liked = listOf(v("k2"), v("k1")),
        follows = listOf(YtFollows.Followed("UCb", "Ola Berg", null), YtFollows.Followed("UCa", "Mira Vale", null)),
        lists = listOf(YtMoveIn.TvList("p2", "Harbour Days", listOf(v("h1"), v("h2"))), YtMoveIn.TvList("p1", "Paper Lanterns", listOf(v("p1")))),
        pages = listOf(v("a1"))
    )

    @Test
    fun theOldestGoesFirstAndAPlaylistFromItsTop() {
        val said = YtMoveIn.steps(saved).map {
            when (it) {
                is YtMoveIn.Step.Follow -> it.who.id
                is YtMoveIn.Step.Later -> it.video.id
                is YtMoveIn.Step.Like -> it.video.id
                is YtMoveIn.Step.Page -> it.card.id
                is YtMoveIn.Step.Song -> it.list.key + ":" + it.video.id
            }
        }
        assertEquals(listOf("UCa", "UCb", "l1", "l2", "l3", "k1", "k2", "a1", "p1:p1", "p2:h1", "p2:h2"), said)
        assertEquals(saved.size, said.size)
    }

    @Test
    fun whatThereIsIsCountedByItsKind() {
        assertEquals(listOf(3 to "videos in Watch later", 2 to "likes", 2 to "channels you follow", 2 to "playlists", 1 to "saved album or playlist"), saved.lines())
        assertEquals(listOf(1 to "like"), YtMoveIn.Saved(liked = listOf(v("k"))).lines())
        assertTrue(YtMoveIn.Saved().lines().isEmpty())
    }

    @Test
    fun itsPicturesAreOfMoreThanOneKindAndNeverTheSameTwice() {
        assertEquals(listOf("l3", "l2", "k2", "k1"), saved.covers(4).map { it.id })
        val same = YtMoveIn.Saved(later = listOf(v("1"), v("2", thumb = null)), liked = listOf(v("1")), pages = listOf(v("3")))
        assertEquals(listOf("1", "3"), same.covers(4).map { it.id })
    }

    @Test
    fun howItWentIsSaidAsItWent() {
        assertEquals("All that was saved on this TV is in your account now", YtMoveIn.over(11, 11, stopped = false))
        assertTrue(YtMoveIn.over(0, 11, stopped = true).startsWith("YouTube didn\u2019t take it"))
        assertTrue("7 of 11" in YtMoveIn.over(7, 11, stopped = true))
        assertTrue("10 of 11" in YtMoveIn.over(10, 11, stopped = false))
    }

    @Test
    fun howLongItTakes() {
        assertEquals("about a minute", saved.takes)
        assertEquals("about 13 minutes", YtMoveIn.Saved(later = (1..1000).map { v("$it") }).takes)
    }
}
