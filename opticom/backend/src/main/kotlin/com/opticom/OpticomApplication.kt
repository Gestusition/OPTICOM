package com.opticom

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.boot.runApplication

@EnableScheduling
@SpringBootApplication
class OpticomApplication

fun main(args: Array<String>) {
    runApplication<OpticomApplication>(*args)
}
