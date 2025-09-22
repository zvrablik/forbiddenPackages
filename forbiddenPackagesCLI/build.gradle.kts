plugins {
    kotlin("jvm") version "1.9.10"
    application
}

group = "eu.henkovi"
version = "0.0.4"

repositories {
    mavenCentral()
}

dependencies {
    implementation(kotlin("stdlib"))
    implementation(project(":forbiddenPackages"))
    implementation("com.github.ajalt.clikt:clikt:4.2.1")

    testImplementation("org.junit.jupiter:junit-jupiter:5.9.3")
    testImplementation("org.assertj:assertj-core:3.24.2")
}

application {
    mainClass.set("eu.henkovi.forbiddenpackages.cli.ForbiddenPackagesCLIKt")
}

tasks.test {
    useJUnitPlatform()
}

kotlin {
    jvmToolchain(11)
}