package app.karmugil.trending.data

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * e7a43c1 cancelled the shared deferred when the first caller was cancelled,
 * so WatchWorker / other waiters failed with CancellationException.
 */
class InFlightRequestsTest {
    @Test
    fun cancellingFirstWaiterDoesNotFailSecond() = runBlocking {
        val gate = InFlightRequests<String>()
        val started = AtomicInteger(0)
        val finished = AtomicInteger(0)

        val owner = async {
            gate.run("url") {
                started.incrementAndGet()
                delay(80)
                finished.incrementAndGet()
                "body"
            }
        }
        // Let the owner register the in-flight deferred.
        while (!gate.isInFlight("url")) {
            yield()
        }
        val waiter = async {
            gate.run("url") { error("must share owner work") }
        }
        owner.cancelAndJoin()
        assertEquals("body", waiter.await())
        assertEquals(1, started.get())
        assertEquals(1, finished.get())
    }

    @Test
    fun concurrentCallersShareOneBlock() = runBlocking {
        val gate = InFlightRequests<Int>()
        val runs = AtomicInteger(0)
        val a = async {
            gate.run("k") {
                runs.incrementAndGet()
                delay(40)
                7
            }
        }
        val b = async {
            // Small delay so a becomes owner first.
            delay(5)
            gate.run("k") {
                runs.incrementAndGet()
                99
            }
        }
        assertEquals(7, a.await())
        assertEquals(7, b.await())
        assertEquals(1, runs.get())
    }

    @Test
    fun failureIsPropagatedToWaiters() = runBlocking {
        supervisorScope {
            val gate = InFlightRequests<String>()
            val owner = async {
                gate.run("x") {
                    delay(20)
                    error("boom")
                }
            }
            while (!gate.isInFlight("x")) yield()
            val waiter = async { gate.run("x") { "nope" } }
            val waiterEx = runCatching { waiter.await() }.exceptionOrNull()
            val ownerEx = runCatching { owner.await() }.exceptionOrNull()
            assertTrue(waiterEx is IllegalStateException && waiterEx.message == "boom")
            assertTrue(ownerEx is IllegalStateException && ownerEx.message == "boom")
        }
    }
}
