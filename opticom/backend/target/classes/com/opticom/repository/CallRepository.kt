package com.opticom.repository

import com.opticom.model.Call
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDateTime
import java.util.UUID

interface CallRepository : JpaRepository<Call, UUID> {
    fun findByDeviceId(deviceId: UUID): List<Call>
    fun findByStatus(status: String): List<Call>

    @Query("SELECT c FROM Call c WHERE c.callerUser.id = :userId ORDER BY c.startedAt DESC")
    fun findByCallerUserId(userId: UUID, pageable: Pageable): List<Call>

    @Query("SELECT c FROM Call c WHERE c.apartmentNumber = :apt AND c.startedAt > :since ORDER BY c.startedAt DESC")
    fun findByApartmentSince(apt: String, since: LocalDateTime): List<Call>
}
