package org.octopusden.octopus.releasemanagementservice.repository

import org.octopusden.octopus.releasemanagementservice.entity.Build
import org.springframework.data.jpa.repository.JpaRepository

@Suppress("FunctionNaming") // Spring Data query methods use underscores for property-path traversal
interface BuildRepository : JpaRepository<Build, Long> {
    fun findByComponent_NameAndVersion(
        componentName: String,
        version: String,
    ): Build?
}
