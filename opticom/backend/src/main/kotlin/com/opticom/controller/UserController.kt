package com.opticom.controller

import com.opticom.auth.AuthResponse
import com.opticom.auth.CurrentUser
import com.opticom.auth.JwtTokenProvider
import com.opticom.auth.UserPrincipal
import com.opticom.config.RateLimiter
import com.opticom.config.badRequest
import com.opticom.config.checkPassword
import com.opticom.config.forbidden
import com.opticom.config.notFound
import com.opticom.config.tooMany
import com.opticom.model.User
import com.opticom.repository.UserRepository
import com.opticom.service.CallService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.web.bind.annotation.*
import java.time.Duration
import java.time.Instant
import java.util.UUID

data class CreateUserRequest(
    val username: String,
    val password: String,
    val fullName: String? = null,
    val block: String? = null,
    val apartmentNumber: String
)

/** Only what is given changes. */
data class ChangeUserRequest(
    val fullName: String? = null,
    val apartmentNumber: String? = null,
    val role: String? = null,
    val disabled: Boolean? = null,
    val password: String? = null
)

data class ChangePasswordRequest(val oldPassword: String, val newPassword: String)

@RestController
@RequestMapping("/api/users")
class UserController(
    private val currentUser: CurrentUser,
    private val users: UserRepository,
    private val calls: CallService,
    private val passwordEncoder: PasswordEncoder,
    private val tokens: JwtTokenProvider
) {
    private val wrongOldPasswords = RateLimiter(10, Duration.ofMinutes(15))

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
        val username = request.username.trim()
        if (username.isEmpty() || username.length > 100 || '\u0000' in username) throw badRequest("Invalid username")
        if (users.existsByUsername(username)) throw badRequest("This username is taken")
        checkPassword(request.password)
        val saved = users.save(
            User(
                username = username,
                passwordHash = passwordEncoder.encode(request.password)!!,
                fullName = request.fullName?.take(200),
                role = "RESIDENT",
                building = admin.building,
                block = request.block?.take(50),
                apartmentNumber = apartment(request.apartmentNumber)
            )
        )
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mapOf("id" to saved.id, "username" to saved.username))
    }

    /** Everybody in the building of the administrator. */
    @GetMapping
    fun list(@AuthenticationPrincipal principal: UserPrincipal): List<Map<String, Any?>> {
        val building = currentUser.buildingOf(currentUser.admin(principal))
        return users.findByBuildingId(building).sortedBy { it.username }.map(::describe)
    }

    /** Administrators change people of their own building, or take their access away. */
    @PutMapping("/{id}")
    fun change(
        @PathVariable id: UUID,
        @RequestBody request: ChangeUserRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): Map<String, Any?> {
        val admin = currentUser.admin(principal)
        val user = users.findById(id).orElse(null)
            ?.takeIf { it.building?.id == currentUser.buildingOf(admin) } ?: throw notFound("User")
        if (user.id == admin.id && (request.disabled == true || request.role == "RESIDENT")) {
            throw badRequest("You cannot take away your own access. Another administrator can")
        }
        request.fullName?.let { user.fullName = it.take(200) }
        request.apartmentNumber?.let { user.apartmentNumber = apartment(it) }
        request.role?.let {
            if (it != "ADMIN" && it != "RESIDENT") throw badRequest("A role is ADMIN or RESIDENT")
            user.role = it
        }
        request.disabled?.let { user.disabled = it }
        request.password?.let {
            checkPassword(it)
            user.passwordHash = passwordEncoder.encode(it)!!
        }
        if (request.disabled == true || request.password != null) user.tokenVersion++
        return describe(users.save(user))
    }

    /** Ends every session of this user, and starts a new one for the person who asks. */
    @PostMapping("/me/password")
    fun changePassword(
        @RequestBody request: ChangePasswordRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): AuthResponse {
        val user = currentUser.load(principal)
        val key = user.id.toString()
        if (!wrongOldPasswords.allows(key)) throw tooMany("Too many wrong passwords, try again in 15 minutes")
        if (!passwordEncoder.matches(request.oldPassword, user.passwordHash)) {
            wrongOldPasswords.count(key)
            throw badRequest("The old password is wrong")
        }
        checkPassword(request.newPassword)
        user.passwordHash = passwordEncoder.encode(request.newPassword)!!
        user.tokenVersion++
        return tokens.session(users.save(user), Instant.now())
    }

    private fun describe(user: User) = mapOf(
        "id" to user.id, "username" to user.username, "fullName" to user.fullName, "role" to user.role,
        "apartmentNumber" to user.apartmentNumber, "disabled" to user.disabled
    )

    /** Compared exactly when somebody rings, so a space would keep the apartment silent. */
    private fun apartment(text: String): String =
        text.trim().takeIf { it.length in 1..20 } ?: throw badRequest("Invalid apartment")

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
