package com.lumera.app.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks everyone at once and hands back all they answered, in the order they were asked. One that
 * fails counts as an empty answer.
 *
 * With [patienceMs] a silent one no longer holds the others back for its whole time-out: once that
 * long has gone, what has come is handed back as soon as it is [enough] (told of the answers, null
 * where one is still awaited). With [graceMs] too, the wait ends that long after the [best] answer is
 * in, whatever is left of the patience. [soFar] gets everything there is after each answer.
 */
internal suspend fun <T> gather(
    asks: List<suspend () -> List<T>>,
    patienceMs: Long? = null,
    enough: (List<List<T>?>) -> Boolean = { all -> all.any { !it.isNullOrEmpty() } },
    graceMs: Long? = null,
    best: (List<List<T>?>) -> Boolean = { false },
    soFar: (List<T>) -> Unit = {}
): List<T> = coroutineScope {
    val answers = arrayOfNulls<List<T>>(asks.size)
    fun now(): List<List<T>?> = synchronized(answers) { answers.toList() }
    val jobs = asks.mapIndexed { i, ask ->
        async {
            val answer = try {
                ask()
            } catch (_: TimeoutCancellationException) {
                emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            synchronized(answers) {
                answers[i] = answer
                soFar(answers.filterNotNull().flatten())
            }
        }
    }
    if (patienceMs == null) jobs.awaitAll()
    else {
        withTimeoutOrNull(patienceMs) {
            if (graceMs == null) jobs.awaitAll()
            else {
                while (jobs.any { it.isActive } && !best(now())) delay(50L)
                withTimeoutOrNull(graceMs) { jobs.awaitAll() }
            }
        }
        while (jobs.any { it.isActive } && !enough(now())) delay(100L)
        jobs.forEach { it.cancel() }
    }
    now().filterNotNull().flatten()
}
