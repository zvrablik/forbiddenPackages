plugins {
    kotlin("jvm") version "1.9.10"
    `java-gradle-plugin`
    `maven-publish`
}

group = "eu.henkovi"
version = "0.0.4"

repositories {
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    implementation(kotlin("stdlib"))
    implementation(gradleApi())
    implementation(project(":forbiddenPackages"))

    testImplementation("org.junit.jupiter:junit-jupiter:5.9.3")
    testImplementation("org.gradle:gradle-tooling-api:7.6")
}

gradlePlugin {
    plugins {
        create("forbiddenPackagesPlugin") {
            id = "eu.henkovi.forbiddenpackages"
            implementationClass = "eu.henkovi.forbiddenpackages.ForbiddenPackagesPlugin"
            displayName = "Forbidden Packages Plugin"
            description = "A Gradle plugin to prevent usage of forbidden packages"
        }
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

kotlin {
    jvmToolchain(11)
}