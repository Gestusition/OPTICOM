package com.opticom.model

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

@Entity
@Table(name = "calls")
data class Call(
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id")
    val device: Device? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "caller_user_id")
    val callerUser: User? = null,

    @Column(name = "callee_extension", length = 20)
    val calleeExtension: String? = null,

    @Column(name = "apartment_number", length = 20)
    val apartmentNumber: String? = null,

    @Column(length = 20)
    var status: String = "INITIATED",

    @Column(name = "started_at")
    val startedAt: LocalDateTime = LocalDateTime.now(),

    @Column(name = "ended_at")
    var endedAt: LocalDateTime? = null
)
