package com.opticom.config

import com.opticom.model.Building
import com.opticom.model.User
import com.opticom.repository.BuildingRepository
import com.opticom.repository.DeviceRepository
import com.opticom.repository.UserRepository
import com.opticom.service.DeviceTokens
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Profile
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Creates the first building and administrator from the environment. Before that it
 * blocks the example users and panels, whose passwords everybody can read on GitHub:
 * older versions created them everywhere, and a database of the demo has them too.
 */
@Component
@Profile("!demo")
class FirstAdmin(
    private val buildings: BuildingRepository,
    private val users: UserRepository,
    private val devices: DeviceRepository,
    private val passwordEncoder: PasswordEncoder,
    @Value("\${opticom.admin.username}") private val username: String,
    @Value("\${opticom.admin.password}") private val password: String,
    @Value("\${opticom.admin.building}") private val buildingName: String
) : CommandLineRunner {

    private val log = LoggerFactory.getLogger(FirstAdmin::class.java)

    @Transactional
    override fun run(vararg args: String) {
        blockExamples()
        if (users.existsByRoleAndDisabledFalse("ADMIN")) {
            if (username.isNotBlank() && !users.existsByUsername(username)) {
                log.warn("OPTICOM_ADMIN_USERNAME is ignored, because there is an administrator already")
            }
            return
        }
        if (username.isBlank() || buildingName.isBlank()) {
            log.error("Nobody can administrate. Set OPTICOM_ADMIN_USERNAME, OPTICOM_ADMIN_PASSWORD and OPTICOM_BUILDING_NAME")
            return
        }
        checkPassword(password)
        val old = users.findByUsername(username).orElse(null)
        if (old != null && !old.disabled) {
            log.error("OPTICOM_ADMIN_USERNAME is the name of a resident. Choose another one")
            return
        }
        // Take over an existing building, so that its people and panels stay usable.
        val building = old?.building ?: buildings.findFirstByName(buildingName)
            ?: buildings.findAll().singleOrNull() ?: buildings.save(Building(name = buildingName))
        val admin = old ?: User(username = username, building = building)
        admin.passwordHash = passwordEncoder.encode(password)!!
        admin.role = "ADMIN"
        admin.disabled = false
        users.save(admin)
        log.info("Created the administrator for {}. OPTICOM_ADMIN_PASSWORD can be removed now", building.name)
    }

    private fun blockExamples() {
        for (user in users.findByUsernameIn(EXAMPLE_PASSWORDS.keys)) {
            if (!user.disabled && passwordEncoder.matches(EXAMPLE_PASSWORDS[user.username], user.passwordHash)) {
                user.disabled = true
                user.tokenVersion++
                users.save(user)
                log.warn("Blocked {}: this user has the public password of the demo", user.username)
            }
        }
        for (device in devices.findByTokenHashIn(EXAMPLE_TOKENS.map(DeviceTokens::hash))) {
            devices.setToken(device.id!!, null)
            log.warn("Panel {} had the public token of the demo. Give it a new one", device.deviceId)
        }
    }

    private companion object {
        val EXAMPLE_PASSWORDS = mapOf(
            "admin" to "admin123", "resident1" to "password123", "resident2" to "password123"
        )
        val EXAMPLE_TOKENS = listOf("demo-token-panel-a", "demo-token-panel-b")
    }
}

const val MIN_PASSWORD = 12

/** BCrypt looks at 72 bytes only. */
fun checkPassword(password: String) {
    if (password.length < MIN_PASSWORD || password.toByteArray().size > 72) {
        throw badRequest("A password needs $MIN_PASSWORD characters or more, and at most 72 bytes")
    }
}
