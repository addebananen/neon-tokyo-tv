package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale

class CatchupTest {

    private val format = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
    private val start = format.parse("20261222174000 +0000")!!.time
    private val stop = format.parse("20261222184000 +0000")!!.time
    private val now = format.parse("20261222180500 +0000")!!.time
    private val programme = Programme(start, stop, "SHL: Luleå – Frölunda")

    @Test
    fun `m3u catch-up kinds become addresses with the times filled in`() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="a" catchup="default" catchup-days="3" catchup-source="http://tv.example/a.ts?utc={utc}&lutc={lutc}" group-title="Sport",A
            http://tv.example/live/a.ts
            #EXTINF:-1 tvg-id="b" catchup="append" catchup-source="?start=${'$'}{start}&dur={duration:60}" timeshift="5",B
            http://tv.example/b.m3u8
            #EXTINF:-1 tvg-id="c" catchup="shift" catchup-days="2",C
            http://tv.example/c.ts?token=1
            #EXTINF:-1 tvg-id="d" catchup="flussonic" catchup-days="1",D
            http://fl.example/d/index.m3u8
            #EXTINF:-1 tvg-id="e" catchup="xc" catchup-days="7",E
            http://xc.example:8080/me/pw/555
            #EXTINF:-1 tvg-id="f",F
            http://tv.example/f.ts
        """.trimIndent()
        val channels = M3uParser.parse(BufferedReader(StringReader(playlist))).channels.associateBy { it.epgId }
        val s = start / 1000
        val n = now / 1000

        assertEquals(3, channels["a"]!!.archiveDays)
        assertEquals("http://tv.example/a.ts?utc=$s&lutc=$n", Catchup.url(channels["a"]!!, programme, now))
        assertEquals(5, channels["b"]!!.archiveDays)
        assertEquals("http://tv.example/b.m3u8?start=$s&dur=60", Catchup.url(channels["b"]!!, programme, now))
        assertEquals("http://tv.example/c.ts?token=1&utc=$s&lutc=$n", Catchup.url(channels["c"]!!, programme, now))
        assertEquals("http://fl.example/d/index-$s-3600.m3u8", Catchup.url(channels["d"]!!, programme, now))
        assertEquals("http://xc.example:8080/timeshift/me/pw/60/2026-12-22:17-40/555.ts", Catchup.url(channels["e"]!!, programme, now))
        assertEquals(0, channels["f"]!!.archiveDays)
        assertNull(channels["f"]!!.catchup)
        assertNull(Catchup.url(channels["f"]!!, programme, now))
    }

    @Test
    fun `xtream archive streams get the timeshift address in the server's time zone`() {
        val account = XtreamApi.readAccount(StringReader(
            """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":["ts"]},"server_info":{"url":"x","timezone":"Europe/Stockholm"}}"""
        ))
        assertTrue(account.ok)
        assertEquals("Europe/Stockholm", account.zone)
        val source = IptvSource.Xtream("example.com:8080/", "me", "pw")
        val streams = XtreamApi.readStreams(
            StringReader("""[{"num":1,"name":"Hockey","stream_id":7,"tv_archive":1,"tv_archive_duration":"3"},{"num":2,"name":"News","stream_id":8,"tv_archive":0}]"""),
            emptyMap(), catchup = { XtreamApi.timeshiftUrl(source, it) }, zone = account.zone
        ) { XtreamApi.streamUrl(source, it, "ts") }
        assertEquals(3, streams[0].archiveDays)
        // 17:40 UTC is 18:40 in Stockholm in December
        assertEquals("http://example.com:8080/timeshift/me/pw/60/2026-12-22:18-40/7.ts", Catchup.url(streams[0], programme, now))
        assertEquals(0, streams[1].archiveDays)
        assertNull(streams[1].catchup)
    }

    @Test
    fun `start over only for a programme begun a minute ago and within the archive`() {
        val channel = IptvChannel("a", "A", "Sport", "", "http://tv/a.ts", "a", 1, archiveDays = 1, catchup = "http://tv/a.ts?utc={utc}")
        assertTrue(Catchup.canStartOver(channel, programme, now))
        assertFalse(Catchup.canStartOver(channel, programme, start + 30_000))
        assertFalse(Catchup.canStartOver(channel, programme, start + 2 * 86_400_000L))
        assertFalse(Catchup.canStartOver(channel.copy(archiveDays = 0), programme, now))
        assertFalse(Catchup.canStartOver(channel.copy(catchup = null), programme, now))
        assertFalse(Catchup.canStartOver(channel, null, now))
    }

    @Test
    fun `earlier lists what the archive still keeps, the latest first`() {
        val hour = 3_600_000L
        val kept = IptvChannel("h", "Hockey Live", "Sport", "", "http://tv.example/h.ts", "h", 4, archiveDays = 1, catchup = "http://tv.example/h.ts?utc={utc}")
        val bare = kept.copy(archiveDays = 0, catchup = null)
        val shows = listOf(
            Programme(now - 30 * hour, now - 29 * hour, "Too old"),
            Programme(now - 3 * hour, now - 2 * hour, "Morning Skate"),
            Programme(now - 2 * hour, now - hour, "SHL Classics"),
            Programme(now - hour, now + hour, "On now"),
            Programme(now + hour, now + 2 * hour, "Later")
        )
        assertEquals(listOf("SHL Classics", "Morning Skate"), Catchup.earlier(kept, shows, now).map { it.title })
        assertTrue(Catchup.earlier(bare, shows, now).isEmpty())
        assertTrue(Catchup.canReplay(kept, shows[3], now))
        assertFalse(Catchup.canReplay(kept, shows[4], now))
        assertFalse(Catchup.canReplay(kept, shows[0], now))
    }

    @Test
    fun `a stream listed twice keeps two ids`() {
        val json = """[{"stream_id":7,"name":"One"},{"stream_id":7,"name":"One again"},{"stream_id":8,"name":"Two"}]"""
        val ids = XtreamApi.readStreams(java.io.StringReader(json), emptyMap()) { "http://tv.example/$it.ts" }.map { it.id }
        assertEquals(listOf("x7", "x7|2", "x8"), ids)
    }
}
