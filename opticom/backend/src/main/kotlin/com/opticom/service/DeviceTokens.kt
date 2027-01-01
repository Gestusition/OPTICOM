package com.opticom.service

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Secrets of panels. They are long and random, so a fast hash is enough. */
object DeviceTokens {
    private val random = SecureRandom()

    fun create(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun matches(token: String, hash: String?): Boolean =
        hash != null && MessageDigest.isEqual(hash(token).toByteArray(), hash.toByteArray())
}
