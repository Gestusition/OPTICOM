package com.opticom.model

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

@Entity
@Table(name = "users")
data class User(
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    val id: UUID? = null,

    @Column(unique = true, nullable = false, length = 100)
    val username: String = "",

    @Column(name = "password_hash", nullable = false)
    val passwordHash: String = "",

    @Column(name = "full_name", length = 200)
    val fullName: String? = null,

    @Column(length = 20)
    val role: String = "RESIDENT",

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "building_id")
    val building: Building? = null,

    @Column(length = 50)
    val block: String? = null,

    @Column(name = "apartment_number", length = 20)
    val apartmentNumber: String? = null,

    @Column(length = 20)
    val extension: String? = null,

    @Column(name = "push_token")
    var pushToken: String? = null,

    @Column(name = "created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
