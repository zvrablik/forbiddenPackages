# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

This is a Gradle plugin called "Forbidden Packages Plugin" that prevents usage of forbidden packages in Java/Kotlin projects. The plugin is written in Kotlin and follows standard Gradle plugin development practices.

**Plugin ID**: `eu.henkovi.forbiddenpackages`  
**Group**: `eu.henkovi`  
**Version**: `0.0.1`

## Key Components

- **ForbiddenPackagesPlugin.kt**: Main plugin class that registers the extension and tasks
- **ForbiddenPackagesExtension.kt**: Extension class for configuration (`forbiddenPackages` DSL block)
- **ForbiddenPackagesTask.kt**: Task implementation that performs the package checking (currently has TODO for actual logic)
- **ListJarsTask.kt**: Task that lists all JAR dependencies across project configurations

## Build Configuration

The build uses the correct `java-gradle-plugin` syntax and includes a `duplicatesStrategy = DuplicatesStrategy.EXCLUDE` configuration for processResources to handle plugin descriptor generation.

## Development Commands

Standard Gradle commands:

- Build: `./gradlew build`
- Test: `./gradlew test` (uses JUnit Jupiter 5.9.3)
- Check: `./gradlew check`/co
- Publish: `./gradlew publishToMavenLocal` or `./gradlew publish`

## Plugin Usage

When the plugin is applied to a project, it:
1. Creates a `forbiddenPackages` extension for configuration
2. Registers a `checkForbiddenPackages` task in the "verification" group
3. Registers a `listJars` task in the "help" group that lists all JAR dependencies
4. The `checkForbiddenPackages` task currently only prints configured packages but needs implementation for actual checking

Available tasks:
- `listJars`: Lists all JAR dependencies across project configurations with sizes and paths
- `checkForbiddenPackages`: Checks for usage of forbidden packages (implementation needed)

## Architecture Notes

- Uses Gradle's Property API with `ListProperty<String>` for configuration
- Follows Gradle plugin best practices with abstract classes and property-based configuration
- Task implementation is incomplete - the actual package checking logic needs to be implemented
- Targets JVM toolchain 11