package org.octopusden.octopus.releasemanagementservice.controller

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.service.E2eStatusService

class E2eStatusControllerTest {
    private val e2eStatusService: E2eStatusService = mock()
    private val controller = E2eStatusController(e2eStatusService)

    @Test
    fun setE2eStatusTest() {
        val expected = E2EStatusDTO(COMPONENT, VERSION, true)
        whenever(e2eStatusService.setE2eStatus(COMPONENT, VERSION, true)).thenReturn(expected)

        Assertions.assertEquals(expected, controller.setE2eStatus(COMPONENT, VERSION, true))
    }

    @Test
    fun getE2eStatusTest() {
        val expected = E2EStatusDTO(COMPONENT, VERSION, false)
        whenever(e2eStatusService.getE2eStatus(COMPONENT, VERSION)).thenReturn(expected)

        Assertions.assertEquals(expected, controller.getE2eStatus(COMPONENT, VERSION))
    }

    companion object {
        private const val COMPONENT = "ReleaseManagementService"
        private const val VERSION = "2.0.1"
    }
}
