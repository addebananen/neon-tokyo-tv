package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.OutputStream

class RoomGuardTest {
    private class Count : OutputStream() {
        var n = 0L
        override fun write(b: Int) { n++ }
        override fun write(b: ByteArray, off: Int, len: Int) { n += len }
    }

    @Test
    fun `stops before the box is full`() {
        val mb = 1024L * 1024
        var free = 100 * mb
        val file = Count()
        val piece = ByteArray(64 * 1024)
        val guard = RoomGuard(file, keep = 40 * mb) { free - file.n }
        assertThrows(RoomGuard.Full::class.java) { repeat(10_000) { guard.write(piece, 0, piece.size) } }
        // (at the first look with less than 40 MB left: 64 MB in)
        assertEquals(64 * mb, file.n)
        free = 10_000 * mb
        repeat(1000) { guard.write(piece, 0, piece.size) }
    }
}
