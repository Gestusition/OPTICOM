package com.opticom.service

import com.opticom.model.AccessLog
import com.opticom.model.Device
import com.opticom.model.User
import com.opticom.repository.AccessLogRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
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

    /** Stores what the panel reported. Only the panel that got the request may answer. */
    @Transactional
    fun finish(id: UUID, deviceId: String, opened: Boolean): Boolean {
        val entry = find(id) ?: return false
        if (entry.device?.deviceId != deviceId || entry.result != "SENT") return false
        entry.result = if (opened) "OPENED" else "FAILED"
        logs.save(entry)
        return true
    }
}
