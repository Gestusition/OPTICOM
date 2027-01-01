package com.opticom.auth

import com.opticom.config.ApiException
import com.opticom.config.RateLimiter
import com.opticom.config.tooMany
import com.opticom.model.User
import com.opticom.repository.UserRepository
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.Instant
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
    private val passwordEncoder: PasswordEncoder,
    private val currentUser: CurrentUser
) {
    // Wrong passwords. Guessing from one address must not lock the real person out on
    // another one, so the limit for a name alone is much higher.
    private val byPerson = RateLimiter(10, WINDOW)
    private val byAddress = RateLimiter(50, WINDOW)
    private val byName = RateLimiter(200, WINDOW)

    // Checked for unknown names too, so that the answer takes equally long.
    private val noPassword = passwordEncoder.encode(UUID.randomUUID().toString())!!

    @PostMapping("/login")
    fun login(@RequestBody request: LoginRequest, http: HttpServletRequest): AuthResponse {
        val address = http.remoteAddr
        val name = request.username.take(100)
        val person = "$address $name"
        if (!byPerson.allows(person) || !byAddress.allows(address) || !byName.allows(name)) {
            throw tooMany("Too many wrong passwords, try again in 15 minutes")
        }
        // PostgreSQL does not take the character 0 in a text.
        val user = users.findByUsername(request.username.replace("\u0000", "")).orElse(null)
        val correct = passwordEncoder.matches(request.password, user?.passwordHash ?: noPassword)
        if (user == null || !correct || user.disabled) {
            byPerson.count(person)
            byAddress.count(address)
            byName.count(name)
            throw unauthorized("Invalid credentials")
        }
        byPerson.forget(person)
        return answer(user, Instant.now())
    }

    @PostMapping("/refresh")
    fun refresh(@RequestBody request: RefreshRequest): AuthResponse {
        val principal = tokens.read(request.refreshToken, "REFRESH")
            ?: throw unauthorized("Invalid refresh token")
        // Every refresh gives a new token, so without this a session would never end.
        if (principal.signedIn < Instant.now().minus(LONGEST_SESSION)) {
            throw unauthorized("Please sign in again")
        }
        return answer(currentUser.load(principal), principal.signedIn)
    }

    private fun answer(user: User, signedIn: Instant): AuthResponse {
        val id = user.id.toString()
        return AuthResponse(
            accessToken = tokens.generateAccessToken(user, signedIn),
            refreshToken = tokens.generateRefreshToken(user, signedIn),
            userId = id,
            username = user.username,
            role = user.role
        )
    }

    private fun unauthorized(message: String) = ApiException(HttpStatus.UNAUTHORIZED, message)

    private companion object {
        val WINDOW: Duration = Duration.ofMinutes(15)
        val LONGEST_SESSION: Duration = Duration.ofDays(90)
    }
}
