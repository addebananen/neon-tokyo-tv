package com.lumera.app.os.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryWaitTest {
    @Test fun `waits longer each time, a minute at most, and short again once it worked`() {
        val wait = RetryWait()
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L), List(7) { wait.nextMs() })
        wait.worked()
        assertEquals(2_000L, wait.nextMs())
    }

    @Test fun `a poke ends the wait at once, also one that came before it`() {
        val wait = RetryWait()
        wait.poke()
        val from = System.nanoTime()
        wait.await()
        val thread = Thread { wait.await() }.apply { start() }
        Thread.sleep(50)
        wait.poke()
        thread.join(1_500)
        assertTrue(!thread.isAlive)
        assertTrue((System.nanoTime() - from) / 1_000_000 < 1_900)
    }
}
