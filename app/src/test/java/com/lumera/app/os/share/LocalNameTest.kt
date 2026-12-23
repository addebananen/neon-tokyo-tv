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

    /** A response from another device: [records] each (name, IPv4 address, ttl) in the answers. */
    private fun response(vararg records: Triple<String, ByteArray, Int>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
        w16(0); w16(0x8400); w16(0); w16(records.size); w16(0); w16(0)
        records.forEach { (name, addr, ttl) ->
            name.split('.').forEach { out.write(it.length); out.write(it.toByteArray()) }
            out.write(0); w16(1); w16(0x8001); w16(ttl ushr 16); w16(ttl and 0xFFFF); w16(4); out.write(addr)
        }
        return out.toByteArray()
    }

    private val other = byteArrayOf(192.toByte(), 168.toByte(), 1, 77)
    private val lower = byteArrayOf(192.toByte(), 168.toByte(), 1, 5)

    @Test
    fun `names after the first are numbered`() {
        assertEquals("neontokyo.local", LocalName.nameOf(1))
        assertEquals("neontokyo-2.local", LocalName.nameOf(2))
        assertEquals(1, LocalName.number("neontokyo.local"))
        assertEquals(3, LocalName.number("neontokyo-3.local"))
        assertEquals(1, LocalName.number("something.local"))
    }

    @Test
    fun `a probe asks everyone for the name and carries the record it would be`() {
        val p = LocalName.probe(ip, "neontokyo-2.local")
        assertEquals(0, u16(p, 2)) // a question
        assertEquals(1, u16(p, 4)); assertEquals(0, u16(p, 6)); assertEquals(1, u16(p, 8))
        val (q, qEnd) = LocalName.readName(p, p.size, 12)!!
        assertEquals("neontokyo-2.local", q)
        assertEquals(255, u16(p, qEnd)); assertEquals(1, u16(p, qEnd + 2))
        val (a, aEnd) = LocalName.readName(p, p.size, qEnd + 4)!!
        assertEquals("neontokyo-2.local", a)
        assertEquals(1, u16(p, aEnd)); assertEquals(1, u16(p, aEnd + 2)) // A, no cache flush in a probe
        assertArrayEquals(ip, p.copyOfRange(aEnd + 10, aEnd + 14))
        // (our own probe, heard back on the group, is no conflict)
        assertFalse(LocalName.conflicts(p, p.size, ip, "neontokyo-2.local", probing = true))
    }

    @Test
    fun `another device answering for the name is a conflict, our own answer and a goodbye are not`() {
        val theirs = response(Triple("neontokyo.local", other, 120))
        assertTrue(LocalName.conflicts(theirs, theirs.size, ip, "neontokyo.local", probing = true))
        assertTrue(LocalName.conflicts(theirs, theirs.size, ip, "NeonTokyo.local", probing = false))
        assertFalse(LocalName.conflicts(theirs, theirs.size, ip, "neontokyo-2.local", probing = true))
        val ours = response(Triple("neontokyo.local", ip, 120))
        assertFalse(LocalName.conflicts(ours, ours.size, ip, "neontokyo.local", probing = false))
        val bye = response(Triple("neontokyo.local", other, 0))
        assertFalse(LocalName.conflicts(bye, bye.size, ip, "neontokyo.local", probing = false))
        val among = response(Triple("printer.local", other, 120), Triple("neontokyo.local", other, 120))
        assertTrue(LocalName.conflicts(among, among.size, ip, "neontokyo.local", probing = false))
        assertFalse(LocalName.conflicts(theirs.copyOf(theirs.size - 2), theirs.size - 2, ip, "neontokyo.local", probing = false))
    }

    @Test
    fun `two boxes probing at once, the later address wins, and a held name isn't given up to a probe`() {
        val later = LocalName.probe(other, "neontokyo.local")
        val earlier = LocalName.probe(lower, "neontokyo.local")
        assertTrue(LocalName.conflicts(later, later.size, ip, "neontokyo.local", probing = true))
        assertFalse(LocalName.conflicts(earlier, earlier.size, ip, "neontokyo.local", probing = true))
        assertFalse(LocalName.conflicts(later, later.size, ip, "neontokyo.local", probing = false))
        // (a phone's remembered answer in its question, an old address of ours, is no conflict)
        val known = query(0, Triple("neontokyo.local", 1, 1)).let { q ->
            q.copyOf().also { it[7] = 1 } + response(Triple("neontokyo.local", other, 100)).copyOfRange(12, 12 + 31)
        }
        assertFalse(LocalName.conflicts(known, known.size, ip, "neontokyo.local", probing = true))
    }
}
