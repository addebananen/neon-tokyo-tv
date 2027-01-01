package com.lumera.app.control

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlRulesTest {
    private val down = KeyEvent.ACTION_DOWN
    private val up = KeyEvent.ACTION_UP

    @Test
    fun `a short press of home is held back and then given to the tv`() {
        val hold = HomeHold()
        assertEquals(HomeStep.Swallow, hold.onKey(down, 0, 1_000))
        assertFalse(hold.due(1_300))
        assertEquals(HomeStep.PressHome, hold.onKey(up, 0, 1_120))
        assertFalse(hold.holding)
    }

    @Test
    fun `holding home opens once and keeps the rest of the hold`() {
        val hold = HomeHold()
        hold.onKey(down, 0, 0)
        assertEquals(HomeHold.HOLD_MS, hold.dueAt())
        assertFalse(hold.due(HomeHold.HOLD_MS - 1))
        assertTrue(hold.due(HomeHold.HOLD_MS))
        assertFalse(hold.due(HomeHold.HOLD_MS + 500))
        // Repeats and the release belong to the hold, not the TV
        assertEquals(HomeStep.Swallow, hold.onKey(down, 12, 900))
        assertEquals(HomeStep.Swallow, hold.onKey(up, 0, 1_400))
        assertEquals(-1L, hold.dueAt())
    }

    @Test
    fun `a release long after the press counts as a hold even if no timer ran`() {
        val hold = HomeHold()
        hold.onKey(down, 0, 0)
        assertEquals(HomeStep.Swallow, hold.onKey(up, 0, 2_000))
    }

    @Test
    fun `a hold that began before the service listened is the tv's`() {
        val hold = HomeHold()
        assertEquals(HomeStep.Pass, hold.onKey(down, 3, 500))
        assertEquals(HomeStep.Pass, hold.onKey(up, 0, 900))
    }

    @Test
    fun `the remote moves round the front page as the eye expects`() {
        // (Neon Tokyo OS: the sound on the large tile, Power off beside the sleep timer)
        if (com.lumera.app.os.NeonOs.active) {
            assertEquals(CcItem.Wifi, CcLayout.move(CcItem.Audio, Direction.Right))
            assertEquals(CcItem.Profile, CcLayout.move(CcItem.Audio, Direction.Up))
            assertEquals(CcItem.Sleep, CcLayout.move(CcItem.Audio, Direction.Down))
            assertEquals(CcItem.Power, CcLayout.move(CcItem.Sleep, Direction.Right))
            assertEquals(CcItem.Power, CcLayout.move(CcItem.Quiet, Direction.Down))
            assertEquals(CcItem.Audio, CcLayout.move(CcItem.Quiet, Direction.Left))
            assertEquals(CcItem.Power, CcLayout.move(CcItem.Settings, Direction.Up))
        } else {
            assertEquals(CcItem.Sleep, CcLayout.move(CcItem.Audio, Direction.Right))
            assertEquals(CcItem.Power, CcLayout.move(CcItem.Audio, Direction.Up))
            assertEquals(CcItem.Screensaver, CcLayout.move(CcItem.Audio, Direction.Down))
            assertEquals(CcItem.Wifi, CcLayout.move(CcItem.Power, Direction.Right))
            assertEquals(CcItem.Power, CcLayout.move(CcItem.Quiet, Direction.Left))
            assertEquals(CcItem.Sleep, CcLayout.move(CcItem.Quiet, Direction.Down))
            assertEquals(CcItem.Profile, CcLayout.move(CcItem.Wifi, Direction.Up))
            assertEquals(CcItem.Profile, CcLayout.move(CcItem.Power, Direction.Up))
            assertEquals(CcItem.Wifi, CcLayout.move(CcItem.Profile, Direction.Down))
            assertEquals(CcItem.Gaming, CcLayout.move(CcItem.Sleep, Direction.Down))
            assertEquals(CcItem.Sleep, CcLayout.move(CcItem.Settings, Direction.Up))
            assertEquals(CcItem.Audio, CcLayout.move(CcItem.Diagnostics, Direction.Up))
            assertEquals(CcItem.Gaming, CcLayout.move(CcItem.Diagnostics, Direction.Right))
        }
        assertNull(CcLayout.move(CcItem.Profile, Direction.Up))
        assertNull(CcLayout.move(CcItem.Settings, Direction.Right))
        // (Neon Tokyo OS has a fifth row under it: AirPlay, Inputs, Bluetooth, Motion)
        if (com.lumera.app.os.NeonOs.active) assertEquals(CcItem.AirPlay, CcLayout.move(CcItem.Screensaver, Direction.Down))
        else assertNull(CcLayout.move(CcItem.Screensaver, Direction.Down))
    }

    @Test
    fun `every button can be reached from the first one`() {
        val seen = mutableSetOf(CcLayout.FIRST)
        var frontier = listOf(CcLayout.FIRST)
        while (frontier.isNotEmpty()) {
            frontier = frontier.flatMap { from -> Direction.entries.mapNotNull { CcLayout.move(from, it) } }.filter { seen.add(it) }
        }
        assertEquals(CcLayout.CELLS.map { it.item }.toSet(), seen)
    }

    @Test
    fun `a round button moves one place, turns into one that is not there, and the settings stay`() {
        val first = CcRoundRules.FIRST
        assertEquals(8, first.size)
        val moved = CcRoundRules.move(first, CcItem.AirPlay, -1)!!
        assertEquals(CcItem.AirPlay, moved[3])
        assertEquals(CcItem.Settings, moved[4])
        assertNull(CcRoundRules.move(first, first.first(), -1))
        assertNull(CcRoundRules.move(first, first.last(), 1))
        // (round and round, never one that stands on the panel already, back to itself at last)
        var items = first
        var at = CcItem.Motion
        val seen = mutableListOf(at)
        repeat(4) {
            val to = CcRoundRules.turn(items, at, 1) { it != CcItem.Lamps }!!
            items = items.map { if (it == at) to else it }
            at = to
            seen += to
            assertEquals(8, items.distinct().size)
        }
        assertEquals(listOf(CcItem.Motion, CcItem.Themes, CcItem.Photos, CcItem.Equalizer, CcItem.Motion), seen)
        assertNull(CcRoundRules.turn(first, CcItem.Settings, 1))
    }

    @Test
    fun `round buttons are kept, and whatever was kept makes a whole panel`() {
        val own = CcRoundRules.FIRST.map { if (it == CcItem.Motion) CcItem.Lamps else it }.reversed()
        assertEquals(own, CcRoundRules.read(CcRoundRules.write(own)))
        assertEquals(CcRoundRules.FIRST, CcRoundRules.read(null))
        for (bad in listOf("Gaming,Gaming,Nothing", "Power,Wifi", "Themes,Photos,Equalizer,Lamps,Motion,Gaming,Inputs,Bluetooth")) {
            val got = CcRoundRules.read(bad)
            assertEquals(8, got.distinct().size)
            assertEquals(true, CcItem.Settings in got && got.all { it in CcRoundRules.ALL })
        }
        val cells = CcRoundRules.cells(CcRoundRules.FIRST)
        assertEquals(8, cells.map { it.x to it.y }.distinct().size)
    }

    @Test
    fun `list focus skips the headings`() {
        val rows = listOf(true, false, true, true, false, true)
        assertEquals(2, nextRow(rows, 0, 1))
        assertEquals(5, nextRow(rows, 3, 1))
        assertEquals(5, nextRow(rows, 5, 1))
        assertEquals(0, nextRow(rows, 2, -1))
        assertEquals(2, firstRow(listOf(false, false, true)))
        assertEquals(3, firstRow(rows, 3))
        assertEquals(0, firstRow(rows, 1))
    }

    @Test
    fun `networks are listed once each, the one in use first`() {
        val scans = listOf(
            WifiScan("link3", -70, true, 2_437),
            WifiScan("link3", -48, true, 5_180),
            WifiScan("Granne", -40, true, 2_412),
            WifiScan("", -30, false, 2_412),
            WifiScan("Cafe", -80, false, 2_462)
        )
        val list = NetRules.networks(scans, current = "link3")
        assertEquals(listOf("link3", "Granne", "Cafe"), list.map { it.ssid })
        assertEquals(-48, list.first().rssi)
    }

    @Test
    fun `network names and strengths read as the tv shows them`() {
        assertEquals("link3", NetRules.ssid("\"link3\""))
        assertNull(NetRules.ssid("<unknown ssid>"))
        assertNull(NetRules.ssid(null))
        assertEquals(4, NetRules.bars(-50))
        assertEquals(2, NetRules.bars(-75))
        assertEquals(0, NetRules.bars(-95))
        assertEquals("5 GHz", NetRules.band(5_180))
        assertEquals("2.4 GHz", NetRules.band(2_437))
        assertEquals("6 GHz", NetRules.band(6_115))
    }

    @Test
    fun `sleep timer labels and countdown`() {
        assertEquals("Off", SleepRules.label(0))
        assertEquals("45 min", SleepRules.label(45))
        assertEquals("1 h", SleepRules.label(60))
        assertEquals("1 h 30 min", SleepRules.label(90))
        assertEquals("0:59", SleepRules.left(58_200))
        assertEquals("42:10", SleepRules.left(2_530_000))
        assertEquals("1:05:00", SleepRules.left(3_900_000))
        assertEquals("0:00", SleepRules.left(-5))
    }

    @Test
    fun `a picked output is ticked at once and gives the tick back if it could not`() {
        val asked = SoundAsk("bt:1")
        assertEquals(true, SoundAskRules.ticked("bt:1", "tv", asked))
        assertEquals(false, SoundAskRules.ticked("tv", "tv", asked))
        assertEquals("Connecting\u2026", SoundAskRules.says("bt:1", asked))
        assertNull(SoundAskRules.says("tv", asked))
        assertEquals("Switching\u2026", SoundAskRules.says("hdmi", SoundAsk("hdmi")))
        val not = SoundAsk("bt:1", failed = true)
        assertEquals(false, SoundAskRules.ticked("bt:1", "tv", not))
        assertEquals(true, SoundAskRules.ticked("tv", "tv", not))
        assertEquals("Couldn\u2019t connect", SoundAskRules.says("bt:1", not))
        assertEquals(true, SoundAskRules.ticked("tv", "tv", null))
    }

    @Test
    fun `the train stands as far on as the song and waits short of the next station`() {
        assertEquals(0f, NightLineRules.place(0L, 200_000L), 0.001f)
        assertEquals(0.43f, NightLineRules.place(100_000L, 200_000L), 0.001f)
        assertEquals(0.86f, NightLineRules.place(200_000L, 200_000L), 0.001f)
        // a song whose app says neither stands at its station
        assertEquals(0f, NightLineRules.place(-1L, 200_000L), 0.001f)
        assertEquals(0f, NightLineRules.place(4_000L, 0L), 0.001f)
    }

    @Test
    fun `a station scrolled away is where the pitch of the others puts it`() {
        val seen = listOf(2 to 20f, 3 to 80f, 4 to 140f)
        assertEquals(50f, NightLineRules.y(2.5f, seen)!!, 0.01f)
        assertEquals(-100f, NightLineRules.y(0f, seen)!!, 0.01f)
        assertEquals(200f, NightLineRules.y(5f, seen)!!, 0.01f)
        assertNull(NightLineRules.y(0f, emptyList()))
    }
}
