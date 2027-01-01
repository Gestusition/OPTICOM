package com.opticom.auth

import com.opticom.model.User
import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.env.Environment
import org.springframework.core.env.Profiles
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.Date
import javax.crypto.SecretKey

data class AuthResponse(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val username: String,
    val role: String
)

@Component
class JwtTokenProvider(
    @Value("\${jwt.secret}") secret: String,
    @Value("\${jwt.access-token-expiration}") private val accessExpiration: Long,
    @Value("\${jwt.refresh-token-expiration}") private val refreshExpiration: Long,
    environment: Environment
) {
    private val key: SecretKey = when {
        secret.isEmpty() && environment.acceptsProfiles(Profiles.of("demo")) ->
            Jwts.SIG.HS256.key().build()
        else -> Keys.hmacShaKeyFor(checked(secret).toByteArray())
    }

    fun session(user: User, signedIn: Instant) = AuthResponse(
        accessToken = generateAccessToken(user, signedIn),
        refreshToken = generateRefreshToken(user, signedIn),
        userId = user.id.toString(),
        username = user.username,
        role = user.role
    )

    fun generateAccessToken(user: User, signedIn: Instant): String =
        generateToken(user, signedIn, accessExpiration, "ACCESS")

    fun generateRefreshToken(user: User, signedIn: Instant): String =
        generateToken(user, signedIn, refreshExpiration, "REFRESH")

    /** Returns who the token belongs to, or null when it is not valid or of another type. */
    fun read(token: String, type: String): UserPrincipal? = try {
        val claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).payload
        if (claims["tokenType"] != type) null
        else UserPrincipal(
            claims.subject, claims["username"] as String, claims["role"] as String,
            // Missing in tokens of older versions: those sessions end.
            (claims["version"] as? Number)?.toInt() ?: -1,
            Instant.ofEpochSecond((claims["signedIn"] as? Number)?.toLong() ?: 0)
        )
    } catch (e: JwtException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun generateToken(user: User, signedIn: Instant, expiration: Long, type: String): String {
        val now = Date()
        return Jwts.builder()
            .subject(user.id.toString())
            .claim("username", user.username)
            .claim("role", user.role)
            .claim("version", user.tokenVersion)
            .claim("signedIn", signedIn.epochSecond)
            .claim("tokenType", type)
            .issuedAt(now)
            .expiration(Date(now.time + expiration))
            .signWith(key)
            .compact()
    }

    companion object {
        // Was the default of older versions and is public on GitHub.
        private const val PUBLISHED = "opticom-dev-secret-key-change-in-production-min-32-chars"

        fun checked(secret: String): String {
            check(secret.length >= 32 && secret != PUBLISHED) {
                "Set JWT_SECRET to a random text of at least 32 characters, for example from: " +
                    "openssl rand -base64 48"
            }
            return secret
        }
    }
}
