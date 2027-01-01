package com.opticom.model

import jakarta.persistence.*
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "access_logs")
data class AccessLog(
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id")
    val device: Device? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    val user: User? = null,

    val timestamp: Instant = Instant.now(),

    @Column(nullable = false, length = 50)
    val action: String = "",

    @Column(nullable = false, length = 50)
    val source: String = "",

    /** SENT, OPENING, OPENED, FAILED, EXPIRED or OFFLINE. UNKNOWN only in old entries. */
    @Column(nullable = false, length = 20)
    var result: String = "SENT",

    @Column(length = 200)
    val reason: String? = null
)
