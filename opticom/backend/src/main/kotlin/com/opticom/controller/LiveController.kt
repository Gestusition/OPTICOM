package com.opticom.controller

import com.opticom.auth.CurrentUser
import com.opticom.auth.UserPrincipal
import com.opticom.repository.IncidentRepository
import com.opticom.service.CallService
import com.opticom.service.Presence
import com.opticom.websocket.DeviceWebSocketHandler
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** What the open page has to show at once. It asks every 2 seconds. */
@RestController
@RequestMapping("/api")
class LiveController(
    private val currentUser: CurrentUser,
    private val calls: CallService,
    private val incidents: IncidentRepository,
    private val presence: Presence,
    private val panels: DeviceWebSocketHandler
) {
    @GetMapping("/live")
    fun live(@AuthenticationPrincipal principal: UserPrincipal): Map<String, Any?> {
        val user = currentUser.load(principal)
        val building = currentUser.buildingOf(user)
        presence.seen(user.id!!)
        val recent = Instant.now().minus(Duration.ofMinutes(10))
        val alarms = if (user.role != "ADMIN") emptyList() else
            incidents.findTop50ByBuildingIdOrderByCreatedAtDesc(building)
                .filter { it.createdAt.isAfter(recent) }
        return mapOf(
            "ringing" to calls.ringing(user).map {
                mapOf("id" to it.id, "deviceId" to it.device?.deviceId, "deviceName" to it.device?.name)
            },
            "alarms" to alarms.map {
                mapOf(
                    "id" to it.id, "location" to it.location, "createdAt" to it.createdAt,
                    "username" to it.user?.username, "apartmentNumber" to it.user?.apartmentNumber
                )
            }
        )
    }

    @PostMapping("/calls/{id}/answer")
    fun answer(@PathVariable id: UUID, @AuthenticationPrincipal principal: UserPrincipal) =
        finish(id, principal, true)

    @PostMapping("/calls/{id}/reject")
    fun reject(@PathVariable id: UUID, @AuthenticationPrincipal principal: UserPrincipal) =
        finish(id, principal, false)

    private fun finish(id: UUID, principal: UserPrincipal, answered: Boolean): Map<String, Any?> {
        val call = calls.finish(id, currentUser.load(principal), answered)
        call.device?.deviceId?.let { panels.sendCallResult(it, id.toString(), call.status) }
        return mapOf("id" to call.id, "status" to call.status)
    }
}
