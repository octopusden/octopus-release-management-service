package org.octopusden.octopus.releasemanagementservice.controller

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.PostgreSQLContainer

/**
 * Smoke test: with the database enabled, the Spring context starts, Flyway applies V1 and Hibernate
 * `validate` passes (the entities match the schema). Runs in `dbTest` only (tagged "integration").
 */
@ActiveProfiles("test")
@Tag("integration")
@SpringBootTest
class FlywayValidatePostgresStartupTest {
    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun flywayAppliesSchemaAndHibernateValidatesTest() {
        val tables = jdbcTemplate.queryForList(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' ORDER BY table_name",
            String::class.java,
        )
        // Postgres lower-cases unquoted identifiers; Flyway created the three domain tables
        // plus its own history table. Hibernate `validate` succeeded by reaching this point.
        Assertions.assertEquals(
            listOf("build", "component", "e2e_status", "flyway_schema_history"),
            tables,
        )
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
