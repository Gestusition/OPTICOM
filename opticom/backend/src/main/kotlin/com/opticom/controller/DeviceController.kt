package com.opticom.controller

import com.opticom.auth.UserPrincipal
import com.opticom.service.AccessLogService
import com.opticom.service.CallService
import com.opticom.service.DeviceService
import com.opticom.service.NotificationService
import com.opticom.websocket.DeviceWebSocketHandler
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class StartCallRequest(val apartmentNumber: String, val callType: String = "DOORBELL")
data class OpenDoorRequest(val userId: String? = null, val reason: String? = null)

@RestController
@RequestMapping("/api/devices")
class DeviceController(
    private val deviceService: DeviceService,
    private val callService: CallService,
    private val accessLogService: AccessLogService,
    private val notificationService: NotificationService,
    private val webSocketHandler: DeviceWebSocketHandler
) {
    @PostMapping("/{deviceId}/start-call")
    fun startCall(
        @PathVariable deviceId: String,
        @RequestBody request: StartCallRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Any> {
        val device = deviceService.findByDeviceId(deviceId)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(mapOf("error" to "Device not found"))

        val call = callService.createCall(device, request.apartmentNumber, request.callType)

        // Find users in this apartment and notify them
        device.building?.id?.let { buildingId ->
            val users = callService.getUsersForApartment(buildingId, request.apartmentNumber)
            users.forEach { user ->
                user.pushToken?.let { token ->
                    notificationService.sendCallNotification(
                        pushToken = token,
                        callId = call.id.toString(),
                        deviceId = deviceId,
                        apartment = request.apartmentNumber
                    )
                }
            }
        }

        return ResponseEntity.ok(mapOf("callId" to call.id))
    }

    @PostMapping("/{deviceId}/open-door")
    fun openDoor(
        @PathVariable deviceId: String,
        @RequestBody request: OpenDoorRequest,
        @AuthenticationPrincipal principal: UserPrincipal
    ): ResponseEntity<Any> {
        val device = deviceService.findByDeviceId(deviceId)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(mapOf("error" to "Device not found"))

        // Create access log
        val userId = request.userId ?: principal.userId
        val user = com.opticom.model.User(id = UUID.fromString(userId))
        val logEntry = accessLogService.logAccess(
            device = device,
            user = user,
            action = "OPEN_DOOR",
            source = "MOBILE"
        )

        // Send OPEN_DOOR command to device via WebSocket
        val actionId = logEntry.id.toString()
        webSocketHandler.sendOpenDoor(deviceId, actionId, principal.userId)

        return ResponseEntity.ok(mapOf(
            "status" to "sent",
            "logId" to logEntry.id
        ))
    }

    @GetMapping
    fun listDevices(@AuthenticationPrincipal principal: UserPrincipal): ResponseEntity<Any> {
        // TODO: Filter by user's building
        return ResponseEntity.ok(deviceService.findByBuilding(UUID.randomUUID()))
    }
}
