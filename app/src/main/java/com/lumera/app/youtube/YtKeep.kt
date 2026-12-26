package com.lumera.app.youtube

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * What this TV keeps of YouTube, written away from the main thread: the lists (up to two thousand
 * songs, two hundred videos with their names) were made into text there at every like and every half
 * minute of a video (the speed critic, round 21).
 *
 * One lane, so a list's writes land in the order they were asked for, and of two waiting for the
 * same list only the newer is made. What is written is chosen when asked for: [write] holds copies,
 * and the preferences of whoever has the TV then (a guest or the owner).
 */
internal object YtKeep {
    private val lane = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val waiting = LinkedHashMap<String, () -> Unit>()
    private val writing = Any()

    /** [write] soon, instead of one still waiting under the same [name]. */
    fun later(name: String, write: () -> Unit) {
        val alone = synchronized(waiting) { waiting[name] = write; waiting.size == 1 }
        // (more than one waiting: whoever was begun for the first takes them all)
        if (alone) lane.launch { now() }
    }

    /** All that waits, written now: before a list is read again from its preferences, or let go. */
    fun now() {
        synchronized(writing) {
            while (true) {
                val next = synchronized(waiting) { waiting.keys.firstOrNull()?.let { waiting.remove(it) } } ?: return
                runCatching { next() }
            }
        }
    }
}
