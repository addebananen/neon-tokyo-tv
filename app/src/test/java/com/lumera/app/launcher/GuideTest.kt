package com.lumera.app.launcher

import com.lumera.app.dream.NeonDreamStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The guided start follows the OS: a new tab of the theme picker, a new widget or a new page of
 * Settings that the guide says nothing of fails here. Adrian, 1 Jan 2027: it is to be kept up to
 * date as things change. The line goes in OsGuide.kt.
 */
class GuideTest {
    @Test fun everyThemeTabIsInTheGuide() {
        val missing = ThemeTab.entries.map { it.name } - OsGuide.themes.keys
        assertTrue("New in the theme picker, not in the guide. Say where it is met in OsGuide.themes: $missing", missing.isEmpty())
        assertTrue("In OsGuide.themes, but no tab any more: ${OsGuide.themes.keys - ThemeTab.entries.map { it.name }.toSet()}", ThemeTab.entries.map { it.name }.containsAll(OsGuide.themes.keys))
    }

    @Test fun everyTabOfHomeIsInTheGuide() {
        assertEquals("Home's tabs and the guide's (OsGuide.tabs) are not the same", HomeTab.entries.map { it.name }, OsGuide.tabs.keys.toList())
    }

    @Test fun everyDayOfferedIsStillToCome() {
        // (New Year's Day 2027: the New Year of that very day is nothing to wait for)
        val today = Countdown.dayOf(2027, 1, 1)
        val days = daysToWaitFor(today)
        assertTrue("Too few to choose from: $days", days.size >= 4)
        assertTrue(days.all { it.second.getValue("day").toLong() > today })
        assertTrue("What the card starts with is not among the answers", nextDay(emptyList(), today) in days.map { it.second })
    }

    @Test fun theSmallHomeShowsNoMoreThanTwoRows() {
        val many = OsGuide.offered.map { BoardItem(it.kind.name, it.kind) } + OsGuide.offered.map { BoardItem("more" + it.kind.name, it.kind, BoardSize.Large) }
        assertTrue(BoardRules.lay(miniBoard(many)).orEmpty().all { it.foot <= 2 })
    }

    @Test fun everyWidgetIsInTheGuide() {
        val missing = BoardKind.entries.filter { it != BoardKind.Extra } - OsGuide.widgets.map { it.kind }.toSet()
        assertTrue("New widgets, not in the guide. Say what they are in plain words in OsGuide.widgets: $missing", missing.isEmpty())
        assertEquals("A widget is there twice", OsGuide.widgets.size, OsGuide.widgets.map { it.kind }.toSet().size)
    }

    @Test fun everyPageOfSettingsIsInTheGuide() {
        val missing = OsSetPage.entries.map { it.name } - OsGuide.pages.keys
        assertTrue("New pages in Settings, not in the guide. Say where they are met in OsGuide.pages (or \"plain\"): $missing", missing.isEmpty())
        val ids = OsGuide.more.map { it.id }
        OsGuide.pages.filterValues { it != "plain" && !it.startsWith("step:") }.forEach { (page, id) -> assertTrue("$page leads to \"$id\", which is not in OsGuide.more", id in ids) }
    }

    @Test fun everyScreensaverIsInTheGuide() {
        val told = OsGuide.rests.map { it.first }
        assertTrue(told.containsAll(listOf(NeonDreamStyle.HOME, NeonDreamStyle.SKYLINE, NeonDreamStyle.DRIVE, NeonDreamStyle.ALBUM)))
    }

    @Test fun whateverIsChosenFitsOnHome() {
        val order = OsGuide.offered.map { BoardItem(it.kind.name, it.kind) }
        for (bits in 0 until (1 shl order.size)) {
            val some = order.filterIndexed { i, _ -> bits and (1 shl i) != 0 }
            assertTrue("These don't fit together: ${some.map { it.id }}", BoardRules.fits(some))
        }
    }

    @Test fun whatThereIsIsSaidOnceAndShown() {
        assertEquals(OsGuide.more.size, OsGuide.more.map { it.id }.toSet().size)
        OsGuide.more.forEach {
            assertTrue("${it.id} has no picture", it.scene != null || it.press != null)
            assertTrue("${it.id} doesn't say how", it.keys.isNotEmpty() || it.where != null)
            assertTrue("${it.id}: a name too long for its row", it.name.length <= 34)
        }
        // (numbered one after another, so "New" means what came since)
        assertEquals((1..OsGuide.NEWEST).toList(), OsGuide.more.map { it.since }.toSet().sorted())
    }

    @Test fun theFocusStaysOnAHomeWithFewApps() {
        for (n in 1..6) for (i in 0..40) {
            val f = MiniFocus.at(i * MiniFocus.BEAT + 0.1f).within(n)
            assertTrue(f.to in 0 until n && f.from in 0 until n)
        }
        // (nothing lit: an app that isn't on Home has the focus in the guide)
        assertEquals(-1, MiniFocus(0, -1, 1f).within(4).to)
    }

    @Test fun aLineInTheGuideIsNeverCut() {
        (OsGuide.looks.values + OsGuide.offered.map { it.says }).forEach { assertTrue("Too long for its line: $it", it.length <= 66) }
        // (the first press somebody tries is the one everybody knows)
        assertEquals(GuidePress.Arrow, GuidePress.entries.first())
    }

    @Test fun aWalkAlongTheRowGoesOneStepAtATime() {
        for (n in 0..40) {
            val f = MiniFocus.at(n * MiniFocus.BEAT + 0.1f)
            assertTrue(f.to in 0..3)
            if (n > 0) assertEquals(1, kotlin.math.abs(f.to - f.from))
        }
    }
}
