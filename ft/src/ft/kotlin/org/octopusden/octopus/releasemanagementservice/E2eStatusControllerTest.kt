package org.octopusden.octopus.releasemanagementservice

import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ErrorResponse
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ReleaseManagementServiceErrorCode
import org.octopusden.octopus.releasemanagementservice.client.common.exception.NotFoundException

/**
 * Exercises the E2E status endpoints against the docker FT service (SPRING_PROFILES_ACTIVE=ft,ft-db:
 * a real PostgreSQL with the Flyway schema, real upstream build validation through mockserver).
 * The OKD FT harness runs the service stateless (profile `dev` without ft-db), so the endpoints
 * do not exist there — the `ft` task only enables this class for the docker platform.
 */
@EnabledIfSystemProperty(named = "test.e2e-enabled", matches = "true")
class E2eStatusControllerTest :
    BaseE2eStatusControllerTest(),
    BaseReleaseManagementServiceFuncTest {
    override fun getObjectMapper() = TestUtil.mapper

    override fun setE2eStatus(
        component: String,
        version: String,
        status: Boolean,
    ): E2EStatusDTO = TestUtil.client.setE2eStatus(component, version, status)

    override fun getE2eStatus(
        component: String,
        version: String,
    ): E2EStatusDTO = TestUtil.client.getE2eStatus(component, version)

    override fun setE2eStatusForUnknownBuild(
        component: String,
        version: String,
        status: Boolean,
    ): ErrorResponse =
        try {
            TestUtil.client.setE2eStatus(component, version, status)
            ErrorResponse(ReleaseManagementServiceErrorCode.OTHER, "Failure expected")
        } catch (e: NotFoundException) {
            ErrorResponse(ReleaseManagementServiceErrorCode.NOT_FOUND, e.message!!)
        }
}
