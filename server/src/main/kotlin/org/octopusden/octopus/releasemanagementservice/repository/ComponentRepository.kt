package org.octopusden.octopus.releasemanagementservice.repository

import org.octopusden.octopus.releasemanagementservice.entity.Component
import org.springframework.data.jpa.repository.JpaRepository

interface ComponentRepository : JpaRepository<Component, Long> {
    fun findByName(name: String): Component?
}
