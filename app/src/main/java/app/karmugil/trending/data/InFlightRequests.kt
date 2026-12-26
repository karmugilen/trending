package app.karmugil.trending.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Single-flight map: concurrent [run] calls with the same key share one [block].
 * Cancelling one waiter does not cancel the shared work or other waiters.
 * The owner runs [block] under [NonCancellable] so a tab change cannot abort
 * a request that WatchWorker (or another screen) is still waiting on.
 */
internal class InFlightRequests<T> {
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<T>>()

    suspend fun run(key: String, block: suspend () -> T): T {
        while (true) {
            coroutineContext.ensureActive()
            val existing = inFlight[key]
            if (existing != null) {
                return existing.await()
            }
            val created = CompletableDeferred<T>()
            val winner = inFlight.putIfAbsent(key, created)
            if (winner != null) {
                return winner.await()
            }
            try {
                val value = withContext(NonCancellable) { block() }
                created.complete(value)
                return value
            } catch (e: Throwable) {
                // If we already completed successfully, a later CancellationException
                // from the cancelled owner must not fail waiters.
                if (!created.isCompleted) {
                    created.completeExceptionally(e)
                }
                throw e
            } finally {
                inFlight.remove(key, created)
            }
        }
    }

    fun isInFlight(key: String): Boolean = inFlight.containsKey(key)
}
