import com.avast.gradle.dockercompose.ComposeExtension
import org.gradle.api.GradleException
import org.gradle.kotlin.dsl.provideDelegate
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport
import org.octopusden.task.MigrateMockData
import java.math.BigDecimal

plugins {
    id("com.avast.gradle.docker-compose")
    jacoco
    id("org.octopusden.octopus.oc-template")
}

val ftServerJacocoAgentDir = layout.buildDirectory.dir("jacoco-agent")
val ftServerJacocoAgentJar = ftServerJacocoAgentDir.map { it.file("jacocoagent.jar") }
val ftServerJacocoOutputDir = layout.buildDirectory.dir("jacoco")
val ftServerJacocoExecFile = ftServerJacocoOutputDir.map { it.file("ft-server.exec") }
val isTeamCityBuild = !System.getenv("TEAMCITY_VERSION").isNullOrBlank()
val isTeamCityDockerBuild = isTeamCityBuild && (project.ext["testPlatform"] as String) == "docker"
val ftExcludedFromBuild = gradle.startParameter.excludedTaskNames.any { excludedTask ->
    excludedTask == "test" ||
        excludedTask.endsWith(":test") ||
        excludedTask == "ft" ||
        excludedTask.endsWith(":ft")
}

fun percentPropertyAsRatio(propertyName: String): BigDecimal {
    val rawProperty = findProperty(propertyName)
        ?: throw GradleException("Missing Gradle property '$propertyName' required by percentPropertyAsRatio")
    val propertyValue = (rawProperty as? String)?.trim()
        ?: throw GradleException(
            "Gradle property '$propertyName' must be a String, but was ${rawProperty::class.qualifiedName}",
        )
    if (propertyValue.isBlank()) {
        throw GradleException("Gradle property '$propertyName' must not be blank")
    }
    return try {
        BigDecimal(propertyValue).movePointLeft(2)
    } catch (e: NumberFormatException) {
        throw GradleException(
            "Gradle property '$propertyName' must be a numeric percent value, but was '$propertyValue'",
            e,
        )
    }
}

val prepareFtServerCoverageAgent = tasks.register<Sync>("prepareFtServerCoverageAgent") {
    from({
        zipTree(configurations["jacocoAgent"].singleFile)
    }) {
        include("jacocoagent.jar")
    }
    into(ftServerJacocoAgentDir)
}

val prepareFtServerCoverageOutputDir = tasks.register("prepareFtServerCoverageOutputDir") {
    outputs.dir(ftServerJacocoOutputDir)
    doLast {
        val outputDir = ftServerJacocoOutputDir.get().asFile
        outputDir.mkdirs()
        ftServerJacocoExecFile.get().asFile.delete()
    }
}

val ftServerCoverageReport = tasks.register<JacocoReport>("ftServerCoverageReport") {
    group = "verification"
    description = "Builds Jacoco coverage report for server code exercised by FT in Docker."
    dependsOn(":release-management-service:classes")
    dependsOn("ft")
    executionData(ftServerJacocoExecFile)

    val serverProject = rootProject.project(":release-management-service")
    classDirectories.setFrom(
        serverProject.layout.buildDirectory.dir("classes/kotlin/main"),
        serverProject.layout.buildDirectory.dir("classes/java/main"),
    )
    sourceDirectories.setFrom(
        serverProject.layout.projectDirectory.dir("src/main/kotlin"),
        serverProject.layout.projectDirectory.dir("src/main/java"),
    )

    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
        xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/ft-server/report.xml"))
        html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco/ft-server/html"))
    }

    onlyIf {
        "testPlatform".getExt() == "docker" && ftServerJacocoExecFile.get().asFile.exists()
    }

    doLast {
        if (isTeamCityDockerBuild) {
            // Import FT JaCoCo coverage into TeamCity Coverage tab.
            println(
                "##teamcity[jacocoReport " +
                    "dataPath='ft/build/jacoco/ft-server.exec' " +
                    "classpath='+:server/build/classes/kotlin/main/** +:server/build/classes/java/main/**' " +
                    "sources='server/src/main/kotlin server/src/main/java' " +
                    "toolVersion='0.8.7']",
            )
        }
    }
}

val ftServerCoverageVerify = tasks.register<JacocoCoverageVerification>("ftServerCoverageVerify") {
    group = "verification"
    description = "Verifies minimum FT server coverage (TeamCity docker runs only)."
    dependsOn(":release-management-service:classes")
    dependsOn("ft")
    executionData(ftServerJacocoExecFile)

    val serverProject = rootProject.project(":release-management-service")
    classDirectories.setFrom(
        serverProject.layout.buildDirectory.dir("classes/kotlin/main"),
        serverProject.layout.buildDirectory.dir("classes/java/main"),
    )
    sourceDirectories.setFrom(
        serverProject.layout.projectDirectory.dir("src/main/kotlin"),
        serverProject.layout.projectDirectory.dir("src/main/java"),
    )

    violationRules {
        rule {
            element = "BUNDLE"
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = percentPropertyAsRatio("coverage.ft.server.line.min")
            }
            limit {
                counter = "BRANCH"
                value = "COVEREDRATIO"
                minimum = percentPropertyAsRatio("coverage.ft.server.branch.min")
            }
        }
    }

    onlyIf {
        isTeamCityDockerBuild
    }

    doFirst {
        val execFile = ftServerJacocoExecFile.get().asFile
        check(execFile.exists()) {
            "FT server coverage data is missing: ${execFile.absolutePath}"
        }
    }
}

kover {
    currentProject {
        instrumentation {
            // Velocity validates runtime constants via reflection and fails on coverage fields like "__$hits$__".
            // Keep FT coverage enabled, but skip instrumentation for Velocity classes.
            excludedClasses.add("org.apache.velocity.*")
        }
    }
}

sourceSets {
    create("ft") {
        compileClasspath += sourceSets.main.get().output
        runtimeClasspath += sourceSets.main.get().output
    }
}

val ftImplementation: Configuration by configurations.getting {
    extendsFrom(configurations.implementation.get())
}

configurations["ftRuntimeOnly"].extendsFrom(configurations.runtimeOnly.get())

tasks {
    val migrateMockData by registering(MigrateMockData::class)
}

configure<ComposeExtension> {
    useComposeFiles.add(
        layout.projectDirectory
            .file("docker/docker-compose.yml")
            .asFile.path,
    )
    waitForTcpPorts.set(true)
    // The standalone docker-compose binary, as plugin 0.16 used; 0.17 defaults to `docker compose`.
    useDockerComposeV2.set(false)
    captureContainersOutputToFiles.set(layout.buildDirectory.dir("docker-logs"))
    environment.putAll(
        mapOf(
            "RELEASE_MANAGEMENT_SERVICE_VERSION" to version,
            "OCTOPUS_COMPONENTS_REGISTRY_SERVICE_VERSION" to providers.gradleProperty("octopus-components-registry.version").get(),
            "MOCKSERVER_VERSION" to providers.gradleProperty("mockserver.version").get(),
            "TEAMCITY_2022_IMAGE_TAG" to providers.gradleProperty("teamcity-2022.image-tag").get(),
            "DOCKER_REGISTRY" to "dockerRegistry".getExt(),
            "OCTOPUS_GITHUB_DOCKER_REGISTRY" to "octopusGithubDockerRegistry".getExt(),
            "TEST_MOCKSERVER_HOST" to "mockserver:1080",
            "TEST_COMPONENTS_REGISTRY_HOST" to "components-registry-service:4567",
            "FT_SERVER_JACOCO_AGENT_PATH" to ftServerJacocoAgentJar.get().asFile.absolutePath,
            "FT_SERVER_JACOCO_OUTPUT_DIR" to ftServerJacocoOutputDir.get().asFile.absolutePath,
        ),
    )
}

tasks.register<Copy>("deployTeamcity2022Plugin") {
    dependsOn(prepareTeamcity2022Data)
    dependsOn(":release-management-teamcity-plugin:serverPlugin")
    from(
        rootProject
            .project("release-management-teamcity-plugin")
            .configurations["distributions"]
            .artifacts.files,
    )
    into(layout.buildDirectory.dir("teamcity-server-2022/datadir/plugins"))
}

tasks.named("composeUp") {
    dependsOn(":release-management-service:dockerBuildImage")
    dependsOn("deployTeamcity2022Plugin")
    dependsOn(prepareFtServerCoverageAgent)
    dependsOn(prepareFtServerCoverageOutputDir)
}

val prepareTeamcity2022Data = tasks.register<Sync>("prepareTeamcity2022Data") {
    from(zipTree(layout.projectDirectory.file("docker/data.zip")))
    into(layout.buildDirectory.dir("teamcity-server-2022"))
}

fun String.getExt() = project.ext[this] as String

fun String.getPort() =
    when (this) {
        "teamcity22" -> 8111
        "comp-reg" -> 4567
        "mockserver" -> 1080
        "rm" -> 8080
        else -> throw Exception("Unknown service '$this'")
    }

fun getOkdExternalHost(serviceName: String) = "${ocTemplate.getPod(serviceName)}-service:${serviceName.getPort()}"

val commonOkdParameters = mapOf(
    "ACTIVE_DEADLINE_SECONDS" to "okdActiveDeadlineSeconds".getExt(),
    "DOCKER_REGISTRY" to "dockerRegistry".getExt(),
)

ocTemplate {
    workDir.set(layout.buildDirectory.dir("okd"))
    clusterDomain.set("okdClusterDomain".getExt())
    namespace.set("okdProject".getExt())
    prefix.set("rm-service-ft")

    "okdWebConsoleUrl".getExt().takeIf { it.isNotBlank() }?.let {
        webConsoleUrl.set(it)
    }

    group("teamcityPVC").apply {
        service("teamcity22-pvc") {
            templateFile.set(rootProject.layout.projectDirectory.file("okd/teamcity-pvc.yaml"))
            parameters.set(
                mapOf(
                    "TEAMCITY_ID" to "22",
                ),
            )
        }
    }

    group("teamcitySeedUploader").apply {
        service("teamcity22-uploader") {
            templateFile.set(rootProject.layout.projectDirectory.file("okd/teamcity-uploader.yaml"))
            parameters.set(
                commonOkdParameters + mapOf(
                    "SERVICE_ACCOUNT_ANYUID" to project.properties["okd.service-account-anyuid"] as String,
                    "TEAMCITY_ID" to "22",
                ),
            )
        }
    }

    group("teamcityServer").apply {
        service("teamcity22") {
            templateFile.set(rootProject.layout.projectDirectory.file("okd/teamcity.yaml"))
            parameters.set(
                commonOkdParameters + mapOf(
                    "SERVICE_ACCOUNT_ANYUID" to project.properties["okd.service-account-anyuid"] as String,
                    "TEAMCITY_IMAGE_TAG" to properties["teamcity-2022.image-tag"] as String,
                    "TEAMCITY_ID" to "22",
                ),
            )
        }
    }

    group("teamcityAgent").apply {
        service("tc22-agent") {
            templateFile.set(rootProject.layout.projectDirectory.file("okd/teamcity-agent.yaml"))
            parameters.set(
                commonOkdParameters + mapOf(
                    "SERVICE_ACCOUNT_ANYUID" to project.properties["okd.service-account-anyuid"] as String,
                    "TEAMCITY_IMAGE_TAG" to properties["teamcity-2022.image-tag"] as String,
                    "TEAMCITY_ID" to "22",
                    "TEAMCITY_SERVER_HOST" to getOkdExternalHost("teamcity22").replace(":", "\\:"),
                    "BUILD_AGENT_PROPERTIES_CONTENT" to layout.projectDirectory
                        .dir("docker/buildAgent.properties")
                        .asFile
                        .readText(),
                ),
            )
        }
    }

    group("componentsRegistry").apply {
        service("comp-reg") {
            templateFile.set(rootProject.layout.projectDirectory.file("okd/components-registry.yaml"))
            val componentsRegistryWorkDir = layout.projectDirectory
                .dir("../test-common/src/main/components-registry")
                .asFile.absolutePath
            parameters.set(
                commonOkdParameters + mapOf(
                    "COMPONENTS_REGISTRY_SERVICE_VERSION" to properties["octopus-components-registry.version"] as String,
                    "AGGREGATOR_GROOVY_CONTENT" to file("$componentsRegistryWorkDir/Aggregator.groovy").readText(),
                    "DEFAULTS_GROOVY_CONTENT" to file("$componentsRegistryWorkDir/Defaults.groovy").readText(),
                    "TEST_COMPONENTS_GROOVY_CONTENT" to file("$componentsRegistryWorkDir/TestComponents.groovy").readText(),
                    "APPLICATION_DEV_CONTENT" to layout.projectDirectory
                        .dir("docker/components-registry-service.yaml")
                        .asFile
                        .readText(),
                ),
            )
        }
    }

    group("mockserver").apply {
        service("mockserver") {
            templateFile.set(rootProject.layout.projectDirectory.file("okd/mockserver.yaml"))
            parameters.set(
                commonOkdParameters + mapOf(
                    "MOCK_SERVER_VERSION" to properties["mockserver.version"] as String,
                ),
            )
        }
    }

    group("releaseManagement").apply {
        service("rm") {
            templateFile.set(rootProject.layout.projectDirectory.file("okd/release-management.yaml"))
            parameters.set(
                commonOkdParameters + mapOf(
                    "RELEASE_MANAGEMENT_SERVICE_VERSION" to version as String,
                    "OCTOPUS_GITHUB_DOCKER_REGISTRY" to "octopusGithubDockerRegistry".getExt(),
                    "APPLICATION_DEV_CONTENT" to layout.projectDirectory
                        .dir("docker/release-management-service.yaml")
                        .asFile
                        .readText(),
                    "TEST_MOCKSERVER_HOST" to getOkdExternalHost("mockserver"),
                    "TEST_COMPONENTS_REGISTRY_HOST" to getOkdExternalHost("comp-reg"),
                ),
            )
        }
    }
}

val copyTeamcity2022Plugin = tasks.register<Exec>("copyTeamcity2022Plugin") {
    dependsOn("ocCreateTeamcityPVC", "ocCreateTeamcitySeedUploader")
    dependsOn(":release-management-teamcity-plugin:serverPlugin")
    val pluginFile = rootProject
        .project("release-management-teamcity-plugin")
        .configurations["distributions"]
        .artifacts.files.asPath
    commandLine(
        "oc",
        "cp",
        pluginFile,
        "-n",
        "okdProject".getExt(),
        "${ocTemplate.getPod("teamcity22-uploader")}:/data/teamcity_server/datadir/plugins",
    )
}

val copyFilesTeamcity2022 = tasks.register<Exec>("copyFilesTeamcity2022") {
    dependsOn(copyTeamcity2022Plugin)
    val localFile = layout.projectDirectory
        .dir("docker/data.zip")
        .asFile.absolutePath
    commandLine(
        "oc",
        "cp",
        localFile,
        "-n",
        "okdProject".getExt(),
        "${ocTemplate.getPod("teamcity22-uploader")}:/seed/seed.zip",
    )
}

val seedTeamcity = tasks.register("seedTeamcity") {
    dependsOn(copyFilesTeamcity2022)
    finalizedBy("ocLogsTeamcitySeedUploader", "ocDeleteTeamcitySeedUploader")
}

tasks.named("ocCreateTeamcityServer").configure {
    dependsOn(seedTeamcity)
}

tasks.named("ocDeleteTeamcityPVC").configure {
    dependsOn("ocDeleteTeamcityServer")
}

tasks.named("ocCreateReleaseManagement") {
    dependsOn(":release-management-service:dockerPushImage")
}

tasks.named<MigrateMockData>("migrateMockData") {
    testDataDir.set(rootDir.toString() + File.separator + "test-data")
    when ("testPlatform".getExt()) {
        "okd" -> {
            host.set(ocTemplate.getOkdHost("mockserver"))
            port.set(80)
            dependsOn("ocCreateMockserver")
        }
        "docker" -> {
            host.set("localhost")
            port.set(1080)
            mustRunAfter("composeUp")
        }
    }
}

val ft by tasks.creating(Test::class) {
    group = "verification"
    description = "Runs the integration tests"

    testClassesDirs = sourceSets["ft"].output.classesDirs
    classpath = sourceSets["ft"].runtimeClasspath

    when ("testPlatform".getExt()) {
        "okd" -> {
            systemProperties["test.release-management-host"] = ocTemplate.getOkdHost("rm")
            systemProperties["test.release-management-host-for-teamcity"] = ocTemplate.getOkdHost("rm")
            systemProperties["test.teamcity-2022-host"] = ocTemplate.getOkdHost("teamcity22")
            dependsOn(
                "ocCreateTeamcityServer",
                "ocCreateTeamcityAgent",
                "migrateMockData",
                "ocCreateComponentsRegistry",
                "ocCreateReleaseManagement",
            )
            finalizedBy(
                "ocLogsTeamcityServer",
                "ocLogsTeamcityAgent",
                "ocLogsComponentsRegistry",
                "ocLogsMockserver",
                "ocDeleteTeamcityPVC",
                "ocDeleteTeamcityAgent",
                "ocDeleteComponentsRegistry",
                "ocDeleteMockserver",
            )
        }
        "docker" -> {
            systemProperties["test.release-management-host"] = "localhost:8080"
            systemProperties["test.release-management-host-for-teamcity"] = "release-management-service:8080"
            systemProperties["test.teamcity-2022-host"] = "localhost:8111"
            // The e2e status endpoints exist only when the service runs with the ft-db profile
            // (docker compose); the OKD harness runs the service stateless (profile `dev`).
            systemProperties["test.e2e-enabled"] = "true"
            dependsOn("migrateMockData")
            if (isTeamCityDockerBuild) {
                finalizedBy("composeLogs", "ftServerCoverageReport", "ftServerCoverageVerify")
            } else {
                finalizedBy("composeLogs", "ftServerCoverageReport")
            }
        }
    }
}

if ("testPlatform".getExt() == "docker") {
    configure<ComposeExtension> {
        isRequiredBy(ft)
    }
}

val ftInfrastructureTasks = setOf(
    "ft",
    "migrateMockData",
    "prepareFtServerCoverageAgent",
    "prepareFtServerCoverageOutputDir",
    "ftServerCoverageReport",
    "ftServerCoverageVerify",
    "deployTeamcity2022Plugin",
    "prepareTeamcity2022Data",
)

if (ftExcludedFromBuild) {
    tasks.configureEach {
        if (name in ftInfrastructureTasks || name.startsWith("compose")) {
            enabled = false
        }
    }
}

tasks.named("ftServerCoverageReport") {
    mustRunAfter("composeDown")
}

tasks.named("ftServerCoverageVerify") {
    mustRunAfter("composeDown")
    mustRunAfter("ftServerCoverageReport")
}

idea.module {
    // The resolvable view of ftImplementation: a declare-only configuration cannot be resolved.
    scopes["PROVIDED"]?.get("plus")?.add(configurations["ftCompileClasspath"])
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.boot:spring-boot-dependencies:${properties["spring-boot.version"]}")
        mavenBom("org.springframework.cloud:spring-cloud-dependencies:${properties["spring-cloud.version"]}")
    }
}

dependencies {
    ftImplementation(project(":client"))
    ftImplementation(project(":automation"))
    ftImplementation(project(":common"))
    ftImplementation(project(":test-common"))
    ftImplementation("org.junit.jupiter:junit-jupiter-engine")
    ftImplementation("org.junit.jupiter:junit-jupiter-params")
    ftImplementation("org.octopusden.octopus.octopus-external-systems-clients:teamcity-client:2.0.44")
    // Gradle no longer puts the JUnit Platform launcher on the test runtime classpath itself.
    "ftRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}
