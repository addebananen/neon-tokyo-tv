package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsAppNoticesTest {
    private fun seen(
        pkg: String = "com.plexapp.android",
        own: Boolean = false,
        ongoing: Boolean = false,
        category: String? = null,
        importance: Int = 3,
        title: String? = "Download finished",
        text: String? = "Dune: Part Two is ready",
        alertOnce: Boolean = false,
        media: Boolean = false
    ) = OsAppNotices.Seen(pkg, own, ongoing, groupSummary = false, media = media, category = category, importance = importance, title = title, text = text, alertOnce = alertOnce)

    @Test
    fun `a person's notification from another app is kept and comes as a banner`() {
        assertTrue(OsAppNotices.keeps(seen()))
        assertTrue(OsAppNotices.banners(seen(), quiet = false, again = false))
    }

    @Test
    fun `players, running work, the system and the box's own never show`() {
        assertFalse(OsAppNotices.keeps(seen(own = true)))
        assertFalse(OsAppNotices.keeps(seen(ongoing = true)))
        assertFalse(OsAppNotices.keeps(seen(media = true)))
        assertFalse(OsAppNotices.keeps(seen(category = "transport")))
        assertFalse(OsAppNotices.keeps(seen(category = "progress")))
        assertFalse(OsAppNotices.keeps(seen(pkg = "com.android.systemui")))
        assertFalse(OsAppNotices.keeps(seen(importance = 1)))
        assertFalse(OsAppNotices.keeps(seen(title = " ", text = null)))
    }

    @Test
    fun `quiet ones are kept without a banner`() {
        assertTrue(OsAppNotices.keeps(seen(importance = 2)))
        assertFalse(OsAppNotices.banners(seen(importance = 2), quiet = false, again = false))
        assertFalse(OsAppNotices.banners(seen(), quiet = true, again = false))
        assertFalse(OsAppNotices.banners(seen(alertOnce = true), quiet = false, again = true))
        assertTrue(OsAppNotices.banners(seen(alertOnce = false), quiet = false, again = true))
    }

    @Test
    fun `a notice's button is one a TV can press, with words, somewhere to go and no typed reply`() {
        val buttons = listOf<Triple<CharSequence?, Boolean, Boolean>>(
            Triple("Reply", true, true),
            Triple("Watch now", true, false),
            Triple("Later", true, false),
            Triple(null, true, false),
            Triple("Gone", false, false)
        )
        assertEquals(listOf(1), OsAppNotices.pressable(buttons))
        assertEquals(emptyList<Int>(), OsAppNotices.pressable(buttons.take(1)))
    }
}
