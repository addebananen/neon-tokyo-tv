package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

/** The times on YouTube's cards, and what is laid out by them ([YtWhen]). */
class YtWhenTest {
    private val zone = TimeZone.getTimeZone("Europe/Stockholm")
    // Saturday 26 Dec 2026, 20:00 in Stockholm
    private val now = 1798311600000L
    private val hour = 3_600_000L

    private fun v(id: String, sub: String = "", min: Int = 10, live: Boolean = false, soon: Boolean = false, short: Boolean = false, seen: Int = 0) = YtVideo(
        id = id, title = id, subtitle = sub, channel = "Harbour Days", channelId = null, thumb = null, durationMs = if (live || soon) 0L else min * 60_000L, badge = null,
        watchedPercent = seen, isLive = live, isUpcoming = soon, isShorts = short, kind = YtVideo.Kind.Video, playlistId = null, playlistIndex = -1, raw = null
    )

    @Test fun `ages are read however the card writes them`() {
        assertEquals(3 * hour, YtWhen.ago(v("a", "12K views \u2022 3 hours ago")))
        assertEquals(3 * hour, YtWhen.ago(v("a", "12K views \u2022 3h ago")))
        assertEquals(5 * 30 * 24 * hour, YtWhen.ago(v("a", "Streamed 5 months ago")))
        assertEquals(5 * 30 * 24 * hour, YtWhen.ago(v("a", "5mo ago")))
        assertEquals(5 * 60_000L, YtWhen.ago(v("a", "5 min ago")))
        assertNull(YtWhen.ago(v("a", "12K views")))
    }

    @Test fun `a premiere says when it starts`() {
        val at = YtWhen.starts(v("a", "Premieres 12/26/26, 9:30\u202FPM", soon = true), zone)!!
        assertEquals("Starts 21:30", YtWhen.startsWord(at, now, zone))
        assertEquals("Tomorrow 21:30", YtWhen.startsWord(at + 24 * hour, now, zone))
        assertEquals("Tue 21:30", YtWhen.startsWord(at + 3 * 24 * hour, now, zone))
        assertEquals("5 Jan 21:30", YtWhen.startsWord(at + 10 * 24 * hour, now, zone))
        assertNull(YtWhen.startsWord(now - hour, now, zone))
        assertEquals(at, YtWhen.starts(v("a", "Planerad 2026-12-26 21:30", soon = true), zone))
        assertEquals("120 waiting", YtWhen.withoutStart("120 waiting \u2022 Premieres 12/26/26, 9:30 PM"))
        assertEquals("Harbour Days", YtWhen.withoutStart("Harbour Days"))
    }

    @Test fun `the paper puts what is on first, then what is new, then the rest`() {
        val items = listOf(
            v("old", "2 weeks ago"), v("new2", "1 day ago"), v("short1", "1 hour ago", short = true), v("new1", "2 hours ago"), v("live", "900 watching", live = true),
            v("seen", "5 hours ago"), v("late", "Scheduled for 1/9/27, 8:00 PM", soon = true), v("soon", "Scheduled for 12/27/26, 8:00 AM", soon = true), v("short2", short = true), v("short3", short = true)
        )
        val paper = YtWhen.paper(items, since = now - 3 * 24 * hour, now = now, seen = { it.id == "seen" }, zone = zone)
        assertEquals(listOf("Live and soon", "New since Wednesday", "Earlier", "Shorts from your channels"), paper.map { it.first })
        assertEquals(listOf("live", "soon"), paper[0].second.map { it.id })
        assertEquals(listOf("new1", "new2"), paper[1].second.map { it.id })
        assertEquals(listOf("old", "late", "seen"), paper[2].second.map { it.id })
        assertEquals(3, paper[3].second.size)
        // (never opened before: the last week's)
        assertEquals("New this week", YtWhen.paper(items, 0L, now, { false }, zone = zone)[1].first)
        assertEquals("New since 14:05", YtWhen.since(now - 5 * hour - 55 * 60_000L, now, zone))
        assertEquals("New since yesterday", YtWhen.since(now - 24 * hour, now, zone))
    }

    @Test fun `one busy channel does not fill the row`() {
        val l = listOf("x1", "x2", "x3", "y1", "x4", "z1").map { v(it).copy(channel = it.take(1)) }
        assertEquals(listOf("x1", "x2", "y1", "z1", "x3", "x4"), YtWhen.spread(l).map { it.id })
    }

    @Test fun `the history falls into its days`() {
        val at = mapOf("a" to 100L, "b" to 99L, "c" to 0L, "d" to 50L, "e" to 49L)
        val days = YtWhen.days(listOf("a", "b", "c", "d", "e").map { v(it) }, { at[it] ?: 0L }) { if (it > 90) "today" else "yesterday" }
        assertEquals(listOf("Today" to 3, "Yesterday" to 2), days)
        // (one seen again on a phone keeps its older time here: never a day twice down the page)
        assertEquals(listOf("Today" to 3, "Yesterday" to 2), YtWhen.days(listOf("d", "a", "b", "d", "e").map { v(it) }, { at[it] ?: 0L }) { if (it > 90) "today" else "yesterday" })
        assertEquals(listOf<Pair<String?, Int>>(null to 2), YtWhen.days(listOf(v("x"), v("y")), { 0L }) { "" })
    }

    @Test fun `what fits the time one has`() {
        assertEquals(true, YtWhen.fits(v("a", min = 12), YtWhen.Time.Quarter))
        assertEquals(false, YtWhen.fits(v("a", min = 30), YtWhen.Time.Quarter))
        assertEquals(false, YtWhen.fits(v("a", min = 7), YtWhen.Time.Quarter))
        // (half an hour, most of it seen: a quarter of an hour is left)
        assertEquals(true, YtWhen.fits(v("a", min = 30, seen = 60), YtWhen.Time.Quarter))
        assertEquals(true, YtWhen.fits(v("a", min = 120), YtWhen.Time.Hour))
        assertEquals(true, YtWhen.fits(v("a", live = true), YtWhen.Time.Live))
        assertEquals(false, YtWhen.fits(v("a", live = true), YtWhen.Time.Hour))
        val rows = listOf(YtRow("Continue watching", listOf(v("a", min = 12)), null, 0), YtRow("Nature", listOf(v("b", min = 12), v("c", min = 90)), null, 0), YtRow("Tech", List(4) { v("t$it", min = 11) }, null, 0))
        assertEquals(listOf("Continue watching", "Tech"), YtWhen.fitting(rows, YtWhen.Time.Quarter).map { it.title })
        assertEquals(YtWhen.Time.Any, YtWhen.Time.Live.next())
        // (rows left with one or two each are one row together, each video once)
        val thin = listOf(YtRow("Nature", listOf(v("b", min = 12), v("c", min = 90)), null, 0), YtRow("Tech", listOf(v("b", min = 12), v("d", min = 10)), null, 0), YtRow("Travel", listOf(v("e", min = 14)), null, 0))
        val one = YtWhen.fitting(thin, YtWhen.Time.Quarter).single()
        assertEquals(YtWhen.MORE, one.title)
        assertEquals(listOf("b", "d", "e"), one.items.map { it.id })
        assertEquals(emptyList<YtRow>(), YtWhen.fitting(thin, YtWhen.Time.Half))
        // (what is on air from every row, in one)
        val air = listOf(YtRow("News", listOf(v("n", live = true), v("o")), null, 0), YtRow("Sports", listOf(v("n", live = true), v("s", live = true)), null, 0))
        assertEquals(listOf("Live now" to listOf("n", "s")), YtWhen.fitting(air, YtWhen.Time.Live).map { r -> r.title to r.items.map { it.id } })
    }

    @Test fun `what may have been there at the last look is not new`() {
        // (looked last at 20:00 yesterday: "1 day ago" may be older than that)
        val paper = YtWhen.paper(listOf(v("a", "1 day ago"), v("b", "22 hours ago"), v("s", "1 hour ago", short = true)), since = now - 24 * hour, now = now, seen = { false }, zone = zone)
        assertEquals(listOf("New since yesterday" to listOf("s", "b"), "Earlier" to listOf("a")), paper.map { r -> r.first to r.second.map { it.id } })
    }

    @Test fun `with nothing new the rest is not called earlier`() {
        val paper = YtWhen.paper(listOf(v("a", "2 weeks ago"), v("b", "3 weeks ago")), since = now - 24 * hour, now = now, seen = { false }, zone = zone)
        assertEquals(listOf(YtWhen.LATEST), paper.map { it.first })
    }

    @Test fun `what came since the last look stays new for the evening`() {
        var look = YtLooked.Look(0L, 0L)
        assertEquals(0L, YtLooked.line(look, now))
        look = YtLooked.after(look, now)
        // (the first evening: none is known before it, however often one looks)
        assertEquals(0L, YtLooked.line(look, now + hour))
        look = YtLooked.after(look, now + hour)
        // (the next: what came after the last look of the first)
        val next = now + 24 * hour
        assertEquals(now + hour, YtLooked.line(look, next))
        look = YtLooked.after(look, next)
        assertEquals(now + hour, YtLooked.line(look, next + 2 * hour))
        look = YtLooked.after(look, next + 2 * hour)
        assertEquals(now + hour, YtLooked.line(look, next + 4 * hour))
        assertEquals(next + 2 * hour, YtLooked.line(look, next + 6 * hour))
    }

    private fun of(channel: String, id: String, sub: String = "2 hours ago") = v(id, sub).copy(channel = channel, channelId = "UC$channel", thumb = "https://example.org/$id.jpg")

    @Test fun `a channel with many new ones is one card`() {
        val fresh = listOf(of("Paper", "p1"), of("Harbour", "h5"), of("Harbour", "h4"), of("Paper", "p0"), of("Harbour", "h3"), of("Harbour", "h2"))
        val (cards, held) = YtWhen.fold(fresh)
        assertEquals(listOf("p1", YtWhen.FOLD + "UCHarbour", "p0"), cards.map { it.id })
        assertEquals("4 new videos", cards[1].title)
        assertEquals(false, cards[1].playable)
        assertEquals(listOf("h2", "h3", "h4", "h5"), held.getValue(YtWhen.FOLD + "UCHarbour").map { it.id })
        // (three are three cards, and a paper of one channel alone stays as it is)
        assertEquals(6, YtWhen.fold(fresh, most = 4).first.size)
        assertEquals(4, YtWhen.fold(fresh.filter { it.channelId == "UCHarbour" }).first.size)
    }

    @Test fun `what was opened as one card is no longer new`() {
        val items = listOf(of("Harbour", "h1", "2 hours ago"), of("Harbour", "h2", "5 hours ago"), of("Paper", "p1", "5 hours ago"))
        val since = now - 3 * 24 * hour
        fun new(at: Long) = YtWhen.paper(items, since, now, { false }, opened = { if (it.channelId == "UCHarbour") at else 0L }, zone = zone).first { it.first.startsWith("New") }.second.map { it.id }
        assertEquals(setOf("h1", "h2", "p1"), new(0L).toSet())
        assertEquals(setOf("h1", "p1"), new(now - 4 * hour).toSet())
        assertEquals(setOf("p1"), new(now - hour / 2).toSet())
    }

    @Test fun `the next page goes on in rows of six`() {
        fun group() = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.liskovsoft.mediaserviceinterfaces.data.MediaGroup::class.java)) { self, m, args ->
            when (m.name) { "equals" -> self === args?.get(0); "hashCode" -> System.identityHashCode(self); "toString" -> "group"; else -> if (m.returnType == Boolean::class.javaPrimitiveType) false else if (m.returnType == Int::class.javaPrimitiveType) 0 else null }
        } as com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
        val first = group(); val next = group()
        val rows = listOf(
            YtRow("New", listOf(of("A", "a1")), null, 0), YtRow("Earlier", listOf(of("A", "a2"), of("B", "b2"), of("C", "c2"), of("D", "d2")), first, 0),
            YtRow(YtWhen.SHORTS, listOf(v("s1", short = true)), null, 0)
        )
        val page = YtRow("", (1..9).map { of("Z$it", "z$it") } + of("A", "a1") + v("s2", short = true), next, 0)
        val out = YtWhen.grown(rows, first, page) { it.id == "z1" }
        assertEquals(listOf(1, 6, 6, 1, 2), out.map { it.items.size })
        // (what was there keeps its place, no card twice, what is seen goes last, and the list goes on from the last row)
        assertEquals(listOf("a2", "b2", "c2", "d2", "z2", "z3"), out[1].items.map { it.id })
        assertEquals("z1", out[3].items.single().id)
        assertNull(out[1].raw)
        assertEquals(true, out[3].raw === next)
        assertEquals(listOf("s1", "s2"), out[4].items.map { it.id })
        // (a page of something else leaves them alone)
        assertEquals(rows, YtWhen.grown(rows, next, page) { false })
    }
}
