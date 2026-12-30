package com.lumera.app.os

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: the asking behind buttons that show their choice at the press ([OsAtOnce] does the
 * showing too, for one value of one screen; this is for choices about many things, a like for each
 * video, a tick for each playlist). One request at a time for each key; pressed again meanwhile,
 * only the last wish goes after it, and nothing at all when that is what was just made true. Two
 * sent side by side ended on whichever happened to arrive last (the speed critic, round 25).
 *
 * Called on [scope]'s own thread (main); what was asked is finished also when its screen is left.
 */
class OsLastWish(private val scope: CoroutineScope) {
    private class Wish(val value: Any, val done: (Boolean?) -> Unit, val send: suspend () -> Boolean)

    private val next = HashMap<String, Wish>()
    private val busy = HashSet<String>()

    /** A newer wish for [key] waits to be sent: what the one under way does is not the last word. */
    @Synchronized
    fun waits(key: String): Boolean = next[key] != null

    @Synchronized
    private fun take(key: String): Wish? = next.remove(key) ?: null.also { busy.remove(key) }

    /**
     * Has [send] make [value] true for [key]. [done]: true, it was taken; false, refused; null, a
     * newer wish took its place before it was known.
     */
    fun ask(key: String, value: Any, done: (Boolean?) -> Unit = {}, send: suspend () -> Boolean) {
        val before: Wish?
        val first: Boolean
        synchronized(this) {
            before = next.put(key, Wish(value, done, send))
            first = busy.add(key)
        }
        before?.done?.invoke(null)
        if (!first) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                var made: Any? = null
                while (true) {
                    val wish = take(key) ?: break
                    val took = wish.value == made || try {
                        wish.send()
                    } catch (e: CancellationException) {
                        false
                    } catch (e: Exception) {
                        false
                    }
                    if (took) made = wish.value
                    wish.done(if (waits(key)) null else took)
                }
            }
        }
    }
}
