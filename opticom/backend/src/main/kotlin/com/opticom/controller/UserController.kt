package com.opticom.controller

import com.opticom.auth.CurrentUser
import com.opticom.auth.UserPrincipal
import com.opticom.config.badRequest
import com.opticom.config.checkPassword
import com.opticom.config.forbidden
import com.opticom.config.notFound
import com.opticom.model.User
import com.opticom.repository.UserRepository
import com.opticom.service.CallService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class CreateUserRequest(
    val username: String,
    val password: String,
    val fullName: String? = null,
    val block: String? = null,
    val apartmentNumber: String
)

@RestController
@RequestMapping("/api/users")
class UserController(
    private val currentUser: CurrentUser,
    private val users: UserRepository,
    private val calls: CallService,
    private val passwordEncoder: PasswordEncoder
) {
    @GetMapping("/me")
    fun me(@AuthenticationPrincipal principal: UserPrincipal): Map<String, Any?> {
        val user = currentUser.load(principal)
        return mapOf(
            "id" to user.id,
            "username" to user.username,
            "fullName" to user.fullName,
            "role" to user.role,
            "buildingId" to user.building?.id,
            "buildingName" to user.building?.name,
            "block" to user.block,
            "apartmentNumber" to user.apartmentNumber,
            "extension" to user.extension
        )
    }

    /** Administrators add residents to their own building. */
    @PostMapping
    fun create(
        @RequestBody request: CreateUserRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Map<String, Any?>> {
        val admin = currentUser.admin(principal)
        currentUser.buildingOf(admin)
        if (request.username.isBlank() || request.username.length > 100) throw badRequest("Invalid username")
        if (request.apartmentNumber.isBlank() || request.apartmentNumber.length > 20) throw badRequest("Invalid apartment")
        if (users.existsByUsername(request.username)) throw badRequest("This username is taken")
        checkPassword(request.password)
        val saved = users.save(
            User(
                username = request.username,
                passwordHash = passwordEncoder.encode(request.password)!!,
                fullName = request.fullName?.take(200),
                role = "RESIDENT",
                building = admin.building,
                block = request.block?.take(50),
                apartmentNumber = request.apartmentNumber
            )
        )
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mapOf("id" to saved.id, "username" to saved.username))
    }

    /** Calls to the apartment of this user. */
    @GetMapping("/{id}/calls")
    fun calls(
        @PathVariable id: UUID,
        @RequestParam(defaultValue = "20") limit: Int,
        @AuthenticationPrincipal principal: UserPrincipal
    ): List<Map<String, Any?>> {
        val asking = currentUser.load(principal)
        if (asking.id != id && asking.role != "ADMIN") throw forbidden("Access denied")
        val building = currentUser.buildingOf(asking)
        val user = users.findById(id).orElse(null)?.takeIf { it.building?.id == building }
            ?: throw notFound("User")
        val apartment = user.apartmentNumber ?: return emptyList()
        return calls.forApartment(building, apartment, limit).map {
            mapOf(
                "id" to it.id,
                "deviceId" to it.device?.deviceId,
                "apartmentNumber" to it.apartmentNumber,
                "status" to CallService.status(it),
                "startedAt" to it.startedAt,
                "endedAt" to it.endedAt
            )
        }
    }
}
