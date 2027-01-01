package com.opticom.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class CorsConfig(
    @Value("\${opticom.allowed-origins}") private val origins: List<String>
) : WebMvcConfigurer {
    override fun addCorsMappings(registry: CorsRegistry) {
        if (origins.isEmpty()) return
        registry.addMapping("/api/**")
            .allowedOrigins(*origins.toTypedArray())
            .allowedMethods("GET", "POST", "PUT")
            .allowedHeaders("Authorization", "Content-Type")
    }
}
