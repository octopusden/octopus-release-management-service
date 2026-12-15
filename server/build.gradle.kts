import org.octopusden.task.MigrateMockData
import com.avast.gradle.dockercompose.ComposeExtension

plugins {
    id("org.springframework.boot")
    id("org.jetbrains.kotlin.plugin.spring")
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
        tasks.withType<Test> {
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
        tasks.withType<Test> {
            systemProperties["test.mockserver-host"] = "localhost:$mockserverPort"
            dependsOn("migrateMockData")
            finalizedBy("composeLogs", "composeDown")
        }
    }
}

// The committed OpenAPI spec guard. A controller slice, so it needs none of the docker/okd wiring
// above; it is split out of `test` (which has that wiring) and runs from `check` / `build`.
// `-PupdateSpec` rewrites docs/openapi.json instead of only comparing against it.
val openApiSpecTestClass = "org.octopusden.octopus.releasemanagementservice.controller.OpenApiSpecTest"

tasks.test {
    filter { excludeTestsMatching(openApiSpecTestClass) }
}

val openApiSpecCheck by tasks.registering(Test::class) {
    description = "Fails when docs/openapi.json differs from the spec springdoc generates."
    group = "verification"
    val testSourceSet = sourceSets.test.get()
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = testSourceSet.runtimeClasspath
    filter { includeTestsMatching(openApiSpecTestClass) }
    systemProperty("openapi.spec.file", File(rootDir, "docs/openapi.json").path)
    val updateSpec = providers.gradleProperty("updateSpec").orNull
    systemProperty("openapi.spec.update", (updateSpec != null && updateSpec != "false").toString())
    // the withType<Test> blocks above wired docker/okd into every Test task, this one needs none of it
    setDependsOn(emptyList<Any>())
    setFinalizedBy(emptyList<Any>())
    dependsOn(tasks.testClasses)
    outputs.upToDateWhen { false }
}

tasks.check {
    dependsOn(openApiSpecCheck)
}

// No coverage agent for this slice: it adds nothing to coverage, and with `-x test` the root build disables
// the kover tasks that produce the agent jar. Kover attaches its provider in afterEvaluate, so drop it after.
// This drops every JVM argument provider of this task, not only Kover's: one added later is silently removed here.
afterEvaluate {
    openApiSpecCheck.configure { jvmArgumentProviders.clear() }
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
    }
}

dependencies {
    implementation(project(":common"))
    implementation(project(":legacy-releng-client"))
    implementation(
        "org.octopusden.octopus.infrastructure:components-registry-service-client:${properties["octopusComponentsRegistryVersion"]}",
    )
    implementation(
        "org.octopusden.octopus.octopus-external-systems-clients:jira-client:${properties["octopusExternalSystemsVersion"]}",
    )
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
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.mockito.kotlin:mockito-kotlin:${properties["mockito-kotlin.version"]}")
    testImplementation(project(":test-common"))
    // Gradle no longer puts the JUnit Platform launcher on the test runtime classpath itself.
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

configurations.all {
    exclude("commons-logging", "commons-logging")
}
