package com.opticom.model

import jakarta.persistence.*
import java.time.LocalDateTime
import java.util.UUID

@Entity
@Table(name = "plates")
data class Plate(
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    val id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id")
    val device: Device? = null,

    @Column(name = "plate_text", length = 32)
    val plateText: String? = null,

    @Column(name = "image_url")
    val imageUrl: String? = null,

    val timestamp: LocalDateTime = LocalDateTime.now(),

    @Column(name = "recognized_by", length = 20)
    val recognizedBy: String? = null
)
