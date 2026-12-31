package com.lumera.app.ui.home

import com.lumera.app.launcher.HockeyTeam
import com.lumera.app.livetv.IptvChannel
import com.lumera.app.livetv.OsMyTeam
import com.lumera.app.livetv.Programme
import org.junit.Assert.assertEquals
import org.junit.Test

class OsOnTvNowTest {

    private fun ch(n: Int, name: String, group: String = "Sweden") =
        IptvChannel(id = "c$n", name = name, group = group, logo = "", url = "http://x/$n", epgId = "e$n", number = n)

    private val now = 1_000_000_000L
    private val min = 60_000L

    @Test
    fun matchesComeFirstThenByNumber() {
        val channels = listOf(ch(3, "Cinema Blue"), ch(1, "Neon One"), ch(4, "Hockey Live"))
        val guide = mapOf(
            "e1" to listOf(Programme(now - 10 * min, now + 20 * min, "Night Kitchen")),
            "e3" to listOf(Programme(now - 30 * min, now + 90 * min, "Dune: Part Two"), Programme(now + 90 * min, now + 120 * min, "Late News")),
            "e4" to listOf(Programme(now - 5 * min, now + 60 * min, "SHL: Luleå – Frölunda"))
        )
        val list = osOnTvNow(channels, guide, now)
        assertEquals(listOf("SHL: Luleå – Frölunda", "Night Kitchen", "Dune: Part Two"), list.map { it.show.title })
        assertEquals("Late News", list[2].next?.title)
    }

    @Test
    fun theHouseholdsOwnTeamLeads() {
        val channels = listOf(ch(1, "Neon One"), ch(2, "Football"), ch(4, "Hockey Live"))
        val guide = mapOf(
            "e1" to listOf(Programme(now - 10 * min, now + 20 * min, "Night Kitchen")),
            "e2" to listOf(Programme(now - 30 * min, now + 90 * min, "Allsvenskan: Luleå – AIK")),
            "e4" to listOf(Programme(now - 5 * min, now + 60 * min, "SHL: Luleå – Frölunda"))
        )
        val mine = OsMyTeam.Mine(hockey = HockeyTeam("LHF", "Luleå", "Luleå Hockey", null))
        // (Home's hockey team: the football match with the same town in it is not theirs)
        assertEquals(listOf("SHL: Luleå – Frölunda", "Allsvenskan: Luleå – AIK", "Night Kitchen"), osOnTvNow(channels, guide, now, mine = mine).map { it.show.title })
        assertEquals(listOf(true, false, false), osOnTvNow(channels, guide, now, mine = mine).map { it.mine })
        val aik = OsMyTeam.Mine(followed = listOf("AIK"))
        assertEquals("c2", osOnTvNow(channels, guide, now, mine = aik).first().channel.id)
        // The guide: it leads, the rest keep their order; one not begun leads from half an hour before
        assertEquals(listOf("c4"), OsMyTeam.on(channels, guide, now, mine).map { it.id })
        assertEquals(listOf("c4", "c1", "c2"), OsMyTeam.lead(channels, listOf("c4")).map { it.id })
        assertEquals(emptyList<IptvChannel>(), OsMyTeam.on(channels, guide, now - 60 * min, mine))
        assertEquals(1, OsMyTeam.on(channels, guide, now - 20 * min, mine).size)
    }

    @Test
    fun nothingOnAndAdultChannelsAreLeftOut() {
        val channels = listOf(ch(1, "Neon One"), ch(2, "Night", group = "Adult 18+"), ch(5, "Quiet"))
        val guide = mapOf(
            "e1" to listOf(Programme(now + 10 * min, now + 40 * min, "Later")),
            "e2" to listOf(Programme(now - 10 * min, now + 40 * min, "Hidden")),
            "e5" to listOf(Programme(now - 10 * min, now + 40 * min, "Quiet Hours"))
        )
        assertEquals(listOf("Quiet Hours"), osOnTvNow(channels, guide, now).map { it.show.title })
    }

    @Test
    fun timeLeftReadsAsTheGuideSaysIt() {
        assertEquals("5 min left", osLeftWords(now + 4 * min + 10_000L, now))
        assertEquals("1 h left", osLeftWords(now + 60 * min, now))
        assertEquals("1 h 12 min left", osLeftWords(now + 72 * min, now))
    }
}
