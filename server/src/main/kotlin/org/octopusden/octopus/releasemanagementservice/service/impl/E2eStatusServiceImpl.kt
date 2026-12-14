package org.octopusden.octopus.releasemanagementservice.service.impl

import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.entity.Build
import org.octopusden.octopus.releasemanagementservice.entity.Component
import org.octopusden.octopus.releasemanagementservice.entity.E2eStatus
import org.octopusden.octopus.releasemanagementservice.repository.BuildRepository
import org.octopusden.octopus.releasemanagementservice.repository.ComponentRepository
import org.octopusden.octopus.releasemanagementservice.repository.E2eStatusRepository
import org.octopusden.octopus.releasemanagementservice.service.BuildService
import org.octopusden.octopus.releasemanagementservice.service.E2eStatusService
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service

@Service
@ConditionalOnProperty(name = ["release-management.db.enabled"], havingValue = "true")
class E2eStatusServiceImpl(
    private val buildService: BuildService,
    private val componentRepository: ComponentRepository,
    private val buildRepository: BuildRepository,
    private val e2eStatusRepository: E2eStatusRepository,
) : E2eStatusService {
    override fun setE2eStatus(
        component: String,
        version: String,
        status: Boolean,
    ): E2EStatusDTO {
        // Upstream validation only: an absent build fails with NotFoundException -> HTTP 404
        // through ExceptionInfoHandler; the upstream build data itself is not persisted.
        buildService.getBuild(component, version)
        return E2EStatusDTO(component, version, upsertE2eStatus(component, version, status))
    }

    override fun getE2eStatus(
        component: String,
        version: String,
    ): E2EStatusDTO {
        // Pure database read: unknown component or build -> false, no upstream check.
        val status =
            e2eStatusRepository.findByBuild_Component_NameAndBuild_Version(component, version)?.status ?: false
        return E2EStatusDTO(component, version, status)
    }

    /**
     * Each repository call runs in its own transaction (the Spring Data default), so a
     * find-or-create that loses a concurrent race on a unique index re-reads the winner's
     * committed row instead of failing the request — a single transaction could not recover
     * from the constraint violation (rollback-only).
     */
    private fun upsertE2eStatus(
        component: String,
        version: String,
        status: Boolean,
    ): Boolean {
        val componentEntity = findOrCreateComponent(component)
        val build = findOrCreateBuild(componentEntity, version)
        val e2eStatus = e2eStatusRepository.findByBuild(build) ?: insertE2eStatus(build, status)
        if (e2eStatus.status == status) {
            return e2eStatus.status
        }
        e2eStatus.status = status
        return e2eStatusRepository.saveAndFlush(e2eStatus).status
    }

    private fun findOrCreateComponent(name: String): Component =
        componentRepository.findByName(name)
            ?: try {
                componentRepository.saveAndFlush(Component(name = name))
            } catch (e: DataIntegrityViolationException) {
                // A concurrent request won the find-or-create race on UQ_COMPONENT_NAME.
                componentRepository.findByName(name) ?: throw e
            }

    private fun findOrCreateBuild(
        component: Component,
        version: String,
    ): Build =
        buildRepository.findByComponent_NameAndVersion(component.name, version)
            ?: try {
                buildRepository.saveAndFlush(Build(component = component, version = version))
            } catch (e: DataIntegrityViolationException) {
                // A concurrent request won the find-or-create race on UQ_BUILD_COMPONENT_VERSION.
                buildRepository.findByComponent_NameAndVersion(component.name, version) ?: throw e
            }

    private fun insertE2eStatus(
        build: Build,
        status: Boolean,
    ): E2eStatus =
        try {
            e2eStatusRepository.saveAndFlush(E2eStatus(build = build, status = status))
        } catch (e: DataIntegrityViolationException) {
            // A concurrent request won the insert race on UQ_E2E_STATUS (BUILD_ID).
            e2eStatusRepository.findByBuild(build) ?: throw e
        }
}
