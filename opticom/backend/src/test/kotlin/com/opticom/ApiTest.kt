package com.opticom

import com.opticom.auth.JwtTokenProvider
import com.opticom.config.FirstAdmin
import com.opticom.model.Building
import com.opticom.model.User
import com.opticom.repository.AccessLogRepository
import com.opticom.repository.BuildingRepository
import com.opticom.repository.CallRepository
import com.opticom.repository.DeviceRepository
import com.opticom.repository.UserRepository
import com.opticom.service.AccessLogService
import com.opticom.service.CallService
import com.opticom.service.DeviceService
import com.opticom.service.DeviceTokens
import com.opticom.websocket.DeviceWebSocketHandler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.domain.PageRequest
import org.springframework.mock.env.MockEnvironment
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Runs the real server with a real database, and talks to it from outside. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiTest {
    @Value("\${local.server.port}")
    private var port = 0

    @Autowired
    private lateinit var json: ObjectMapper

    @Autowired
    private lateinit var buildings: BuildingRepository

    @Autowired
    private lateinit var users: UserRepository

    @Autowired
    private lateinit var logs: AccessLogRepository

    @Autowired
    private lateinit var callRepository: CallRepository

    @Autowired
    private lateinit var devices: DeviceRepository

    @Autowired
    private lateinit var deviceService: DeviceService

    @Autowired
    private lateinit var callService: CallService

    @Autowired
    private lateinit var accessLog: AccessLogService

    @Autowired
    private lateinit var tokens: JwtTokenProvider

    @Autowired
    private lateinit var transactions: PlatformTransactionManager

    @Autowired
    private lateinit var passwords: PasswordEncoder

    private val http = HttpClient.newHttpClient()
    private val panels = mutableListOf<Panel>()

    private inner class Person(val name: String, val id: UUID, val building: UUID) {
        val token: String = login(name).path("accessToken").asString("")
    }

    private lateinit var admin: Person
    private lateinit var resident: Person
    private lateinit var stranger: Person // lives in another building
    private lateinit var panelId: String
    private lateinit var panelToken: String

    @BeforeEach
    fun twoBuildings() {
        val here = buildings.save(Building(name = "Here"))
        val there = buildings.save(Building(name = "There"))
        admin = person("ADMIN", here, "1")
        resident = person("RESIDENT", here, "5")
        stranger = person("ADMIN", there, "5")
        panelId = "P-" + UUID.randomUUID()
        val created = call("POST", "/api/devices", admin, mapOf("deviceId" to panelId, "name" to "Door"))
        assertEquals(201, created.status)
        panelToken = created.body.path("token").asString("")
    }

    @AfterEach
    fun closePanels() = panels.forEach { it.close() }

    private fun person(role: String, building: Building, apartment: String): Person {
        val name = role.lowercase() + "-" + UUID.randomUUID()
        val saved = users.save(
            User(
                username = name, passwordHash = passwords.encode(PASSWORD)!!, role = role,
                building = building, apartmentNumber = apartment
            )
        )
        return Person(name, saved.id!!, building.id!!)
    }

    private class Answer(val status: Int, val body: JsonNode)

    private fun request(method: String, path: String, token: String?, body: Any?, vararg headers: String): Answer {
        val builder = HttpRequest.newBuilder(URI("http://localhost:$port$path"))
            .method(
                method,
                if (body == null) HttpRequest.BodyPublishers.noBody()
                else HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))
            )
        if (body != null) builder.header("Content-Type", "application/json")
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (headers.isNotEmpty()) builder.headers(*headers)
        val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        val isJson = response.headers().firstValue("Content-Type").orElse("").contains("json")
        return Answer(response.statusCode(), json.readTree(if (isJson) response.body() else "{}"))
    }

    private fun call(method: String, path: String, who: Person?, body: Any? = null) =
        request(method, path, who?.token, body)

    private fun login(name: String, password: String = PASSWORD): JsonNode =
        request("POST", "/api/auth/login", null, mapOf("username" to name, "password" to password)).body

    /** A door panel that keeps what it receives. */
    private inner class Panel(token: String?, device: String = panelId) : WebSocket.Listener {
        val received = LinkedBlockingQueue<JsonNode>()
        val closed = CompletableFuture<Int>()
        private val text = StringBuilder()
        private val socket: WebSocket = http.newWebSocketBuilder()
            .buildAsync(URI("ws://localhost:$port/ws/device"), this).get(5, TimeUnit.SECONDS)

        init {
            panels += this
            if (token != null) send("REGISTER", mapOf("deviceId" to device, "token" to token))
        }

        override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            text.append(data)
            if (last) {
                received.add(json.readTree(text.toString()))
                text.clear()
            }
            webSocket.request(1)
            return null
        }

        override fun onClose(webSocket: WebSocket, code: Int, reason: String): CompletionStage<*>? {
            closed.complete(code)
            return null
        }

        fun send(type: String, payload: Map<String, Any?>) {
            socket.sendText(json.writeValueAsString(mapOf("type" to type, "payload" to payload)), true)
                .get(5, TimeUnit.SECONDS)
        }

        fun next(type: String): JsonNode {
            val message = received.poll(5, TimeUnit.SECONDS)
            assertNotNull(message, "no $type")
            assertEquals(type, message!!.path("type").asString(""))
            return message.path("payload")
        }

        fun ready() = apply { next("REGISTER_ACK") }

        /** Gets the request, says that it is ready, and receives the order to open. */
        fun allowed(logId: String, requested: Boolean = false) {
            if (!requested) assertEquals(logId, next("DOOR_REQUESTED").path("actionId").asString(""))
            send("DOOR_READY", mapOf("actionId" to logId))
            assertEquals(logId, next("OPEN_DOOR").path("actionId").asString(""))
        }

        fun close() = socket.abort()
    }

    private fun openDoor(who: Person?) = call("POST", "/api/devices/$panelId/open-door", who, mapOf("reason" to "test"))

    private fun result(logId: String): String =
        call("GET", "/api/devices/$panelId/open-door/$logId", resident).body.path("status").asString("")

    private fun eventually(check: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!check()) {
            assertTrue(System.nanoTime() < end, "did not happen in time")
            Thread.sleep(20)
        }
    }

    // --- doors -----------------------------------------------------------------

    @Test
    fun `door opens and the answer of the panel is stored`() {
        val panel = Panel(panelToken).ready()
        val sent = openDoor(resident)
        assertEquals(202, sent.status)
        val logId = sent.body.path("logId").asString("")
        assertEquals("SENT", result(logId))
        panel.allowed(logId)
        assertEquals("OPENING", result(logId))
        panel.send("OPEN_DOOR_ACK", mapOf("actionId" to logId, "ok" to true))
        eventually { result(logId) == "OPENED" }
    }

    @Test
    fun `a failed relay is not reported as open`() {
        val panel = Panel(panelToken).ready()
        val logId = openDoor(resident).body.path("logId").asString("")
        panel.allowed(logId)
        panel.send("OPEN_DOOR_ACK", mapOf("actionId" to logId, "ok" to false))
        eventually { result(logId) == "FAILED" }
    }

    @Test
    fun `offline panel is an error and not a success`() {
        val answer = openDoor(resident)
        assertEquals(503, answer.status)
        assertEquals("OFFLINE", result(answer.body.path("logId").asString("")))
    }

    @Test
    fun `nobody opens a door of another building, not even its administrator`() {
        val panel = Panel(panelToken).ready()
        assertEquals(404, openDoor(stranger).status)
        assertEquals(401, openDoor(null).status)
        assertNull(panel.received.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `the log names the person who asked`() {
        val answer = call(
            "POST", "/api/devices/$panelId/open-door", resident,
            mapOf("userId" to admin.id.toString())
        )
        assertEquals(503, answer.status)
        val logId = UUID.fromString(answer.body.path("logId").asString(""))
        assertEquals(1, logs.findByUserId(resident.id, PageRequest.of(0, 10)).count { it.id == logId })
    }

    @Test
    fun `a request that hung in the network does not open the door`() {
        val panel = Panel(panelToken).ready()
        val logId = openDoor(resident).body.path("logId").asString("")
        panel.next("DOOR_REQUESTED")
        age(logId)
        panel.send("DOOR_READY", mapOf("actionId" to logId))
        panel.next("DOOR_EXPIRED")
        panel.send("OPEN_DOOR_ACK", mapOf("actionId" to logId, "ok" to true)) // was not allowed
        eventually { result(logId) == "EXPIRED" }
    }

    @Test
    fun `one request opens the door once`() {
        val panel = Panel(panelToken).ready()
        val logId = openDoor(resident).body.path("logId").asString("")
        panel.allowed(logId)
        panel.send("DOOR_READY", mapOf("actionId" to logId))
        panel.next("DOOR_EXPIRED")
    }

    @Test
    fun `an answer that comes later is still stored`() {
        val panel = Panel(panelToken).ready()
        val logId = openDoor(resident).body.path("logId").asString("")
        panel.allowed(logId)
        panel.close()
        age(logId)
        val again = Panel(panelToken).ready()
        again.send("OPEN_DOOR_ACK", mapOf("actionId" to logId, "ok" to true))
        eventually { result(logId) == "OPENED" }
        again.send("OPEN_DOOR_ACK", mapOf("actionId" to logId, "ok" to false)) // the first one counts
        again.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
        again.next("CALL_INITIATED")
        assertEquals("OPENED", result(logId))
    }

    private fun age(logId: String) {
        val entry = logs.findById(UUID.fromString(logId)).orElseThrow()
        logs.save(entry.copy(timestamp = Instant.now().minusSeconds(60)))
    }

    @Test
    fun `nobody can keep a door busy`() {
        val answers = List(21) { openDoor(resident).status }
        assertEquals(List(20) { 503 } + 429, answers)
        assertEquals(503, openDoor(admin).status)
    }

    @Test
    fun `people see that a door is stuck open`() {
        fun stuck() = call("GET", "/api/devices", resident).body[0].path("stuck").asBoolean(false)
        val panel = Panel(panelToken).ready()
        assertFalse(stuck())
        panel.send("DOOR_STUCK", mapOf("stuck" to true))
        eventually { stuck() }
        panel.send("DOOR_STUCK", mapOf("stuck" to false))
        eventually { !stuck() }
    }

    @Test
    fun `door results of another building are not visible`() {
        val logId = openDoor(resident).body.path("logId").asString("")
        assertEquals(404, call("GET", "/api/devices/$panelId/open-door/$logId", stranger).status)
        val own = "P-" + UUID.randomUUID()
        call("POST", "/api/devices", stranger, mapOf("deviceId" to own))
        assertEquals(404, call("GET", "/api/devices/$own/open-door/$logId", stranger).status)
    }

    @Test
    fun `administrators see who asked for a door of their building`() {
        openDoor(resident)
        val path = "/api/buildings/${admin.building}/door-log"
        val log = call("GET", path, admin).body
        assertEquals(1, log.size())
        assertEquals(resident.name, log[0].path("username").asString(""))
        assertEquals("OFFLINE", log[0].path("result").asString(""))
        assertEquals(403, call("GET", path, resident).status)
        assertEquals(404, call("GET", path, stranger).status)
    }

    // --- panels ------------------------------------------------------------------

    @Test
    fun `a connection that does not say who it is gets closed`() {
        val silent = Panel(null)
        assertEquals(1008, silent.closed.get(20, TimeUnit.SECONDS))
    }

    @Test
    fun `a panel that says nothing for too long is offline`() {
        val quick = DeviceWebSocketHandler(json, deviceService, callService, accessLog, 0)
        val session = org.mockito.Mockito.mock(WebSocketSession::class.java)
        org.mockito.Mockito.`when`(session.id).thenReturn("s")
        org.mockito.Mockito.`when`(session.isOpen).thenReturn(true)
        val hello = mapOf("type" to "REGISTER", "payload" to mapOf("deviceId" to panelId, "token" to panelToken))
        quick.handleMessage(session, TextMessage(json.writeValueAsString(hello)))
        assertFalse(quick.isOnline(panelId))
    }

    @Test
    fun `a new token wins against a panel that connects all the time`() {
        // Signing in once wrote the old token back.
        repeat(15) {
            val stop = AtomicBoolean()
            val busy = List(8) {
                thread { while (!stop.get()) deviceService.signIn(panelId, panelToken, "x") }
            }
            Thread.sleep(20)
            val token = call("POST", "/api/devices/$panelId/token", admin).body.path("token").asString("")
            Thread.sleep(20)
            stop.set(true)
            busy.forEach(Thread::join)
            assertTrue(deviceService.tokenIsRight(panelId, token))
            panelToken = token
        }
    }

    @Test
    fun `administrators of other buildings and residents cannot touch panels`() {
        assertEquals(404, call("POST", "/api/devices/$panelId/token", stranger).status)
        assertEquals(403, call("POST", "/api/devices", resident, mapOf("deviceId" to "P-" + UUID.randomUUID())).status)
        Panel(panelToken).ready()
    }

    @Test
    fun `other websites cannot open the connection of a panel`() {
        val error = assertThrows(ExecutionException::class.java) {
            http.newWebSocketBuilder().header("Origin", "http://evil.example")
                .buildAsync(URI("ws://localhost:$port/ws/device"), object : WebSocket.Listener {})
                .get(5, TimeUnit.SECONDS)
        }
        assertEquals(403, (error.cause as WebSocketHandshakeException).response.statusCode())
    }

    @Test
    fun `panel needs the right token`() {
        assertEquals(1008, Panel("wrong").closed.get(5, TimeUnit.SECONDS))
        assertEquals(1008, Panel("").closed.get(5, TimeUnit.SECONDS))
        assertEquals(1008, Panel(panelToken, "UNKNOWN").closed.get(5, TimeUnit.SECONDS))
        assertEquals(503, openDoor(resident).status)
    }

    @Test
    fun `a panel cannot answer for another one`() {
        val other = "P-" + UUID.randomUUID()
        val otherToken = call("POST", "/api/devices", stranger, mapOf("deviceId" to other)).body.path("token").asString("")
        val panel = Panel(panelToken).ready()
        val intruder = Panel(otherToken, other).ready()
        val logId = openDoor(resident).body.path("logId").asString("")
        panel.next("DOOR_REQUESTED")
        intruder.send("DOOR_READY", mapOf("actionId" to logId))
        intruder.next("DOOR_EXPIRED")
        panel.allowed(logId, requested = true)
        intruder.send("OPEN_DOOR_ACK", mapOf("deviceId" to panelId, "actionId" to logId, "ok" to true))
        intruder.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
        intruder.next("CALL_INITIATED") // the first message was handled by now
        assertEquals("OPENING", result(logId))
    }

    @Test
    fun `a new connection replaces the old one and stays online`() {
        val old = Panel(panelToken).ready()
        val new = Panel(panelToken).ready()
        assertEquals(4000, old.closed.get(5, TimeUnit.SECONDS)) // tells a second panel to stop
        Thread.sleep(200)
        assertEquals(202, openDoor(resident).status)
        new.next("DOOR_REQUESTED")
    }

    @Test
    fun `a new token locks the old one out`() {
        val panel = Panel(panelToken).ready()
        assertEquals(403, call("POST", "/api/devices/$panelId/token", resident).status)
        val token = call("POST", "/api/devices/$panelId/token", admin).body.path("token").asString("")
        assertEquals(1008, panel.closed.get(5, TimeUnit.SECONDS))
        assertEquals(1008, Panel(panelToken).closed.get(5, TimeUnit.SECONDS))
        Panel(token).ready()
    }

    @Test
    fun `list shows the panels of the building and who is online`() {
        assertFalse(call("GET", "/api/devices", resident).body[0].path("online").asBoolean(false))
        Panel(panelToken).ready()
        val list = call("GET", "/api/devices", resident).body
        assertEquals(panelId, list[0].path("deviceId").asString(""))
        assertTrue(list[0].path("online").asBoolean(false))
        assertEquals(0, call("GET", "/api/devices", stranger).body.size())
    }

    // --- calls -------------------------------------------------------------------

    @Test
    fun `a ring reaches the resident, who answers`() {
        val panel = Panel(panelToken).ready()
        call("GET", "/api/live", resident)
        panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
        assertEquals(1, panel.next("CALL_INITIATED").path("notified").asInt(-1))
        val ringing = call("GET", "/api/live", resident).body.path("ringing")
        assertEquals(1, ringing.size())
        assertEquals(0, call("GET", "/api/live", admin).body.path("ringing").size())
        assertEquals(0, call("GET", "/api/live", stranger).body.path("ringing").size())

        val path = "/api/calls/${ringing[0].path("id").asString("")}"
        assertEquals(404, call("POST", "$path/answer", stranger).status)
        assertEquals(200, call("POST", "$path/answer", resident).status)
        panel.next("CALL_ANSWERED")
        assertEquals(409, call("POST", "$path/reject", resident).status)
        assertEquals(0, call("GET", "/api/live", resident).body.path("ringing").size())
        val history = call("GET", "/api/users/${resident.id}/calls", resident).body
        assertEquals("ANSWERED", history[0].path("status").asString(""))
    }

    @Test
    fun `the panel learns when nobody can see the call`() {
        val panel = Panel(panelToken).ready()
        panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
        assertEquals(0, panel.next("CALL_INITIATED").path("notified").asInt(-1))
        panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to "999"))
        panel.next("CALL_FAILED")
    }

    @Test
    fun `pressing again does not leave calls behind`() {
        val panel = Panel(panelToken).ready()
        repeat(3) {
            panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to " 5 "))
            panel.next("CALL_INITIATED")
        }
        val ringing = call("GET", "/api/live", resident).body.path("ringing")
        assertEquals(1, ringing.size())
        assertEquals(200, call("POST", "/api/calls/${ringing[0].path("id").asString("")}/answer", resident).status)
        assertEquals(0, call("GET", "/api/live", resident).body.path("ringing").size())
    }

    @Test
    fun `only one person can take a call`() {
        val panel = Panel(panelToken).ready()
        repeat(10) {
            panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
            val id = panel.next("CALL_INITIATED").path("callId").asString("")
            val answers = listOf("answer", "reject").map {
                CompletableFuture.supplyAsync { call("POST", "/api/calls/$id/$it", resident).status }
            }.map { it.get(5, TimeUnit.SECONDS) }
            assertEquals(listOf(200, 409), answers.sorted())
            panel.received.clear()
            Thread.sleep(50)
            panel.received.clear()
        }
    }

    @Test
    fun `a neighbour cannot take the call, and nobody can after a minute`() {
        val neighbour = person("RESIDENT", buildings.findById(admin.building).orElseThrow(), "6")
        val panel = Panel(panelToken).ready()
        panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
        val id = panel.next("CALL_INITIATED").path("callId").asString("")
        assertEquals(404, call("POST", "/api/calls/$id/answer", neighbour).status)
        val old = callRepository.findById(UUID.fromString(id)).orElseThrow()
        callRepository.save(old.copy(startedAt = Instant.now().minusSeconds(61)))
        assertEquals(0, call("GET", "/api/live", resident).body.path("ringing").size())
        assertEquals(409, call("POST", "/api/calls/$id/answer", resident).status)
    }

    @Test
    fun `times carry their time zone`() {
        val panel = Panel(panelToken).ready()
        panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
        panel.next("CALL_INITIATED")
        val time = call("GET", "/api/users/${resident.id}/calls", resident).body[0].path("startedAt").asString("")
        assertTrue(time.endsWith("Z"), time)
        assertTrue(Duration.between(Instant.parse(time), Instant.now()).abs() < Duration.ofMinutes(1))
    }

    // --- people and buildings ------------------------------------------------------

    @Test
    fun `somebody who moved out loses access at once`() {
        val refresh = login(resident.name).path("refreshToken").asString("")
        val path = "/api/users/${resident.id}"
        assertEquals(403, call("PUT", path, resident, mapOf("disabled" to false)).status)
        assertEquals(404, call("PUT", path, stranger, mapOf("disabled" to true)).status)
        assertEquals(200, call("PUT", path, admin, mapOf("disabled" to true)).status)

        assertEquals(401, openDoor(resident).status)
        assertEquals(401, request("POST", "/api/auth/refresh", null, mapOf("refreshToken" to refresh)).status)
        assertTrue(login(resident.name).has("error"))
        val panel = Panel(panelToken).ready()
        panel.send("BUTTON_PRESS", mapOf("apartmentNumber" to "5"))
        panel.next("CALL_FAILED") // nobody lives there now

        assertEquals(200, call("PUT", path, admin, mapOf("disabled" to false)).status)
        assertEquals(401, openDoor(resident).status) // the old session stays closed
        assertTrue(login(resident.name).has("accessToken"))
    }

    @Test
    fun `a new password ends the sessions of the old one`() {
        val other = "another-long-password"
        val path = "/api/users/me/password"
        assertEquals(400, call("POST", path, resident, mapOf("oldPassword" to "wrong", "newPassword" to other)).status)
        assertEquals(400, call("POST", path, resident, mapOf("oldPassword" to PASSWORD, "newPassword" to "short")).status)
        val changed = call("POST", path, resident, mapOf("oldPassword" to PASSWORD, "newPassword" to other))
        assertEquals(200, request("GET", "/api/live", changed.body.path("accessToken").asString(""), null).status)
        assertEquals(401, call("GET", "/api/live", resident).status)
        assertTrue(login(resident.name).has("error"))
        assertTrue(login(resident.name, other).has("accessToken"))

        assertEquals(200, call("PUT", "/api/users/${resident.id}", admin, mapOf("password" to PASSWORD)).status)
        assertTrue(login(resident.name, other).has("error"))
        assertTrue(login(resident.name).has("accessToken"))
    }

    @Test
    fun `administrators manage the people of their building`() {
        val answer = call("GET", "/api/users", admin).body
        val list = (0 until answer.size()).map { answer[it] }
        assertEquals(setOf(admin.name, resident.name), list.map { it.path("username").asString("") }.toSet())
        assertFalse(list.any { it.has("passwordHash") })
        assertEquals(403, call("GET", "/api/users", resident).status)
        for (own in listOf(mapOf("disabled" to true), mapOf("role" to "RESIDENT"))) {
            assertEquals(400, call("PUT", "/api/users/${admin.id}", admin, own).status) // somebody has to stay
        }
        assertEquals(400, call("PUT", "/api/users/${resident.id}", admin, mapOf("role" to "KING")).status)
        val changed = call("PUT", "/api/users/${resident.id}", admin, mapOf("role" to "ADMIN", "apartmentNumber" to " 77 "))
        assertEquals("77", changed.body.path("apartmentNumber").asString(""))
        assertEquals(200, call("GET", "/api/users", resident).status)
    }

    @Test
    fun `a session ends for good after a long time`() {
        val user = users.findByUsername(resident.name).orElseThrow()
        fun refresh(signedIn: Instant) = request(
            "POST", "/api/auth/refresh", null, mapOf("refreshToken" to tokens.generateRefreshToken(user, signedIn))
        )
        assertEquals(200, refresh(Instant.now().minus(Duration.ofDays(89))).status)
        assertEquals(401, refresh(Instant.now().minus(Duration.ofDays(91))).status)
        // A refresh keeps the time of the sign-in.
        val next = refresh(Instant.now().minus(Duration.ofDays(89))).body.path("refreshToken").asString("")
        assertTrue(tokens.read(next, "REFRESH")!!.signedIn < Instant.now().minus(Duration.ofDays(88)))
    }

    @Test
    fun `passwords cannot be guessed without end`() {
        fun guess(address: String, password: String, name: String = resident.name) = request(
            "POST", "/api/auth/login", null, mapOf("username" to name, "password" to password),
            "X-Forwarded-For", address
        ).status
        assertEquals(List(10) { 401 } + 429, List(11) { guess("203.0.113.1", "wrong") })
        assertEquals(429, guess("203.0.113.1", PASSWORD))
        assertEquals(429, guess("198.51.100.9, 203.0.113.1", PASSWORD)) // an invented address in front
        assertEquals(200, guess("203.0.113.2", PASSWORD)) // the real person is not locked out
        assertEquals(401, guess("203.0.113.3", "x", "a\u0000b"))
    }

    @Test
    fun `data of another building is not visible`() {
        for (path in listOf("contacts", "announcements", "incidents")) {
            assertEquals(404, call("GET", "/api/buildings/${admin.building}/$path", stranger).status, path)
            assertEquals(200, call("GET", "/api/buildings/${admin.building}/$path", admin).status, path)
        }
        val news = mapOf("title" to "x")
        assertEquals(404, call("POST", "/api/buildings/${admin.building}/announcements", stranger, news).status)
        assertEquals(403, call("POST", "/api/buildings/${admin.building}/announcements", resident, news).status)
        assertEquals(201, call("POST", "/api/buildings/${admin.building}/announcements", admin, news).status)
        assertEquals(404, call("GET", "/api/users/${resident.id}/calls", stranger).status)
        assertEquals(403, call("GET", "/api/users/${admin.id}/calls", resident).status)
    }

    @Test
    fun `panic says honestly whether somebody saw it`() {
        val path = "/api/buildings/${resident.building}/panic"
        val alone = call("POST", path, resident, mapOf("location" to "Lobby"))
        assertEquals(0, alone.body.path("notified").asInt(-1))
        assertTrue(alone.body.has("warning"))
        call("GET", "/api/live", admin)
        assertEquals(1, call("POST", path, resident).body.path("notified").asInt(-1))
        assertEquals(2, call("GET", "/api/live", admin).body.path("alarms").size())
        assertEquals(0, call("GET", "/api/live", resident).body.path("alarms").size())
        assertEquals(404, call("POST", path, stranger).status)
    }

    @Test
    fun `administrators add residents to their own building only`() {
        val name = "new-" + UUID.randomUUID()
        val body = mapOf("username" to name, "password" to PASSWORD, "apartmentNumber" to "7", "role" to "ADMIN")
        assertEquals(403, call("POST", "/api/users", resident, body).status)
        assertEquals(400, call("POST", "/api/users", admin, body + ("password" to "short")).status)
        val created = call("POST", "/api/users", admin, body - "role")
        assertEquals(201, created.status)
        assertEquals(400, call("POST", "/api/users", admin, body - "role").status)
        val saved = users.findByUsername(name).orElseThrow()
        assertEquals("RESIDENT", saved.role)
        assertEquals(admin.building, saved.building?.id)
    }

    @Test
    fun `removed user cannot go on with old tokens`() {
        val gone = person("RESIDENT", buildings.findById(admin.building).orElseThrow(), "9")
        val refresh = login(gone.name).path("refreshToken").asString("")
        users.deleteById(gone.id)
        assertEquals(401, call("GET", "/api/devices", gone).status)
        assertEquals(401, request("POST", "/api/auth/refresh", null, mapOf("refreshToken" to refresh)).status)
    }

    @Test
    fun `tokens are not interchangeable`() {
        val answer = login(resident.name)
        val refresh = answer.path("refreshToken").asString("")
        assertEquals(401, request("GET", "/api/users/me", refresh, null).status)
        val access = mapOf("refreshToken" to answer.path("accessToken").asString(""))
        assertEquals(401, request("POST", "/api/auth/refresh", null, access).status)
        assertEquals(200, request("POST", "/api/auth/refresh", null, mapOf("refreshToken" to refresh)).status)
        assertTrue(login(resident.name, "wrong password").has("error"))
    }

    // --- server ----------------------------------------------------------------------

    @Test
    fun `only the page, the login and the health check are public`() {
        val page = http.send(
            HttpRequest.newBuilder(URI("http://localhost:$port/")).build(), HttpResponse.BodyHandlers.ofString()
        ).body()
        val files = Regex("(?:src|href)=\"(/[^\"]+)\"").findAll(page).map { it.groupValues[1] }.toList()
        assertTrue(files.count { it.startsWith("/assets/") } >= 2, page) // is the page part of this build?
        for (path in files + listOf("/", "/actuator/health")) {
            assertEquals(200, request("GET", path, null, null).status, path)
        }
        assertEquals(404, request("GET", "/panel.html", null, null).status) // demo only
        for (path in listOf("/actuator/metrics", "/actuator/env", "/api/devices", "/api/live")) {
            assertEquals(401, request("GET", path, null, null).status, path)
        }
        assertFalse(users.existsByUsername("resident1")) // no example users
    }

    @Test
    fun `missing, short and published secrets are refused`() {
        for (secret in listOf("", "short", "opticom-dev-secret-key-change-in-production-min-32-chars")) {
            assertThrows(IllegalStateException::class.java) {
                JwtTokenProvider(secret, 1000, 1000, MockEnvironment())
            }
        }
    }

    private fun startWith(name: String, password: String = PASSWORD) =
        FirstAdmin(buildings, users, devices, passwords, name, password, "House " + name).run()

    @Test
    fun `no second administrator is created`() {
        val before = users.count()
        startWith("boss")
        assertEquals(before, users.count())
    }

    @Test
    fun `public passwords and tokens of the demo are blocked, and a new administrator takes over`() {
        TransactionTemplate(transactions).execute {
            it.setRollbackOnly() // this changes every user of the database
            blockExamples()
        }
    }

    private fun blockExamples() {
        users.findAll().forEach { it.disabled = true }
        val old = buildings.save(Building(name = "Old house"))
        val example = users.save(
            User(username = "admin", passwordHash = passwords.encode("admin123")!!, role = "ADMIN", building = old)
        )
        val safe = users.save(
            User(username = "resident1", passwordHash = passwords.encode(PASSWORD)!!, building = old)
        )
        devices.setToken(deviceService.find(panelId)!!.id!!, DeviceTokens.hash("demo-token-panel-a"))

        startWith("") // not configured: blocked all the same
        assertTrue(users.findById(example.id!!).orElseThrow().disabled)
        assertFalse(users.findById(safe.id!!).orElseThrow().disabled)
        assertFalse(deviceService.tokenIsRight(panelId, "demo-token-panel-a"))

        startWith("admin")
        val admin = users.findById(example.id!!).orElseThrow()
        assertFalse(admin.disabled)
        assertTrue(passwords.matches(PASSWORD, admin.passwordHash))
        assertEquals("Old house", admin.building?.name)
    }

    @Test
    fun `panel tokens are random and stored as a hash`() {
        val token = DeviceTokens.create()
        assertTrue(token.length >= 43 && token != DeviceTokens.create())
        assertTrue(DeviceTokens.matches(token, DeviceTokens.hash(token)))
        assertFalse(DeviceTokens.matches(token, null))
        assertFalse(DeviceTokens.matches(token, token))
    }

    private companion object {
        const val PASSWORD = "a-long-test-password"
    }
}
