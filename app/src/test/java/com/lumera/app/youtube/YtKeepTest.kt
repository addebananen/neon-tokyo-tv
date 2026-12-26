package com.lumera.app.youtube

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is kept of YouTube, written on a lane of its own: in order, the newest of each list, none forgotten. */
class YtKeepTest {
    @Test fun `of two waiting for the same list only the newer is written`() {
        val wrote = java.util.Collections.synchronizedList(mutableListOf<String>())
        val busy = CountDownLatch(1)
        val begun = CountDownLatch(1)
        YtKeep.later("first") { begun.countDown(); busy.await(5, TimeUnit.SECONDS); wrote += "first" }
        assertTrue(begun.await(5, TimeUnit.SECONDS))
        YtKeep.later("liked") { wrote += "liked 1" }
        YtKeep.later("saved") { wrote += "saved" }
        YtKeep.later("liked") { wrote += "liked 2" }
        busy.countDown()
        YtKeep.now()
        assertEquals(listOf("first", "liked 2", "saved"), wrote.toList())
    }

    @Test fun `now has written all that was asked for before it`() {
        val wrote = java.util.Collections.synchronizedList(mutableListOf<Int>())
        repeat(500) { i -> YtKeep.later("list $i") { wrote += i } }
        YtKeep.now()
        assertEquals((0 until 500).toList(), wrote.toList().sorted())
    }

    @Test fun `one that fails leaves the next to be written`() {
        var wrote = false
        YtKeep.later("bad") { error("a full disk") }
        YtKeep.later("good") { wrote = true }
        YtKeep.now()
        assertTrue(wrote)
    }
}
