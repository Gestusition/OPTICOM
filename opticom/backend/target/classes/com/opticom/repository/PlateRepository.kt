package com.opticom.repository

import com.opticom.model.Plate
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface PlateRepository : JpaRepository<Plate, UUID> {
    fun findByDeviceId(deviceId: UUID, pageable: Pageable): List<Plate>
    fun findByPlateTextContainingIgnoreCase(plateText: String): List<Plate>
}
