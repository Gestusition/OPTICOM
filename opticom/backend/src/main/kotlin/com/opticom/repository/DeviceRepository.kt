package com.opticom.repository

import com.opticom.model.Device
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Optional
import java.util.UUID

interface DeviceRepository : JpaRepository<Device, UUID> {
    fun findByDeviceId(deviceId: String): Optional<Device>
    fun findByDeviceIdAndBuildingId(deviceId: String, buildingId: UUID): Optional<Device>
    fun existsByDeviceId(deviceId: String): Boolean
    fun findByBuildingId(buildingId: UUID): List<Device>
    fun findByStatus(status: String): List<Device>
}
