package com.opticom.model

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

@Entity
@Table(name = "devices")
data class Device(
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    val id: UUID? = null,

    @Column(name = "device_id", unique = true, nullable = false, length = 64)
    val deviceId: String = "",

    @Column(length = 100)
    val name: String? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "building_id")
    val building: Building? = null,

    @Column(length = 20)
    var status: String = "OFFLINE",

    /** SHA-256 of the secret that the panel signs in with. */
    @Column(name = "token_hash", length = 64)
    var tokenHash: String? = null,

    @Column(name = "ip_address", length = 100)
    var ipAddress: String? = null,

    @Column(name = "last_seen")
    var lastSeen: LocalDateTime? = null,

    @Column(name = "created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
