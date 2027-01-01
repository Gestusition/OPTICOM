package com.opticom.repository

import com.opticom.model.Call
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

interface CallRepository : JpaRepository<Call, UUID> {
    fun findByDeviceId(deviceId: UUID): List<Call>
    fun findByStatus(status: String): List<Call>

    @Query(
        "SELECT c FROM Call c WHERE c.device.building.id = :buildingId " +
            "AND c.apartmentNumber = :apartment ORDER BY c.startedAt DESC"
    )
    fun findForApartment(buildingId: UUID, apartment: String, pageable: Pageable): List<Call>

    @Query(
        "SELECT c FROM Call c WHERE c.device.building.id = :buildingId " +
            "AND c.apartmentNumber = :apartment AND c.status = 'INITIATED' " +
            "AND c.startedAt > :since ORDER BY c.startedAt DESC"
    )
    fun findOpen(buildingId: UUID, apartment: String, since: Instant): List<Call>

    /** Returns 0 when somebody was faster. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Call c SET c.status = :status, c.endedAt = :now WHERE c.id = :id AND c.status = 'INITIATED'")
    fun finish(id: UUID, status: String, now: Instant): Int
}
