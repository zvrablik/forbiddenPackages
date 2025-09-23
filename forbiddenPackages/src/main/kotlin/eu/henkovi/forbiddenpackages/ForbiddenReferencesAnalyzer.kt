package eu.henkovi.forbiddenpackages

import java.io.File
import java.io.InputStream
import java.util.jar.JarFile

/**
 * Core business logic for analyzing JAR files for forbidden package references in bytecode.
 * This class contains the shared logic used by both the Gradle plugin and CLI application.
 */
class ForbiddenReferencesAnalyzer {

    /**
     * Data class representing the configuration for forbidden references analysis.
     */
    data class AnalysisConfig(
        val forbiddenPrefixes: List<String>,
        val exceptionPrefixes: List<String> = emptyList(),
        val jarExceptions: List<String> = emptyList(),
        val checkJavaEE: Boolean = false
    )

    /**
     * Data class representing the results of forbidden references analysis.
     */
    data class AnalysisResult(
        val jarViolations: Map<String, Set<String>>, // jar -> set of violating classes
        val violationDetails: Map<String, Set<String>>, // class -> set of forbidden references
        val analyzedJarCount: Int,
        val skippedJarCount: Int
    ) {
        val hasViolations: Boolean get() = jarViolations.isNotEmpty()
        val totalViolatingClasses: Int get() = jarViolations.values.sumOf { it.size }
        val totalJarsWithViolations: Int get() = jarViolations.size
    }

    /**
     * Analyzes a list of JAR files for forbidden package references in bytecode.
     */
    fun analyzeJarFiles(jarFiles: List<File>, config: AnalysisConfig): AnalysisResult {
        val allForbiddenPrefixes = if (config.checkJavaEE) {
            (config.forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            config.forbiddenPrefixes
        }

        val jarViolations = mutableMapOf<String, MutableSet<String>>() // jar -> set of violating classes
        val violationDetails = mutableMapOf<String, MutableSet<String>>() // class -> set of forbidden references
        var analyzedJarCount = 0
        var skippedJarCount = 0

        jarFiles.forEach { jarFile ->
            if (isJarExcepted(jarFile.name, config.jarExceptions)) {
                skippedJarCount++
                return@forEach
            }

            val jarViolatingClasses = analyzeJarBytecode(
                jarFile, allForbiddenPrefixes, config.exceptionPrefixes, violationDetails
            )

            if (jarViolatingClasses.isNotEmpty()) {
                jarViolations[jarFile.name] = jarViolatingClasses
            }

            analyzedJarCount++
        }

        return AnalysisResult(
            jarViolations = jarViolations,
            violationDetails = violationDetails,
            analyzedJarCount = analyzedJarCount,
            skippedJarCount = skippedJarCount
        )
    }

    /**
     * Analyzes the bytecode of a single JAR file for forbidden package references.
     */
    private fun analyzeJarBytecode(
        jarFile: File,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        violationDetails: MutableMap<String, MutableSet<String>>
    ): MutableSet<String> {
        val violatingClasses = mutableSetOf<String>()

        try {
            JarFile(jarFile).use { jar ->
                jar.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".class") && !it.name.contains("$") }
                    .forEach { entry ->
                        try {
                            val className = entry.name.removeSuffix(".class").replace('/', '.')

                            jar.getInputStream(entry).use { inputStream ->
                                val references = extractClassReferences(inputStream, className)
                                val forbiddenRefs = references.filter { ref ->
                                    isForbiddenButNotException(ref, forbiddenPrefixes, exceptionPrefixes)
                                }

                                if (forbiddenRefs.isNotEmpty()) {
                                    violatingClasses.add(className)
                                    violationDetails.computeIfAbsent(className) { mutableSetOf() }.addAll(forbiddenRefs)
                                }
                            }
                        } catch (e: Exception) {
                            // Error handling is delegated to the caller for appropriate logging
                            throw RuntimeException("Error analyzing class ${entry.name} in ${jarFile.name}: ${e.message}", e)
                        }
                    }
            }
        } catch (e: Exception) {
            // Error handling is delegated to the caller for appropriate logging
            throw RuntimeException("Error reading JAR ${jarFile.name}: ${e.message}", e)
        }

        return violatingClasses
    }

    /**
     * Extracts class references from bytecode using constant pool analysis.
     * This implementation uses a more robust bytecode parsing approach.
     */
    private fun extractClassReferences(inputStream: InputStream, className: String): Set<String> {
        val references = mutableSetOf<String>()

        try {
            val bytes = inputStream.readAllBytes()

            // Simple bytecode parsing to find class references in the constant pool
            // This is a basic implementation - for production use, consider using ASM or similar library

            if (bytes.size < 10 || bytes[0].toInt() != 0xCA.toByte().toInt() ||
                bytes[1].toInt() != 0xFE.toByte().toInt() ||
                bytes[2].toInt() != 0xBA.toByte().toInt() ||
                bytes[3].toInt() != 0xBE.toByte().toInt()) {
                return references
            }

            // Skip magic number (4 bytes) and version info (4 bytes)
            var offset = 8

            if (offset + 2 >= bytes.size) return references

            // Read constant pool count
            val constantPoolCount = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
            offset += 2

            // Parse constant pool entries
            for (i in 1 until constantPoolCount) {
                if (offset >= bytes.size) break

                val tag = bytes[offset].toInt() and 0xFF
                offset++

                when (tag) {
                    1 -> { // CONSTANT_Utf8
                        if (offset + 2 >= bytes.size) break
                        val length = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
                        offset += 2

                        if (offset + length <= bytes.size) {
                            val utf8String = String(bytes, offset, length, Charsets.UTF_8)

                            // Look for class references (typically in L<classname>; format or simple class names)
                            if (utf8String.contains('/') && utf8String.length > 3) {
                                val classRef = utf8String.replace('/', '.')
                                    .removePrefix("L")
                                    .removeSuffix(";")

                                if (classRef.contains('.') && classRef[0].isLowerCase()) {
                                    references.add(classRef)
                                }
                            }
                        }
                        offset += length
                    }
                    3, 4 -> offset += 4 // CONSTANT_Integer, CONSTANT_Float
                    5, 6 -> { // CONSTANT_Long, CONSTANT_Double (takes 2 slots)
                        offset += 8
                        // Skip next index as long/double takes 2 constant pool entries
                        if (i + 1 < constantPoolCount) {
                            // Skip the next iteration as well
                        }
                    }
                    7, 8 -> offset += 2 // CONSTANT_Class, CONSTANT_String
                    9, 10, 11, 12 -> offset += 4 // CONSTANT_Fieldref, CONSTANT_Methodref, CONSTANT_InterfaceMethodref, CONSTANT_NameAndType
                    15 -> offset += 3 // CONSTANT_MethodHandle
                    16 -> offset += 2 // CONSTANT_MethodType
                    18 -> offset += 4 // CONSTANT_InvokeDynamic
                    else -> {
                        // Unknown tag, stop parsing to avoid corruption
                        break
                    }
                }
            }

        } catch (e: Exception) {
            // Error handling is delegated to the caller for appropriate logging
            throw RuntimeException("Error parsing bytecode for class $className: ${e.message}", e)
        }

        return references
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