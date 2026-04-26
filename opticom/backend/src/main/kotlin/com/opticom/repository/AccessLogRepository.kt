package com.opticom.repository

import com.opticom.model.AccessLog
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface AccessLogRepository : JpaRepository<AccessLog, UUID> {
    fun findByDeviceId(deviceId: UUID, pageable: Pageable): List<AccessLog>
    fun findByUserId(userId: UUID, pageable: Pageable): List<AccessLog>
}
