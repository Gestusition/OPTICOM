package com.opticom.service

import com.opticom.config.ApiException
import com.opticom.config.notFound
import com.opticom.model.Call
import com.opticom.model.Device
import com.opticom.model.User
import com.opticom.repository.CallRepository
import com.opticom.repository.UserRepository
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

/** notified says how many residents have the page open and see the call. */
data class StartedCall(val call: Call, val notified: Int)

@Service
class CallService(
    private val calls: CallRepository,
    private val users: UserRepository,
    private val presence: Presence
) {
    /** Returns null when nobody lives in this apartment. */
    @Transactional
    fun start(device: Device, apartmentNumber: String): StartedCall? {
        val buildingId = device.building?.id ?: return null
        val residents = users.findByBuildingIdAndApartmentNumber(buildingId, apartmentNumber)
        if (residents.isEmpty()) return null
        val call = calls.save(Call(device = device, apartmentNumber = apartmentNumber))
        return StartedCall(call, residents.count { presence.isWatching(it.id!!) })
    }

    fun ringing(user: User): List<Call> {
        val building = user.building?.id ?: return emptyList()
        val apartment = user.apartmentNumber ?: return emptyList()
        return calls.findOpen(building, apartment, LocalDateTime.now().minusSeconds(RING_SECONDS))
    }

    fun forApartment(buildingId: UUID, apartment: String, limit: Int): List<Call> =
        calls.findForApartment(buildingId, apartment, PageRequest.of(0, limit.coerceIn(1, 100)))

    /** The first resident who answers or rejects decides. */
    @Transactional
    fun finish(callId: UUID, user: User, answered: Boolean): Call {
        val call = calls.findById(callId).orElse(null)?.takeIf {
            it.device?.building?.id == user.building?.id && it.apartmentNumber == user.apartmentNumber
        } ?: throw notFound("Call")
        if (status(call) != "INITIATED") {
            throw ApiException(HttpStatus.CONFLICT, "This call is over or was answered already")
        }
        call.status = if (answered) "ANSWERED" else "REJECTED"
        call.endedAt = LocalDateTime.now()
        return calls.save(call)
    }

    companion object {
        private const val RING_SECONDS = 60L

        /** A call that nobody took is missed after a minute. */
        fun status(call: Call): String {
            val old = call.startedAt.isBefore(LocalDateTime.now().minusSeconds(RING_SECONDS))
            return if (call.status == "INITIATED" && old) "MISSED" else call.status
        }
    }
}
