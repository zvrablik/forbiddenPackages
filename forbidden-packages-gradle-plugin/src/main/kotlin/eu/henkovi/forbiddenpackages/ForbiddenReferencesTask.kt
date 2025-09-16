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
import java.io.InputStream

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
        val configuredPrefixes = forbiddenPrefixes.get()
        val shouldCheckJavaEE = checkJavaEE.get()

        // Combine configured prefixes with JavaEE packages if checkJavaEE is true
        val prefixes = if (shouldCheckJavaEE) {
            (configuredPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            configuredPrefixes
        }

        val exceptions = exceptionPrefixes.get()
        val jarExceptionsList = jarExceptions.get()

        logger.lifecycle("Analyzing bytecode references for forbidden packages in project: ${project.name}")
        if (shouldCheckJavaEE) {
            logger.debug("JavaEE checking enabled - added ${JavaEEPackages.getJavaEEPackages().size} JavaEE package prefixes")
        }

        if (prefixes.isEmpty()) {
            logger.info("No forbidden prefixes configured. Task completed successfully.")
            return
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

        val allViolations = mutableMapOf<String, MutableSet<String>>() // jar -> set of violating classes
        val violationDetails = mutableMapOf<String, MutableSet<String>>() // class -> set of forbidden references

        configurations.forEach { configuration ->
            analyzeConfiguration(configuration, prefixes, exceptions, jarExceptionsList, allViolations, violationDetails)
        }

        if (allViolations.isNotEmpty()) {
            logViolationSummary(prefixes, exceptions, allViolations, violationDetails)
            throw GradleException(
                "Build failed: Found forbidden package references in ${allViolations.values.sumOf { it.size }} classes across ${allViolations.size} JAR files. " +
                "Remove these dependencies or update your forbidden prefixes configuration. Run gradlew with --info to get more details."
            )
        } else {
            logger.info("No forbidden package references found in bytecode.")
        }
    }

    private fun analyzeConfiguration(
        configuration: Configuration,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        jarExceptions: List<String>,
        allViolations: MutableMap<String, MutableSet<String>>,
        violationDetails: MutableMap<String, MutableSet<String>>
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

                val jarViolations = analyzeJarBytecode(jar, forbiddenPrefixes, exceptionPrefixes, violationDetails)
                if (jarViolations.isNotEmpty()) {
                    allViolations[jar.name] = jarViolations
                }
            }
        } catch (e: Exception) {
            logger.warn("Skipping configuration '${configuration.name}': ${e.message}")
        }
    }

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
                                    violationDetails[className] = forbiddenRefs.toMutableSet()

                                    logger.debug("Class ${className} references forbidden packages: ${forbiddenRefs.joinToString(", ")}")
                                }
                            }
                        } catch (e: Exception) {
                            logger.debug("Error analyzing class ${entry.name}: ${e.message}")
                        }
                    }
            }
        } catch (e: Exception) {
            logger.warn("Error reading JAR ${jarFile.name}: ${e.message}")
        }

        return violatingClasses
    }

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
                        logger.debug("Unknown constant pool tag $tag in class $className at offset $offset")
                        break
                    }
                }
            }

        } catch (e: Exception) {
            logger.debug("Error parsing bytecode for class $className: ${e.message}")
        }

        return references
    }

    private fun isForbiddenButNotException(item: String, forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>): Boolean {
        val isForbidden = forbiddenPrefixes.any { prefix -> item.startsWith(prefix) }
        if (!isForbidden) return false

        val isException = exceptionPrefixes.any { prefix -> item.startsWith(prefix) }
        return !isException
    }

    private fun logViolationSummary(
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        allViolations: Map<String, Set<String>>,
        violationDetails: Map<String, Set<String>>
    ) {
        logger.lifecycle("FORBIDDEN PACKAGE REFERENCES DETECTED")
        logger.lifecycle("Forbidden prefixes: ${forbiddenPrefixes.joinToString(", ")}")

        if (exceptionPrefixes.isNotEmpty()) {
            logger.lifecycle("Exception prefixes: ${exceptionPrefixes.joinToString(", ")}")
        }

        logger.warn("JAR files with forbidden package references:")
        allViolations.forEach { (jar, violatingClasses) ->
            logger.warn("  - ${jar}: ${violatingClasses.size} classes with violations")

            logger.info("    Violating classes in ${jar}:")
            violatingClasses.sorted().take(10).forEach { className ->
                val refs = violationDetails[className] ?: emptySet()
                val refsText = if (refs.size <= 3) refs.joinToString(", ")
                              else "${refs.take(3).joinToString(", ")}... (+${refs.size - 3} more)"
                logger.info("      ${className} → ${refsText}")
            }

            if (violatingClasses.size > 10) {
                logger.info("    ... and ${violatingClasses.size - 10} more classes")
            }
        }

        logger.warn("Found forbidden package references in ${allViolations.values.sumOf { it.size }} classes across ${allViolations.size} JAR files! Use info log level to see complete details.")

        if (logger.isInfoEnabled) {
            logger.info("Complete violation details:")
            violationDetails.forEach { (className, refs) ->
                logger.info("  $className → ${refs.sorted().joinToString(", ")}")
            }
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