package eu.henkovi.forbiddenpackages

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class ForbiddenPackagesTask : DefaultTask() {

    @get:Input
    abstract val forbiddenPrefixes: ListProperty<String>

    @get:Input
    abstract val exceptionPrefixes: ListProperty<String>

    @get:Input
    abstract val jarExceptions: ListProperty<String>

    @get:Input
    abstract val checkJavaEE: Property<Boolean>

    init {
        description = "Checks JAR dependencies for forbidden packages and classes"
        group = "verification"
        forbiddenPrefixes.convention(emptyList())
        exceptionPrefixes.convention(emptyList())
        jarExceptions.convention(emptyList())
        checkJavaEE.convention(false)
    }
    
    @TaskAction
    fun execute() {
        val project = project
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = forbiddenPrefixes.get(),
            exceptionPrefixes = exceptionPrefixes.get(),
            jarExceptions = jarExceptions.get(),
            checkJavaEE = checkJavaEE.get()
        )

        logger.debug("Analyzing JAR dependencies for project: ${project.name}")
        if (config.checkJavaEE) {
            logger.debug("JavaEE checking enabled - added ${JavaEEPackages.getJavaEEPackages().size} JavaEE package prefixes")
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

                if (logger.isDebugEnabled) {
                    jarFiles.sortedBy { it.name }.forEach { jar ->
                        val sizeInKB = jar.length() / 1024
                        logger.debug("  ${jar.name} (${sizeInKB} KB) - Path: ${jar.absolutePath}")
                    }
                }
            } catch (e: Exception) {
                logger.warn("Skipping configuration '${configuration.name}': ${e.message}")
            }
        }

        // Remove duplicates and analyze
        val uniqueJarFiles = allJarFiles.distinctBy { it.absolutePath }
        val analyzer = ForbiddenPackagesAnalyzer()

        try {
            val result = analyzer.analyzeJarFiles(uniqueJarFiles, config)

            logger.debug("Analysis completed: ${result.analyzedJarCount} JARs analyzed, ${result.skippedJarCount} JARs skipped")

            // Log forbidden violations and affected dependencies
            if (result.hasViolations) {
                logForbiddenSummary(config, result)

                // Fail the build if forbidden items are found
                throw GradleException(
                    "Build failed: Found ${result.forbiddenPackages.size} forbidden packages and ${result.forbiddenClasses.size} forbidden classes. " +
                    "Remove these dependencies or update your forbidden prefixes configuration."
                )
            } else {
                logger.info("No forbidden packages or classes found in dependencies.")
            }
        } catch (e: RuntimeException) {
            // Handle JAR analysis errors
            logger.warn(e.message ?: "Error during JAR analysis")
        }
    }
    

    private fun logForbiddenSummary(config: ForbiddenPackagesAnalyzer.AnalysisConfig, result: ForbiddenPackagesAnalyzer.AnalysisResult) {
        val allForbiddenPrefixes = if (config.checkJavaEE) {
            (config.forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            config.forbiddenPrefixes
        }

        // Log configuration at info level
        logger.lifecycle("FORBIDDEN PACKAGES VIOLATION DETECTED")
        logger.lifecycle("Forbidden prefixes: ${allForbiddenPrefixes.joinToString(", ")}")

        if (config.exceptionPrefixes.isNotEmpty()) {
            logger.lifecycle("Exception prefixes: ${config.exceptionPrefixes.joinToString(", ")}")
        }

        // Log affected dependencies at warn level (shown by default)
        if (result.dependenciesWithForbidden.isNotEmpty()) {
            logger.warn("Dependencies containing forbidden packages/classes:")
            result.dependenciesWithForbidden.forEach { (jar, forbidden) ->
                logger.warn("  - ${jar}: ${forbidden.size} violations")
                logger.info("    Violations in ${jar}: ${forbidden.sorted().take(10).joinToString(", ")}${if (forbidden.size > 10) "..." else ""}")
            }
        }

        // Summary counts at warn level
        logger.warn("Found ${result.forbiddenPackages.size} forbidden packages and ${result.forbiddenClasses.size} forbidden classes! Run gradlew with --info or --debug to get more details.")

        // Detailed lists at info level
        if (logger.isInfoEnabled) {
            if (result.forbiddenPackages.isNotEmpty()) {
                logger.info("Forbidden packages (${result.forbiddenPackages.size} total): ${result.forbiddenPackages.sorted().joinToString(", ")}")
            }

            if (result.forbiddenClasses.isNotEmpty()) {
                logger.info("Forbidden classes (${result.forbiddenClasses.size} total): ${result.forbiddenClasses.sorted().joinToString(", ")}")
            }
        }
    }

}