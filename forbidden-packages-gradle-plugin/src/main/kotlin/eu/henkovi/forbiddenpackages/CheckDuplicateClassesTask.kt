package eu.henkovi.forbiddenpackages

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.jar.JarFile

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
        val configuredExceptions = duplicateClassExceptions.get()
        val jarExceptionsList = jarExceptions.get()

        // Default exceptions for common duplicate classes
        val defaultExceptions = listOf(
            "module-info",
            "META-INF.versions.9.module-info"
        )

        val exceptions = (defaultExceptions + configuredExceptions).distinct()

        logger.lifecycle("Analyzing JAR dependencies for duplicate classes in project: ${project.name}")

        if (exceptions.isNotEmpty()) {
            logger.lifecycle("Default duplicate class exceptions: ${defaultExceptions.joinToString(", ")}")
            if (configuredExceptions.isNotEmpty()) {
                logger.lifecycle("Configured duplicate class exceptions: ${configuredExceptions.joinToString(", ")}")
            }
        }

        val configurations = project.configurations.filter { config ->
            config.isCanBeResolved &&
            (config.name.contains("classpath", ignoreCase = true) ||
             config.name.contains("compile", ignoreCase = true) ||
             config.name.contains("runtime", ignoreCase = true) ||
             config.name.contains("implementation", ignoreCase = true))
        }

        if (configurations.isEmpty()) {
            logger.warn("No resolvable configurations found.")
            return
        }

        // Map from class name to list of JAR files containing it
        val classToJarsMap = mutableMapOf<String, MutableSet<String>>()
        val jarToClassesMap = mutableMapOf<String, Set<String>>()

        configurations.forEach { configuration ->
            analyzeConfiguration(configuration, classToJarsMap, jarToClassesMap, jarExceptionsList)
        }

        // Find duplicates
        val duplicates = classToJarsMap.filter { (_, jars) -> jars.size > 1 }
        val duplicatesAfterExceptions = duplicates.filter { (className, _) ->
            !exceptions.contains(className)
        }

        if (duplicates.isNotEmpty()) {
            logDuplicateSummary(duplicates, duplicatesAfterExceptions, exceptions, defaultExceptions, configuredExceptions, jarToClassesMap)

            if (duplicatesAfterExceptions.isNotEmpty()) {
                val jarsWithViolations = duplicatesAfterExceptions.values.flatten().toSet().size
                throw GradleException(
                    "Build failed: Found ${duplicatesAfterExceptions.size} duplicate class violations across ${jarsWithViolations} JAR files. " +
                    "Add them to duplicateClassExceptions or remove conflicting dependencies."
                )
            } else {
                logger.info("All duplicate classes are configured as exceptions. Build continues.")
            }
        } else {
            logger.info("No duplicate classes found across JAR dependencies.")
        }
    }

    private fun analyzeConfiguration(
        configuration: Configuration,
        classToJarsMap: MutableMap<String, MutableSet<String>>,
        jarToClassesMap: MutableMap<String, Set<String>>,
        jarExceptions: List<String>
    ) {
        try {
            val jarFiles = configuration.resolvedConfiguration.files.filter {
                it.extension.equals("jar", ignoreCase = true)
            }

            logger.debug("Analyzing configuration: ${configuration.name} with ${jarFiles.size} JAR files")

            jarFiles.forEach { jar ->
                // Check if this JAR should be skipped due to jar exceptions
                if (isJarExcepted(jar.name, jarExceptions)) {
                    logger.debug("Skipping ${jar.name} due to jar exceptions")
                    return@forEach
                }

                val classes = extractClassesFromJar(jar)
                jarToClassesMap[jar.name] = classes

                classes.forEach { className ->
                    classToJarsMap.computeIfAbsent(className) { mutableSetOf() }.add(jar.name)
                }
            }
        } catch (e: Exception) {
            logger.warn("Skipping configuration '${configuration.name}': ${e.message}")
        }
    }

    private fun extractClassesFromJar(jarFile: File): Set<String> {
        val classes = mutableSetOf<String>()

        try {
            JarFile(jarFile).use { jar ->
                jar.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".class") && !it.name.contains("$") }
                    .forEach { entry ->
                        // Convert path to class name (e.g., "com/example/MyClass.class" -> "com.example.MyClass")
                        val className = entry.name.removeSuffix(".class").replace('/', '.')
                        classes.add(className)
                    }
            }
        } catch (e: Exception) {
            logger.warn("Error reading JAR ${jarFile.name}: ${e.message}")
        }

        logger.debug("Found ${classes.size} classes in ${jarFile.name}")
        return classes
    }

    private fun logDuplicateSummary(
        allDuplicates: Map<String, Set<String>>,
        duplicatesAfterExceptions: Map<String, Set<String>>,
        exceptions: List<String>,
        defaultExceptions: List<String>,
        configuredExceptions: List<String>,
        jarToClassesMap: Map<String, Set<String>>
    ) {
        logger.lifecycle("DUPLICATE CLASSES DETECTED")

        if (exceptions.isNotEmpty()) {
            logger.lifecycle("Total exceptions: ${exceptions.size} classes (${defaultExceptions.size} default + ${configuredExceptions.size} configured)")
        }

        // Only show JAR files that contain non-excepted duplicates
        val jarsWithViolations = mutableMapOf<String, Int>()
        duplicatesAfterExceptions.forEach { (className, jars) ->
            jars.forEach { jarName ->
                jarsWithViolations[jarName] = jarsWithViolations.getOrDefault(jarName, 0) + 1
            }
        }

        if (jarsWithViolations.isNotEmpty()) {
            logger.warn("JAR files with duplicate classes that are NOT configured as exceptions:")
            jarsWithViolations.toList().sortedBy { it.first }.forEach { (jarName, count) ->
                logger.warn("  - ${jarName}: ${count} duplicate classes")

                if (logger.isInfoEnabled) {
                    val duplicatesInJar = duplicatesAfterExceptions.filter { (_, jars) -> jars.contains(jarName) }
                    val duplicateClassesInJar = duplicatesInJar.keys.sorted().take(10)
                    logger.info("    Duplicate classes: ${duplicateClassesInJar.joinToString(", ")}${if (duplicatesInJar.size > 10) "..." else ""}")
                }
            }
        }

        if (duplicatesAfterExceptions.isNotEmpty()) {
            val violationJarCount = duplicatesAfterExceptions.values.flatten().toSet().size
            logger.warn("Found ${duplicatesAfterExceptions.size} duplicate classes across ${violationJarCount} JAR files!")
        } else {
            logger.info("No duplicate class violations found!")
        }

        if (duplicatesAfterExceptions.size < allDuplicates.size) {
            logger.info("${allDuplicates.size - duplicatesAfterExceptions.size} duplicate classes are configured as exceptions and were ignored.")
        }

        if (logger.isInfoEnabled) {
            logger.info("Complete duplicate class details:")
            allDuplicates.forEach { (className, jars) ->
                val status = if (exceptions.contains(className)) " (EXCEPTION)" else ""
                logger.info("  $className$status → found in: ${jars.sorted().joinToString(", ")}")
            }
        }

        if (duplicatesAfterExceptions.isNotEmpty()) {
            logger.warn("${duplicatesAfterExceptions.size} duplicate class violations will cause build failure!")

            // Generate exception configuration for all duplicate classes
            logger.lifecycle("")
            logger.lifecycle("Generated exception configuration:")
            logger.lifecycle("Add these to your build.gradle.kts forbiddenPackages configuration block till you solve the conflicts:")
            logger.lifecycle("")
            duplicatesAfterExceptions.keys.sorted().forEach { className ->
                logger.lifecycle("    duplicateClassExceptions.add(\"$className\")")
            }
            logger.lifecycle("")
        }
    }

    private fun isJarExcepted(jarName: String, jarExceptions: List<String>): Boolean {
        return jarExceptions.any { exception ->
            // Support both exact matches and name-without-version matches
            jarName == exception || jarName.startsWith("$exception-") ||
            jarName.removeSuffix(".jar") == exception ||
            jarName.removeSuffix(".jar").substringBefore("-") == exception
        }
    }
}