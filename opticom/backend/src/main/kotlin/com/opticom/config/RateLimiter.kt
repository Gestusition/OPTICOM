package com.opticom.config

import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** Counts events per key, and says when there were too many in the last `period`. */
class RateLimiter(private val limit: Int, private val period: Duration) {
    private val events = ConcurrentHashMap<String, List<Instant>>()

    fun allows(key: String): Boolean = recent(events[key]).size < limit

    fun count(key: String) {
        if (events.size > MAX_KEYS) events.values.removeIf { recent(it).isEmpty() }
        events.compute(key) { _, old -> (recent(old) + Instant.now()).takeLast(limit) }
    }

    fun forget(key: String) {
        events.remove(key)
    }

    private fun recent(times: List<Instant>?): List<Instant> {
        val since = Instant.now().minus(period)
        return times.orEmpty().filter { it > since }
    }

    private companion object {
        const val MAX_KEYS = 10_000
    }
}
