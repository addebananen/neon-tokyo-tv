package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHandTest {
    @Test
    fun `the first phone turns the middle card, the next the ones beside it`() {
        val n = WatchHand.cards(0)
        assertEquals(5, n)
        assertEquals(0f, WatchHand.place(0, n).across, 0.001f)
        assertTrue(WatchHand.place(1, n).across < 0f && WatchHand.place(2, n).across > 0f)
        assertEquals((0 until n).map { WatchHand.place(it, n).across }.toSet().size, n)
    }

    @Test
    fun `the hand fills its room and no more`() {
        for (n in 5..6) {
            val w = WatchHand.width(400f, n)
            val far = (0 until n).maxOf { WatchHand.place(it, n).across } * w + w / 2f
            assertEquals(200f, far, 0.5f)
        }
    }

    @Test
    fun `a phone keeps its card when another leaves, and the freed one is taken next`() {
        var held = WatchHand.deal(emptyMap(), listOf(0, 1, 2))
        assertEquals(mapOf(0 to 0, 1 to 1, 2 to 2), held)
        held = WatchHand.deal(held, listOf(0, 2))
        assertEquals(mapOf(0 to 0, 2 to 2), held)
        held = WatchHand.deal(held, listOf(0, 2, 3))
        assertEquals(1, held[3])
    }

    @Test
    fun `the seventh phone has no card`() {
        val held = WatchHand.deal(emptyMap(), (0..7).toList())
        assertEquals(6, held.size)
        assertEquals((0..5).toSet(), held.values.toSet())
    }

    @Test
    fun `stars stand inside the sky and apart`() {
        val all = (0..5).flatMap { s -> (0 until WatchHand.STARS).map { WatchHand.star(s, it) } }
        assertTrue(all.all { (x, y) -> x in 0f..1f && y in 0f..1f })
        assertEquals(all.size, all.toSet().size)
    }
}
