package eu.henkovi.forbiddenpackages

import java.io.File
import java.util.jar.JarFile

/**
 * Core business logic for analyzing JAR files for forbidden packages and classes.
 * This class contains the shared logic used by both the Gradle plugin and CLI application.
 */
class ForbiddenPackagesAnalyzer {

    /**
     * Data class representing the configuration for forbidden packages analysis.
     */
    data class AnalysisConfig(
        val forbiddenPrefixes: List<String>,
        val exceptionPrefixes: List<String> = emptyList(),
        val jarExceptions: List<String> = emptyList(),
        val checkJavaEE: Boolean = false
    )

    /**
     * Data class representing the results of forbidden packages analysis.
     */
    data class AnalysisResult(
        val forbiddenClasses: Set<String>,
        val forbiddenPackages: Set<String>,
        val dependenciesWithForbidden: Map<String, Set<String>>,
        val analyzedJarCount: Int,
        val skippedJarCount: Int
    ) {
        val hasViolations: Boolean get() = forbiddenClasses.isNotEmpty() || forbiddenPackages.isNotEmpty()
        val totalViolations: Int get() = forbiddenClasses.size + forbiddenPackages.size
    }

    /**
     * Analyzes a list of JAR files for forbidden packages and classes.
     */
    fun analyzeJarFiles(jarFiles: List<File>, config: AnalysisConfig): AnalysisResult {
        val allForbiddenPrefixes = if (config.checkJavaEE) {
            (config.forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            config.forbiddenPrefixes
        }

        val allForbiddenClasses = mutableSetOf<String>()
        val allForbiddenPackages = mutableSetOf<String>()
        val dependenciesWithForbidden = mutableMapOf<String, Set<String>>()
        var analyzedJarCount = 0
        var skippedJarCount = 0

        jarFiles.forEach { jarFile ->
            if (isJarExcepted(jarFile.name, config.jarExceptions)) {
                skippedJarCount++
                return@forEach
            }

            val (jarForbiddenClasses, jarForbiddenPackages) = analyzeJarContents(
                jarFile, allForbiddenPrefixes, config.exceptionPrefixes
            )

            allForbiddenClasses.addAll(jarForbiddenClasses)
            allForbiddenPackages.addAll(jarForbiddenPackages)

            if (jarForbiddenClasses.isNotEmpty() || jarForbiddenPackages.isNotEmpty()) {
                dependenciesWithForbidden[jarFile.name] = jarForbiddenClasses + jarForbiddenPackages
            }

            analyzedJarCount++
        }

        return AnalysisResult(
            forbiddenClasses = allForbiddenClasses,
            forbiddenPackages = allForbiddenPackages,
            dependenciesWithForbidden = dependenciesWithForbidden,
            analyzedJarCount = analyzedJarCount,
            skippedJarCount = skippedJarCount
        )
    }

    /**
     * Analyzes the contents of a single JAR file for forbidden packages and classes.
     */
    private fun analyzeJarContents(
        jarFile: File,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>
    ): Pair<Set<String>, Set<String>> {
        val jarForbiddenClasses = mutableSetOf<String>()
        val jarForbiddenPackages = mutableSetOf<String>()

        try {
            JarFile(jarFile).use { jar ->
                val packages = mutableSetOf<String>()
                val classes = mutableSetOf<String>()

                jar.entries().asSequence().forEach { entry ->
                    if (!entry.isDirectory) {
                        val entryName = entry.name

                        // Process class files
                        if (entryName.endsWith(".class") && !entryName.contains("$")) {
                            // Convert path to class name (e.g., "com/example/MyClass.class" -> "com.example.MyClass")
                            val className = entryName.removeSuffix(".class").replace('/', '.')
                            classes.add(className)

                            // Check if class matches forbidden prefixes but not exception prefixes
                            if (isForbiddenButNotException(className, forbiddenPrefixes, exceptionPrefixes)) {
                                jarForbiddenClasses.add(className)
                            }

                            // Extract package name
                            val packageName = className.substringBeforeLast('.', "")
                            if (packageName.isNotEmpty()) {
                                packages.add(packageName)

                                // Check if package matches forbidden prefixes but not exception prefixes
                                if (isForbiddenButNotException(packageName, forbiddenPrefixes, exceptionPrefixes)) {
                                    jarForbiddenPackages.add(packageName)
                                }
                            }
                        }

                        // Also collect packages from directory structure
                        val pathParts = entryName.split('/')
                        if (pathParts.size > 1) {
                            for (i in 1 until pathParts.size) {
                                val packagePath = pathParts.subList(0, i).joinToString(".")
                                if (packagePath.isNotEmpty() && packagePath.all { it.isLetter() || it == '.' }) {
                                    packages.add(packagePath)

                                    // Check if package matches forbidden prefixes but not exception prefixes
                                    if (isForbiddenButNotException(packagePath, forbiddenPrefixes, exceptionPrefixes)) {
                                        jarForbiddenPackages.add(packagePath)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // Error handling is delegated to the caller for appropriate logging
            throw RuntimeException("Error reading JAR contents from ${jarFile.name}: ${e.message}", e)
        }

        return Pair(jarForbiddenClasses, jarForbiddenPackages)
    }

    /**
     * Checks if an item (class or package) is forbidden but not an exception.
     */
    private fun isForbiddenButNotException(
        item: String,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>
    ): Boolean {
        // Check if item matches any forbidden prefix
        val isForbidden = forbiddenPrefixes.any { prefix -> item.startsWith(prefix) }

        if (!isForbidden) {
            return false
        }

        // Check if item matches any exception prefix (exceptions override forbidden)
        val isException = exceptionPrefixes.any { prefix -> item.startsWith(prefix) }

        return !isException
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