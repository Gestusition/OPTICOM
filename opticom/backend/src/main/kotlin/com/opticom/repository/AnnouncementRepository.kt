package com.opticom.repository

import com.opticom.model.Announcement
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface AnnouncementRepository : JpaRepository<Announcement, UUID> {
    @Query("SELECT a FROM Announcement a WHERE a.building.id = :buildingId ORDER BY a.pinned DESC, a.createdAt DESC")
    fun findByBuildingIdOrdered(buildingId: UUID): List<Announcement>
}
