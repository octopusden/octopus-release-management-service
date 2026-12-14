package org.octopusden.octopus.releasemanagementservice.controller

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.kotlin.whenever
import org.octopusden.octopus.releasemanagementservice.BaseE2eStatusControllerTest
import org.octopusden.octopus.releasemanagementservice.ReleaseManagementServiceApplication
import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ErrorResponse
import org.octopusden.octopus.releasemanagementservice.client.common.exception.NotFoundException
import org.octopusden.octopus.releasemanagementservice.repository.BuildRepository
import org.octopusden.octopus.releasemanagementservice.repository.ComponentRepository
import org.octopusden.octopus.releasemanagementservice.repository.E2eStatusRepository
import org.octopusden.octopus.releasemanagementservice.service.BuildService
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.test.web.servlet.MockMvc
import org.testcontainers.containers.PostgreSQLContainer

/**
 * Vertical slice of the E2E status endpoints against a real PostgreSQL (Testcontainers) with
 * Flyway-applied schema and a mocked upstream BuildService. Runs in `dbTest` only
 * (tagged "integration").
 */
@AutoConfigureMockMvc
@ExtendWith(SpringExtension::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ActiveProfiles("test")
@Tag("integration")
@SpringBootTest(
    classes = [ReleaseManagementServiceApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
)
class E2eStatusIntegrationTest :
    BaseE2eStatusControllerTest(),
    BaseControllerTest {
    @MockBean
    private lateinit var buildService: BuildService

    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var mapper: ObjectMapper

    @Autowired
    private lateinit var componentRepository: ComponentRepository

    @Autowired
    private lateinit var buildRepository: BuildRepository

    @Autowired
    private lateinit var e2eStatusRepository: E2eStatusRepository

    override fun getMockMvc(): MockMvc = mvc

    override fun getObjectMapper(): ObjectMapper = mapper

    override fun setE2eStatus(
        component: String,
        version: String,
        status: Boolean,
    ): E2EStatusDTO =
        post(
            HttpStatus.OK.value(),
            object : TypeReference<E2EStatusDTO>() {},
            "/rest/api/1/e2e/component/{component}/version/{version}/status/{status}",
            emptyMap(),
            null,
            component,
            version,
            status.toString(),
        )

    override fun getE2eStatus(
        component: String,
        version: String,
    ): E2EStatusDTO =
        get(
            HttpStatus.OK.value(),
            object : TypeReference<E2EStatusDTO>() {},
            "/rest/api/1/e2e/component/{component}/version/{version}/status",
            emptyMap(),
            component,
            version,
        )

    override fun setE2eStatusForUnknownBuild(
        component: String,
        version: String,
        status: Boolean,
    ): ErrorResponse =
        post(
            HttpStatus.NOT_FOUND.value(),
            object : TypeReference<ErrorResponse>() {},
            "/rest/api/1/e2e/component/{component}/version/{version}/status/{status}",
            emptyMap(),
            null,
            component,
            version,
            status.toString(),
        )

    @BeforeEach
    fun mockUpstreamBuilds() {
        // The absent upstream build makes POST fail with 404 through ExceptionInfoHandler;
        // every other build is considered present upstream (the return value is ignored).
        whenever(buildService.getBuild(E2E_COMPONENT, ABSENT_VERSION))
            .thenThrow(NotFoundException("Build '$E2E_COMPONENT:$ABSENT_VERSION' does not exist"))
    }

    @Test
    fun repeatedSetE2eStatusDoesNotDuplicateRowsTest() {
        setE2eStatus(E2E_COMPONENT, E2E_VERSION, true)
        setE2eStatus(E2E_COMPONENT, E2E_VERSION, false)
        setE2eStatus(E2E_COMPONENT, E2E_VERSION, true)

        Assertions.assertEquals(1L, componentRepository.count())
        Assertions.assertEquals(1L, buildRepository.count())
        Assertions.assertEquals(1L, e2eStatusRepository.count())
    }

    companion object {
        // The container is started eagerly on companion init (not via the JUnit Testcontainers
        // extension) so that it is running before the Spring context reads the datasource URL,
        // regardless of the @TestInstance lifecycle inherited from the shared test bases. A
        // JVM shutdown hook stops it; on CI Ryuk is disabled (dbTest sets the env var).
        private val postgres: PostgreSQLContainer<Nothing> = PostgreSQLContainer<Nothing>("postgres:16")

        init {
            postgres.start()
            Runtime.getRuntime().addShutdownHook(Thread { postgres.stop() })
        }

        @DynamicPropertySource
        @JvmStatic
        fun postgresProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgres::getJdbcUrl)
            registry.add("spring.datasource.username", postgres::getUsername)
            registry.add("spring.datasource.password", postgres::getPassword)
            registry.add("spring.jpa.hibernate.ddl-auto") { "validate" }
            registry.add("spring.flyway.enabled") { "true" }
            // Undo the stateless 'test' profile auto-configuration exclusions (application-test.yml).
            registry.add("spring.autoconfigure.exclude") { "" }
            registry.add("release-management.db.enabled") { "true" }
        }
    }
}
