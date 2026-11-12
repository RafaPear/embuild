import sun.jvmstat.monitor.MonitoredVmUtil.mainClass
import java.io.OutputStream

plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
    application
}

group = "io.github.rafap"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
    mavenLocal()
}

dependencies {
    implementation(kotlin("reflect"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    // task manager
    implementation("io.github.rafap:ktask:1.0.0")

    // TOML parsing
    implementation("com.akuleshov7:ktoml-core:0.7.1")
    implementation("com.akuleshov7:ktoml-file:0.7.1")

    // Command line interface
    implementation("com.github.ajalt.clikt:clikt:5.0.1")
    implementation("com.github.ajalt.clikt:clikt-markdown:5.0.1")

    // Terminal output formatting
    implementation("com.github.ajalt.mordant:mordant:3.1.0")
    implementation("com.github.ajalt.mordant:mordant-markdown:3.1.0")

    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(24)
}

application {
    applicationName = "embuild"
    mainClass.set("io.github.rafap.embuild.MainKt")
}

tasks.named<JavaExec>("run") {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

tasks.named<CreateStartScripts>("startScripts") {
    defaultJvmOpts = listOf("--enable-native-access=ALL-UNNAMED")
}

tasks.test {
    useJUnitPlatform()
}