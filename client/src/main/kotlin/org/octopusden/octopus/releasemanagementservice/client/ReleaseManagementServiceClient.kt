package org.octopusden.octopus.releasemanagementservice.client

import feign.Headers
import feign.Param
import feign.QueryMap
import feign.RequestLine
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildDependencySearchRequest
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildFilterDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.BuildDependencySearchResult
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ComponentDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.E2EStatusDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.IssueReleasesDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.MandatoryUpdateDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.MandatoryUpdateResponseDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ServiceInfoDTO
import org.octopusden.octopus.releasemanagementservice.client.common.dto.ShortBuildDTO

@Suppress("TooManyFunctions")
interface ReleaseManagementServiceClient {
    @RequestLine("GET /actuator/info")
    fun getServiceInfo(): ServiceInfoDTO

    @RequestLine("GET /rest/api/1/builds/component/{component}")
    fun getBuilds(
        @Param("component") component: String,
        @QueryMap filter: BuildFilterDTO = BuildFilterDTO(),
    ): Collection<ShortBuildDTO>

    @RequestLine("GET /rest/api/1/builds/component/{component}/version/{version}")
    fun getBuild(
        @Param("component") component: String,
        @Param("version") version: String,
    ): BuildDTO

    @RequestLine("POST /rest/api/1/e2e/component/{component}/version/{version}/status/{status}")
    fun setE2eStatus(
        @Param("component") component: String,
        @Param("version") version: String,
        @Param("status") status: Boolean,
    ): E2EStatusDTO

    @RequestLine("GET /rest/api/1/e2e/component/{component}/version/{version}/status")
    fun getE2eStatus(
        @Param("component") component: String,
        @Param("version") version: String,
    ): E2EStatusDTO

    @RequestLine("POST /rest/api/1/builds/search-by-dependencies")
    @Headers("Content-Type: application/json")
    fun searchBuildsByDependencies(request: BuildDependencySearchRequest): Collection<BuildDependencySearchResult>

    @RequestLine("POST /rest/api/1/utils/mandatory-update?dryRun={dryRun}")
    @Headers("Content-Type: application/json")
    fun createMandatoryUpdate(
        @Param("dryRun") dryRun: Boolean,
        dto: MandatoryUpdateDTO,
    ): MandatoryUpdateResponseDTO

    @RequestLine("GET /rest/api/1/support/components")
    fun getComponents(): Collection<ComponentDTO>

    @RequestLine("GET /rest/api/1/support/components/{component}")
    fun getComponent(
        @Param("component") component: String,
    ): ComponentDTO

    @RequestLine("PUT /rest/api/1/support/components/{component}")
    fun updateComponent(
        @Param("component") component: String,
        dto: ComponentDTO,
    ): ComponentDTO

    @RequestLine("GET /rest/api/1/issues/{issueKey}/releases")
    fun getIssueReleases(
        @Param("issueKey") issueKey: String,
    ): IssueReleasesDTO
}
