package com.lumera.app.data.subtitle

import com.lumera.app.domain.AddonSubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitlePickerTest {

    private fun sub(id: String, lang: String?, addon: String = "OpenSubtitles") =
        AddonSubtitle(id = id, url = "https://subs.invalid/$id.srt", lang = lang, addonName = addon)

    @Test
    fun reads_the_codes_addons_send() {
        assertEquals("sv", SubtitlePicker.baseLanguage("swe"))
        assertEquals("sv", SubtitlePicker.baseLanguage("sv-SE"))
        assertEquals("en", SubtitlePicker.baseLanguage("eng"))
        assertEquals("en", SubtitlePicker.baseLanguage("en_US"))
        assertEquals("en", SubtitlePicker.baseLanguage("English"))
        assertNull(SubtitlePicker.baseLanguage("nor"))
        assertNull(SubtitlePicker.baseLanguage(null))
    }

    @Test
    fun swedish_then_english_best_three_each() {
        val list = listOf(
            sub("e1", "eng"), sub("s1", "swe"), sub("f1", "fre"), sub("e2", "eng"), sub("s2", "swe"),
            sub("e3", "eng"), sub("e4", "eng"), sub("s3", "swe"), sub("s4", "swe")
        )
        assertEquals(listOf("s1", "s2", "s3", "e1", "e2", "e3"), SubtitlePicker.pick(list).map { it.id })
        assertEquals(setOf("sv", "en"), SubtitlePicker.pick(list).map { it.lang }.toSet())
    }

    @Test
    fun opensubtitles_comes_first_within_a_language() {
        val list = listOf(sub("other", "eng", addon = "Subsource"), sub("os", "eng"))
        assertEquals(listOf("os", "other"), SubtitlePicker.pick(list).map { it.id })
    }

    @Test
    fun one_file_shows_once() {
        val list = listOf(sub("a", "eng"), sub("a", "en", addon = "Other"))
        assertEquals(1, SubtitlePicker.pick(list).size)
    }

    @Test
    fun other_languages_when_none_in_swedish_or_english() {
        val list = listOf(
            sub("f1", "fre"), sub("s1", "spa", addon = "Subsource"), sub("s2", "spa"), sub("f2", "fre"),
            sub("f3", "fre"), sub("d1", "dut"), sub("p1", "pob"), sub("g1", "ger"), sub("x", null)
        )
        // the most offered first, each by its best file (OpenSubtitles first), four at most
        val picked = SubtitlePicker.pick(list)
        assertEquals(4, picked.size)
        assertEquals(listOf("f1", "s2"), picked.take(2).map { it.id })
        assertEquals("spa", picked[1].lang)
    }

    @Test
    fun no_other_languages_when_swedish_or_english_are_there() {
        val list = listOf(sub("f1", "fre"), sub("e1", "eng"))
        assertEquals(listOf("e1"), SubtitlePicker.pick(list).map { it.id })
    }
}
