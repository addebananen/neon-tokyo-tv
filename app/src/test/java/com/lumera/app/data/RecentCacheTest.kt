package com.lumera.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentCacheTest {
    private var now = 0L
    private val cache = RecentCache<String, Int>(most = 3, forMs = 100) { now }

    @Test fun `the ones used last stay`() {
        cache["a"] = 1; cache["b"] = 2; cache["c"] = 3
        assertEquals(1, cache["a"])
        cache["d"] = 4
        assertNull(cache["b"])
        assertEquals(1, cache["a"])
        assertEquals(3, cache["c"])
        assertEquals(4, cache["d"])
    }

    @Test fun `an entry is looked up again after its time however often it is used`() {
        cache["a"] = 1
        now = 99; assertEquals(1, cache["a"])
        now = 100; assertNull(cache["a"])
        cache["a"] = 2
        now = 150; assertEquals(2, cache["a"])
    }
}
