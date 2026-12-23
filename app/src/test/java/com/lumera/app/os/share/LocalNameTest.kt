package com.lumera.app.os.share

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNameTest {
    private val ip = byteArrayOf(192.toByte(), 168.toByte(), 1, 20)

    /** A query as a phone sends it: [id], then each (name, type, class). */
    private fun query(id: Int, vararg qs: Triple<String, Int, Int>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
        w16(id); w16(0); w16(qs.size); w16(0); w16(0); w16(0)
        qs.forEach { (name, type, cls) ->
            name.split('.').forEach { out.write(it.length); out.write(it.toByteArray()) }
            out.write(0); w16(type); w16(cls)
        }
        return out.toByteArray()
    }

    private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF shl 8) or (b[i + 1].toInt() and 0xFF)

    @Test
    fun `a phone asking for the name gets the box's address, to everyone`() {
        val q = query(0, Triple("neontokyo.local", 1, 1))
        val r = LocalName.answer(q, q.size, ip, legacy = false)
        assertNotNull(r)
        val b = r!!.bytes
        assertFalse(r.unicast)
        assertEquals(0, u16(b, 0))
        assertEquals(0x8400, u16(b, 2))
        assertEquals(0, u16(b, 4)) // no question in a multicast answer
        assertEquals(1, u16(b, 6))
        val (name, end) = LocalName.readName(b, b.size, 12)!!
        assertEquals("neontokyo.local", name)
        assertEquals(1, u16(b, end))
        assertEquals(0x8001, u16(b, end + 2)) // cache-flush: this is the only address
        assertEquals(120, u16(b, end + 6))
        assertEquals(4, u16(b, end + 8))
        assertArrayEquals(ip, b.copyOfRange(end + 10, end + 14))
    }

    @Test
    fun `other names, AAAA and answers are left alone`() {
        listOf(
            query(0, Triple("printer.local", 1, 1)),
            query(0, Triple("neontokyo.local", 28, 1)),
            query(0, Triple("_airplay._tcp.local", 12, 1)),
        ).forEach { assertNull(LocalName.answer(it, it.size, ip, legacy = false)) }
        val asAnswer = query(0, Triple("neontokyo.local", 1, 1)).also { it[2] = 0x84.toByte() }
        assertNull(LocalName.answer(asAnswer, asAnswer.size, ip, legacy = false))
        assertNull(LocalName.answer(ByteArray(5), 5, ip, legacy = false))
    }

    @Test
    fun `any case, ANY and a QU question, and a plain resolver gets its id and question back`() {
        val qu = query(0, Triple("_raop._tcp.local", 12, 1), Triple("NeonTokyo.local", 255, 0x8001))
        val r = LocalName.answer(qu, qu.size, ip, legacy = false)!!
        assertTrue(r.unicast)
        val legacy = query(0x1234, Triple("neontokyo.local", 1, 1))
        val l = LocalName.answer(legacy, legacy.size, ip, legacy = true)!!
        assertTrue(l.unicast)
        assertEquals(0x1234, u16(l.bytes, 0))
        assertEquals(1, u16(l.bytes, 4))
        val (_, qEnd) = LocalName.readName(l.bytes, l.bytes.size, 12)!!
        val (_, aEnd) = LocalName.readName(l.bytes, l.bytes.size, qEnd + 4)!!
        assertEquals(0x0001, u16(l.bytes, aEnd + 2)) // no cache-flush for a plain resolver
        assertEquals(10, u16(l.bytes, aEnd + 6))
    }

    @Test
    fun `names through a pointer and broken packets`() {
        // second question "neontokyo" + pointer to ".local" of the first
        val out = java.io.ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0))
        out.write(byteArrayOf(3) + "abc".toByteArray() + byteArrayOf(5) + "local".toByteArray() + byteArrayOf(0, 0, 1, 0, 1))
        out.write(byteArrayOf(9) + "neontokyo".toByteArray() + byteArrayOf(0xC0.toByte(), 16, 0, 1, 0, 1))
        val q = out.toByteArray()
        assertNotNull(LocalName.answer(q, q.size, ip, legacy = false))
        val loop = byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0xC0.toByte(), 12, 0, 1, 0, 1)
        assertNull(LocalName.answer(loop, loop.size, ip, legacy = false))
        val cut = query(0, Triple("neontokyo.local", 1, 1)).let { it.copyOf(it.size - 3) }
        assertNull(LocalName.answer(cut, cut.size, ip, legacy = false))
    }

    @Test
    fun `the goodbye keeps the name for no time`() {
        val g = LocalName.announcement(ip, ttl = 0)
        assertEquals(0x8400, u16(g, 2))
        assertEquals(1, u16(g, 6))
        val (_, end) = LocalName.readName(g, g.size, 12)!!
        assertEquals(0, u16(g, end + 4)); assertEquals(0, u16(g, end + 6))
    }
}
