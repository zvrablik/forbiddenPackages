plugins {
    kotlin("jvm") version "1.9.10"
    id("eu.henkovi.forbiddenpackages") version "0.0.2"
}

repositories {
    mavenCentral()
    mavenLocal()
}

dependencies {
    implementation(kotlin("stdlib"))
    implementation("com.google.guava:guava:32.1.0-jre")
    implementation("org.apache.commons:commons-lang3:3.12.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.9.3")
}

forbiddenPackages {
    forbiddenPackages.set(listOf("sun.misc", "com.sun.internal"))
}