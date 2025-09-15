plugins {
    kotlin("jvm") version "1.9.10"
}

buildscript {
    dependencies {
        classpath("eu.henkovi:forbiddenPackages:0.0.2")
    }
    repositories {
        mavenLocal()
        gradlePluginPortal()
        mavenCentral()
    }
}

apply(plugin = "eu.henkovi.forbiddenpackages")

repositories {
    mavenCentral()
}

dependencies {
    implementation(kotlin("stdlib"))
    implementation("com.google.guava:guava:32.1.0-jre")
    implementation("org.apache.commons:commons-lang3:3.12.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.9.3")
}

configure<eu.henkovi.forbiddenpackages.ForbiddenPackagesExtension> {
    forbiddenPrefixes.add("javax.annotation")
}