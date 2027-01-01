package com.opticom.auth

import com.opticom.config.ApiException
import com.opticom.config.forbidden
import com.opticom.config.notFound
import com.opticom.model.User
import com.opticom.repository.UserRepository
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Who is asking, and for which building. Reads the database and not the token, so
 * that somebody who moved out or lost a role cannot go on until the token ends.
 */
@Component
class CurrentUser(private val users: UserRepository) {

    fun load(principal: UserPrincipal): User =
        users.findById(UUID.fromString(principal.userId)).orElse(null)
            ?.takeIf { !it.disabled && it.tokenVersion == principal.version }
            ?: throw ApiException(HttpStatus.UNAUTHORIZED, "This session has ended")

    fun buildingOf(user: User): UUID =
        user.building?.id ?: throw forbidden("This account does not belong to a building")

    /** Other buildings look as if they did not exist. */
    fun inBuilding(principal: UserPrincipal, buildingId: UUID): User {
        val user = load(principal)
        if (buildingOf(user) != buildingId) throw notFound("Building")
        return user
    }

    fun admin(principal: UserPrincipal): User {
        val user = load(principal)
        if (user.role != "ADMIN") throw forbidden("Only administrators can do this")
        return user
    }
}
