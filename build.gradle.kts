plugins {
    alias(libs.plugins.kotlin.jvm)
    application
    id("com.gradleup.shadow") version "9.6.1"
}

group = "cz.sg"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.koog.agents) {
        exclude(group = "ai.koog", module = "prompt-executor-bedrock-client")
        exclude(group = "ai.koog", module = "prompt-executor-bedrock-client-jvm")
        exclude(group = "ai.koog", module = "agents-features-opentelemetry")
        exclude(group = "ai.koog", module = "agents-features-opentelemetry-jvm")
    }
    implementation(libs.koog.agents.ext)
    implementation(libs.koog.agents.additions) {
        exclude(group = "ai.koog", module = "agents-mcp")
        exclude(group = "ai.koog", module = "agents-mcp-jvm")
        exclude(group = "ai.koog", module = "agents-cli")
        exclude(group = "ai.koog", module = "agents-cli-jvm")
        exclude(group = "ai.koog", module = "prompt-executor-bedrock-client")
        exclude(group = "ai.koog", module = "prompt-executor-bedrock-client-jvm")
    }
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1")
    implementation("org.slf4j:slf4j-simple:2.0.17")
    testImplementation(kotlin("test"))
}

configurations.runtimeClasspath {
    exclude(group = "aws.sdk.kotlin")
    exclude(group = "aws.smithy.kotlin")
    exclude(group = "io.lettuce")
    exclude(group = "io.netty")
    exclude(group = "io.projectreactor")
    exclude(group = "io.opentelemetry.kotlin")
    exclude(group = "io.modelcontextprotocol")
    exclude(group = "com.squareup.okhttp3")
    exclude(group = "com.squareup.okio")
}

application {
    mainClass.set("cz.sg.apexridge.MainKt")
}

tasks.jar {
    archiveClassifier.set("plain")
}

tasks.shadowJar {
    archiveClassifier.set("")
    mergeServiceFiles()
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
    minimize {
        exclude(dependency("org.slf4j:slf4j-simple:.*"))
        exclude(dependency("org.jetbrains.kotlin:kotlin-reflect:.*"))
        exclude(dependency("io.ktor:ktor-client-apache5.*:.*"))
        exclude(dependency("io.ktor:ktor-serialization-kotlinx-json.*:.*"))
        exclude(dependency("ai.koog:http-client-ktor.*:.*"))
        exclude(dependency("org.jetbrains.kotlinx:kotlinx-schema.*:.*"))
    }
}

tasks.withType<JavaExec> {
    standardInput = System.`in`
}

kotlin {
    jvmToolchain(25)
}

tasks.test {
    useJUnitPlatform()
}
