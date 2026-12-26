package com.lumera.app.youtube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleWordsTest {
    @Test
    fun aLetterSpacedWordIsHeldWhole() {
        assertEquals("K\u00A0Y\u00A0O\u00A0T\u00A0O  1\u00A09\u00A08\u00A00 - city", holdSpacedLetters("K Y O T O  1 9 8 0 - city"))
        assertEquals("\uFF2B\u00A0\uFF39\u00A0\uFF2F", holdSpacedLetters("\uFF2B \uFF39 \uFF2F"))
        // (an ideographic space between the spelled words is where the line may break: round 35)
        assertEquals("L\u00A0A\u00A0N\u3000T\u00A0E\u00A0R", holdSpacedLetters("L A N\u3000T E R"))
    }

    @Test
    fun musicsAnswerStandsInItsOwnShelves() {
        fun card(id: String, kind: com.lumera.app.youtube.YtVideo.Kind, line: String = "") = com.lumera.app.youtube.YtVideo.bare(id, id).copy(kind = kind, subtitle = line)
        fun row(name: String, vararg v: com.lumera.app.youtube.YtVideo) = com.lumera.app.youtube.YtRow(name, v.toList(), null, 0)
        val song = card("s", com.lumera.app.youtube.YtVideo.Kind.Music)
        val record = card("r", com.lumera.app.youtube.YtVideo.Kind.Playlist, "Album \u2022 Mira Vale \u2022 2019")
        val rest = arrayOf(row("Songs", song), row("Videos", song), row("Albums", record))
        assertEquals(listOf("Top result", "Albums", "Songs", "Videos"), musicShelves(listOf(row("Top result", record), *rest)).map { it.title })
        assertEquals(listOf("Top result", "Songs", "Albums", "Videos"), musicShelves(listOf(row("Top result", song), *rest)).map { it.title })
    }

    @Test
    fun ordinaryWordsAreLeftAlone() {
        assertEquals("Take a walk", holdSpacedLetters("Take a walk"))
        assertEquals("A to B", holdSpacedLetters("A to B"))
        assertEquals("no spaces", holdSpacedLetters("no spaces"))
    }

    @Test
    fun aSpelledYearInAJapaneseTitleIsHeldByWordJoiners() {
        val held = cjkKeepWords("\u4EAC\u90FD 1 9 8 0")
        assertTrue(held, held.contains("1\u2060\u00A0\u20609\u2060\u00A0\u20608\u2060\u00A0\u20600"))
    }

    @Test
    fun fullwidthDigitsAreJoined() {
        val held = cjkKeepWords("\uFF11\uFF19\uFF18\uFF10")
        assertEquals("\uFF11\u2060\uFF19\u2060\uFF18\u2060\uFF10", held)
        assertFalse(held.contains(' '))
    }

    @Test
    fun aLiveTitleLosesItsOwnDotAndLive() {
        assertEquals("GOOSE GOOSE DUCK", liveTitle("\uD83D\uDD34LIVE | GOOSE GOOSE DUCK"))
        assertEquals("Robbing BANK", liveTitle("\uD83D\uDD34Robbing BANK"))
        assertEquals("Lively Jazz", liveTitle("Lively Jazz"))
        assertEquals("LIVE", liveTitle("LIVE"))
        assertEquals("City walk", liveTitle("[LIVE] City walk"))
    }

    @Test
    fun aChannelsOwnNameLeavesTheFrontOfItsTitles() {
        assertEquals("Paper Lanterns (Official Video)", withoutOwnName("Mira Vale - Paper Lanterns (Official Video)", "Mira Vale"))
        assertEquals("[4K] Paper Lanterns", withoutOwnName("[4K] mira vale \u2013 Paper Lanterns", "Mira Vale"))
        assertEquals("Mira Vale", withoutOwnName("Mira Vale", "Mira Vale"))
        assertEquals("Paper Lanterns by Mira Vale", withoutOwnName("Paper Lanterns by Mira Vale", "Mira Vale"))
        assertEquals("Mira Vale - Paper", withoutOwnName("Mira Vale - Paper", null))
    }

    @Test
    fun aBarOfAnyScriptNeverStartsALine() {
        val t = titleBreaks("Hits Vol.1 \u2502 Night songs")
        assertFalse(t.contains(" \u2502"))
        // (it may end a line, though, the phrase after it starting the next: looks critic round 37)
        assertTrue(t.contains("\u00A0\u2502 "))
        assertFalse(titleBreaks("Hits\uFF5CNight").contains("s\uFF5C"))
    }

    @Test
    fun aFullWidthBracketKeepsNoSecondGap() {
        assertEquals("\u3010MV\u3011Paper Lanterns", fullWidthGaps("\u3010MV\u3011 Paper Lanterns"))
        assertEquals("\u3010MV\u3011Paper Lanterns", withoutOwnName("\u3010MV\u3011 Mira Vale - Paper Lanterns", "Mira Vale"))
        assertEquals("[MV] Paper Lanterns", fullWidthGaps("[MV] Paper Lanterns"))
        // (a spaced dash or bar after the bracket keeps its spaces)
        assertEquals("\u3010MV\u3011 - Paper Lanterns", fullWidthGaps("\u3010MV\u3011 - Paper Lanterns"))
        assertEquals("\u3010MV\u3011 | Paper Lanterns", fullWidthGaps("\u3010MV\u3011 | Paper Lanterns"))
        // (and the cached pattern of one channel never strips another's name)
        assertEquals("Paper Lanterns", withoutOwnName("Mira Vale - Paper Lanterns", "Mira Vale"))
        assertEquals("Mira Vale - Paper Lanterns", withoutOwnName("Mira Vale - Paper Lanterns", "Ola Berg"))
        // (a title already broken for the screen, its dash held by no-break marks, leaves no mark
        // in front of the song: looks critic round 41, m-95)
        assertEquals("Paper Lanterns", withoutOwnName("Mira Vale\u00A0-\u2060\u00A0Paper Lanterns", "Mira Vale"))
    }

    @Test
    fun aDateInTheLastWeekReadsLikeTheCards() {
        val today = java.time.LocalDate.of(2026, 12, 24)
        assertEquals("1d ago", osDate("Dec 23, 2026", today))
        assertEquals("Today", osDate("Published on Dec 24, 2026", today))
        assertEquals("6d ago", osDate("Dec 18, 2026", today))
        assertEquals("17 Dec 2026", osDate("Dec 17, 2026", today))
        assertEquals("25 Oct 2009", osDate("Published on Oct 25, 2009", today))
        assertEquals("3 hours ago", osDate("3 hours ago", today))
        // a stream still on: since when
        assertEquals("Live since 19 Aug 2026", osDate("Started streaming on Aug 19, 2026", today))
        assertEquals("Live since today", osDate("Started streaming on Dec 24, 2026", today))
        assertEquals("Started 1d ago", osDate("Started streaming on Dec 23, 2026", today))
        assertTrue(osDate("Started streaming 3 hours ago", today).let { it.startsWith("Started 3") && it.endsWith("ago") })
    }

    @Test
    fun aListKeepsItsKindWhileTheNameGivesWay() {
        assertEquals(listOf("Ola Berg Lantern\u2026", "Single"), ytShorter(listOf("Ola Berg Lantern Choir", "Single")))
        assertEquals(listOf("Ola Berg\u2026", "Single"), ytShorter(listOf("Ola Berg Lantern\u2026", "Single")))
        assertEquals(listOf("Mira"), ytShorter(listOf("Mira", "Album")))
        assertEquals(listOf("Mira Vale", "12K views"), ytShorter(listOf("Mira Vale", "12K views", "3d ago")))
        // (then the channel gives way, word by word, the views never: looks critic round 46)
        assertEquals(listOf("Mira\u2026", "12K views"), ytShorter(listOf("Mira Vale", "12K views")))
        assertEquals(listOf("LanternSon\u2026", "1.2K watching"), ytShorter(listOf("LanternSongs", "1.2K watching")))
        // (a one-word name gives way letter by letter while five letters stay, the kind kept;
        // a longer line gives up the year before the kind: looks critic round 31, m-110)
        assertEquals(listOf("LanternSon\u2026", "Album"), ytShorter(listOf("LanternSongs", "Album")))
        assertEquals(listOf("Lanter\u2026", "Album"), ytShorter(listOf("LanternS\u2026", "Album")))
        assertEquals(listOf("Ola Berg", "Album"), ytShorter(listOf("Ola Berg", "Album", "2019")))
    }

    @Test
    fun aKindFirstLineGivesWayInTheName() {
        // (kind first, as YouTube Music writes it: the name gives way word by word, a lone word shows alone; looks critic round 33)
        assertEquals(listOf("Single", "Ola Berg\u2026"), ytShorter(listOf("Single", "Ola Berg Lantern")))
        // (a one-word name cut beside its kind while five letters stay: looks critic round 36)
        assertEquals(listOf("Single", "LanternSon\u2026"), ytShorter(listOf("Single", "LanternSongs")))
        assertEquals(listOf("Mira"), ytShorter(listOf("Single", "Mira")))
        // (and never ending inside a bracket it opened: looks critic round 36)
        assertEquals(listOf("Neon City Pop\u2026"), ytShorter(listOf("Neon City Pop (Lantern")))
        assertEquals(listOf("Album", "Mira Vale"), ytShorter(listOf("Album", "Mira Vale", "2019")))
    }

    @Test
    fun aCutInsideABracketEndsBeforeIt() {
        // (and with nothing after the bracket the name is whole: no dots; looks critic round 45)
        assertEquals("Paper Lanterns", cutAtWord("Paper Lanterns (Remastered 2009)", 0, 25))
        assertEquals("Paper Lanterns\u2026", cutAtWord("Paper Lanterns (Remastered 2009) at the Harbour", 0, 25))
    }

    @Test
    fun aShortNameBeforeTheBracketStillLosesTheBracket() {
        assertEquals("Lantern", cutAtWord("Lantern (From \"Night Bus Tapes\")", 0, 24))
    }

    @Test
    fun aBracketThatOpensTheLastLineGoesWhole() {
        // (the line above ends the name: looks critics rounds 34 and 45)
        val t = "Paper Lanterns at the Harbour (From the Night Bus Tapes)"
        assertEquals("Paper Lanterns at the Harbour", cutAtWord(t, t.indexOf('('), 45))
        assertEquals("Paper Lanterns at the Harbour", cutAtWord(t, t.indexOf('(') - 1, 45))
    }

    @Test
    fun aCutLineEndsOnAWholeWordWithNoMarkBeforeTheDots() {
        // (spaces and marks off together: no comma left before the dots; looks critic round 32)
        assertEquals("Mira Vale", cutAtWord("Mira Vale, (Night Bus)", 0, 13))
        assertEquals("Paper Lanterns\u2026", cutAtWord("Paper Lanterns - Ola Berg", 0, 17))
        assertEquals(null, cutAtWord("Lanternsongsofthenight", 0, 12))
    }
}
