package com.opticom.auth

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.time.Instant

/** version has to match the user, and signedIn is when the password was entered. */
data class UserPrincipal(
    val userId: String, val username: String, val role: String, val version: Int, val signedIn: Instant
)

@Component
class JwtAuthFilter(private val tokens: JwtTokenProvider) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val header = request.getHeader("Authorization")
        if (header != null && header.startsWith("Bearer ")) {
            tokens.read(header.substring(7), "ACCESS")?.let { principal ->
                SecurityContextHolder.getContext().authentication =
                    UsernamePasswordAuthenticationToken(
                        principal, null, listOf(SimpleGrantedAuthority("ROLE_${principal.role}"))
                    )
            }
        }
        filterChain.doFilter(request, response)
    }
}
