package org.octopusden.octopus.releasemanagementservice.service

import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO

interface E2eStatusService {
    /**
     * Sets the E2E status of a build. The build must exist in the (upstream) release management
     * system, otherwise [org.octopusden.octopus.releasemanagementservice.client.common.exception.NotFoundException]
     * is thrown (HTTP 404); unknown locally, it is created on first use.
     */
    fun setE2eStatus(
        component: String,
        version: String,
        status: Boolean,
    ): E2EStatusDTO

    /**
     * Reads the E2E status of a build from the local database. An unknown component or build
     * reports `false` without any upstream check.
     */
    fun getE2eStatus(
        component: String,
        version: String,
    ): E2EStatusDTO
}
