package com.opticom.config

import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/** Serves /panel.html, a door panel in the browser, in the demo only. */
@Configuration
@Profile("demo")
class DemoPage : WebMvcConfigurer {
    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry.addResourceHandler("/panel.html", "/panel.js", "/panel.css").addResourceLocations("classpath:/demo/")
    }
}
