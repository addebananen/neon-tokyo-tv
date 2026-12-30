package com.lumera.app.os

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Neon Tokyo OS: a choice shown as made at the press, while the work behind it is done (Adrian,
 * 30 December: every button answers at once). [shown] is what the screen draws: the wish from the
 * moment of the press, the [truth] otherwise. The rules every such button follows are kept here:
 *
 * - the wish shows in the same frame, before anything is written or sent;
 * - one piece of work at a time: pressed again meanwhile, only the last wish is sent after it,
 *   and nothing at all when the last wish is what the work under way already does;
 * - refused, the screen goes back to what is true and [ask]'s `failed` says so, once;
 * - done, the wish stands until the truth has caught up ([settleMs] at the longest), so the mark
 *   never blinks back between the answer and the database's own news;
 * - what was asked is finished also when its screen is left.
 *
 * For one value owned by one screen or player; [ask] is called on the main thread.
 */
class OsAtOnce<T>(
    private val scope: CoroutineScope,
    private val truth: Flow<T>,
    private val settleMs: Long = 4_000L
) {
    /** One press: compared as itself, so the same value wished twice is two wishes. */
    private class Wish<T>(val value: T)

    private val wish = MutableStateFlow<Wish<T>?>(null)
    private var working = false

    /** What the screen draws. */
    val shown: Flow<T> = combine(truth, wish) { t, w -> if (w != null) w.value else t }.distinctUntilChanged()

    /** The wish not yet true, if any: what a press on a toggle turns round rather than the truth. */
    val wished: T? get() = wish.value?.value

    /**
     * Shows [value] now and has [work] make it true: true when it was taken. [failed] is called
     * when it was not, or threw, once the screen has gone back.
     */
    fun ask(value: T, failed: () -> Unit = {}, work: suspend (T) -> Boolean) {
        wish.value = Wish(value)
        if (working) return
        working = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var asked = wish.value
            withContext(NonCancellable) {
                try {
                    while (asked != null) {
                        val now = asked!!
                        val took = try {
                            work(now.value)
                        } catch (e: CancellationException) {
                            false
                        } catch (e: Exception) {
                            false
                        }
                        val last = wish.value
                        when {
                            // (wished again meanwhile: the last wish goes next, also after a refusal,
                            // unless it is what was just made true)
                            last !== now && last != null && !(took && last.value == now.value) -> asked = last
                            took -> asked = null
                            else -> {
                                wish.value = null
                                asked = null
                                failed()
                            }
                        }
                    }
                } finally {
                    working = false
                }
            }
            // The truth catches up behind it: the wish lets go once they agree, or in a while
            val stands = wish.value ?: return@launch
            withTimeoutOrNull(settleMs) { truth.firstOrNull { it == stands.value } }
            wish.compareAndSet(stands, null)
        }
    }
}
