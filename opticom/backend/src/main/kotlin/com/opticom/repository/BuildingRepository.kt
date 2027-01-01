package com.opticom.repository

import com.opticom.model.Building
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface BuildingRepository : JpaRepository<Building, UUID> {
    fun findFirstByName(name: String): Building?
}
