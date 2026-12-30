package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The part of a clip a phone asks for: Safari plays a video only from a server that answers in parts. */
class ByteRangeTest {
    @Test
    fun aPartIsReadAsAsked() {
        assertEquals(0L..1L, ByteRange.of("bytes=0-1", 1_000))
        assertEquals(500L..999L, ByteRange.of("bytes=500-", 1_000))
        assertEquals(900L..999L, ByteRange.of("bytes=-100", 1_000))
        assertEquals(0L..999L, ByteRange.of("bytes=-5000", 1_000))
        assertEquals(10L..999L, ByteRange.of("bytes=10-9999", 1_000))
    }

    @Test
    fun whatCannotBeServedIsNoPart() {
        assertNull(ByteRange.of(null, 1_000))
        assertNull(ByteRange.of("bytes=1000-", 1_000))
        assertNull(ByteRange.of("bytes=5-2", 1_000))
        assertNull(ByteRange.of("bytes=0-1,5-6", 1_000))
        assertNull(ByteRange.of("items=0-1", 1_000))
        assertNull(ByteRange.of("bytes=0-", 0))
    }
}
