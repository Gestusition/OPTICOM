package com.opticom.service

import com.opticom.model.Device
import com.opticom.repository.DeviceRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

@Service
class DeviceService(
    private val deviceRepository: DeviceRepository
) {
    private val log = LoggerFactory.getLogger(DeviceService::class.java)

    fun findByDeviceId(deviceId: String): Device? {
        return deviceRepository.findByDeviceId(deviceId).orElse(null)
    }

    fun findById(id: UUID): Device? {
        return deviceRepository.findById(id).orElse(null)
    }

    fun findByBuilding(buildingId: UUID): List<Device> {
        return deviceRepository.findByBuildingId(buildingId)
    }

    @Transactional
    fun registerDevice(deviceId: String, ipAddress: String? = null): Device {
        val existing = deviceRepository.findByDeviceId(deviceId).orElse(null)
        if (existing != null) {
            existing.status = "ONLINE"
            existing.lastSeen = LocalDateTime.now()
            existing.ipAddress = ipAddress
            log.info("Device re-registered: $deviceId")
            return deviceRepository.save(existing)
        }

        val device = Device(
            deviceId = deviceId,
            name = deviceId,
            status = "ONLINE",
            ipAddress = ipAddress,
            lastSeen = LocalDateTime.now()
        )
        log.info("New device registered: $deviceId")
        return deviceRepository.save(device)
    }

    @Transactional
    fun updateHeartbeat(deviceId: String) {
        val device = deviceRepository.findByDeviceId(deviceId).orElse(null) ?: return
        device.status = "ONLINE"
        device.lastSeen = LocalDateTime.now()
        deviceRepository.save(device)
    }

    @Transactional
    fun markOffline(deviceId: String) {
        val device = deviceRepository.findByDeviceId(deviceId).orElse(null) ?: return
        device.status = "OFFLINE"
        deviceRepository.save(device)
        log.info("Device marked offline: $deviceId")
    }
}
