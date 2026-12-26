package com.lumera.app.ui.player.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsPlainerSourceTest {

    private fun src(id: String, label: String, title: String? = null) =
        PlayerSourceOption(id = id, url = "http://x/$id", label = label, title = title)

    private val decode = "This box can't decode HEVC 10-bit 4K HDR10. A 1080p source without HDR usually works."

    @Test
    fun aPlain1080pSourceIsOfferedAfterTheDecoderGaveUp() {
        val list = listOf(
            src("a", "4K HDR", "Film.2160p.HDR.HEVC"),
            src("b", "1080p", "Film.1080p.HDR10.x265"),
            src("c", "1080p", "Film.1080p.WEB.x264")
        )
        assertEquals("c", osPlainerSource(decode, list, currentId = "a")?.id)
    }

    @Test
    fun theSourceThatFailedIsNeverOfferedAgain() {
        val list = listOf(src("c", "1080p", "Film.1080p.WEB.x264"))
        assertNull(osPlainerSource(decode, list, currentId = "c"))
    }

    @Test
    fun otherErrorsOfferNone() {
        val list = listOf(src("a", "4K"), src("c", "1080p", "Film.1080p.WEB.x264"))
        assertNull(osPlainerSource("This source's file is gone. Try another source.", list, currentId = "a"))
    }

    @Test
    fun theOlderWordsCountToo() {
        val list = listOf(src("a", "4K"), src("c", "1080p"))
        assertEquals("c", osPlainerSource("The TV can't play this video's format. A 1080p source without HDR or Dolby Vision usually works.", list, "a")?.id)
    }
}
