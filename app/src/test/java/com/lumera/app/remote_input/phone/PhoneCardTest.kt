package com.lumera.app.remote_input.phone

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the phone's lock screen is told of what the TV plays. */
class PhoneCardTest {
    private fun card(position: Long, on: Boolean = true, title: String = "Night Train"): JsonObject =
        JsonParser.parseString("""{"name":"TV","playing":{"title":"$title","on":$on,"position":$position,"speed":${if (on) 1 else 0}},"volume":{"level":9}}""").asJsonObject

    @Test fun `a film that plays on is no news`() {
        assertTrue(PhoneCard.same(card(60_000), card(90_400), 30_000))
        assertTrue(PhoneCard.same(card(60_000, on = false), card(60_000, on = false), 30_000))
    }

    @Test fun `a jump, a pause and another title are`() {
        assertFalse(PhoneCard.same(card(60_000), card(100_000), 30_000))
        assertFalse(PhoneCard.same(card(60_000), card(60_000, on = false), 0))
        assertFalse(PhoneCard.same(card(60_000), card(60_000, title = "Another"), 0))
        assertFalse(PhoneCard.same(null, card(0), 0))
    }

    @Test fun `youtube's large thumbnail is asked for first, the small one kept behind it`() {
        val small = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
        assertEquals(listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg", small), PhoneCard.larger(small))
        assertEquals(listOf("https://example.com/a.jpg"), PhoneCard.larger("https://example.com/a.jpg"))
    }

    /** The phones' apps work this out themselves (phone/android Box.kt, phone/ios Box.swift): it may not change here alone. */
    @Test fun `the proof is the one the phones expect`() {
        assertEquals("e49dc0ca3332130bbb39bf4511b1c1572f6775e31962b34329ccc012000173e9", PhoneCard.proof("testkey", "aaaaaaaaaaaaaaaa"))
    }
}
