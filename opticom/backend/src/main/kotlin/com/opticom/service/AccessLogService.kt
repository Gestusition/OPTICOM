package com.opticom.service

import com.opticom.model.AccessLog
import com.opticom.model.Device
import com.opticom.model.User
import com.opticom.repository.AccessLogRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class AccessLogService(
    private val accessLogRepository: AccessLogRepository
) {
    private val log = LoggerFactory.getLogger(AccessLogService::class.java)

    @Transactional
    fun logAccess(device: Device?, user: User?, action: String, source: String): AccessLog {
        val entry = AccessLog(
            device = device,
            user = user,
            action = action,
            source = source
        )
        val saved = accessLogRepository.save(entry)
        log.info("Access logged: $action from $source by user ${user?.id} on device ${device?.deviceId}")
        return saved
    }

    fun findByDevice(deviceId: UUID, limit: Int = 50): List<AccessLog> {
        return accessLogRepository.findByDeviceId(deviceId, PageRequest.of(0, limit))
    }

    fun findByUser(userId: UUID, limit: Int = 50): List<AccessLog> {
        return accessLogRepository.findByUserId(userId, PageRequest.of(0, limit))
    }
}
