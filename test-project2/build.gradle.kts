plugins {
    kotlin("jvm") version "1.9.10"
}

buildscript {
    dependencies {
        classpath("eu.henkovi:forbidden-packages-gradle-plugin:0.0.4")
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
    implementation("net.sf.jasperreports:jasperreports:7.0.3")
    testImplementation("org.junit.jupiter:junit-jupiter:5.9.3")
}

configure<eu.henkovi.forbiddenpackages.ForbiddenPackagesExtension> {
    forbiddenPrefixes.add("javax.annotation")
    exceptionPrefixes.add("javax.annotation.concurrent")  // Allow only concurrent annotations
    exceptionPrefixes.add("javax.annotation.meta")        // Allow only meta annotations
}