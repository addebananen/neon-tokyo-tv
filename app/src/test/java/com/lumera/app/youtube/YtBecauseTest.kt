package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

/** "More like this": what YouTube puts beside a video, laid out for choosing from ([YtBecause.alike]). Made-up names. */
class YtBecauseTest {
    private fun v(id: String, title: String, channel: String = "UCother", short: Boolean = false) =
        YtVideo(id, title, "", "Harbour TV", channel, null, 600_000, null, 0, false, false, short, YtVideo.Kind.Video, null, -1, null)

    @Test
    fun theNearestFirstTheSeenLast() {
        val seed = v("seed", "Building a wooden boat in the harbour", "UCharbour")
        val among = listOf(
            v("far", "Ten ferries of 1984"), v("short", "A boat", short = true), v("seed", "Building a wooden boat in the harbour", "UCharbour"),
            v("seen", "Launching the wooden boat", "UCharbour"), v("near", "Painting the wooden boat", "UCharbour"), v("not", "Wooden boat fails"), v("near", "Painting the wooden boat", "UCharbour")
        )
        val out = YtBecause.alike(seed, among, seen = { it.id == "seen" }, not = { it.id == "not" })
        assertEquals(listOf("near", "far", "seen"), out.map { it.id })
    }
}
