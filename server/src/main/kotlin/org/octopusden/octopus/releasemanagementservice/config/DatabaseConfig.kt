package org.octopusden.octopus.releasemanagementservice.config

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.data.jpa.repository.config.EnableJpaRepositories

/**
 * Activates the persistence layer when the database is enabled (`release-management.db.enabled`).
 *
 * Entities live in `org.octopusden.octopus.releasemanagementservice.entity` and are picked up by
 * the JPA auto-configuration from the application package; this class gates the repositories
 * explicitly. When the property is false (the default), no JPA repositories are registered and
 * the DataSource/JPA/Flyway auto-configurations are excluded by the no-DB profiles
 * (`application-test.yml`, the `ft`/dev FT configuration without `ft-db`), so the service
 * stays stateless exactly as it was before the database existed.
 */
@Configuration
@ConditionalOnProperty(name = ["release-management.db.enabled"], havingValue = "true")
@EnableJpaRepositories(basePackages = ["org.octopusden.octopus.releasemanagementservice.repository"])
class DatabaseConfig
