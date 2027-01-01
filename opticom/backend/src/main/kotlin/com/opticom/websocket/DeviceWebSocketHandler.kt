package com.opticom.websocket

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.opticom.service.AccessLogService
import com.opticom.service.CallService
import com.opticom.service.DeviceService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Connections to the panels. A panel has to send REGISTER with its token first. From
 * then on the connection belongs to that panel, whatever its messages claim.
 */
@Component
class DeviceWebSocketHandler(
    private val json: ObjectMapper,
    private val devices: DeviceService,
    private val calls: CallService,
    private val accessLog: AccessLogService,
    @Value("\${opticom.panel-timeout-seconds}") timeoutSeconds: Long
) : TextWebSocketHandler() {

    private class Panel(val deviceId: String, val session: WebSocketSession) {
        @Volatile
        var lastSeen: Instant = Instant.now()
    }

    private val log = LoggerFactory.getLogger(DeviceWebSocketHandler::class.java)
    private val timeout = Duration.ofSeconds(timeoutSeconds)
    private val byDevice = ConcurrentHashMap<String, Panel>()
    private val bySession = ConcurrentHashMap<String, Panel>()

    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
        val parsed = try {
            json.readTree(message.payload)
        } catch (e: JsonProcessingException) {
            session.close(CloseStatus.BAD_DATA)
            return
        }
        val type = parsed.path("type").asText()
        val payload = parsed.path("payload")
        val panel = bySession[session.id]
        if (panel == null) {
            if (type == "REGISTER") register(session, payload)
            else session.close(CloseStatus.POLICY_VIOLATION.withReason("REGISTER first"))
            return
        }
        panel.lastSeen = Instant.now()
        when (type) {
            "HEARTBEAT" -> devices.seen(panel.deviceId, online = true)
            "BUTTON_PRESS" -> buttonPress(panel, payload)
            "OPEN_DOOR_ACK" -> doorAnswer(panel, payload)
            else -> log.warn("Unknown message from panel {}", panel.deviceId)
        }
    }

    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
        val panel = bySession.remove(session.id) ?: return
        // False when the panel has already connected again on a new session.
        if (byDevice.remove(panel.deviceId, panel)) {
            devices.seen(panel.deviceId, online = false)
            log.info("Panel {} disconnected", panel.deviceId)
        }
    }

    private fun register(session: WebSocketSession, payload: JsonNode) {
        val deviceId = payload.path("deviceId").asText()
        val address = session.remoteAddress?.address?.hostAddress
        val device = devices.signIn(deviceId, payload.path("token").asText(), address)
        if (device == null) {
            log.warn("Refused a panel from {}", address)
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Unknown device or wrong token"))
            return
        }
        // Messages come from several threads, and a session allows one at a time only.
        val panel = Panel(device.deviceId, ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024))
        bySession[session.id] = panel
        byDevice.put(device.deviceId, panel)?.session?.close(CloseStatus.NORMAL)
        log.info("Panel {} connected", device.deviceId)
        send(panel, "REGISTER_ACK", mapOf("status" to "ok", "deviceId" to device.deviceId))
    }

    private fun buttonPress(panel: Panel, payload: JsonNode) {
        val apartment = payload.path("apartmentNumber").asText()
        val started = devices.find(panel.deviceId)?.let { calls.start(it, apartment) }
        if (started == null) {
            send(panel, "CALL_FAILED", mapOf("apartmentNumber" to apartment, "reason" to "Unknown apartment"))
            return
        }
        send(
            panel, "CALL_INITIATED",
            mapOf(
                "callId" to started.call.id.toString(), "apartmentNumber" to apartment,
                "notified" to started.notified
            )
        )
    }

    private fun doorAnswer(panel: Panel, payload: JsonNode) {
        val opened = payload.path("ok").asBoolean(false)
        val id = try {
            UUID.fromString(payload.path("actionId").asText())
        } catch (e: IllegalArgumentException) {
            null
        }
        if (id == null || !accessLog.finish(id, panel.deviceId, opened)) {
            log.warn("Panel {} answered a request that it did not get", panel.deviceId)
        }
    }

    // --- used by the API ---------------------------------------------------

    fun isOnline(deviceId: String): Boolean {
        val panel = byDevice[deviceId] ?: return false
        return panel.session.isOpen && Duration.between(panel.lastSeen, Instant.now()) < timeout
    }

    /** Returns false when the message could not be sent. */
    fun sendOpenDoor(deviceId: String, actionId: String): Boolean {
        val panel = byDevice[deviceId] ?: return false
        return send(panel, "OPEN_DOOR", mapOf("actionId" to actionId))
    }

    /** status is ANSWERED or REJECTED. */
    fun sendCallResult(deviceId: String, callId: String, status: String) {
        byDevice[deviceId]?.let { send(it, "CALL_$status", mapOf("callId" to callId)) }
    }

    fun disconnect(deviceId: String) {
        byDevice[deviceId]?.session?.close(CloseStatus.POLICY_VIOLATION.withReason("The token changed"))
    }

    private fun send(panel: Panel, type: String, payload: Map<String, Any>): Boolean = try {
        panel.session.sendMessage(
            TextMessage(json.writeValueAsString(mapOf("type" to type, "payload" to payload)))
        )
        true
    } catch (e: Exception) {
        log.warn("Could not send {} to panel {}: {}", type, panel.deviceId, e.message)
        false
    }
}
