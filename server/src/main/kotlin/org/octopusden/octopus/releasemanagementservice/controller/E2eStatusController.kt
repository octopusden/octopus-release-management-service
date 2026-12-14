package org.octopusden.octopus.releasemanagementservice.controller

import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.service.E2eStatusService
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@ConditionalOnProperty(name = ["release-management.db.enabled"], havingValue = "true")
@RequestMapping("rest/api/1/e2e")
class E2eStatusController(
    private val e2eStatusService: E2eStatusService,
) {
    @PostMapping("component/{component}/version/{version}/status/{status}", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun setE2eStatus(
        @PathVariable("component") component: String,
        @PathVariable("version") version: String,
        @PathVariable("status") status: Boolean,
    ): E2EStatusDTO {
        log.info("Set e2e status for '{}:{}' -> {}", component, version, status)
        return e2eStatusService.setE2eStatus(component, version, status)
    }

    @GetMapping("component/{component}/version/{version}/status", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun getE2eStatus(
        @PathVariable("component") component: String,
        @PathVariable("version") version: String,
    ): E2EStatusDTO {
        log.info("Get e2e status for '{}:{}'", component, version)
        return e2eStatusService.getE2eStatus(component, version)
    }

    companion object {
        private val log = LoggerFactory.getLogger(E2eStatusController::class.java)
    }
}
