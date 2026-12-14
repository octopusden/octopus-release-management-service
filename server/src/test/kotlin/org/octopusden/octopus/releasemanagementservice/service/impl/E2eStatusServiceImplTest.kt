package org.octopusden.octopus.releasemanagementservice.service.impl

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.client.common.exception.NotFoundException
import org.octopusden.octopus.releasemanagementservice.entity.Build
import org.octopusden.octopus.releasemanagementservice.entity.Component
import org.octopusden.octopus.releasemanagementservice.entity.E2eStatus
import org.octopusden.octopus.releasemanagementservice.repository.BuildRepository
import org.octopusden.octopus.releasemanagementservice.repository.ComponentRepository
import org.octopusden.octopus.releasemanagementservice.repository.E2eStatusRepository
import org.octopusden.octopus.releasemanagementservice.service.BuildService
import org.springframework.dao.DataIntegrityViolationException

class E2eStatusServiceImplTest {
    private val buildService: BuildService = mock()
    private val componentRepository: ComponentRepository = mock()
    private val buildRepository: BuildRepository = mock()
    private val e2eStatusRepository: E2eStatusRepository = mock()

    private val service =
        E2eStatusServiceImpl(buildService, componentRepository, buildRepository, e2eStatusRepository)

    @Test
    fun setE2eStatusCreatesEntitiesTest() {
        val component = Component(name = COMPONENT)
        val build = Build(component = component, version = VERSION)
        val e2eStatus = E2eStatus(build = build, status = true)
        whenever(componentRepository.findByName(COMPONENT)).thenReturn(null)
        whenever(componentRepository.saveAndFlush(any<Component>())).thenReturn(component)
        whenever(buildRepository.findByComponent_NameAndVersion(COMPONENT, VERSION)).thenReturn(null)
        whenever(buildRepository.saveAndFlush(any<Build>())).thenReturn(build)
        whenever(e2eStatusRepository.findByBuild(build)).thenReturn(null)
        whenever(e2eStatusRepository.saveAndFlush(any<E2eStatus>())).thenReturn(e2eStatus)

        Assertions.assertEquals(
            E2EStatusDTO(COMPONENT, VERSION, true),
            service.setE2eStatus(COMPONENT, VERSION, true),
        )
        verify(buildService).getBuild(COMPONENT, VERSION)
        verify(componentRepository).saveAndFlush(any<Component>())
        verify(buildRepository).saveAndFlush(any<Build>())
        verify(e2eStatusRepository).saveAndFlush(any<E2eStatus>())
    }

    @Test
    fun setE2eStatusUpdatesExistingStatusTest() {
        val component = Component(name = COMPONENT)
        val build = Build(component = component, version = VERSION)
        val e2eStatus = E2eStatus(build = build, status = false)
        whenever(componentRepository.findByName(COMPONENT)).thenReturn(component)
        whenever(buildRepository.findByComponent_NameAndVersion(COMPONENT, VERSION)).thenReturn(build)
        whenever(e2eStatusRepository.findByBuild(build)).thenReturn(e2eStatus)
        whenever(e2eStatusRepository.saveAndFlush(e2eStatus)).thenReturn(e2eStatus)

        Assertions.assertEquals(
            E2EStatusDTO(COMPONENT, VERSION, true),
            service.setE2eStatus(COMPONENT, VERSION, true),
        )
        verify(componentRepository, never()).saveAndFlush(any<Component>())
        verify(buildRepository, never()).saveAndFlush(any<Build>())
        Assertions.assertEquals(true, e2eStatus.status)
    }

    @Test
    fun setE2eStatusForAbsentUpstreamBuildTest() {
        whenever(buildService.getBuild(COMPONENT, ABSENT_VERSION))
            .thenThrow(NotFoundException("Build '$COMPONENT:$ABSENT_VERSION' does not exist"))

        Assertions.assertThrows(NotFoundException::class.java) {
            service.setE2eStatus(COMPONENT, ABSENT_VERSION, true)
        }
        verify(componentRepository, never()).findByName(COMPONENT)
    }

    @Test
    fun getE2eStatusKnownBuildTest() {
        val e2eStatus = E2eStatus(build = Build(component = Component(name = COMPONENT), version = VERSION), status = true)
        whenever(e2eStatusRepository.findByBuild_Component_NameAndBuild_Version(COMPONENT, VERSION))
            .thenReturn(e2eStatus)

        Assertions.assertEquals(
            E2EStatusDTO(COMPONENT, VERSION, true),
            service.getE2eStatus(COMPONENT, VERSION),
        )
    }

    @Test
    fun getE2eStatusUnknownBuildIsFalseTest() {
        whenever(e2eStatusRepository.findByBuild_Component_NameAndBuild_Version(COMPONENT, VERSION))
            .thenReturn(null)

        Assertions.assertEquals(
            E2EStatusDTO(COMPONENT, VERSION, false),
            service.getE2eStatus(COMPONENT, VERSION),
        )
    }

    @Test
    fun setE2eStatusRetriesFindOrCreateRaceOnComponentTest() {
        // First find sees nothing; the concurrent insert violates UQ_COMPONENT_NAME; the retry finds it.
        val component = Component(name = COMPONENT)
        val build = Build(component = component, version = VERSION)
        val e2eStatus = E2eStatus(build = build, status = true)
        whenever(componentRepository.findByName(COMPONENT)).thenReturn(null, component)
        whenever(componentRepository.saveAndFlush(any<Component>()))
            .thenThrow(DataIntegrityViolationException("UQ_COMPONENT_NAME"))
        whenever(buildRepository.findByComponent_NameAndVersion(COMPONENT, VERSION)).thenReturn(null)
        whenever(buildRepository.saveAndFlush(any<Build>())).thenReturn(build)
        whenever(e2eStatusRepository.findByBuild(build)).thenReturn(null)
        whenever(e2eStatusRepository.saveAndFlush(any<E2eStatus>())).thenReturn(e2eStatus)

        Assertions.assertEquals(
            E2EStatusDTO(COMPONENT, VERSION, true),
            service.setE2eStatus(COMPONENT, VERSION, true),
        )
        verify(componentRepository).saveAndFlush(any<Component>())
    }

    companion object {
        private const val COMPONENT = "ReleaseManagementService"
        private const val VERSION = "2.0.1"
        private const val ABSENT_VERSION = "1.0.3"
    }
}
