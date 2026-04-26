package com.opticom.websocket

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.opticom.service.CallService
import com.opticom.service.DeviceService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.util.concurrent.ConcurrentHashMap

@Component
class DeviceWebSocketHandler(
    private val objectMapper: ObjectMapper,
    private val deviceService: DeviceService,
    private val callService: CallService
) : TextWebSocketHandler() {

    private val log = LoggerFactory.getLogger(DeviceWebSocketHandler::class.java)
    private val devices = ConcurrentHashMap<String, WebSocketSession>()
    private val sessionToDevice = ConcurrentHashMap<String, String>()

    override fun afterConnectionEstablished(session: WebSocketSession) {
        log.info("WebSocket connection established: ${session.id}")
    }

    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
        try {
            val msg = objectMapper.readTree(message.payload)
            val type = msg.get("type")?.asText() ?: return
            val payload = msg.get("payload") ?: objectMapper.createObjectNode()

            when (type) {
                "REGISTER" -> handleRegister(session, payload)
                "HEARTBEAT" -> handleHeartbeat(session, payload)
                "BUTTON_PRESS" -> handleButtonPress(session, payload)
                "OPEN_DOOR_ACK" -> handleOpenDoorAck(session, payload)
                else -> log.warn("Unknown message type: $type")
            }
        } catch (e: Exception) {
            log.error("Error handling WebSocket message: ${e.message}", e)
        }
    }

    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
        val deviceId = sessionToDevice.remove(session.id)
        if (deviceId != null) {
            devices.remove(deviceId)
            deviceService.markOffline(deviceId)
            log.info("Device disconnected: $deviceId")
        }
    }

    private fun handleRegister(session: WebSocketSession, payload: JsonNode) {
        val deviceId = payload.get("deviceId")?.asText() ?: return
        val hwInfo = payload.get("hwInfo")?.asText()

        devices[deviceId] = session
        sessionToDevice[session.id] = deviceId
        deviceService.registerDevice(deviceId, session.remoteAddress?.address?.hostAddress)

        log.info("Device registered: $deviceId (hw: $hwInfo)")

        // Send ACK
        sendMessage(session, "REGISTER_ACK", mapOf("status" to "ok", "deviceId" to deviceId))
    }

    private fun handleHeartbeat(session: WebSocketSession, payload: JsonNode) {
        val deviceId = payload.get("deviceId")?.asText() ?: return
        deviceService.updateHeartbeat(deviceId)
    }

    private fun handleButtonPress(session: WebSocketSession, payload: JsonNode) {
        val deviceId = payload.get("deviceId")?.asText() ?: return
        val apartmentNumber = payload.get("apartmentNumber")?.asText() ?: return

        log.info("Button press from device $deviceId for apartment $apartmentNumber")

        val device = deviceService.findByDeviceId(deviceId) ?: return
        val call = callService.createCall(device, apartmentNumber)

        // Notify users in apartment via push notification
        device.building?.id?.let { buildingId ->
            val users = callService.getUsersForApartment(buildingId, apartmentNumber)
            log.info("Notifying ${users.size} user(s) in apartment $apartmentNumber")
            // Push notifications handled by NotificationService (stubbed)
        }

        // Send call confirmation back to device
        sendMessage(session, "CALL_INITIATED", mapOf(
            "callId" to call.id.toString(),
            "apartmentNumber" to apartmentNumber
        ))
    }

    private fun handleOpenDoorAck(session: WebSocketSession, payload: JsonNode) {
        val deviceId = payload.get("deviceId")?.asText() ?: return
        val actionId = payload.get("actionId")?.asText() ?: return
        val ok = payload.get("ok")?.asBoolean() ?: false

        log.info("OPEN_DOOR_ACK from $deviceId: actionId=$actionId ok=$ok")
    }

    // --- Public methods for sending commands to devices ---

    fun sendOpenDoor(deviceId: String, actionId: String, authorUserId: String) {
        val session = devices[deviceId]
        if (session != null && session.isOpen) {
            sendMessage(session, "OPEN_DOOR", mapOf(
                "actionId" to actionId,
                "authorUserId" to authorUserId
            ))
            log.info("OPEN_DOOR sent to device $deviceId (action: $actionId)")
        } else {
            log.warn("Device $deviceId not connected, cannot send OPEN_DOOR")
        }
    }

    fun sendStartCall(deviceId: String, callId: String, apartmentNumber: String) {
        val session = devices[deviceId]
        if (session != null && session.isOpen) {
            sendMessage(session, "START_CALL", mapOf(
                "callId" to callId,
                "apartmentNumber" to apartmentNumber
            ))
        }
    }

    fun isDeviceOnline(deviceId: String): Boolean {
        val session = devices[deviceId]
        return session != null && session.isOpen
    }

    fun getOnlineDeviceIds(): Set<String> = devices.keys.toSet()

    private fun sendMessage(session: WebSocketSession, type: String, payload: Map<String, Any>) {
        try {
            val message = objectMapper.writeValueAsString(mapOf(
                "type" to type,
                "payload" to payload
            ))
            session.sendMessage(TextMessage(message))
        } catch (e: Exception) {
            log.error("Failed to send message: ${e.message}", e)
        }
    }
}
