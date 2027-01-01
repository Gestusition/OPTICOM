package com.opticom.auth

import com.opticom.config.ApiException
import com.opticom.model.User
import com.opticom.repository.UserRepository
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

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
    private val users: UserRepository,
    private val tokens: JwtTokenProvider,
    private val passwordEncoder: PasswordEncoder
) {
    // Checked for unknown names too, so that the answer takes equally long.
    private val noPassword = passwordEncoder.encode(UUID.randomUUID().toString())!!

    @PostMapping("/login")
    fun login(@RequestBody request: LoginRequest): AuthResponse {
        val user = users.findByUsername(request.username).orElse(null)
        val correct = passwordEncoder.matches(request.password, user?.passwordHash ?: noPassword)
        if (user == null || !correct) throw unauthorized("Invalid credentials")
        return answer(user)
    }

    @PostMapping("/refresh")
    fun refresh(@RequestBody request: RefreshRequest): AuthResponse {
        val principal = tokens.read(request.refreshToken, "REFRESH")
            ?: throw unauthorized("Invalid refresh token")
        val user = users.findById(UUID.fromString(principal.userId)).orElse(null)
            ?: throw unauthorized("Invalid refresh token")
        return answer(user)
    }

    private fun answer(user: User): AuthResponse {
        val id = user.id.toString()
        return AuthResponse(
            accessToken = tokens.generateAccessToken(id, user.username, user.role),
            refreshToken = tokens.generateRefreshToken(id, user.username, user.role),
            userId = id,
            username = user.username,
            role = user.role
        )
    }

    private fun unauthorized(message: String) = ApiException(HttpStatus.UNAUTHORIZED, message)
}
