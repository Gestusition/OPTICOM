package com.opticom.controller

import com.opticom.auth.CurrentUser
import com.opticom.auth.UserPrincipal
import com.opticom.config.badRequest
import com.opticom.model.Announcement
import com.opticom.model.Incident
import com.opticom.repository.AccessLogRepository
import com.opticom.repository.AnnouncementRepository
import com.opticom.repository.BuildingContactRepository
import com.opticom.repository.IncidentRepository
import com.opticom.repository.UserRepository
import com.opticom.service.Presence
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class PanicRequest(val location: String? = null)
data class AnnouncementRequest(val title: String, val body: String? = null, val pinned: Boolean = false)

@RestController
@RequestMapping("/api/buildings/{buildingId}")
class BuildingController(
    private val currentUser: CurrentUser,
    private val contacts: BuildingContactRepository,
    private val announcements: AnnouncementRepository,
    private val incidents: IncidentRepository,
    private val users: UserRepository,
    private val presence: Presence,
    private val logs: AccessLogRepository
) {
    private val log = LoggerFactory.getLogger(BuildingController::class.java)

    @GetMapping("/contacts")
    fun contacts(
        @PathVariable buildingId: UUID,
        @AuthenticationPrincipal principal: UserPrincipal
    ): List<Map<String, Any?>> {
        currentUser.inBuilding(principal, buildingId)
        return contacts.findByBuildingId(buildingId).map {
            mapOf(
                "id" to it.id,
                "role" to it.role,
                "displayName" to it.displayName,
                "phoneNumber" to it.phoneNumber,
                "voipExtension" to it.voipExtension
            )
        }
    }

    /** Stores the incident. notified tells the truth: 0 means that nobody knows yet. */
    @PostMapping("/panic")
    fun panic(
        @PathVariable buildingId: UUID,
        @RequestBody(required = false) request: PanicRequest?,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Map<String, Any?>> {
        val user = currentUser.inBuilding(principal, buildingId)
        val incident = incidents.save(
            Incident(building = user.building, user = user, location = request?.location?.take(200))
        )
        // Administrators see it when they have the page open. Nobody else is informed.
        val notified = users.findByBuildingId(buildingId)
            .count { it.role == "ADMIN" && it.id != user.id && presence.isWatching(it.id!!) }
        log.warn("Incident {}: {} administrators were informed", incident.id, notified)
        val body = mutableMapOf<String, Any?>(
            "incidentId" to incident.id, "status" to "RECORDED", "notified" to notified
        )
        if (notified == 0) body["warning"] = "Nobody was informed. Call security or 112."
        return ResponseEntity.status(HttpStatus.CREATED).body(body)
    }

    @GetMapping("/incidents")
    fun incidents(
        @PathVariable buildingId: UUID,
        @AuthenticationPrincipal principal: UserPrincipal
    ): List<Map<String, Any?>> {
        currentUser.admin(principal)
        currentUser.inBuilding(principal, buildingId)
        return incidents.findTop50ByBuildingIdOrderByCreatedAtDesc(buildingId).map {
            mapOf(
                "id" to it.id, "location" to it.location, "createdAt" to it.createdAt,
                "username" to it.user?.username, "apartmentNumber" to it.user?.apartmentNumber
            )
        }
    }

    /** Who asked for which door, and what became of it. */
    @GetMapping("/door-log")
    fun doorLog(
        @PathVariable buildingId: UUID,
        @AuthenticationPrincipal principal: UserPrincipal
    ): List<Map<String, Any?>> {
        currentUser.admin(principal)
        currentUser.inBuilding(principal, buildingId)
        return logs.findForBuilding(buildingId, PageRequest.of(0, 50)).map {
            mapOf(
                "id" to it.id, "deviceName" to (it.device?.name ?: it.device?.deviceId),
                "username" to it.user?.username, "apartmentNumber" to it.user?.apartmentNumber,
                "time" to it.timestamp, "result" to it.result
            )
        }
    }

    @GetMapping("/announcements")
    fun announcements(
        @PathVariable buildingId: UUID,
        @AuthenticationPrincipal principal: UserPrincipal
    ): List<Map<String, Any?>> {
        currentUser.inBuilding(principal, buildingId)
        return announcements.findByBuildingIdOrdered(buildingId).map {
            mapOf(
                "id" to it.id, "title" to it.title, "body" to it.body,
                "pinned" to it.pinned, "createdAt" to it.createdAt
            )
        }
    }

    @PostMapping("/announcements")
    fun announce(
        @PathVariable buildingId: UUID,
        @RequestBody request: AnnouncementRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Map<String, Any?>> {
        val admin = currentUser.admin(principal)
        currentUser.inBuilding(principal, buildingId)
        if (request.title.isBlank() || request.title.length > 200) {
            throw badRequest("A title has 1 to 200 characters")
        }
        val saved = announcements.save(
            Announcement(
                building = admin.building, title = request.title, body = request.body,
                pinned = request.pinned, createdBy = admin
            )
        )
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mapOf("id" to saved.id, "title" to saved.title, "createdAt" to saved.createdAt))
    }
}
