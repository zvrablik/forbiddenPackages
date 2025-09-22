# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

This is a multi-project build containing a Gradle plugin and CLI application for preventing usage of forbidden packages in Java/Kotlin projects. The project is written in Kotlin and follows standard Gradle plugin development practices.

**Plugin ID**: `eu.henkovi.forbiddenpackages`
**Group**: `eu.henkovi`
**Version**: `0.0.4`

## Project Structure

The project has been restructured as a multi-project build with two subprojects:

### forbidden-packages-gradle-plugin
Contains the Gradle plugin implementation with the following components:
- **ForbiddenPackagesPlugin.kt**: Main plugin class that registers the extension and tasks
- **ForbiddenPackagesExtension.kt**: Extension class for configuration (`forbiddenPackages` DSL block)
- **ForbiddenPackagesTask.kt**: Task that checks for forbidden packages and classes in JAR dependencies
- **CheckDuplicateClassesTask.kt**: Task that checks for duplicate classes across different JAR files
- **ForbiddenReferencesTask.kt**: Task that analyzes bytecode to find actual usage of forbidden packages

### forbiddenPackagesCLI
Contains a standalone CLI application that provides the same functionality as the Gradle plugin:
- **ForbiddenPackagesCLI.kt**: Main CLI application with subcommands
- **ForbiddenPackagesChecker.kt**: Standalone checker for forbidden packages
- **DuplicateClassesChecker.kt**: Standalone checker for duplicate classes
- **ForbiddenReferencesChecker.kt**: Standalone checker for forbidden references in bytecode

## Build Configuration

The build uses a multi-project structure with:
- Root project coordinates and shared configuration
- Plugin subproject with `java-gradle-plugin`
- CLI subproject with `application` plugin
- `duplicatesStrategy = DuplicatesStrategy.EXCLUDE` for processResources

## Development Commands

### Plugin Development
```bash
# Build plugin
./gradlew :forbidden-packages-gradle-plugin:build

# Publish plugin locally
./gradlew :forbidden-packages-gradle-plugin:publishToMavenLocal

# Test plugin
./gradlew :forbidden-packages-gradle-plugin:test
```

### CLI Development
```bash
# Build CLI
./gradlew :forbiddenPackagesCLI:build

# Run CLI
./gradlew :forbiddenPackagesCLI:run --args="--help"

# Test CLI
./gradlew :forbiddenPackagesCLI:test
```

### Multi-project Commands
```bash
# Build everything
./gradlew build

# Check everything
./gradlew check

# Publish plugin locally
./gradlew publishToMavenLocal
```

## Plugin Usage

When the plugin is applied to a project, it:
1. Creates a `forbiddenPackages` extension for configuration
2. Registers three tasks in the "verification" group:
   - `checkForbiddenPackages`: Checks for forbidden packages and classes
   - `checkDuplicateClasses`: Checks for duplicate classes across JARs
   - `checkForbiddenReferences`: Analyzes bytecode for forbidden package references

### Available Tasks

- **`checkForbiddenPackages`**: Scans JAR dependencies for forbidden packages/classes and fails build if found
- **`checkDuplicateClasses`**: Finds duplicate classes across different JAR files and reports conflicts
- **`checkForbiddenReferences`**: Performs bytecode analysis to find actual usage of forbidden packages in class references

### Extension Configuration

```kotlin
forbiddenPackages {
    // Legacy support - use forbiddenPrefixes instead
    forbiddenPackages.add("javax.mail")

    // Forbidden package prefixes to check
    forbiddenPrefixes.add("javax.mail")
    forbiddenPrefixes.add("javax.annotation")

    // Exception prefixes (override forbidden checks)
    exceptionPrefixes.add("javax.annotation.concurrent")
    exceptionPrefixes.add("javax.annotation.meta")

    // Duplicate class exceptions
    duplicateClassExceptions.add("com.google.errorprone.annotations.CanIgnoreReturnValue")

    // JAR-level exceptions (exclude entire JARs from all checks)
    jarExceptions.add("javax.mail-api-1.6.2.jar")  // Full name with version
    jarExceptions.add("log4j-core")                 // Name without version
}
```

## CLI Application Usage

The CLI provides the same functionality as the Gradle plugin but can be used independently:

```bash
# Check for forbidden packages
./gradlew :forbiddenPackagesCLI:run --args="check-forbidden-packages -d /path/to/jars -f javax --verbose"

# Check with JAR exceptions
./gradlew :forbiddenPackagesCLI:run --args="check-forbidden-packages -d /path/to/jars -f javax -j javax.inject --verbose"

# Check for duplicate classes
./gradlew :forbiddenPackagesCLI:run --args="check-duplicate-classes -d /path/to/jars --verbose"

# Check for forbidden references in bytecode
./gradlew :forbiddenPackagesCLI:run --args="check-forbidden-references -d /path/to/jars -f javax --verbose"
```

### CLI Commands Available
- `check-forbidden-packages`: Check JAR files for forbidden packages and classes
- `check-duplicate-classes`: Check JAR files for duplicate classes
- `check-forbidden-references`: Check JAR files for forbidden package references in bytecode

## Architecture Notes

- **Multi-project structure**: Clean separation between plugin and CLI functionality
- **Gradle Property API**: Uses `ListProperty<String>` for all configuration options
- **JAR Exception Support**: All tasks support excluding specific JAR files by name (with or without version)
- **Bytecode Analysis**: ForbiddenReferencesTask performs sophisticated bytecode analysis to find actual package usage
- **Flexible Matching**: Supports both exact package matches and prefix-based matching
- **Exception Handling**: Support for package-level and JAR-level exceptions
- **Targets JVM toolchain 11**: Compatible with Java 11+
- **Exit Codes**: CLI application uses proper exit codes (0 for success, 1 for violations found)

## Key Features

1. **Package Detection**: Scans JAR files to find forbidden packages and classes
2. **Duplicate Class Detection**: Identifies conflicting classes across different JAR files
3. **Bytecode Analysis**: Analyzes compiled bytecode to find actual forbidden package references
4. **JAR Exceptions**: Can exclude specific JAR files from all checks
5. **Package Exceptions**: Can create exceptions for specific package prefixes
6. **Verbose Logging**: Detailed output showing exactly which violations were found
7. **Standalone CLI**: Can be used outside of Gradle projects for general JAR analysis