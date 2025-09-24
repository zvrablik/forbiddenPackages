package eu.henkovi.forbiddenpackages

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class CheckDuplicateClassesTask : DefaultTask() {

    @get:Input
    abstract val duplicateClassExceptions: ListProperty<String>

    @get:Input
    abstract val jarExceptions: ListProperty<String>

    @get:Input
    abstract val checkJavaEE: Property<Boolean>

    init {
        description = "Checks for duplicate classes across different JAR files"
        group = "verification"
        duplicateClassExceptions.convention(emptyList())
        jarExceptions.convention(emptyList())
        checkJavaEE.convention(false)
    }

    @TaskAction
    fun execute() {
        val project = project
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            duplicateClassExceptions = duplicateClassExceptions.get(),
            jarExceptions = jarExceptions.get(),
            includeDefaultExceptions = true
        )

        logger.lifecycle("Analyzing JAR dependencies for duplicate classes in project: ${project.name}")

        if (config.duplicateClassExceptions.isNotEmpty()) {
            logger.lifecycle("Default duplicate class exceptions: ${DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS.joinToString(", ")}")
            logger.lifecycle("Configured duplicate class exceptions: ${config.duplicateClassExceptions.joinToString(", ")}")
        } else {
            logger.lifecycle("Using default duplicate class exceptions: ${DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS.joinToString(", ")}")
        }

        val configurations = project.configurations.filter { configuration ->
            configuration.isCanBeResolved &&
            (configuration.name.contains("classpath", ignoreCase = true) ||
             configuration.name.contains("compile", ignoreCase = true) ||
             configuration.name.contains("runtime", ignoreCase = true) ||
             configuration.name.contains("implementation", ignoreCase = true))
        }

        if (configurations.isEmpty()) {
            logger.warn("No resolvable configurations found.")
            return
        }

        // Collect all JAR files from all configurations
        val allJarFiles = mutableListOf<File>()
        configurations.forEach { configuration ->
            try {
                val jarFiles = configuration.resolvedConfiguration.files.filter {
                    it.extension.equals("jar", ignoreCase = true)
                }
                allJarFiles.addAll(jarFiles)
                logger.debug("Configuration: ${configuration.name} - ${jarFiles.size} JAR files")
            } catch (e: Exception) {
                logger.warn("Skipping configuration '${configuration.name}': ${e.message}")
            }
        }

        // Remove duplicates and analyze
        val uniqueJarFiles = allJarFiles.distinctBy { it.absolutePath }
        val analyzer = DuplicateClassesAnalyzer()

        try {
            val result = analyzer.analyzeJarFiles(uniqueJarFiles, config)

            logger.debug("Analysis completed: ${result.analyzedJarCount} JARs analyzed, ${result.skippedJarCount} JARs skipped")

            if (result.totalDuplicatesFound > 0) {
                logDuplicateSummary(result)

                if (result.hasViolations) {
                    throw GradleException(
                        "Build failed: Found ${result.totalDuplicateClasses} duplicate class violations across ${result.totalJarsWithViolations} JAR files. " +
                        "Add them to duplicateClassExceptions or remove conflicting dependencies."
                    )
                } else {
                    logger.info("All duplicate classes are configured as exceptions. Build continues.")
                }
            } else {
                logger.info("No duplicate classes found across JAR dependencies.")
            }
        } catch (e: RuntimeException) {
            // Handle analysis errors
            logger.warn(e.message ?: "Error during duplicate class analysis")
        }
    }


    private fun logDuplicateSummary(result: DuplicateClassesAnalyzer.AnalysisResult) {
        logger.lifecycle("DUPLICATE CLASSES DETECTED")

        if (result.exceptions.isNotEmpty()) {
            logger.lifecycle("Total exceptions: ${result.exceptions.size} classes (${result.defaultExceptions.size} default + ${result.configuredExceptions.size} configured)")
        }

        // Only show JAR files that contain non-excepted duplicates
        val jarsWithViolations = mutableMapOf<String, Int>()
        result.duplicatesAfterExceptions.forEach { (_, jars) ->
            jars.forEach { jarName ->
                jarsWithViolations[jarName] = jarsWithViolations.getOrDefault(jarName, 0) + 1
            }
        }

        if (jarsWithViolations.isNotEmpty()) {
            logger.warn("JAR files with duplicate classes that are NOT configured as exceptions:")
            jarsWithViolations.toList().sortedBy { it.first }.forEach { (jarName, count) ->
                logger.warn("  - ${jarName}: ${count} duplicate classes")

                if (logger.isInfoEnabled) {
                    val duplicatesInJar = result.duplicatesAfterExceptions.filter { (_, jars) -> jars.contains(jarName) }
                    val duplicateClassesInJar = duplicatesInJar.keys.sorted().take(10)
                    logger.info("    Duplicate classes: ${duplicateClassesInJar.joinToString(", ")}${if (duplicatesInJar.size > 10) "..." else ""}")
                }
            }
        }

        if (result.hasViolations) {
            logger.warn("Found ${result.totalDuplicateClasses} duplicate classes across ${result.totalJarsWithViolations} JAR files!")
        } else {
            logger.info("No duplicate class violations found!")
        }

        if (result.totalDuplicateClasses < result.totalDuplicatesFound) {
            logger.info("${result.totalDuplicatesFound - result.totalDuplicateClasses} duplicate classes are configured as exceptions and were ignored.")
        }

        if (logger.isInfoEnabled) {
            logger.info("Complete duplicate class details:")
            result.allDuplicates.forEach { (className, jars) ->
                val status = if (result.exceptions.contains(className)) " (EXCEPTION)" else ""
                logger.info("  $className$status → found in: ${jars.sorted().joinToString(", ")}")
            }
        }

        if (result.hasViolations) {
            logger.warn("${result.totalDuplicateClasses} duplicate class violations will cause build failure!")

            // Generate exception configuration for all duplicate classes
            logger.lifecycle("")
            logger.lifecycle("Generated exception configuration:")
            logger.lifecycle("Add these to your build.gradle.kts forbiddenPackages configuration block till you solve the conflicts:")
            logger.lifecycle("")
            result.duplicatesAfterExceptions.keys.sorted().forEach { className ->
                logger.lifecycle("    duplicateClassExceptions.add(\"$className\")")
            }
            logger.lifecycle("")
        }
    }

}