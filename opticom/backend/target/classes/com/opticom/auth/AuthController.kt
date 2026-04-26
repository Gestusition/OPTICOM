package com.opticom.auth

import com.opticom.repository.UserRepository
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.web.bind.annotation.*

data class LoginRequest(val username: String, val password: String)
data class RefreshRequest(val refreshToken: String)
data class AuthResponse(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val username: String,
    val role: String
)

@RestController
@RequestMapping("/api/auth")
class AuthController(
    private val userRepository: UserRepository,
    private val jwtTokenProvider: JwtTokenProvider,
    private val passwordEncoder: PasswordEncoder
) {
    @PostMapping("/login")
    fun login(@RequestBody request: LoginRequest): ResponseEntity<Any> {
        val user = userRepository.findByUsername(request.username).orElse(null)
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(mapOf("error" to "Invalid credentials"))

        if (!passwordEncoder.matches(request.password, user.passwordHash)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(mapOf("error" to "Invalid credentials"))
        }

        val userId = user.id.toString()
        val accessToken = jwtTokenProvider.generateAccessToken(userId, user.username, user.role)
        val refreshToken = jwtTokenProvider.generateRefreshToken(userId, user.username, user.role)

        return ResponseEntity.ok(
            AuthResponse(
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = userId,
                username = user.username,
                role = user.role
            )
        )
    }

    @PostMapping("/refresh")
    fun refresh(@RequestBody request: RefreshRequest): ResponseEntity<Any> {
        if (!jwtTokenProvider.validateToken(request.refreshToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(mapOf("error" to "Invalid refresh token"))
        }

        val tokenType = jwtTokenProvider.getTokenType(request.refreshToken)
        if (tokenType != "REFRESH") {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(mapOf("error" to "Invalid token type"))
        }

        val userId = jwtTokenProvider.getUserIdFromToken(request.refreshToken)
        val username = jwtTokenProvider.getUsernameFromToken(request.refreshToken)
        val role = jwtTokenProvider.getRoleFromToken(request.refreshToken)

        val newAccessToken = jwtTokenProvider.generateAccessToken(userId, username, role)
        val newRefreshToken = jwtTokenProvider.generateRefreshToken(userId, username, role)

        return ResponseEntity.ok(
            AuthResponse(
                accessToken = newAccessToken,
                refreshToken = newRefreshToken,
                userId = userId,
                username = username,
                role = role
            )
        )
    }
}
