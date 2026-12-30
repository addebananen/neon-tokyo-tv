package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

/** The radio leaning towards what one plays, or away from it. */
class YtSteerTest {
    private fun song(n: Int, artist: String) = YtVideo.bare("s$n".padEnd(11, '0'), "Paper Lanterns $n").copy(channel = artist)
    private val radio = listOf(song(1, "Mira Vale"), song(2, "Ola Berg"), song(3, "Harbour Days"), song(4, "Mira Vale"), song(5, "Ola Berg"), song(6, "The Quays"), song(7, "Mira Vale"), song(8, "Harbour Days"))
    private fun lean(way: YtSteer, heard: Set<Int> = emptySet(), artists: Set<String> = emptySet()) =
        YtSteer.lean(radio, way, heard.map { n -> song(n, "").id }.toSet(), artists) { it.channel }.map { it.id.removePrefix("s").trimEnd('0').toInt() }

    @Test fun asItComesItIsLeftAlone() = assertEquals((1..8).toList(), lean(YtSteer.AsItComes, setOf(1), setOf("Mira Vale")))

    @Test fun familiarComesFirstWithOthersBetween() {
        assertEquals(listOf(1, 3, 4, 2, 7, 5, 6, 8), lean(YtSteer.Familiar, setOf(3), setOf("Mira Vale")))
        // (nothing known of it: the radio as it is)
        assertEquals((1..8).toList(), lean(YtSteer.Familiar))
    }

    @Test fun newLeavesOutWhatWasHeard() {
        assertEquals(listOf(3, 6, 8, 4, 7), lean(YtSteer.New, setOf(1, 2, 5), setOf("Mira Vale")))
        // (all of it heard: a radio all the same)
        assertEquals((1..8).toList(), lean(YtSteer.New, (1..6).toSet()))
    }

    @Test fun whatWasKeptIsReadBack() {
        assertEquals(YtSteer.New, YtSteer.of(2))
        assertEquals(YtSteer.AsItComes, YtSteer.of(7))
    }
}
