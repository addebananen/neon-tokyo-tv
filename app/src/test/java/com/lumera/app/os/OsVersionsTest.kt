package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsVersionsTest {
    private val sha = "a".repeat(64)
    private val github = """[
      {"tag_name":"v0.2.0-nt.470","published_at":"2026-12-30T10:00:00Z","assets":[{"name":"neon-tokyo-0.2.0-nt.470.apk","browser_download_url":"https://github.com/a/b/x.apk","size":5}]},
      {"tag_name":"os-v0.2.0-nt.913","published_at":"2026-12-30T10:00:00Z","body":"Neon Tokyo OS 0.2.0-nt.913\n\n- A calmer Home.\n- Films start sooner\n\nSHA-256: $sha\nCommit 1234",
       "assets":[{"name":"neon-tokyo-os-0.2.0-nt.913.apk","browser_download_url":"https://github.com/a/b/os.apk","size":250000000,"digest":"sha256:$sha"},
                 {"name":"neon-tokyo-os-magisk.zip","browser_download_url":"https://github.com/a/b/m.zip","size":300000000}]},
      {"tag_name":"os-v0.2.0-nt.910","published_at":"2026-12-28T10:00:00Z","body":null,"assets":[{"name":"neon-tokyo-os-0.2.0-nt.910.apk","browser_download_url":"https://evil.example/os.apk","size":1}]},
      {"tag_name":"os-v0.2.0-nt.905","draft":true,"assets":[{"name":"neon-tokyo-os-0.2.0-nt.905.apk","browser_download_url":"https://github.com/a/b/os.apk","size":1}]},
      {"tag_name":"sk3-testfiles","assets":[]}]"""

    @Test
    fun `only the OS's own published versions, from GitHub alone`() {
        val v = OsVersions.releases(github).single()
        assertEquals(9130L, v.code)
        assertEquals("nt.913", v.short)
        assertEquals("A calmer Home. Films start sooner", v.brought)
        assertEquals(sha, v.apk!!.sha256)
        assertNull(v.zip!!.sha256)
        assertEquals(1798624800000L, v.at)
    }

    @Test
    fun `the box's own and GitHub's as one list, newest first, without the one in use`() {
        val kept = OsVersions.kept("now|9130|0.2.0-nt.913|9000\nkept|9100|0.2.0-nt.910|1798000000|1|0\nkept|9130|0.2.0-nt.913|1798000001|0|0\nkept|8900|0.2.0-nt.890|1|0|1\nsomething else\n")
        assertEquals(3, kept.size)
        val list = OsVersions.merge(kept, OsVersions.releases(github) + OsVersions.Version(9100, "0.2.0-nt.910", 5L, "Notes") + OsVersions.Version(9050, "0.2.0-nt.905", 4L), 9130)
        assertEquals(listOf(9100L, 9050L, 8900L), list.map { it.code })
        assertTrue(list[0].kept && list[0].settings)
        assertEquals("Notes", list[0].brought)
        assertTrue(!list[1].kept)
        assertTrue(list[2].module)
    }

    @Test
    fun `one newer than the box is there when it was left or is kept, a new one is Updates' to offer`() {
        val out = listOf(9200L, 9150L, 9140L, 9100L).map { OsVersions.Version(it, "0.2.0-nt.${it / 10}", 1L) }
        val kept = OsVersions.kept("kept|9150|0.2.0-nt.915|1798000000|1|0")
        assertEquals(listOf(9150L, 9140L, 9100L), OsVersions.merge(kept, out, 9130, left = 9140).map { it.code })
        assertEquals(1798000000000L, OsVersions.merge(kept, out, 9130)[0].used)
        assertEquals(listOf(9150L, 9100L), OsVersions.merge(kept, out, 9130).map { it.code })
    }

    @Test
    fun `a day as it is said`() {
        fun at(s: String) = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").parse(s)!!.time
        val now = at("2026-12-30 14:00")
        assertEquals("Today, 11:32", OsVersions.day(at("2026-12-30 11:32"), now))
        assertEquals("Yesterday, 21:10", OsVersions.day(at("2026-12-29 21:10"), now))
        assertEquals("Fri 25 Dec, 09:05", OsVersions.day(at("2026-12-25 09:05"), now))
        assertEquals("today at 11:32", OsVersions.moment(at("2026-12-30 11:32"), now))
        assertEquals("yesterday at 21:10", OsVersions.moment(at("2026-12-29 21:10"), now))
        assertEquals("Friday 25 December", OsVersions.moment(at("2026-12-25 09:05"), now))
        assertEquals("3 Jan 2026", OsVersions.day(at("2026-01-03 09:05"), now))
    }

    @Test
    fun `a version's name and its code`() {
        assertEquals(9130L, OsVersions.codeOf("0.2.0-nt.913"))
        assertEquals("nt.913", OsVersions.nameOf(9130))
        assertNull(OsVersions.codeOf("0.1.8-beta"))
    }

    @Test
    fun `the word version sh leaves for the next one`() {
        val n = OsVersions.Note.read("auto 9130 9100\n")!!
        assertEquals("auto", n.why)
        assertEquals(9130L, n.from)
        assertEquals(9100L, n.to)
        assertNull(OsVersions.Note.read("auto"))
        assertNull(OsVersions.Note.read(null))
    }

    @Test
    fun `notes say which parts of the box changed, not how it was built`() {
        val b = "Neon Tokyo OS 0.2.0-nt.894\n\n- Round 61's walk: the planner knows the part\n- Earlier versions: Home's picture\n" +
            "- A press is also timed to when its frame was begun: the app's own share\n- Games: one start at a time\n- Games: boxes found\n\nSHA-256: 85\nCommit 89"
        assertEquals("New in it: Earlier versions and Games", OsVersions.brought(b))
    }

    @Test
    fun `a version says what it brought in words of its own`() {
        assertEquals("New in it: A calmer Home", OsVersions.brought("Neon Tokyo OS 1\n\nIn it: A calmer Home\n\n- Games: one start", 20000L))
        assertTrue(OsVersions.brought("- Games: one start", 11050L)!!.startsWith("New in it: The TV's sound"))
        // (under the TV there is room for three lines)
        assertTrue(OsNews.NOW.length <= 150 && !OsNews.NOW.endsWith("."))
    }

    @Test
    fun `long notes are cut at a word`() {
        val b = OsVersions.brought("- " + "word ".repeat(80))!!
        assertTrue(b.length <= 190 && b.endsWith("word\u2026"))
    }
}
