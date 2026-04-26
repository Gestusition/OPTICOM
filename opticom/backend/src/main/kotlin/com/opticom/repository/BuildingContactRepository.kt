package com.opticom.repository

import com.opticom.model.BuildingContact
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface BuildingContactRepository : JpaRepository<BuildingContact, UUID> {
    fun findByBuildingId(buildingId: UUID): List<BuildingContact>
    fun findByBuildingIdAndRole(buildingId: UUID, role: String): List<BuildingContact>
}
