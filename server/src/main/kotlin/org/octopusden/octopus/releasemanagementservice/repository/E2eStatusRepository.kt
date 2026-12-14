package org.octopusden.octopus.releasemanagementservice.repository

import org.octopusden.octopus.releasemanagementservice.entity.Build
import org.octopusden.octopus.releasemanagementservice.entity.E2eStatus
import org.springframework.data.jpa.repository.JpaRepository

@Suppress("FunctionNaming") // Spring Data query methods use underscores for property-path traversal
interface E2eStatusRepository : JpaRepository<E2eStatus, Long> {
    fun findByBuild(build: Build): E2eStatus?

    fun findByBuild_Component_NameAndBuild_Version(
        componentName: String,
        version: String,
    ): E2eStatus?
}
