package eu.henkovi.forbiddenpackages

import java.io.File
import java.util.jar.JarFile

/**
 * Core business logic for analyzing JAR files for duplicate classes.
 * This class contains the shared logic used by both the Gradle plugin and CLI application.
 */
class DuplicateClassesAnalyzer {

    /**
     * Data class representing the configuration for duplicate classes analysis.
     */
    data class AnalysisConfig(
        val duplicateClassExceptions: List<String> = emptyList(),
        val jarExceptions: List<String> = emptyList(),
        val includeDefaultExceptions: Boolean = true
    )

    /**
     * Data class representing the results of duplicate classes analysis.
     */
    data class AnalysisResult(
        val classToJarsMap: Map<String, Set<String>>, // class -> set of jars containing it
        val jarToClassesMap: Map<String, Set<String>>, // jar -> set of classes in it
        val allDuplicates: Map<String, Set<String>>, // all duplicates found
        val duplicatesAfterExceptions: Map<String, Set<String>>, // duplicates after applying exceptions
        val exceptions: List<String>, // all exceptions used (default + configured)
        val defaultExceptions: List<String>, // default exceptions
        val configuredExceptions: List<String>, // user-configured exceptions
        val analyzedJarCount: Int,
        val skippedJarCount: Int
    ) {
        val hasViolations: Boolean get() = duplicatesAfterExceptions.isNotEmpty()
        val totalDuplicateClasses: Int get() = duplicatesAfterExceptions.size
        val totalJarsWithViolations: Int get() = duplicatesAfterExceptions.values.flatten().toSet().size
        val totalDuplicatesFound: Int get() = allDuplicates.size
    }

    companion object {
        /**
         * Default exceptions for common duplicate classes that are typically safe to ignore.
         */
        val DEFAULT_EXCEPTIONS = listOf(
            "module-info",
            "META-INF.versions.9.module-info"
        )
    }

    /**
     * Analyzes a list of JAR files for duplicate classes.
     */
    fun analyzeJarFiles(jarFiles: List<File>, config: AnalysisConfig): AnalysisResult {
        val defaultExceptions = if (config.includeDefaultExceptions) DEFAULT_EXCEPTIONS else emptyList()
        val exceptions = (defaultExceptions + config.duplicateClassExceptions).distinct()

        // Map from class name to list of JAR files containing it
        val classToJarsMap = mutableMapOf<String, MutableSet<String>>()
        val jarToClassesMap = mutableMapOf<String, Set<String>>()
        var analyzedJarCount = 0
        var skippedJarCount = 0

        jarFiles.forEach { jarFile ->
            if (isJarExcepted(jarFile.name, config.jarExceptions)) {
                skippedJarCount++
                return@forEach
            }

            val classes = extractClassesFromJar(jarFile)
            jarToClassesMap[jarFile.name] = classes

            classes.forEach { className ->
                classToJarsMap.computeIfAbsent(className) { mutableSetOf() }.add(jarFile.name)
            }

            analyzedJarCount++
        }

        // Find duplicates
        val allDuplicates = classToJarsMap.filter { (_, jars) -> jars.size > 1 }
        val duplicatesAfterExceptions = allDuplicates.filter { (className, _) ->
            !exceptions.contains(className)
        }

        return AnalysisResult(
            classToJarsMap = classToJarsMap,
            jarToClassesMap = jarToClassesMap,
            allDuplicates = allDuplicates,
            duplicatesAfterExceptions = duplicatesAfterExceptions,
            exceptions = exceptions,
            defaultExceptions = defaultExceptions,
            configuredExceptions = config.duplicateClassExceptions,
            analyzedJarCount = analyzedJarCount,
            skippedJarCount = skippedJarCount
        )
    }

    /**
     * Extracts all class names from a JAR file.
     */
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
            // Error handling is delegated to the caller for appropriate logging
            throw RuntimeException("Error reading JAR ${jarFile.name}: ${e.message}", e)
        }

        return classes
    }

    /**
     * Checks if a JAR file should be skipped due to jar exceptions.
     */
    private fun isJarExcepted(jarName: String, jarExceptions: List<String>): Boolean {
        return jarExceptions.any { exception ->
            // Support both exact matches and name-without-version matches
            jarName == exception || jarName.startsWith("$exception-") ||
            jarName.removeSuffix(".jar") == exception ||
            jarName.removeSuffix(".jar").substringBefore("-") == exception
        }
    }
}