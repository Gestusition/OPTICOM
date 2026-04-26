package com.opticom.service

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Notification service for push notifications (FCM/APNs).
 * Currently a stub — will be implemented when mobile app integrates FCM.
 */
@Service
class NotificationService {
    private val log = LoggerFactory.getLogger(NotificationService::class.java)

    fun sendPushNotification(pushToken: String, title: String, body: String, data: Map<String, String>) {
        // TODO: Implement FCM HTTP v1 API call
        log.info("PUSH NOTIFICATION [STUB] -> token=$pushToken title=$title data=$data")
    }

    fun sendCallNotification(pushToken: String, callId: String, deviceId: String, apartment: String) {
        sendPushNotification(
            pushToken = pushToken,
            title = "Incoming Call",
            body = "Someone is at the door",
            data = mapOf(
                "type" to "INCOMING_CALL",
                "callId" to callId,
                "deviceId" to deviceId,
                "apartment" to apartment
            )
        )
    }

    fun sendPanicNotification(pushToken: String, incidentId: String, buildingName: String) {
        sendPushNotification(
            pushToken = pushToken,
            title = "PANIC ALERT",
            body = "Emergency reported at $buildingName",
            data = mapOf(
                "type" to "PANIC_ALERT",
                "incidentId" to incidentId
            )
        )
    }
}
