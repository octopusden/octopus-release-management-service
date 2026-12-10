package org.octopusden.octopus.releasemanagementservice.controller

import jakarta.validation.Valid
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildDependencySearchRequest
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildDependencySearchResult
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildFilterDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ShortBuildDTO
import org.octopusden.octopus.releasemanagementservice.service.BuildService
import org.slf4j.LoggerFactory
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("rest/api/1/builds")
class BuildController(private val buildService: BuildService) {

    @GetMapping("component/{component}", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun getComponentBuilds(
        @PathVariable("component") component: String,
        @ParameterObject filter: BuildFilterDTO,
    ): Collection<ShortBuildDTO> {
        log.info("Get builds of '{}', filter: '{}'", component.forLog(), filter.forLog())
        return buildService.getBuilds(component, filter)
    }

    @GetMapping("component/{component}/version/{version}", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun getBuild(@PathVariable("component") component: String, @PathVariable("version") version: String): BuildDTO {
        log.info("Get build '{}:{}'", component.forLog(), version.forLog())
        return buildService.getBuild(component, version)
    }

    @PostMapping("/search-by-dependencies")
    fun searchByDependencies(
        @Valid @RequestBody request: BuildDependencySearchRequest,
    ): Collection<BuildDependencySearchResult> {
        log.info("Search builds by dependencies request: '{}'", request.forLog())
        return buildService.searchBuildsByDependencies(request)
    }

    companion object {
        private val log = LoggerFactory.getLogger(BuildController::class.java)

        // Strips CR/LF so a request value cannot forge log lines.
        private fun Any.forLog() = toString().replace(Regex("[\r\n]"), "_")
    }
}
