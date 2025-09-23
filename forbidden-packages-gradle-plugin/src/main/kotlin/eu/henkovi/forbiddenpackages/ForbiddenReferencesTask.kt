package eu.henkovi.forbiddenpackages

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class ForbiddenReferencesTask : DefaultTask() {

    @get:Input
    abstract val forbiddenPrefixes: ListProperty<String>

    @get:Input
    abstract val exceptionPrefixes: ListProperty<String>

    @get:Input
    abstract val jarExceptions: ListProperty<String>

    @get:Input
    abstract val checkJavaEE: Property<Boolean>

    init {
        description = "Analyzes bytecode to find actual usage of forbidden packages in class references and imports"
        group = "verification"
        forbiddenPrefixes.convention(emptyList())
        exceptionPrefixes.convention(emptyList())
        jarExceptions.convention(emptyList())
        checkJavaEE.convention(false)
    }

    @TaskAction
    fun execute() {
        val project = project
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = forbiddenPrefixes.get(),
            exceptionPrefixes = exceptionPrefixes.get(),
            jarExceptions = jarExceptions.get(),
            checkJavaEE = checkJavaEE.get()
        )

        logger.lifecycle("Analyzing bytecode references for forbidden packages in project: ${project.name}")
        if (config.checkJavaEE) {
            logger.debug("JavaEE checking enabled - added ${JavaEEPackages.getJavaEEPackages().size} JavaEE package prefixes")
        }

        val allForbiddenPrefixes = if (config.checkJavaEE) {
            (config.forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            config.forbiddenPrefixes
        }

        if (allForbiddenPrefixes.isEmpty()) {
            logger.info("No forbidden prefixes configured. Task completed successfully.")
            return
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
        val analyzer = ForbiddenReferencesAnalyzer()

        try {
            val result = analyzer.analyzeJarFiles(uniqueJarFiles, config)

            logger.debug("Analysis completed: ${result.analyzedJarCount} JARs analyzed, ${result.skippedJarCount} JARs skipped")

            if (result.hasViolations) {
                logViolationSummary(config, result)
                throw GradleException(
                    "Build failed: Found forbidden package references in ${result.totalViolatingClasses} classes across ${result.totalJarsWithViolations} JAR files. " +
                    "Remove these dependencies or update your forbidden prefixes configuration. Run gradlew with --info to get more details."
                )
            } else {
                logger.info("No forbidden package references found in bytecode.")
            }
        } catch (e: RuntimeException) {
            // Handle analysis errors
            logger.warn(e.message ?: "Error during bytecode analysis")
        }
    }


    private fun logViolationSummary(config: ForbiddenReferencesAnalyzer.AnalysisConfig, result: ForbiddenReferencesAnalyzer.AnalysisResult) {
        val allForbiddenPrefixes = if (config.checkJavaEE) {
            (config.forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            config.forbiddenPrefixes
        }

        logger.lifecycle("FORBIDDEN PACKAGE REFERENCES DETECTED")
        logger.lifecycle("Forbidden prefixes: ${allForbiddenPrefixes.joinToString(", ")}")

        if (config.exceptionPrefixes.isNotEmpty()) {
            logger.lifecycle("Exception prefixes: ${config.exceptionPrefixes.joinToString(", ")}")
        }

        logger.warn("JAR files with forbidden package references:")
        result.jarViolations.forEach { (jar, violatingClasses) ->
            logger.warn("  - ${jar}: ${violatingClasses.size} classes with violations")

            logger.info("    Violating classes in ${jar}:")
            violatingClasses.sorted().take(10).forEach { className ->
                val refs = result.violationDetails[className] ?: emptySet()
                val refsText = if (refs.size <= 3) refs.joinToString(", ")
                              else "${refs.take(3).joinToString(", ")}... (+${refs.size - 3} more)"
                logger.info("      ${className} → ${refsText}")
            }

            if (violatingClasses.size > 10) {
                logger.info("    ... and ${violatingClasses.size - 10} more classes")
            }
        }

        logger.warn("Found forbidden package references in ${result.totalViolatingClasses} classes across ${result.totalJarsWithViolations} JAR files! Use info log level to see complete details.")

        if (logger.isInfoEnabled) {
            logger.info("Complete violation details:")
            result.violationDetails.forEach { (className, refs) ->
                logger.info("  $className → ${refs.sorted().joinToString(", ")}")
            }
        }
    }

}