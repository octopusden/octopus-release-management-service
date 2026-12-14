package org.octopusden.octopus.releasemanagementservice.client.common.dto

data class E2EStatusDTO(
    val component: String,
    val version: String,
    val status: Boolean,
)
