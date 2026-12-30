package com.lumera.app.os

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsAtOnceTest {

    @Test
    fun `the press shows before the work is done and stands until the truth agrees`() = runBlocking {
        val truth = MutableStateFlow(false)
        val gate = CompletableDeferred<Unit>()
        val o = OsAtOnce(this, truth, settleMs = 60_000)
        o.ask(true) { gate.await(); true }
        assertEquals(true, o.shown.first())
        gate.complete(Unit)
        repeat(5) { yield() }
        // the work is done, the database has not said so yet: the mark does not blink back
        assertEquals(true, o.shown.first())
        assertEquals(true, o.wished)
        truth.value = true
        repeat(5) { yield() }
        assertNull(o.wished)
        assertEquals(true, o.shown.first())
    }

    @Test
    fun `refused goes back and says so once`() = runBlocking {
        val truth = MutableStateFlow(false)
        var said = 0
        val o = OsAtOnce(this, truth)
        o.ask(true, failed = { said++ }) { delay(5); false }
        assertEquals(true, o.shown.first())
        delay(40)
        assertEquals(false, o.shown.first())
        assertEquals(1, said)
    }

    @Test
    fun `thrown counts as refused and the next press works`() = runBlocking {
        val truth = MutableStateFlow(false)
        var said = 0
        val o = OsAtOnce(this, truth, settleMs = 1)
        o.ask(true, failed = { said++ }) { error("no network") }
        assertEquals(1, said)
        assertEquals(false, o.shown.first())
        o.ask(true, failed = { said++ }) { truth.value = it; true }
        assertEquals(true, o.shown.first())
        assertEquals(1, said)
    }

    @Test
    fun `pressed again meanwhile only the last wish is sent`() = runBlocking {
        val truth = MutableStateFlow(false)
        val sent = mutableListOf<Boolean>()
        val gate = CompletableDeferred<Unit>()
        val o = OsAtOnce(this, truth, settleMs = 5)
        val work: suspend (Boolean) -> Boolean = { v -> sent += v; if (sent.size == 1) gate.await(); truth.value = v; true }
        o.ask(true, work = work)
        o.ask(false, work = work)
        o.ask(true, work = work)
        o.ask(false, work = work)
        assertEquals(false, o.shown.first())
        gate.complete(Unit)
        delay(40)
        assertEquals(listOf(true, false), sent)
        assertEquals(false, o.shown.first())
    }

    @Test
    fun `turned round and back while the work runs sends nothing more`() = runBlocking {
        val truth = MutableStateFlow(false)
        val sent = mutableListOf<Boolean>()
        val gate = CompletableDeferred<Unit>()
        val o = OsAtOnce(this, truth, settleMs = 5)
        val work: suspend (Boolean) -> Boolean = { v -> sent += v; gate.await(); truth.value = v; true }
        o.ask(true, work = work)
        o.ask(false, work = work)
        o.ask(true, work = work)
        gate.complete(Unit)
        delay(40)
        assertEquals(listOf(true), sent)
        assertEquals(true, o.shown.first())
    }

    @Test
    fun `what was asked is finished also when the screen is left`() = runBlocking {
        val screen = CoroutineScope(coroutineContext + Job())
        val truth = MutableStateFlow(false)
        val gate = CompletableDeferred<Unit>()
        val o = OsAtOnce(screen, truth)
        o.ask(true) { gate.await(); truth.value = it; true }
        screen.cancel()
        gate.complete(Unit)
        delay(20)
        assertTrue(truth.value)
    }

    @Test
    fun `a fetch under way is shared and what gave nothing is asked again`() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        var asked = 0
        var clock = 0L
        val gate = CompletableDeferred<Unit>()
        val a = OsAhead<String, String>(scope, forMs = 100, clock = { clock }) { k ->
            asked++
            if (k == "none") null else { gate.await(); "$k!" }
        }
        a.want("x")
        a.want("x")
        delay(5)
        assertNull(a.ready("x"))
        gate.complete(Unit)
        assertEquals("x!", a.get("x"))
        assertEquals("x!", a.ready("x"))
        assertEquals("x!", a.get("x"))
        assertEquals(1, asked)
        assertNull(a.get("none"))
        assertNull(a.get("none"))
        assertEquals(3, asked)
        clock = 500
        assertEquals("x!", a.get("x"))
        assertEquals(4, asked)
        scope.cancel()
    }

    @Test
    fun `only where the focus rests is anything asked for`() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val asked = mutableListOf<String>()
        val r = OsRested(scope, afterMs = 30)
        listOf("a", "b", "c").forEach { k -> r.on(k) { asked += k }; delay(5) }
        r.on("c") { asked += "again" }
        delay(80)
        assertEquals(listOf("c"), asked)
        r.on("d") { asked += "d" }
        r.on(null) { }
        delay(60)
        assertEquals(listOf("c"), asked)
        scope.cancel()
    }
}
