package eu.henkovi.forbiddenpackages

import java.io.File
import java.util.jar.JarFile

/**
 * Base class containing common functionality for JAR file analyzers.
 * Provides shared utility methods and patterns used across different analyzers.
 */
abstract class JarAnalyzerBase {

    /**
     * Checks if a JAR file should be skipped due to jar exceptions.
     * This method supports both exact matches and name-without-version matches.
     */
    protected open fun isJarExcepted(jarName: String, jarExceptions: List<String>): Boolean {
        return jarExceptions.any { exception ->
            // Support both exact matches and name-without-version matches
            jarName == exception || jarName.startsWith("$exception-") ||
            jarName.removeSuffix(".jar") == exception ||
            jarName.removeSuffix(".jar").substringBefore("-") == exception
        }
    }

    /**
     * Checks if an item (class or package) is forbidden but not an exception.
     * This method is used across multiple analyzers for consistent filtering logic.
     */
    protected open fun isForbiddenButNotException(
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
     * Safely executes a JAR file operation with proper error handling.
     * This method provides consistent error handling patterns across analyzers.
     */
    protected open fun <T> withJarFile(jarFile: File, operation: (JarFile) -> T): T {
        return try {
            JarFile(jarFile).use(operation)
        } catch (e: Exception) {
            throw RuntimeException("Error reading JAR ${jarFile.name}: ${e.message}", e)
        }
    }

    /**
     * Checks if a file name represents a class file (excluding inner classes).
     */
    protected open fun isClassFile(fileName: String): Boolean {
        return fileName.endsWith(".class") && !fileName.contains("$")
    }

    /**
     * Converts a file path to a class name.
     * Example: "com/example/MyClass.class" -> "com.example.MyClass"
     */
    protected open fun convertPathToClassName(path: String): String {
        return path.removeSuffix(".class").replace('/', '.')
    }

    /**
     * Extracts all class names from a JAR file using the common pattern.
     * This method provides the shared logic for class extraction.
     */
    protected open fun extractClassNamesFromJar(jarFile: File): Set<String> {
        return withJarFile(jarFile) { jar ->
            jar.entries().asSequence()
                .filter { !it.isDirectory && isClassFile(it.name) }
                .map { entry -> convertPathToClassName(entry.name) }
                .toSet()
        }
    }

    /**
     * Combines forbidden prefixes with JavaEE packages if requested.
     * This provides consistent JavaEE integration across analyzers.
     */
    protected open fun combineForbiddenPrefixes(
        forbiddenPrefixes: List<String>,
        includeJavaEE: Boolean
    ): List<String> {
        return if (includeJavaEE) {
            (forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            forbiddenPrefixes
        }
    }
}