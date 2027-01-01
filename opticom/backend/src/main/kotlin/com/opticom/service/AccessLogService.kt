package com.opticom.service

import com.opticom.model.AccessLog
import com.opticom.model.Device
import com.opticom.model.User
import com.opticom.repository.AccessLogRepository
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Service
class AccessLogService(private val logs: AccessLogRepository) {

    @Transactional
    fun doorRequest(device: Device, user: User, reason: String?, online: Boolean): AccessLog =
        logs.save(
            AccessLog(
                device = device, user = user, action = "OPEN_DOOR", source = "API",
                result = if (online) "SENT" else "OFFLINE", reason = reason?.take(200)
            )
        )

    fun find(id: UUID): AccessLog? = logs.findById(id).orElse(null)

    /**
     * The panel got the request and asks whether it still counts. True only once, and only
     * for a few seconds: a request that hung in the network must not open the door later.
     */
    @Transactional
    fun allow(id: UUID, deviceId: String): Boolean =
        logs.move(id, deviceId, "SENT", "OPENING", Instant.now().minus(FRESH)) == 1

    /** Stores what the panel reported. Only the panel that was allowed to open may answer. */
    @Transactional
    fun finish(id: UUID, deviceId: String, opened: Boolean): Boolean =
        logs.move(id, deviceId, "OPENING", if (opened) "OPENED" else "FAILED", Instant.EPOCH) == 1

    /** The request never reached the panel. */
    @Transactional
    fun notSent(id: UUID, deviceId: String) {
        logs.move(id, deviceId, "SENT", "OFFLINE", Instant.EPOCH)
    }

    /** These cannot open the door any more, so the log should say so. */
    @Scheduled(fixedDelay = 2000)
    @Transactional
    fun expireOld() {
        logs.expire(Instant.now().minus(FRESH))
    }

    companion object {
        val FRESH: Duration = Duration.ofSeconds(5)
    }
}
