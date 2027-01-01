package com.opticom.config

import com.opticom.model.*
import com.opticom.repository.*
import com.opticom.service.DeviceTokens
import org.slf4j.LoggerFactory
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Profile
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

/** Example data with public passwords and panel tokens. Runs in the demo only. */
@Component
@Profile("demo")
class DemoData(
    private val buildingRepository: BuildingRepository,
    private val deviceRepository: DeviceRepository,
    private val userRepository: UserRepository,
    private val buildingContactRepository: BuildingContactRepository,
    private val passwordEncoder: PasswordEncoder
) : CommandLineRunner {

    private val log = LoggerFactory.getLogger(DemoData::class.java)

    override fun run(vararg args: String) {
        if (userRepository.count() > 0) {
            log.info("Database already seeded, skipping")
            return
        }

        log.info("Seeding database with test data...")

        // Create building
        val building = buildingRepository.save(Building(
            name = "Opticom Residence",
            address = "Atatürk Cad. No:42, İstanbul"
        ))

        // Create devices
        val device1 = deviceRepository.save(Device(
            deviceId = "PANEL_A_001",
            name = "Main Entrance Panel",
            tokenHash = DeviceTokens.hash("demo-token-panel-a"),
            building = building,
            status = "OFFLINE"
        ))
        val device2 = deviceRepository.save(Device(
            deviceId = "PANEL_B_001",
            name = "Garage Entrance Panel",
            tokenHash = DeviceTokens.hash("demo-token-panel-b"),
            building = building,
            status = "OFFLINE"
        ))

        // Create users
        userRepository.save(User(
            username = "admin",
            passwordHash = passwordEncoder.encode("admin123")!!,
            fullName = "Administrator",
            role = "ADMIN",
            building = building,
            block = "A",
            apartmentNumber = "1",
            extension = "101"
        ))

        userRepository.save(User(
            username = "resident1",
            passwordHash = passwordEncoder.encode("password123")!!,
            fullName = "Ahmet Yılmaz",
            role = "RESIDENT",
            building = building,
            block = "A",
            apartmentNumber = "5",
            extension = "105"
        ))

        userRepository.save(User(
            username = "resident2",
            passwordHash = passwordEncoder.encode("password123")!!,
            fullName = "Fatma Kaya",
            role = "RESIDENT",
            building = building,
            block = "B",
            apartmentNumber = "12",
            extension = "212"
        ))

        // Create building contacts
        buildingContactRepository.save(BuildingContact(
            building = building,
            role = "SECURITY",
            displayName = "Security",
            phoneNumber = "+905551234567",
            voipExtension = "900"
        ))

        buildingContactRepository.save(BuildingContact(
            building = building,
            role = "MANAGER",
            displayName = "Manager",
            phoneNumber = "+905559876543",
            voipExtension = "901"
        ))

        buildingContactRepository.save(BuildingContact(
            building = building,
            role = "CONCIERGE",
            displayName = "Caretaker",
            phoneNumber = "+905557654321",
            voipExtension = "902"
        ))

        log.warn("DEMO: example users with public passwords were created. Never use this in a building.")
        log.info("  Users: admin/admin123, resident1/password123, resident2/password123")
        log.info("  Panels: ${device1.deviceId}, ${device2.deviceId}")
    }
}
