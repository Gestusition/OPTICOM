package com.opticom.repository

import com.opticom.model.Device
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.Optional
import java.util.UUID

interface DeviceRepository : JpaRepository<Device, UUID> {
    fun findByDeviceId(deviceId: String): Optional<Device>
    fun findByDeviceIdAndBuildingId(deviceId: String, buildingId: UUID): Optional<Device>
    fun existsByDeviceId(deviceId: String): Boolean
    fun findByBuildingId(buildingId: UUID): List<Device>
    fun findByStatus(status: String): List<Device>
    fun findByTokenHashIn(hashes: Collection<String>): List<Device>

    // Each of these changes its own columns only. Saving the whole device would write an
    // old token back when a heartbeat and a new token come at the same time.

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Device d SET d.tokenHash = :hash WHERE d.id = :id")
    fun setToken(id: UUID, hash: String?): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Device d SET d.status = 'ONLINE', d.lastSeen = :now WHERE d.deviceId = :deviceId")
    fun setOnline(deviceId: String, now: Instant): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Device d SET d.ipAddress = :address WHERE d.deviceId = :deviceId")
    fun setAddress(deviceId: String, address: String?): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Device d SET d.status = 'OFFLINE' WHERE d.deviceId = :deviceId")
    fun setOffline(deviceId: String): Int
}
