package com.lumera.app.os

import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OsSurviveTest {
    private fun fault() = IllegalStateException("x")
    private fun onMain() = fault().apply { addSuppressed(RuntimeException("[StandaloneCoroutine{Cancelling}@1, Dispatchers.Main.immediate]")) }
    private fun compose() = fault().apply { addSuppressed(RuntimeException("[BroadcastFrameClock@1, StandaloneCoroutine{Cancelling}@2, AndroidUiDispatcher@3]")) }

    @Test fun `a background thread or coroutine ends alone`() {
        assertTrue(OsSurvive.keeps(main = false, looper = false, ends = true, e = fault()))
        assertTrue(OsSurvive.keeps(main = false, looper = false, ends = false, e = fault()))
        assertTrue(OsSurvive.keeps(main = false, looper = true, ends = false, e = fault()))
    }

    @Test fun `a thread with a queue takes the process with it`() {
        assertFalse(OsSurvive.keeps(main = false, looper = true, ends = true, e = fault()))
    }

    @Test fun `on main only a coroutine of the app's own ends alone`() {
        assertTrue(OsSurvive.keeps(main = true, looper = true, ends = false, e = onMain()))
        assertFalse(OsSurvive.keeps(main = true, looper = true, ends = true, e = onMain()))
        assertFalse(OsSurvive.keeps(main = true, looper = true, ends = false, e = compose()))
        assertFalse(OsSurvive.keeps(main = true, looper = true, ends = false, e = fault()))
    }

    @Test fun `work a screen launched takes the process with it on any thread`() {
        val worker = fault().apply { addSuppressed(RuntimeException("[androidx.compose.runtime.PausableMonotonicFrameClock@1, StandaloneCoroutine{Cancelling}@2, Dispatchers.IO]")) }
        assertFalse(OsSurvive.keeps(main = false, looper = false, ends = false, e = worker))
        val onMain = fault().apply { addSuppressed(RuntimeException("[androidx.compose.runtime.BroadcastFrameClock@1, StandaloneCoroutine{Cancelling}@2, Dispatchers.Main]")) }
        assertFalse(OsSurvive.keeps(main = true, looper = true, ends = false, e = onMain))
    }

    @Test fun `a fault that keeps coming back ends the process in the end`() {
        val faults = ArrayDeque<Long>()
        for (i in 1..OsSurvive.LOOPING) assertTrue(OsSurvive.again(faults, i * 100L, fault(), OsSurvive.LOOPING))
        assertFalse(OsSurvive.again(faults, 4_000L, fault(), OsSurvive.LOOPING))
    }

    @Test fun `out of memory is never lived through`() {
        assertFalse(OsSurvive.keeps(main = false, looper = false, ends = true, e = OutOfMemoryError()))
        assertFalse(OsSurvive.keeps(main = false, looper = false, ends = true, e = RuntimeException(OutOfMemoryError())))
    }

    @Test fun `a queue goes on after a fault but not after five in a minute`() {
        val faults = ArrayDeque<Long>()
        for (i in 1..5) assertTrue(OsSurvive.again(faults, i * 1_000L, fault()))
        assertFalse(OsSurvive.again(faults, 6_000L, fault()))
        assertTrue(OsSurvive.again(faults, 120_000L, fault()))
        assertFalse(OsSurvive.again(faults, 121_000L, OutOfMemoryError()))
    }

    /** The two ways an exception really arrives, and that a coroutine's names its dispatcher. */
    @Test fun `a thread's end and a coroutine's are told apart`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        val got = java.util.concurrent.ConcurrentHashMap<String, Pair<Boolean, String>>()
        val both = CountDownLatch(2)
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, e ->
                got[e.message.orEmpty()] = OsSurvive.ends(Thread.currentThread().stackTrace) to e.suppressed.joinToString()
                both.countDown()
            }
            Thread { error("thread") }.start()
            CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("told")).launch { error("coroutine") }
            assertTrue(both.await(10, TimeUnit.SECONDS))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        assertEquals(true, got["thread"]?.first)
        assertEquals(false, got["coroutine"]?.first)
        assertTrue(got["coroutine"]?.second.orEmpty().contains("Dispatchers.IO"))
    }
}
