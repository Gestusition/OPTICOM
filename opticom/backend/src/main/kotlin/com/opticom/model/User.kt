package com.opticom.model

import jakarta.persistence.*
import java.time.Instant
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
    var passwordHash: String = "",

    @Column(name = "full_name", length = 200)
    var fullName: String? = null,

    @Column(length = 20)
    var role: String = "RESIDENT",

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "building_id")
    val building: Building? = null,

    @Column(length = 50)
    val block: String? = null,

    @Column(name = "apartment_number", length = 20)
    var apartmentNumber: String? = null,

    @Column(length = 20)
    val extension: String? = null,

    @Column(name = "push_token")
    var pushToken: String? = null,

    /** Somebody who moved out. Cannot sign in, and does not ring. */
    @Column(nullable = false)
    var disabled: Boolean = false,

    /** Part of every token. A higher number ends all sessions of this user. */
    @Column(name = "token_version", nullable = false)
    var tokenVersion: Int = 0,

    @Column(name = "created_at")
    val createdAt: Instant = Instant.now()
)
