package com.opticom.service

import com.opticom.model.Call
import com.opticom.model.Device
import com.opticom.repository.CallRepository
import com.opticom.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

@Service
class CallService(
    private val callRepository: CallRepository,
    private val userRepository: UserRepository
) {
    private val log = LoggerFactory.getLogger(CallService::class.java)

    @Transactional
    fun createCall(device: Device, apartmentNumber: String, callType: String = "DOORBELL"): Call {
        val call = Call(
            device = device,
            apartmentNumber = apartmentNumber,
            status = "INITIATED"
        )
        val saved = callRepository.save(call)
        log.info("Call created: ${saved.id} from device ${device.deviceId} to apt $apartmentNumber")
        return saved
    }

    @Transactional
    fun updateCallStatus(callId: UUID, status: String): Call? {
        val call = callRepository.findById(callId).orElse(null) ?: return null
        call.status = status
        if (status in listOf("ENDED", "REJECTED", "TIMEOUT")) {
            call.endedAt = LocalDateTime.now()
        }
        return callRepository.save(call)
    }

    fun findCallsForUser(userId: UUID, limit: Int = 20): List<Call> {
        return callRepository.findByCallerUserId(userId, PageRequest.of(0, limit))
    }

    fun findById(callId: UUID): Call? {
        return callRepository.findById(callId).orElse(null)
    }

    fun getUsersForApartment(buildingId: UUID, apartmentNumber: String) =
        userRepository.findByBuildingIdAndApartmentNumber(buildingId, apartmentNumber)
}
