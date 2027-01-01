package com.opticom.controller

import com.opticom.auth.CurrentUser
import com.opticom.auth.UserPrincipal
import com.opticom.config.RateLimiter
import com.opticom.config.notFound
import com.opticom.config.tooMany
import com.opticom.service.AccessLogService
import com.opticom.service.DeviceService
import com.opticom.websocket.DeviceWebSocketHandler
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.time.Duration
import java.util.UUID

data class OpenDoorRequest(val reason: String? = null)
data class CreateDeviceRequest(val deviceId: String, val name: String? = null)

/** Every function works on panels in the building of the user only. */
@RestController
@RequestMapping("/api/devices")
class DeviceController(
    private val currentUser: CurrentUser,
    private val devices: DeviceService,
    private val accessLog: AccessLogService,
    private val panels: DeviceWebSocketHandler
) {
    private val openings = RateLimiter(20, Duration.ofMinutes(1))

    @GetMapping
    fun list(@AuthenticationPrincipal principal: UserPrincipal): List<Map<String, Any?>> {
        val building = currentUser.buildingOf(currentUser.load(principal))
        return devices.allInBuilding(building).map {
            mapOf(
                "deviceId" to it.deviceId, "name" to it.name,
                "online" to panels.isOnline(it.deviceId), "lastSeen" to it.lastSeen,
                "stuck" to panels.isStuck(it.deviceId)
            )
        }
    }

    @PostMapping
    fun create(
        @RequestBody request: CreateDeviceRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Map<String, String>> {
        val admin = currentUser.admin(principal)
        currentUser.buildingOf(admin)
        val token = devices.create(request.deviceId, request.name, admin.building!!)
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mapOf("deviceId" to request.deviceId, "token" to token))
    }

    @PostMapping("/{deviceId}/token")
    fun renewToken(
        @PathVariable deviceId: String,
        @AuthenticationPrincipal principal: UserPrincipal
    ): Map<String, String> {
        val admin = currentUser.admin(principal)
        val device = devices.inBuilding(deviceId, currentUser.buildingOf(admin))
        val token = devices.renewToken(device)
        panels.disconnect(deviceId)
        return mapOf("deviceId" to deviceId, "token" to token)
    }

    @PostMapping("/{deviceId}/open-door")
    fun openDoor(
        @PathVariable deviceId: String,
        @RequestBody(required = false) request: OpenDoorRequest?,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Map<String, Any?>> {
        val user = currentUser.load(principal)
        val device = devices.inBuilding(deviceId, currentUser.buildingOf(user))
        if (!openings.allows(user.id.toString())) throw tooMany("Too many requests, wait a minute")
        openings.count(user.id.toString())
        val entry = accessLog.doorRequest(device, user, request?.reason, panels.isOnline(deviceId))
        if (entry.result == "SENT" && panels.requestDoor(deviceId, entry.id.toString())) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(mapOf("status" to "SENT", "logId" to entry.id))
        }
        if (entry.result == "SENT") accessLog.notSent(entry.id!!, deviceId)
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(mapOf("error" to "The panel is offline, the door was not opened", "logId" to entry.id))
    }

    /** SENT, then OPENING, then OPENED or FAILED. EXPIRED when the panel was too slow. */
    @GetMapping("/{deviceId}/open-door/{logId}")
    fun doorResult(
        @PathVariable deviceId: String,
        @PathVariable logId: UUID,
        @AuthenticationPrincipal principal: UserPrincipal
    ): Map<String, Any?> {
        val building = currentUser.buildingOf(currentUser.load(principal))
        val device = devices.inBuilding(deviceId, building)
        val entry = accessLog.find(logId)?.takeIf { it.device?.id == device.id }
            ?: throw notFound("Request")
        return mapOf("status" to entry.result, "logId" to entry.id)
    }
}
