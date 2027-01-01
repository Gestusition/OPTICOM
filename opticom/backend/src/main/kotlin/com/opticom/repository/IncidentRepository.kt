package com.opticom.repository

import com.opticom.model.Incident
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface IncidentRepository : JpaRepository<Incident, UUID> {
    fun findTop50ByBuildingIdOrderByCreatedAtDesc(buildingId: UUID): List<Incident>
}
