package com.opticom.config

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/** An answer for the client. Anything else that goes wrong stays a plain 500. */
class ApiException(val status: HttpStatus, message: String) : RuntimeException(message)

fun notFound(what: String) = ApiException(HttpStatus.NOT_FOUND, "$what not found")
fun forbidden(message: String) = ApiException(HttpStatus.FORBIDDEN, message)
fun badRequest(message: String) = ApiException(HttpStatus.BAD_REQUEST, message)
fun tooMany(message: String) = ApiException(HttpStatus.TOO_MANY_REQUESTS, message)

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(ApiException::class)
    fun handle(e: ApiException): ResponseEntity<Map<String, String?>> =
        ResponseEntity.status(e.status).body(mapOf("error" to e.message))
}
