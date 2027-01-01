package com.opticom.controller

import com.opticom.auth.CurrentUser
import com.opticom.auth.UserPrincipal
import com.opticom.config.notFound
import com.opticom.service.AccessLogService
import com.opticom.service.CallService
import com.opticom.service.DeviceService
import com.opticom.websocket.DeviceWebSocketHandler
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class StartCallRequest(val apartmentNumber: String)
data class OpenDoorRequest(val reason: String? = null)
data class CreateDeviceRequest(val deviceId: String, val name: String? = null)

/** Every function works on panels in the building of the user only. */
@RestController
@RequestMapping("/api/devices")
class DeviceController(
    private val currentUser: CurrentUser,
    private val devices: DeviceService,
    private val calls: CallService,
    private val accessLog: AccessLogService,
    private val panels: DeviceWebSocketHandler
) {
    @GetMapping
    fun list(@AuthenticationPrincipal principal: UserPrincipal): List<Map<String, Any?>> {
        val building = currentUser.buildingOf(currentUser.load(principal))
        return devices.allInBuilding(building).map {
            mapOf(
                "deviceId" to it.deviceId, "name" to it.name,
                "online" to panels.isOnline(it.deviceId), "lastSeen" to it.lastSeen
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

    @PostMapping("/{deviceId}/start-call")
    fun startCall(
        @PathVariable deviceId: String,
        @RequestBody request: StartCallRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): Map<String, Any?> {
        val building = currentUser.buildingOf(currentUser.load(principal))
        val device = devices.inBuilding(deviceId, building)
        val started = calls.start(device, request.apartmentNumber) ?: throw notFound("Apartment")
        return mapOf("callId" to started.call.id, "notified" to started.notified)
    }

    @PostMapping("/{deviceId}/open-door")
    fun openDoor(
        @PathVariable deviceId: String,
        @RequestBody(required = false) request: OpenDoorRequest?,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Map<String, Any?>> {
        val user = currentUser.load(principal)
        val device = devices.inBuilding(deviceId, currentUser.buildingOf(user))
        val entry = accessLog.doorRequest(device, user, request?.reason, panels.isOnline(deviceId))
        if (entry.result == "SENT" && panels.sendOpenDoor(deviceId, entry.id.toString())) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(mapOf("status" to "SENT", "logId" to entry.id))
        }
        if (entry.result == "SENT") accessLog.finish(entry.id!!, deviceId, false)
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(mapOf("error" to "The panel is offline, the door was not opened", "logId" to entry.id))
    }

    /** SENT until the panel answers, then OPENED or FAILED. */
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
