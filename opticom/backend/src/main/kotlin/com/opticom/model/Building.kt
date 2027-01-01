package com.opticom.model

import jakarta.persistence.*
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "buildings")
data class Building(
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    val id: UUID? = null,

    @Column(nullable = false, length = 100)
    val name: String = "",

    val address: String? = null,

    @Column(name = "created_at")
    val createdAt: Instant = Instant.now()
)
