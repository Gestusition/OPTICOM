package com.opticom.repository

import com.opticom.model.User
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Optional
import java.util.UUID

interface UserRepository : JpaRepository<User, UUID> {
    fun findByUsername(username: String): Optional<User>
    fun findByBuildingIdAndApartmentNumberAndDisabledFalse(buildingId: UUID, apartmentNumber: String): List<User>
    fun existsByRoleAndDisabledFalse(role: String): Boolean
    fun findByUsernameIn(usernames: Collection<String>): List<User>
    fun findByBuildingId(buildingId: UUID): List<User>
    fun existsByUsername(username: String): Boolean
}
