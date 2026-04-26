package com.opticom.model

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

@Entity
@Table(name = "building_contacts")
data class BuildingContact(
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "building_id")
    val building: Building? = null,

    @Column(nullable = false, length = 50)
    val role: String = "",

    @Column(name = "display_name", length = 100)
    val displayName: String? = null,

    @Column(name = "phone_number", length = 32)
    val phoneNumber: String? = null,

    @Column(name = "voip_extension", length = 32)
    val voipExtension: String? = null,

    @Column(name = "created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
