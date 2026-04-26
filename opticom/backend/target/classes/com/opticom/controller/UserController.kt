package com.opticom.controller

import com.opticom.auth.UserPrincipal
import com.opticom.repository.CallRepository
import com.opticom.repository.UserRepository
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/users")
class UserController(
    private val userRepository: UserRepository,
    private val callRepository: CallRepository
) {
    @GetMapping("/me")
    fun getMe(@AuthenticationPrincipal principal: UserPrincipal): ResponseEntity<Any> {
        val user = userRepository.findById(UUID.fromString(principal.userId)).orElse(null)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(mapOf("error" to "User not found"))

        return ResponseEntity.ok(mapOf(
            "id" to user.id,
            "username" to user.username,
            "fullName" to user.fullName,
            "role" to user.role,
            "buildingId" to user.building?.id,
            "block" to user.block,
            "apartmentNumber" to user.apartmentNumber,
            "extension" to user.extension
        ))
    }

    @GetMapping("/{id}/calls")
    fun getUserCalls(
        @PathVariable id: UUID,
        @RequestParam(defaultValue = "20") limit: Int,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Any> {
        // Users can only see their own calls (unless admin)
        if (principal.userId != id.toString() && principal.role != "ADMIN") {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(mapOf("error" to "Access denied"))
        }

        val calls = callRepository.findByCallerUserId(id, PageRequest.of(0, limit))
        return ResponseEntity.ok(calls.map { call ->
            mapOf(
                "id" to call.id,
                "deviceId" to call.device?.deviceId,
                "apartmentNumber" to call.apartmentNumber,
                "status" to call.status,
                "startedAt" to call.startedAt,
                "endedAt" to call.endedAt
            )
        })
    }
}
