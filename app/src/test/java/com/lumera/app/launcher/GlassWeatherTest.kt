package com.lumera.app.launcher

import com.lumera.app.launcher.glass.GlassWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassWeatherTest {
    @Test fun `rain and snow come on the glass, other weather never`() {
        for (k in listOf(WeatherKind.Rain, WeatherKind.Drizzle, WeatherKind.Storm)) assertEquals(1, GlassWeather.kindOf(k))
        assertEquals(2, GlassWeather.kindOf(WeatherKind.Snow))
        for (k in listOf(WeatherKind.Clear, WeatherKind.Clouds, WeatherKind.Fog, null)) assertEquals(0, GlassWeather.kindOf(k))
    }

    @Test fun `a tile run past stays dry, and all of it has come once the focus has rested`() {
        assertEquals(0f, GlassWeather.grown(900), 0f)
        assertTrue(GlassWeather.grown(5_000) in 0.2f..0.8f)
        assertEquals(1f, GlassWeather.grown(GlassWeather.COMES_MS), 0.001f)
    }

    @Test fun `changes in Settings go back one by one, the newest first`() {
        OsSetUndo.clear()
        val at = System.currentTimeMillis()
        val back = ArrayList<String>()
        fun change(row: String, was: String, now: String) = OsSetUndo.made(OsSetUndo.Last(row, was, now, at) { back.add("$row $was") })
        change("Clock", "Dial", "Flip")
        change("Sleep", "Never", "5 min")
        // (the same row again: it goes back to where it stood before the first)
        change("Sleep", "5 min", "30 min")
        assertEquals("Never", OsSetUndo.now()!!.was)
        assertEquals(1, OsSetUndo.more())
        OsSetUndo.now()!!.undo(); OsSetUndo.undone(); OsSetUndo.next()
        OsSetUndo.now()!!.undo(); OsSetUndo.undone(); OsSetUndo.next()
        assertEquals(listOf("Sleep Never", "Clock Dial"), back)
        assertEquals(null, OsSetUndo.now())
        repeat(30) { change("Row $it", "a", "b") }
        assertTrue(OsSetUndo.more() < OsSetUndo.MOST)
        // (put back by hand: nothing left of that change to undo)
        OsSetUndo.clear(); change("Clock", "Dial", "Flip"); change("Clock", "Flip", "Dial")
        assertEquals(null, OsSetUndo.now())
        OsSetUndo.clear()
    }
}
