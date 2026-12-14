package org.octopusden.octopus.releasemanagementservice

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ErrorResponse
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ReleaseManagementServiceErrorCode

/**
 * Shared E2E status scenarios, implemented by the DB integration test (MockMvc, Testcontainers)
 * and by the functional test (HTTP against the docker FT service).
 */
abstract class BaseE2eStatusControllerTest : BaseReleaseManagementServiceTest {
    abstract fun setE2eStatus(
        component: String,
        version: String,
        status: Boolean,
    ): E2EStatusDTO

    abstract fun getE2eStatus(
        component: String,
        version: String,
    ): E2EStatusDTO

    abstract fun setE2eStatusForUnknownBuild(
        component: String,
        version: String,
        status: Boolean,
    ): ErrorResponse

    @Test
    fun setAndToggleE2eStatusTest() {
        Assertions.assertEquals(
            E2EStatusDTO(E2E_COMPONENT, E2E_VERSION, true),
            setE2eStatus(E2E_COMPONENT, E2E_VERSION, true),
        )
        Assertions.assertEquals(
            E2EStatusDTO(E2E_COMPONENT, E2E_VERSION, true),
            getE2eStatus(E2E_COMPONENT, E2E_VERSION),
        )
        Assertions.assertEquals(
            E2EStatusDTO(E2E_COMPONENT, E2E_VERSION, false),
            setE2eStatus(E2E_COMPONENT, E2E_VERSION, false),
        )
        Assertions.assertEquals(
            E2EStatusDTO(E2E_COMPONENT, E2E_VERSION, false),
            getE2eStatus(E2E_COMPONENT, E2E_VERSION),
        )
    }

    @Test
    fun getE2eStatusForUnknownComponentIsFalseTest() {
        Assertions.assertEquals(
            E2EStatusDTO(UNKNOWN_COMPONENT, UNKNOWN_VERSION, false),
            getE2eStatus(UNKNOWN_COMPONENT, UNKNOWN_VERSION),
        )
    }

    @Test
    fun repeatedSetE2eStatusTest() {
        setE2eStatus(E2E_COMPONENT, E2E_VERSION, true)
        Assertions.assertEquals(
            E2EStatusDTO(E2E_COMPONENT, E2E_VERSION, true),
            setE2eStatus(E2E_COMPONENT, E2E_VERSION, true),
        )
        Assertions.assertEquals(
            E2EStatusDTO(E2E_COMPONENT, E2E_VERSION, true),
            getE2eStatus(E2E_COMPONENT, E2E_VERSION),
        )
    }

    @Test
    fun setE2eStatusForAbsentBuildIsNotFoundTest() {
        val errorResponse = setE2eStatusForUnknownBuild(E2E_COMPONENT, ABSENT_VERSION, true)
        Assertions.assertEquals(ReleaseManagementServiceErrorCode.NOT_FOUND, errorResponse.errorCode)
    }

    companion object {
        // Public: Kotlin forbids subclass companion access to protected non-@JvmStatic
        // superclass companion members, and both test implementations use these values.
        // Present in the releng mock data (test-data/releng): the happy-path build.
        const val E2E_COMPONENT = "ReleaseManagementService"
        const val E2E_VERSION = "2.0.1"

        // Never written by any test: GET must report false without an upstream check.
        const val UNKNOWN_COMPONENT = "UnknownReleaseManagementService"
        const val UNKNOWN_VERSION = "9.9.9"

        // Absent from the releng mock data: POST must fail with 404 via the upstream check.
        const val ABSENT_VERSION = "1.0.3"
    }
}
