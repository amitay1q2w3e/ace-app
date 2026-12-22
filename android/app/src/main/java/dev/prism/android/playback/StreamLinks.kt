package dev.prism.android.playback

import android.content.Context
import dev.prism.android.engine.MediaEngine
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Stream links for songs played without saving them. A queued song carries an `ace-stream:`
 * address; the player turns it into the real link only when it needs it (so a long queue costs
 * nothing, and an expired link is fetched again). Links are cached until they expire, the same
 * song is never looked up twice at once, and the next songs are looked up ahead of time.
 */
object StreamLinks {
    private const val SCHEME = "ace-stream"
    private val cache = ConcurrentHashMap<String, Pair<String, Long>>()
    private val inflight = ConcurrentHashMap<String, FutureTask<String>>()
    /** Lookups ahead of time: two at once, so they never crowd out the one being played. */
    private val ahead = java.util.concurrent.ThreadPoolExecutor(2, 2, 0L, TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue()) { r -> Thread(r, "ace-prefetch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    @Volatile private var poToken: () -> String = { "" }

    fun init(token: () -> String) { poToken = token }

    fun uriFor(pageUrl: String): String = "$SCHEME:" + URLEncoder.encode(pageUrl, "UTF-8")
    fun isStream(uri: String) = uri.startsWith("$SCHEME:")
    fun pageOf(uri: String): String = URLDecoder.decode(uri.removePrefix("$SCHEME:"), "UTF-8")

    /** The playable link for [pageUrl]; blocks while it is looked up (call off the main thread). */
    fun get(context: Context, pageUrl: String, nowMs: Long = System.currentTimeMillis()): String {
        cache[pageUrl]?.let { (link, until) -> if (nowMs < until) return link else cache.remove(pageUrl) }
        val mine = FutureTask { MediaEngine.streamUrl(context.applicationContext, pageUrl, poToken()) }
        val task = inflight.putIfAbsent(pageUrl, mine) ?: mine
        if (task === mine) {
            try { mine.run() } finally { inflight.remove(pageUrl, mine) }
        }
        val link = try { task.get(90, TimeUnit.SECONDS) } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
        cache[pageUrl] = link to expiry(link, nowMs)
        if (cache.size > 200) cache.keys.take(50).forEach(cache::remove)
        return link
    }

    /** Looks up [pageUrls] in the background so tapping them (or reaching them in the queue) starts at once. */
    fun prefetch(context: Context, pageUrls: List<String>) {
        val now = System.currentTimeMillis()
        pageUrls.distinct().filter { u -> cache[u]?.let { now < it.second } != true && !inflight.containsKey(u) }.forEach { u ->
            ahead.execute { runCatching { get(context, u) } }
        }
    }

    /** Forgets look-ups that haven't started: the person stopped playing or left the list. */
    fun cancelAhead() = ahead.queue.clear()

    /** When to stop trusting [link]: 10 minutes before its `expire=` time, else 2 hours from now. */
    internal fun expiry(link: String, nowMs: Long): Long {
        val sec = Regex("""[?&/]expire[=/](\d{9,11})""").find(link)?.groupValues?.get(1)?.toLongOrNull()
        val until = sec?.let { it * 1000 - 10 * 60_000 }
        return if (until != null && until > nowMs) until else nowMs + 2 * 3600_000
    }

    internal fun clearForTest() { cache.clear(); inflight.clear() }

}
