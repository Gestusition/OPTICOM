package com.opticom.config

import com.opticom.model.Building
import com.opticom.model.User
import com.opticom.repository.BuildingRepository
import com.opticom.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Profile
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** Creates the first building and administrator from the environment, once. */
@Component
@Profile("!demo")
class FirstAdmin(
    private val buildings: BuildingRepository,
    private val users: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    @Value("\${opticom.admin.username}") private val username: String,
    @Value("\${opticom.admin.password}") private val password: String,
    @Value("\${opticom.admin.building}") private val buildingName: String
) : CommandLineRunner {

    private val log = LoggerFactory.getLogger(FirstAdmin::class.java)

    @Transactional
    override fun run(vararg args: String) {
        if (users.count() > 0) return
        if (username.isBlank() || buildingName.isBlank()) {
            log.warn("There are no users. Set OPTICOM_ADMIN_USERNAME, OPTICOM_ADMIN_PASSWORD and OPTICOM_BUILDING_NAME")
            return
        }
        checkPassword(password)
        val building = buildings.save(Building(name = buildingName))
        users.save(
            User(
                username = username,
                passwordHash = passwordEncoder.encode(password)!!,
                role = "ADMIN",
                building = building
            )
        )
        log.info("Created the first administrator. OPTICOM_ADMIN_PASSWORD can be removed now")
    }
}

const val MIN_PASSWORD = 12

/** BCrypt looks at 72 bytes only. */
fun checkPassword(password: String) {
    if (password.length < MIN_PASSWORD || password.toByteArray().size > 72) {
        throw badRequest("A password needs $MIN_PASSWORD characters or more, and at most 72 bytes")
    }
}
