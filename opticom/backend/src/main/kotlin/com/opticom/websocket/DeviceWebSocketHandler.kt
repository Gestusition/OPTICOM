package com.opticom.websocket

import com.opticom.service.AccessLogService
import com.opticom.service.CallService
import com.opticom.service.DeviceService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator
import org.springframework.web.socket.handler.TextWebSocketHandler
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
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

        /** The panel could not switch its relay off. */
        @Volatile
        var stuck = false
    }

    private val log = LoggerFactory.getLogger(DeviceWebSocketHandler::class.java)
    private val timeout = Duration.ofSeconds(timeoutSeconds)
    private val byDevice = ConcurrentHashMap<String, Panel>()
    private val bySession = ConcurrentHashMap<String, Panel>()
    private val unknown = ConcurrentHashMap<WebSocketSession, Instant>() // no REGISTER yet

    override fun afterConnectionEstablished(session: WebSocketSession) {
        if (unknown.size >= MAX_UNKNOWN) session.close(CloseStatus.SERVICE_OVERLOAD)
        else unknown[session] = Instant.now()
    }

    /** Anybody can connect, so a connection without a token must not stay. */
    @Scheduled(fixedDelay = 2000)
    fun closeUnknown() {
        val limit = Instant.now().minus(REGISTER_WITHIN)
        for (session in unknown.filterValues { it < limit }.keys) {
            unknown.remove(session)
            try {
                session.close(CloseStatus.POLICY_VIOLATION.withReason("REGISTER first"))
            } catch (e: Exception) {
                log.debug("Could not close a connection: {}", e.message)
            }
        }
    }

    override fun handleTextMessage(session: WebSocketSession, message: TextMessage) {
        val parsed = try {
            json.readTree(message.payload)
        } catch (e: JacksonException) {
            session.close(CloseStatus.BAD_DATA)
            return
        }
        val type = parsed.path("type").asString("")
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
            "DOOR_READY" -> doorReady(panel, payload)
            "OPEN_DOOR_ACK" -> doorAnswer(panel, payload)
            "DOOR_STUCK" -> doorStuck(panel, payload)
            else -> log.warn("Unknown message from panel {}", panel.deviceId)
        }
    }

    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
        unknown.remove(session)
        val panel = bySession.remove(session.id) ?: return
        // False when the panel has already connected again on a new session.
        if (byDevice.remove(panel.deviceId, panel)) {
            devices.seen(panel.deviceId, online = false)
            log.info("Panel {} disconnected", panel.deviceId)
        }
    }

    private fun register(session: WebSocketSession, payload: JsonNode) {
        val deviceId = payload.path("deviceId").asString("")
        val address = session.remoteAddress?.address?.hostAddress
        val token = payload.path("token").asString("")
        unknown.remove(session)
        val device = devices.signIn(deviceId, token, address)
        if (device == null) {
            log.warn("Refused a panel from {}", address)
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Unknown device or wrong token"))
            return
        }
        // Messages come from several threads, and a session allows one at a time only.
        val panel = Panel(device.deviceId, ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024))
        bySession[session.id] = panel
        byDevice.put(device.deviceId, panel)?.let {
            log.warn("Panel {} connected again from {}. Two panels must not share a token", deviceId, address)
            it.session.close(REPLACED)
        }
        // A new token may have been made since signIn, before this connection could be closed.
        if (!devices.tokenIsRight(deviceId, token)) {
            panel.session.close(CloseStatus.POLICY_VIOLATION.withReason("The token changed"))
            return
        }
        log.info("Panel {} connected", device.deviceId)
        send(panel, "REGISTER_ACK", mapOf("status" to "ok", "deviceId" to device.deviceId))
    }

    private fun buttonPress(panel: Panel, payload: JsonNode) {
        val apartment = payload.path("apartmentNumber").asString("")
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

    private fun actionId(payload: JsonNode): UUID? = try {
        UUID.fromString(payload.path("actionId").asString(""))
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun doorReady(panel: Panel, payload: JsonNode) {
        val id = actionId(payload) ?: return
        if (accessLog.allow(id, panel.deviceId)) {
            send(panel, "OPEN_DOOR", mapOf("actionId" to id.toString()))
        } else {
            log.warn("Panel {} got a request too late, the door stays closed", panel.deviceId)
            send(panel, "DOOR_EXPIRED", mapOf("actionId" to id.toString()))
        }
    }

    private fun doorStuck(panel: Panel, payload: JsonNode) {
        panel.stuck = payload.path("stuck").asBoolean(true)
        if (panel.stuck) log.error("Panel {} cannot switch its relay off, the door may be OPEN", panel.deviceId)
        else log.warn("Panel {} could switch its relay off again", panel.deviceId)
    }

    private fun doorAnswer(panel: Panel, payload: JsonNode) {
        val opened = payload.path("ok").asBoolean(false)
        val id = actionId(payload)
        if (id == null || !accessLog.finish(id, panel.deviceId, opened)) {
            // Panels repeat their last answers after a lost connection.
            log.debug("Panel {} answered a request that is not open", panel.deviceId)
        }
    }

    // --- used by the API ---------------------------------------------------

    fun isOnline(deviceId: String): Boolean {
        val panel = byDevice[deviceId] ?: return false
        return panel.session.isOpen && Duration.between(panel.lastSeen, Instant.now()) < timeout
    }

    fun isStuck(deviceId: String): Boolean = byDevice[deviceId]?.stuck ?: false

    /** Asks the panel to get ready. Returns false when the message could not be sent. */
    fun requestDoor(deviceId: String, actionId: String): Boolean {
        val panel = byDevice[deviceId] ?: return false
        return send(panel, "DOOR_REQUESTED", mapOf("actionId" to actionId))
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

    private companion object {
        const val MAX_UNKNOWN = 1000
        val REGISTER_WITHIN: Duration = Duration.ofSeconds(10)
        val REPLACED = CloseStatus(4000, "Another connection uses this token")
    }
}
