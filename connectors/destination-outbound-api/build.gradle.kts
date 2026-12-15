/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

plugins {
    id("application")
    id("airbyte-bulk-connector")
    id("io.airbyte.gradle.docker")
    id("airbyte-connector-docker-convention")
}

airbyteBulkConnector {
    core = "load"
    toolkits = listOf("load-http", "legacy-task-load-low-code")
    useLegacyTaskLoader = true
}

application {
    mainClass = "io.airbyte.integrations.destination.outboundapi.OutboundApiDestination"

    applicationDefaultJvmArgs = listOf(
        "-XX:+ExitOnOutOfMemoryError", "-XX:MaxRAMPercentage=75.0",
    )
}

val junitVersion = "5.11.4"
val postgresqlVersion = "42.7.2"
val hikariCpVersion = "7.0.2"
val mysqlConnectorVersion = "8.4.0"

configurations.configureEach {
    exclude(mapOf("group" to "org.slf4j", "module" to "slf4j-reload4j"))
}

dependencies {
    implementation("io.github.oshai:kotlin-logging-jvm:7.0.0")
    implementation("jakarta.inject:jakarta.inject-api:2.0.1")
    implementation("com.github.spotbugs:spotbugs-annotations:4.9.0")
    implementation("io.micronaut:micronaut-inject:4.7.12")
    implementation("org.apache.commons:commons-lang3:3.17.0")
    implementation("org.postgresql:postgresql:$postgresqlVersion")
    implementation("com.mysql:mysql-connector-j:$mysqlConnectorVersion")
    implementation("com.zaxxer:HikariCP:$hikariCpVersion")

    testImplementation("io.mockk:mockk:1.13.16")
    testImplementation("org.junit.jupiter:junit-jupiter-api:$junitVersion")
    testImplementation("org.junit.jupiter:junit-jupiter-params:$junitVersion")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:$junitVersion")
}
