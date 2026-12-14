package org.octopusden.octopus.releasemanagementservice.config

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class DatabaseConfigTest {
    @Test
    fun databaseConfigCanBeInstantiatedTest() {
        Assertions.assertNotNull(DatabaseConfig())
    }
}
