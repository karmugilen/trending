package app.karmugil.trending.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

/**
 * Unauthenticated GitHub Search allows 10 requests a minute, and a short burst
 * gets a 403 even under that. The on-screen feed may use two calls back to
 * back (Rising, then New). Everything after that is spaced out, and a 403
 * pauses the queue until the reset instead of firing the rest of the prefetch.
 */
internal class GithubSearchGate {
    private val lock = Mutex()
    private val starts = ArrayDeque<Long>()
    private val blockedUntilMs = AtomicLong(0)

    /**
     * Wait for a turn. Returns null when the caller may send the request.
     * Returns a retry delay, in seconds, when the queue is paused longer than
     * the caller should block — the caller should surface the limit and not hit the network.
     */
    suspend fun beforeCall(patienceMs: Long = UI_PATIENCE_MS): Long? {
        while (true) {
            val step = lock.withLock {
                val now = System.currentTimeMillis()
                prune(now)
                when (val decision = githubSearchPace(now, starts, blockedUntilMs.get(), patienceMs)) {
                    is GithubPace.Go -> {
                        starts.addLast(now)
                        null
                    }
                    is GithubPace.Wait -> decision.waitMs
                    is GithubPace.Stop -> -decision.retryAfterSec
                }
            }
            when {
                step == null -> return null
                step < 0L -> return -step
                else -> delay(step.coerceIn(MIN_SLEEP_MS, patienceMs))
            }
        }
    }

    /** Pause later search calls. [retryAfterSec] null means a minute. */
    fun noteLimited(retryAfterSec: Long?) {
        val pauseMs = (retryAfterSec ?: DEFAULT_PAUSE_SEC).coerceIn(1L, MAX_PAUSE_SEC) * 1000L
        val until = System.currentTimeMillis() + pauseMs
        blockedUntilMs.updateAndGet { current -> maxOf(current, until) }
    }

    private fun prune(now: Long) {
        while (starts.isNotEmpty() && now - starts.first() >= WINDOW_MS) starts.removeFirst()
    }

    companion object {
        const val UI_PATIENCE_MS = 12_000L
        const val WINDOW_MS = 60_000L
        const val MAX_PER_WINDOW = 8
        const val FREE_BURST = 2
        const val MIN_GAP_MS = 6_000L
        private const val MIN_SLEEP_MS = 50L
        private const val DEFAULT_PAUSE_SEC = 60L
        private const val MAX_PAUSE_SEC = 90L
    }
}

/** What the next Search call should do. */
internal sealed class GithubPace {
    data object Go : GithubPace()
    data class Wait(val waitMs: Long) : GithubPace()
    data class Stop(val retryAfterSec: Long) : GithubPace()
}

/**
 * Pure pacing decision. [starts] must already be inside the last minute, oldest first.
 * The first [GithubSearchGate.FREE_BURST] calls in a window go immediately so the
 * open tab is not delayed. Later calls keep a gap. A long pause fails fast.
 */
internal fun githubSearchPace(
    nowMs: Long,
    starts: Collection<Long>,
    blockedUntilMs: Long,
    patienceMs: Long = GithubSearchGate.UI_PATIENCE_MS,
    maxPerWindow: Int = GithubSearchGate.MAX_PER_WINDOW,
    windowMs: Long = GithubSearchGate.WINDOW_MS,
    freeBurst: Int = GithubSearchGate.FREE_BURST,
    minGapMs: Long = GithubSearchGate.MIN_GAP_MS,
): GithubPace {
    val blockedFor = blockedUntilMs - nowMs
    if (blockedFor > 0L) return waitOrStop(blockedFor, patienceMs)
    if (starts.size >= maxPerWindow) {
        val oldest = starts.minOrNull() ?: nowMs
        return waitOrStop(windowMs - (nowMs - oldest), patienceMs)
    }
    if (starts.size >= freeBurst) {
        val latest = starts.maxOrNull() ?: nowMs
        val gap = minGapMs - (nowMs - latest)
        if (gap > 0L) return waitOrStop(gap, patienceMs)
    }
    return GithubPace.Go
}

private fun waitOrStop(waitMs: Long, patienceMs: Long): GithubPace {
    val wait = waitMs.coerceAtLeast(1L)
    return if (wait > patienceMs) {
        GithubPace.Stop(((wait + 999L) / 1000L).coerceAtLeast(1L))
    } else {
        GithubPace.Wait(wait)
    }
}
