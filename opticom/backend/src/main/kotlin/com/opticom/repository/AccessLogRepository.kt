package com.opticom.repository

import com.opticom.model.AccessLog
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

interface AccessLogRepository : JpaRepository<AccessLog, UUID> {
    fun findByDeviceId(deviceId: UUID, pageable: Pageable): List<AccessLog>
    fun findByUserId(userId: UUID, pageable: Pageable): List<AccessLog>

    /** One step of a door request. Returns 0 when it is not in the state `from` any more. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        "UPDATE AccessLog l SET l.result = :to WHERE l.id = :id AND l.result = :from " +
            "AND l.timestamp > :since AND l.device.id IN (SELECT d.id FROM Device d WHERE d.deviceId = :deviceId)"
    )
    fun move(id: UUID, deviceId: String, from: String, to: String, since: Instant): Int

    @Modifying
    @Query("UPDATE AccessLog l SET l.result = 'EXPIRED' WHERE l.result = 'SENT' AND l.timestamp < :before")
    fun expire(before: Instant): Int
}
