package com.lumera.app.ui.search

import com.lumera.app.livetv.IptvChannel
import com.lumera.app.livetv.Programme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsProgrammeHitsTest {
    private val hour = 3_600_000L
    private val now = 1_000 * hour

    private fun channel(id: String, name: String) = IptvChannel(id, name, "Sport", "", "http://x/$id", id, 0)

    private val hockey = channel("hoc", "Hockey Live")
    private val news = channel("new", "News 24")
    private val guide = mapOf(
        "hoc" to listOf(
            Programme(now - 2 * hour, now - hour, "Morning Skate"),
            Programme(now - hour / 2, now + hour, "SHL Studio"),
            Programme(now + hour, now + 2 * hour, "Hockey Highlights"),
            Programme(now + 20 * hour, now + 21 * hour, "Hockey Tomorrow")
        ),
        "new" to listOf(
            Programme(now - hour, now + hour, "News at Eight"),
            Programme(now + 3 * hour, now + 4 * hour, "News at Eight"),
            Programme(now + 5 * hour, now + 6 * hour, "Late News")
        )
    )

    @Test
    fun `what is on now and in the next hours, in the order it is on`() {
        val hits = osProgrammeHits(listOf(hockey, news), guide, "news", now)
        assertEquals(listOf("News at Eight", "Late News"), hits.map { it.second.title })
        // (the same name once: the showing on now, not the rerun)
        assertEquals(now - hour, hits.first().second.start)
    }

    @Test
    fun `nothing over and nothing past twelve hours`() {
        // (Hockey Live's name fits too, so what it has on now comes first; Hockey Tomorrow is past
        // twelve hours and Morning Skate is over)
        val hits = osProgrammeHits(listOf(hockey, news), guide, "hockey", now)
        assertEquals(listOf("SHL Studio", "Hockey Highlights"), hits.map { it.second.title })
        assertTrue(osProgrammeHits(listOf(hockey), guide, "morning", now).isEmpty())
    }

    @Test
    fun `a channel without a guide or a short query finds nothing`() {
        assertTrue(osProgrammeHits(listOf(channel("x", "No Guide")), guide, "news", now).isEmpty())
        assertTrue(osProgrammeHits(listOf(news), guide, "  ", now).isEmpty())
    }
}
