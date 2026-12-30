package com.lumera.app.data.repository

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GatherTest {
    private val quick: suspend () -> List<String> = { listOf("a", "b") }
    private val slow: suspend () -> List<String> = { delay(150); listOf("c") }
    private val broken: suspend () -> List<String> = { throw java.io.IOException("away") }
    private val hanging: suspend () -> List<String> = { delay(60_000); listOf("never") }

    @Test
    fun waitsForAllInTheOrderAsked() = runBlocking {
        assertEquals(listOf("c", "a", "b"), gather(listOf(slow, broken, quick)))
    }

    @Test
    fun aHangingOneIsLeftBehind() = runBlocking {
        val from = System.nanoTime()
        assertEquals(listOf("a", "b", "c"), gather(listOf(hanging, quick, slow), patienceMs = 400))
        assertTrue((System.nanoTime() - from) / 1_000_000 < 5_000)
    }

    @Test
    fun waitsPastItsPatienceUntilThereIsEnough() = runBlocking {
        // (nothing at first, then only the wrong one: the one asked for is waited for)
        assertEquals(listOf("c"), gather(listOf(broken, slow, hanging), patienceMs = 10))
        assertEquals(listOf("a", "b", "c"), gather(listOf(quick, slow, hanging), patienceMs = 10, enough = { it[1] != null }))
    }

    @Test
    fun tellsWhatHasComeSoFar() = runBlocking {
        val told = ArrayList<List<String>>()
        gather(listOf(slow, quick), soFar = { told += it })
        assertEquals(listOf(listOf("a", "b"), listOf("c", "a", "b")), told)
    }
}
