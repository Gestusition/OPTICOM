package com.opticom.service

import com.opticom.config.badRequest
import com.opticom.config.notFound
import com.opticom.model.Building
import com.opticom.model.Device
import com.opticom.repository.DeviceRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

@Service
class DeviceService(private val devices: DeviceRepository) {

    fun inBuilding(deviceId: String, buildingId: UUID): Device =
        devices.findByDeviceIdAndBuildingId(deviceId, buildingId).orElseThrow { notFound("Device") }

    fun allInBuilding(buildingId: UUID): List<Device> = devices.findByBuildingId(buildingId)

    fun find(deviceId: String): Device? = devices.findByDeviceId(deviceId).orElse(null)

    /** Adds a panel and returns its token, which cannot be read again later. */
    @Transactional
    fun create(deviceId: String, name: String?, building: Building): String {
        if (!deviceId.matches(Regex("[A-Za-z0-9_-]{3,64}"))) {
            throw badRequest("A device id has 3 to 64 letters, digits, - or _")
        }
        if (devices.existsByDeviceId(deviceId)) throw badRequest("This device id is taken")
        val token = DeviceTokens.create()
        devices.save(
            Device(
                deviceId = deviceId, name = name?.take(100), building = building,
                tokenHash = DeviceTokens.hash(token)
            )
        )
        return token
    }

    /** Gives a panel a new token. The old one stops working. */
    @Transactional
    fun renewToken(device: Device): String {
        val token = DeviceTokens.create()
        device.tokenHash = DeviceTokens.hash(token)
        devices.save(device)
        return token
    }

    /** Returns the panel when the token is right, and marks it as online. */
    @Transactional
    fun signIn(deviceId: String, token: String, ipAddress: String?): Device? {
        val device = find(deviceId) ?: return null
        if (!DeviceTokens.matches(token, device.tokenHash)) return null
        device.status = "ONLINE"
        device.lastSeen = LocalDateTime.now()
        device.ipAddress = ipAddress
        return devices.save(device)
    }

    @Transactional
    fun seen(deviceId: String, online: Boolean) {
        val device = find(deviceId) ?: return
        device.status = if (online) "ONLINE" else "OFFLINE"
        if (online) device.lastSeen = LocalDateTime.now()
        devices.save(device)
    }
}
