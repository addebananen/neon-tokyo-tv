package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** What the search finds among what was watched here ([OwnSearch]) and how it says when. */
class OwnSearchTest {
    private fun v(id: String, sub: String = "", min: Int = 10, kind: YtVideo.Kind = YtVideo.Kind.Video) =
        YtVideo(id, "Paper Lanterns", sub, "Mira Vale", null, null, min * 60_000L, null, 0, false, false, false, kind, null, -1, null)

    @Test fun aCardIsKeptWithoutWhenItWasWatched() {
        val was = v("a", "12K views \u2022 2 years ago")
        assertEquals("12K views \u2022 2 years ago", OwnSearch.bare(v("a", "Watched today"), was).subtitle)
        assertEquals("", OwnSearch.bare(v("a", "Watched today"), null).subtitle)
        assertEquals("5K views", OwnSearch.bare(v("a", "5K views"), was).subtitle)
        assertTrue(OwnSearch.saysWatched(v("a", "Watched yesterday")))
        assertTrue(!OwnSearch.saysWatched(v("a", "12K views")))
    }

    @Test fun ownFindsKeepToTheFilters() {
        val o = com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.DURATION_OVER_20
        assertTrue(OwnSearch.passes(0)!!(v("a")))
        assertTrue(!OwnSearch.passes(o)!!(v("a", min = 10)))
        assertTrue(OwnSearch.passes(o)!!(v("a", min = 45)))
        // (what is live, or came this week, isn't known here: nothing of this TV's own is shown)
        assertEquals(null, OwnSearch.passes(com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.FEATURE_LIVE))
        assertEquals(null, OwnSearch.passes(o or com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.UPLOAD_DATE_THIS_WEEK))
    }

    @Test fun findsByTheStartsOfWords() {
        assertEquals(3, OwnSearch.finds("paper lan", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(2, OwnSearch.finds("lanterns", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(1, OwnSearch.finds("mira paper", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(0, OwnSearch.finds("antern", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(0, OwnSearch.finds("paper boats", "Paper Lanterns (Live)", "Mira Vale"))
    }

    @Test fun aSlipOfTheThumbStillFinds() {
        // one letter wrong, missing, too many, or two that changed places; only when asked loosely
        for (q in listOf("lantrens", "lanters", "lannterns", "lamterns")) {
            assertEquals(q, 0, OwnSearch.finds(q, "Paper Lanterns (Live)", "Mira Vale"))
            assertEquals(q, 1, OwnSearch.finds(q, "Paper Lanterns (Live)", "Mira Vale", loose = true))
        }
        // inside a longer word
        assertEquals(1, OwnSearch.finds("house", "The lighthouse keeper", "Ola Berg", loose = true))
        // short words stay exact, and two slips are another word
        assertEquals(0, OwnSearch.finds("pape boat", "Paper Lanterns", "Mira Vale", loose = true))
        assertEquals(0, OwnSearch.finds("lentorns", "Paper Lanterns", "Mira Vale", loose = true))
    }

    @Test fun marksAndSignsDontMatter() {
        assertTrue(OwnSearch.finds("sodra bjorn", "Södra Björn: Hamnen", "Ola Berg") > 0)
        assertTrue(OwnSearch.finds("södra", "Sodra - hamnen", "Ola Berg") > 0)
    }

    @Test fun twoLettersSayTooLittle() {
        assertEquals(0, OwnSearch.finds("pa", "Paper Lanterns", "Mira Vale"))
        assertTrue(OwnSearch.finds("\u6771\u4EAC", "\u65E5\u672C\u6771\u4EAC", "") > 0)
    }

    @Test fun theHistoryIsSearchedByItself() {
        fun v(id: String, title: String = "Harbour Days $id", pct: Int = 0, min: Int = 10) = YtVideo(id, title, "", "Ola Berg", null, null, min * 60_000L, null, pct, false, false, false, YtVideo.Kind.Video, null, -1, null)
        val day = 24 * 3_600_000L
        val now = 100 * day
        val at = mapOf("a" to now - day, "tv" to now - 2 * day, "c" to now - 9 * day, "old" to now - 40 * day)
        val time = { id: String -> at[id] ?: 0L }
        // the account's own order, with what only this TV knows where its time says
        val all = OwnSearch.merged(listOf(v("a"), v("b"), v("c", pct = 50, min = 90)), listOf(v("tv"), v("a"), v("old")), time)
        assertEquals(listOf("a", "b", "tv", "c", "old"), all.map { it.id })
        fun ids(q: String, p: OwnSearch.Past = OwnSearch.Past.All) = OwnSearch.past(all, q, p, now, at = time).map { it.id }
        assertEquals(all.map { it.id }, ids(""))
        // (one watched on a phone, its time not known, is as new as the next that is)
        assertEquals(listOf("a", "b", "tv"), ids("", OwnSearch.Past.Week))
        assertEquals(listOf("c"), ids("", OwnSearch.Past.LastWeek))
        assertEquals(listOf("c"), ids("harbour", OwnSearch.Past.Half))
        assertEquals(listOf("c"), ids("", OwnSearch.Past.Long))
        assertEquals(listOf("old"), ids("days old"))
        assertTrue(ids("lighthouse").isEmpty())
    }

    @Test fun saysTheDay() {
        val zone = TimeZone.getTimeZone("UTC")
        val now = 1_767_225_600_000L - 6 * 3_600_000L // 31 Dec 2025, 18:00
        val day = 24 * 3_600_000L
        assertEquals("today", KeptPages.dayWas(now - 3_600_000L, now, zone))
        assertEquals("yesterday", KeptPages.dayWas(now - day, now, zone))
        assertEquals("Sunday", KeptPages.dayWas(now - 3 * day, now, zone))
        assertEquals("21 Dec", KeptPages.dayWas(now - 10 * day, now, zone))
        assertEquals("26 Nov 2024", KeptPages.dayWas(now - 400 * day, now, zone))
    }

    @Test fun `yesterday is the day before, not a day's hours`() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val day = 24L * 3_600_000
        val now = 20_000 * day + 9 * 3_600_000
        val all = listOf("morning" to now - 3_600_000, "evening" to now - 12 * 3_600_000, "before" to now - 34 * 3_600_000).map { (id, at) -> YtVideo.bare(id).copy(title = id) to at }
        val at = all.associate { (v, t) -> v.id to t }
        assertEquals(listOf("evening"), OwnSearch.past(all.map { it.first }, "", OwnSearch.Past.Yesterday, now, utc) { at[it] ?: 0L }.map { it.id })
    }

    @Test fun `a channel is named with one letter wrong, its very name first`() {
        val names = listOf("Harbor Days", "Harbour Days", "Mira Vale")
        assertEquals(1, OwnSearch.named("harbour days", names))
        assertEquals(2, OwnSearch.named("mira vail", listOf("Paper Lanterns", "Harbour Days", "Mira Vael")))
        assertEquals(-1, OwnSearch.named("harbour", names))
        assertEquals(-1, OwnSearch.named("mira vail", listOf("Paper Lanterns", "Harbour Days", "Mira Vael"), near = 2))
        assertEquals(-1, OwnSearch.named("bay", listOf("Bat")))
    }
}
