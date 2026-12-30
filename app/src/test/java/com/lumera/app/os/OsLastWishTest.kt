package com.lumera.app.os

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsLastWishTest {

    @Test
    fun `one request at a time, and only the last wish after it`() = runBlocking {
        val last = OsLastWish(this)
        val gate = CompletableDeferred<Unit>()
        val sent = ArrayList<String>()
        val told = ArrayList<String>()
        last.ask("a", 1, { told += "1 $it" }) { sent += "1"; gate.await(); true }
        last.ask("a", 2, { told += "2 $it" }) { sent += "2"; true }
        last.ask("a", 3, { told += "3 $it" }) { sent += "3"; true }
        assertEquals(listOf("1"), sent)
        assertTrue(last.waits("a"))
        gate.complete(Unit)
        repeat(8) { yield() }
        assertEquals(listOf("1", "3"), sent)
        // the second never went, the first was overtaken before it was known, the third is the word
        assertEquals(listOf("2 null", "1 null", "3 true"), told)
        assertFalse(last.waits("a"))
    }

    @Test
    fun `on, off and on again while the first is under way sends once`() = runBlocking {
        val last = OsLastWish(this)
        val gate = CompletableDeferred<Unit>()
        val sent = ArrayList<Boolean>()
        val told = ArrayList<Boolean?>()
        for (on in listOf(true, false, true)) last.ask("a", on, { told += it }) { sent += on; gate.await(); true }
        gate.complete(Unit)
        repeat(8) { yield() }
        assertEquals(listOf(true), sent)
        assertEquals(listOf(null, null, true), told)
    }

    @Test
    fun `refused or thrown is told once, and the next press works`() = runBlocking {
        val last = OsLastWish(this)
        val told = ArrayList<Boolean?>()
        last.ask("a", true, { told += it }) { false }
        last.ask("a", true, { told += it }) { error("no network") }
        last.ask("a", true, { told += it }) { true }
        repeat(8) { yield() }
        assertEquals(listOf(false, false, true), told)
    }

    @Test
    fun `other things do not wait for each other`(): Unit = runBlocking {
        val last = OsLastWish(this)
        val gate = CompletableDeferred<Unit>()
        val sent = ArrayList<String>()
        last.ask("a", 1) { sent += "a"; gate.await(); true }
        last.ask("b", 1) { sent += "b"; true }
        assertEquals(listOf("a", "b"), sent)
        gate.complete(Unit)
    }
}
