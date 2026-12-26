package app.karmugil.trending.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A non-2xx answer. [retryAfterSec] comes from Retry-After or GitHub's rate limit reset, when sent. */
class HttpStatusException(val code: Int, val retryAfterSec: Long? = null) : IOException("http $code")

private const val GITHUB_SEARCH = "https://api.github.com/search"

/**
 * One shared HTTP client for the screen and the background worker, so they
 * share connections. URLs come from TrendingCore.hnUrl / ghUrl.
 *
 * Concurrent callers of the same URL share one in-flight request. Successful
 * responses keep ETag / Last-Modified so a later poll can send conditional
 * headers and reuse the body on HTTP 304.
 */
class FeedClient private constructor(private val http: OkHttpClient) {

    private data class ConditionalBody(
        val etag: String?,
        val lastModified: String?,
        val body: String,
    )

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val conditional = object : LinkedHashMap<String, ConditionalBody>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ConditionalBody>?): Boolean =
            size > CONDITIONAL_MAX_ENTRIES
    }
    private val conditionalLock = Any()

    /** GET [url]. Retries network errors and 5xx twice with backoff; never retries 4xx. */
    suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        while (true) {
            val existing = inFlight[url]
            if (existing != null) {
                return@withContext existing.await()
            }
            val created = CompletableDeferred<String>()
            val winner = inFlight.putIfAbsent(url, created)
            if (winner != null) {
                return@withContext winner.await()
            }
            try {
                val body = fetchWithRetry(url)
                created.complete(body)
                return@withContext body
            } catch (e: CancellationException) {
                created.cancel(e)
                throw e
            } catch (e: Exception) {
                created.completeExceptionally(e)
                throw e
            } finally {
                inFlight.remove(url, created)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private suspend fun fetchWithRetry(url: String): String {
        var attempt = 0
        while (true) {
            try {
                return get(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                val retryable = e !is HttpStatusException || e.code >= 500
                if (!retryable || attempt >= RETRIES) throw e
                delay(BACKOFF_MS[attempt])
                attempt++
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private suspend fun get(url: String): String {
        val search = url.startsWith(GITHUB_SEARCH)
        if (search) {
            // Already at the limit: show the cached feed instead of waiting out the pause.
            githubSearch.beforeCall()?.let { wait -> throw HttpStatusException(403, wait) }
        }
        val prior = synchronized(conditionalLock) { conditional[url] }
        return suspendCancellableCoroutine { cont ->
            val builder = Request.Builder().url(url).header("User-Agent", USER_AGENT)
            if (url.startsWith("https://api.github.com/")) {
                builder.header("Accept", "application/vnd.github+json")
                builder.header("X-GitHub-Api-Version", "2022-11-28")
            }
            prior?.etag?.takeIf { it.isNotBlank() }?.let { builder.header("If-None-Match", it) }
            prior?.lastModified?.takeIf { it.isNotBlank() }?.let { builder.header("If-Modified-Since", it) }
            val call = http.newCall(builder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: okhttp3.Response) {
                    response.use { resp ->
                        if (search) noteSearchBudget(resp)
                        if (resp.code == 304) {
                            val body = prior?.body
                            if (body != null) {
                                if (cont.isActive) cont.resume(body)
                            } else if (cont.isActive) {
                                cont.resumeWithException(HttpStatusException(304))
                            }
                            return
                        }
                        if (!resp.isSuccessful) {
                            if (cont.isActive) cont.resumeWithException(HttpStatusException(resp.code, retryAfter(resp)))
                            return
                        }
                        val body = try {
                            resp.body?.string().orEmpty()
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                            return
                        }
                        rememberConditional(url, resp, body)
                        if (cont.isActive) cont.resume(body)
                    }
                }
            })
        }
    }

    private fun rememberConditional(url: String, resp: okhttp3.Response, body: String) {
        if (body.length > CONDITIONAL_MAX_BODY) return
        val etag = resp.header("ETag")?.trim()
        val lastModified = resp.header("Last-Modified")?.trim()
        if (etag.isNullOrBlank() && lastModified.isNullOrBlank()) return
        synchronized(conditionalLock) {
            conditional[url] = ConditionalBody(etag, lastModified, body)
        }
    }

    /** Drop conditional bodies on memory pressure; in-flight requests stay. */
    fun trimMemory() {
        synchronized(conditionalLock) { conditional.clear() }
    }

    /** A spent or rejected Search budget pauses every later Search call. */
    private fun noteSearchBudget(resp: okhttp3.Response) {
        val limited = resp.code == 403 || resp.code == 429
        val remaining = resp.header("X-RateLimit-Remaining")?.trim()?.toIntOrNull()
        if (!limited && (remaining == null || remaining > 1)) return
        githubSearch.noteLimited(retryAfter(resp))
    }

    private fun retryAfter(resp: okhttp3.Response): Long? {
        resp.header("Retry-After")?.trim()?.toLongOrNull()?.let { return it }
        val remaining = resp.header("X-RateLimit-Remaining")?.trim()?.toIntOrNull()
        if (remaining != null && remaining <= 1) {
            val reset = resp.header("X-RateLimit-Reset")?.toLongOrNull() ?: return null
            return (reset - System.currentTimeMillis() / 1000).coerceAtLeast(1)
        }
        return null
    }

    companion object {
        private const val USER_AGENT = "trending-app/1.2"
        private const val RETRIES = 2
        private val BACKOFF_MS = longArrayOf(800, 2500)
        private const val CACHE_SIZE = 15L * 1024 * 1024
        private const val CONDITIONAL_MAX_ENTRIES = 12
        private const val CONDITIONAL_MAX_BODY = 1_500_000

        /** Shared by the screen and the background worker so they count as one budget. */
        internal val githubSearch = GithubSearchGate()

        @Volatile
        private var instance: FeedClient? = null

        fun init(cacheDir: File) {
            if (instance == null) {
                synchronized(this) {
                    if (instance == null) {
                        instance = buildClient(cacheDir)
                    }
                }
            }
        }

        val shared: FeedClient
            get() = instance ?: synchronized(this) {
                instance ?: buildClient(null).also { instance = it }
            }

        private fun buildClient(cacheDir: File?): FeedClient {
            val builder = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
            if (cacheDir != null) {
                try {
                    builder.cache(Cache(File(cacheDir, "http_cache"), CACHE_SIZE))
                } catch (_: Exception) {}
            }
            return FeedClient(builder.build())
        }
    }
}
