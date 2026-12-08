package org.octopusden.octopus.releasemanagementservice.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.fasterxml.jackson.module.kotlin.readValue
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.octopusden.octopus.releasemanagementservice.service.BuildService
import org.octopusden.octopus.releasemanagementservice.service.ComponentService
import org.octopusden.octopus.releasemanagementservice.service.IssueService
import org.octopusden.octopus.releasemanagementservice.service.UtilityService
import org.springdoc.core.providers.ObjectMapperProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import org.springframework.test.web.servlet.result.MockMvcResultMatchers
import java.io.File

/**
 * Guards the committed OpenAPI spec (docs/openapi.json), which the rest-api-lint CI job lints.
 * Runs as the `openApiSpecCheck` task, not in `test`: it is a controller slice with no Spring Cloud,
 * Jira or mockserver, so it needs no docker. Regenerate the file with `-PupdateSpec`.
 *
 * No `controllers` list: the slice loads every controller, so a new one cannot bypass this check
 * (one whose service is not a @MockBean here fails the context instead).
 * The springdoc auto-configurations below are copied by hand. Adding spring-security, Pageable/Sort
 * parameters, springdoc.* properties or an OpenAPI customizer bean changes the served spec but not
 * this one: extend the list then.
 */
@WebMvcTest(
    properties = ["spring.cloud.config.enabled=false", "spring.cloud.bootstrap.enabled=false"],
)
@ImportAutoConfiguration(
    org.springdoc.core.configuration.SpringDocConfiguration::class,
    org.springdoc.core.properties.SpringDocConfigProperties::class,
    org.springdoc.core.configuration.SpringDocKotlinConfiguration::class,
    org.springdoc.core.configuration.SpringDocKotlinxConfiguration::class,
    org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration::class,
    org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration::class,
    org.springdoc.core.properties.SwaggerUiConfigProperties::class,
    org.springdoc.core.properties.SwaggerUiOAuthProperties::class,
    org.springdoc.core.configuration.SpringDocUIConfiguration::class,
    org.springdoc.webmvc.ui.SwaggerConfig::class,
)
@Import(OpenApiSpecTest.KotlinModuleConfig::class)
class OpenApiSpecTest {
    // SpringDocJacksonKotlinModuleConfiguration (package-private) does exactly this in the running app:
    // without the Kotlin module springdoc loses `required` and renames isXxx properties
    @TestConfiguration
    class KotlinModuleConfig(
        objectMapperProvider: ObjectMapperProvider,
    ) {
        init {
            objectMapperProvider.jsonMapper().registerModule(KotlinModule.Builder().build())
        }
    }

    @Autowired
    lateinit var mockMvc: MockMvc

    @MockBean
    lateinit var buildService: BuildService

    @MockBean
    lateinit var componentService: ComponentService

    @MockBean
    lateinit var issueService: IssueService

    @MockBean
    lateinit var utilityService: UtilityService

    @Test
    fun committedSpecIsUpToDateTest() {
        val result = mockMvc.perform(MockMvcRequestBuilders.get("/v3/api-docs"))
        result.andExpect(MockMvcResultMatchers.status().isOk)
        val body = result.andReturn().response.contentAsString
        val mapper = ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
        val tree = mapper.readValue<MutableMap<String, Any?>>(body)
        // springdoc derives servers[].url from the request, so pin it
        tree["servers"] = listOf(mapOf("url" to "http://localhost", "description" to "Generated server url"))
        // the pretty printer uses the platform line separator; the committed file is LF
        val actual = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(tree).replace("\r\n", "\n") + "\n"

        val file = File(System.getProperty("openapi.spec.file"))
        if (System.getProperty("openapi.spec.update") == "true") {
            file.parentFile.mkdirs()
            file.writeText(actual)
        }
        Assertions.assertTrue(file.isFile, "${file.path} is missing, regenerate with ./gradlew openApiSpecCheck -PupdateSpec")
        Assertions.assertEquals(
            file.readText(),
            actual,
            "${file.path} is stale, regenerate with ./gradlew openApiSpecCheck -PupdateSpec and commit it",
        )
    }
}
