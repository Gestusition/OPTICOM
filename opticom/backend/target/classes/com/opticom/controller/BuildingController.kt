package com.opticom.controller

import com.opticom.auth.UserPrincipal
import com.opticom.model.Announcement
import com.opticom.model.Building
import com.opticom.model.User
import com.opticom.repository.AnnouncementRepository
import com.opticom.repository.BuildingContactRepository
import com.opticom.repository.BuildingRepository
import com.opticom.repository.UserRepository
import com.opticom.service.NotificationService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class PanicRequest(val userId: String? = null, val location: String? = null)
data class AnnouncementRequest(val title: String, val body: String? = null, val pinned: Boolean = false)

@RestController
@RequestMapping("/api/buildings")
class BuildingController(
    private val buildingRepository: BuildingRepository,
    private val buildingContactRepository: BuildingContactRepository,
    private val announcementRepository: AnnouncementRepository,
    private val userRepository: UserRepository,
    private val notificationService: NotificationService
) {
    @GetMapping("/{buildingId}/contacts")
    fun getContacts(
        @PathVariable buildingId: UUID,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Any> {
        val contacts = buildingContactRepository.findByBuildingId(buildingId)
        return ResponseEntity.ok(contacts.map { c ->
            mapOf(
                "id" to c.id,
                "role" to c.role,
                "displayName" to c.displayName,
                "phoneNumber" to c.phoneNumber,
                "voipExtension" to c.voipExtension
            )
        })
    }

    @PostMapping("/{buildingId}/panic")
    fun panic(
        @PathVariable buildingId: UUID,
        @RequestBody request: PanicRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Any> {
        val building = buildingRepository.findById(buildingId).orElse(null)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(mapOf("error" to "Building not found"))

        val incidentId = UUID.randomUUID().toString()

        // Notify security contacts
        val securityContacts = buildingContactRepository.findByBuildingIdAndRole(buildingId, "SECURITY")
        securityContacts.forEach { contact ->
            // In production: trigger SIP call or SMS
            // For now: log it
            notificationService.sendPushNotification(
                pushToken = contact.phoneNumber ?: "",
                title = "PANIC ALERT",
                body = "Emergency at ${building.name}",
                data = mapOf("type" to "PANIC", "incidentId" to incidentId)
            )
        }

        return ResponseEntity.ok(mapOf(
            "incidentId" to incidentId,
            "status" to "REPORTED",
            "building" to building.name
        ))
    }

    @GetMapping("/{buildingId}/announcements")
    fun getAnnouncements(
        @PathVariable buildingId: UUID,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Any> {
        val announcements = announcementRepository.findByBuildingIdOrdered(buildingId)
        return ResponseEntity.ok(announcements.map { a ->
            mapOf(
                "id" to a.id,
                "title" to a.title,
                "body" to a.body,
                "pinned" to a.pinned,
                "createdAt" to a.createdAt
            )
        })
    }

    @PostMapping("/{buildingId}/announcements")
    fun createAnnouncement(
        @PathVariable buildingId: UUID,
        @RequestBody request: AnnouncementRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Any> {
        // Only admin can create announcements
        if (principal.role != "ADMIN") {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(mapOf("error" to "Only admins can create announcements"))
        }

        val building = buildingRepository.findById(buildingId).orElse(null)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(mapOf("error" to "Building not found"))

        val announcement = Announcement(
            building = building,
            title = request.title,
            body = request.body,
            pinned = request.pinned,
            createdBy = User(id = UUID.fromString(principal.userId))
        )
        val saved = announcementRepository.save(announcement)

        return ResponseEntity.status(HttpStatus.CREATED).body(mapOf(
            "id" to saved.id,
            "title" to saved.title,
            "createdAt" to saved.createdAt
        ))
    }
}
