package com.opticom.service

import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Who has the web page open right now. Only these people notice a call or an alarm. */
@Component
class Presence {
    private val lastSeen = ConcurrentHashMap<UUID, Instant>()

    fun seen(userId: UUID) {
        lastSeen[userId] = Instant.now()
    }

    fun isWatching(userId: UUID): Boolean =
        lastSeen[userId]?.let { Duration.between(it, Instant.now()) < LIMIT } ?: false

    private companion object {
        val LIMIT: Duration = Duration.ofSeconds(10) // the page asks every 2 seconds
    }
}
