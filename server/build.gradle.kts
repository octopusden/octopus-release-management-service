import org.octopusden.task.MigrateMockData
import com.avast.gradle.dockercompose.ComposeExtension

plugins {
    id("org.springframework.boot")
    id("org.jetbrains.kotlin.plugin.spring")
    id("org.jetbrains.kotlin.plugin.jpa")
    id("com.avast.gradle.docker-compose")
    id("com.bmuschko.docker-spring-boot-application")
    id("org.octopusden.octopus.oc-template")
    `maven-publish`
}

// Not published to Maven Central: the server is a deployable, its deliverable is the docker
// image on ghcr, and nothing consumes it as a Maven dependency. Declaring no publication is
// what actually keeps it out — publishToSonatype then has nothing to upload for this module.
// The consumed libraries (:client, :common, :legacy-releng-client, :teamcity-plugin) and
// :automation keep publishing from their own build scripts.

fun String.getExt() = project.ext[this] as String

configure<ComposeExtension> {
    useComposeFiles.add(layout.projectDirectory.file("docker/docker-compose.yml").asFile.path )
    waitForTcpPorts.set(true)
    // The standalone docker-compose binary, as plugin 0.16 used; 0.17 defaults to `docker compose`.
    useDockerComposeV2.set(false)
    captureContainersOutputToFiles.set(layout.buildDirectory.dir("docker-logs"))
    environment.putAll(
        mapOf(
            "MOCKSERVER_VERSION" to providers.gradleProperty("mockserver.version").get(),
            "DOCKER_REGISTRY" to "dockerRegistry".getExt(),
            "TEST_MOCKSERVER_PORT" to "testMockserverPort".getExt()
        )
    )
}

ocTemplate {
    workDir.set(layout.buildDirectory.dir("okd"))
    clusterDomain.set("okdClusterDomain".getExt())
    namespace.set("okdProject".getExt())
    prefix.set("rm-service-ut")

    "okdWebConsoleUrl".getExt().takeIf { it.isNotBlank() }?.let{
        webConsoleUrl.set(it)
    }

    service("mockserver") {
        templateFile.set(rootProject.layout.projectDirectory.file("okd/mockserver.yaml"))
        parameters.set(mapOf(
            "DOCKER_REGISTRY" to "dockerRegistry".getExt(),
            "ACTIVE_DEADLINE_SECONDS" to "okdActiveDeadlineSeconds".getExt(),
            "MOCK_SERVER_VERSION" to properties["mockserver.version"] as String
        ))
    }
}

tasks {
    val migrateMockData by registering(MigrateMockData::class)
}

when ("testPlatform".getExt()) {
    "okd" -> {
        tasks.named<MigrateMockData>("migrateMockData") {
            testDataDir.set(rootDir.toString() + File.separator + "test-data")
            host.set(ocTemplate.getOkdHost("mockserver"))
            port.set(80)
            dependsOn("ocCreate")
        }
        tasks.named<Test>("test") {
            systemProperties["test.mockserver-host"] = ocTemplate.getOkdHost("mockserver")
            dependsOn("migrateMockData")
            finalizedBy("ocLogs", "ocDelete")
        }
    }
    "docker" -> {
        val mockserverPort = "testMockserverPort".getExt().toInt()
        tasks.named<MigrateMockData>("migrateMockData") {
            testDataDir.set(rootDir.toString() + File.separator + "test-data")
            host.set("localhost")
            port.set(mockserverPort)
            dependsOn("composeUp")
        }
        tasks.named<Test>("test") {
            systemProperties["test.mockserver-host"] = "localhost:$mockserverPort"
            dependsOn("migrateMockData")
            finalizedBy("composeLogs", "composeDown")
        }
    }
}

docker {
    springBootApplication {
        baseImage.set("${"dockerRegistry".getExt()}/eclipse-temurin:21-jdk")
        ports.set(listOf(8080, 8080))
        images.set(setOf("${"octopusGithubDockerRegistry".getExt()}/octopusden/$name:$version"))
    }
}

springBoot {
    buildInfo()
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.boot:spring-boot-dependencies:${properties["spring-boot.version"]}")
        mavenBom("org.springframework.cloud:spring-cloud-dependencies:${properties["spring-cloud.version"]}")
        // Overrides the Boot 3.2.2 BOM's Testcontainers 1.19.3 (see gradle.properties).
        mavenBom("org.testcontainers:testcontainers-bom:${properties["testcontainers.version"]}")
    }
}

dependencies {
    implementation(project(":common"))
    implementation(project(":legacy-releng-client"))
    implementation("org.octopusden.octopus.infrastructure:components-registry-service-client:${properties["octopus-components-registry.version"]}")
    implementation("org.octopusden.octopus.octopus-external-systems-clients:jira-client:${properties["octopus-external-systems.version"]}")
    implementation("com.atlassian.jira:jira-rest-java-client-core:${properties["jira-rest-client.version"]}")
    implementation("com.atlassian.jira:jira-rest-java-client-api:${properties["jira-rest-client.version"]}")
    implementation("io.atlassian.fugue:fugue:${properties["fugue.version"]}")
    implementation("org.glassfish.jersey.core:jersey-common:${properties["glassfish-jersey.version"]}")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("org.springframework.cloud:spring-cloud-starter")
    implementation("org.springframework.cloud:spring-cloud-starter-bootstrap")
    implementation("org.springframework.cloud:spring-cloud-starter-config")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.retry:spring-retry")
    implementation("org.springframework.boot:spring-boot-starter-aop")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:${properties["springdoc-openapi.version"]}")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    // Persistence layer, gated by release-management.db.enabled (application.yml, DatabaseConfig):
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.flywaydb:flyway-core")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("com.h2database:h2")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.mockito.kotlin:mockito-kotlin:${properties["mockito-kotlin.version"]}")
    testImplementation("org.testcontainers:postgresql")
    testImplementation(project(":test-common"))
    // Gradle no longer puts the JUnit Platform launcher on the test runtime classpath itself.
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

configurations.all {
    exclude("commons-logging", "commons-logging")
}

// The `test` task stays the stateless controller suite: DB integration tests are tagged
// "integration" and run only in `dbTest`, so they never depend on the mockserver stack.
tasks.named<Test>("test") {
    useJUnitPlatform { excludeTags("integration") }
}

// DB integration tests: Testcontainers Postgres, Flyway V1, Hibernate schema validate. Not
// wired to `build`/`check` (needs Docker); run explicitly or from the CI job.
val dbTest by tasks.registering(Test::class) {
    group = "verification"
    description = "DB integration tests: Testcontainers Postgres, Flyway V1, Hibernate schema validate."
    val testSourceSet = sourceSets.test.get()
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    shouldRunAfter(tasks.named("test"))
    // dbTest does not start mockserver, but application-test.yml references ${test.mockserver-host};
    // supply a placeholder since the upstream BuildService is @MockBean'd in these tests.
    systemProperty("test.mockserver-host", "localhost:${"testMockserverPort".getExt()}")
    // Testcontainers reads its configuration from environment variables (System.getenv()),
    // not JVM system properties: see TestcontainersConfiguration#getConfigurable. The prefix
    // routes Hub image pulls through the configured Docker registry (docker.io locally,
    // docker.artifactory.openintegration.inc on CI).
    environment("TESTCONTAINERS_HUB_IMAGE_NAME_PREFIX", "${"dockerRegistry".getExt()}/")
    // Ryuk is unreliable on the CI agents (docker socket quirks); the tests stop their
    // containers via JVM shutdown hooks instead.
    environment("TESTCONTAINERS_RYUK_DISABLED", "true")
}
