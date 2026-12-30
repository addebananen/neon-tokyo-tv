package com.lumera.app.livetv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update

/**
 * The TV guide for a screen that shows something of it. The guide stays in memory while one of
 * these is on the TV and half an hour after, no longer (a screen behind Home counted as one: the
 * film app opened once held the whole guide for weeks), and one let go of is read again as the
 * screen comes back, [afterMs] after it does: it was then empty until Live TV was opened (the
 * speed critic, round 22).
 */
@Composable
internal fun seenGuide(afterMs: Long = 0L): Map<String, List<Programme>> {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            LiveTv.showing.update { it + 1 }
            try {
                if (LiveTv.guideLetGo) {
                    delay(afterMs)
                    runCatching { LiveTv.load(context) }
                }
                awaitCancellation()
            } finally {
                LiveTv.showing.update { it - 1 }
            }
        }
    }
    return LiveTv.guide.collectAsState().value
}

/**
 * The guide as screens hold it, emptied in place when it is let go of: a screen behind Home stands
 * still, and keeps the guide it last drew until it is drawn again.
 */
internal class HeldGuide(@Volatile private var held: Map<String, List<Programme>>) : AbstractMap<String, List<Programme>>() {
    override val entries: Set<Map.Entry<String, List<Programme>>> get() = held.entries
    override val size: Int get() = held.size
    override fun isEmpty(): Boolean = held.isEmpty()
    override fun containsKey(key: String): Boolean = held.containsKey(key)
    override fun get(key: String): List<Programme>? = held[key]
    // (itself only: compared as a map, every channel's programmes would be, on the main thread)
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)

    fun letGo() { held = emptyMap() }
}
