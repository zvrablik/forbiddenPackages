package eu.henkovi.forbiddenpackages

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.jar.JarFile
import java.util.zip.ZipEntry

abstract class ForbiddenPackagesInJarsTask : DefaultTask() {

    @get:Input
    abstract val forbiddenPrefixes: ListProperty<String>

    @get:Input
    abstract val exceptionPrefixes: ListProperty<String>

    init {
        description = "Checks JAR dependencies for forbidden packages and classes"
        group = "verification"
        forbiddenPrefixes.convention(emptyList())
        exceptionPrefixes.convention(emptyList())
    }
    
    @TaskAction
    fun execute() {
        val project = project
        val prefixes = forbiddenPrefixes.get()
        val exceptions = exceptionPrefixes.get()
        val allForbiddenClasses = mutableSetOf<String>()
        val allForbiddenPackages = mutableSetOf<String>()
        val dependenciesWithForbidden = mutableMapOf<String, Set<String>>()

        logger.debug("Analyzing JAR dependencies for project: ${project.name}")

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

        configurations.forEach { configuration ->
            val (forbiddenClasses, forbiddenPackages, jarForbiddenMap) = listJarsInConfiguration(configuration, prefixes, exceptions)
            allForbiddenClasses.addAll(forbiddenClasses)
            allForbiddenPackages.addAll(forbiddenPackages)

            // Merge jar forbidden mappings
            jarForbiddenMap.forEach { (jar, forbidden) ->
                dependenciesWithForbidden.merge(jar, forbidden) { existing, new -> existing + new }
            }
        }

        // Log forbidden violations and affected dependencies
        if (prefixes.isNotEmpty() && (allForbiddenClasses.isNotEmpty() || allForbiddenPackages.isNotEmpty())) {
            logForbiddenSummary(prefixes, exceptions, allForbiddenPackages, allForbiddenClasses, dependenciesWithForbidden)

            // Fail the build if forbidden items are found
            throw GradleException(
                "Build failed: Found ${allForbiddenPackages.size} forbidden packages and ${allForbiddenClasses.size} forbidden classes. " +
                "Remove these dependencies or update your forbidden prefixes configuration."
            )
        } else {
            logger.info("No forbidden packages or classes found in dependencies.")
        }
    }
    
    private fun listJarsInConfiguration(configuration: Configuration, forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>): Triple<Set<String>, Set<String>, Map<String, Set<String>>> {
        val configForbiddenClasses = mutableSetOf<String>()
        val configForbiddenPackages = mutableSetOf<String>()
        val jarForbiddenMap = mutableMapOf<String, Set<String>>()

        try {
            val jarFiles = configuration.resolvedConfiguration.files.filter {
                it.extension.equals("jar", ignoreCase = true)
            }

            if (jarFiles.isNotEmpty()) {
                logger.debug("Configuration: ${configuration.name}")

                jarFiles.sortedBy { it.name }.forEach { jar ->
                    val sizeInKB = jar.length() / 1024
                    logger.debug("  ${jar.name} (${sizeInKB} KB) - Path: ${jar.absolutePath}")

                    // Extract classes and packages from JAR
                    val (jarForbiddenClasses, jarForbiddenPackages) = analyzeJarContents(jar, forbiddenPrefixes, exceptionPrefixes)
                    configForbiddenClasses.addAll(jarForbiddenClasses)
                    configForbiddenPackages.addAll(jarForbiddenPackages)

                    if (jarForbiddenClasses.isNotEmpty() || jarForbiddenPackages.isNotEmpty()) {
                        jarForbiddenMap[jar.name] = jarForbiddenClasses + jarForbiddenPackages
                    }
                }

                logger.debug("Total JARs in ${configuration.name}: ${jarFiles.size}")
            }
        } catch (e: Exception) {
            logger.warn("Skipping configuration '${configuration.name}': ${e.message}")
        }

        return Triple(configForbiddenClasses, configForbiddenPackages, jarForbiddenMap)
    }

    private fun analyzeJarContents(jarFile: File, forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>): Pair<Set<String>, Set<String>> {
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

                // Log detailed package and class information at info level
                if (logger.isInfoEnabled) {
                    if (packages.isNotEmpty()) {
                        logger.info("    Packages in ${jarFile.name}:")
                        packages.sorted().forEach { pkg ->
                            logger.info("      $pkg")
                        }
                    }

                    if (classes.isNotEmpty()) {
                        logger.info("    Classes in ${jarFile.name}:")
                        classes.sorted().forEach { cls ->
                            logger.info("      $cls")
                        }
                    }

                    if (packages.isEmpty() && classes.isEmpty()) {
                        logger.info("    No Java classes found in ${jarFile.name}")
                    }
                }
            }
        } catch (e: Exception) {
            logger.warn("Error reading JAR contents from ${jarFile.name}: ${e.message}")
        }

        return Pair(jarForbiddenClasses, jarForbiddenPackages)
    }

    private fun isForbiddenButNotException(item: String, forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>): Boolean {
        // Check if item matches any forbidden prefix
        val isForbidden = forbiddenPrefixes.any { prefix -> item.startsWith(prefix) }

        if (!isForbidden) {
            return false
        }

        // Check if item matches any exception prefix (exceptions override forbidden)
        val isException = exceptionPrefixes.any { prefix -> item.startsWith(prefix) }

        return !isException
    }

    private fun logForbiddenSummary(forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>, forbiddenPackages: Set<String>, forbiddenClasses: Set<String>, dependenciesWithForbidden: Map<String, Set<String>>) {

        // Log configuration at info level
        logger.lifecycle("FORBIDDEN PACKAGES VIOLATION DETECTED")
        logger.lifecycle("Forbidden prefixes: ${forbiddenPrefixes.joinToString(", ")}")

        if (exceptionPrefixes.isNotEmpty()) {
            logger.lifecycle("Exception prefixes: ${exceptionPrefixes.joinToString(", ")}")
        }

        // Log affected dependencies at warn level (shown by default)
        if (dependenciesWithForbidden.isNotEmpty()) {
            logger.warn("Dependencies containing forbidden packages/classes:")
            dependenciesWithForbidden.forEach { (jar, forbidden) ->
                logger.warn("  - ${jar}: ${forbidden.size} violations")
                logger.info("    Violations in ${jar}: ${forbidden.sorted().take(5).joinToString(", ")}${if (forbidden.size > 5) "..." else ""}")
            }
        }

        // Summary counts at warn level
        logger.warn("Found ${forbiddenPackages.size} forbidden packages and ${forbiddenClasses.size} forbidden classes! Run gradlew with --info to get more details.")

        // Detailed lists at info level
        if (logger.isInfoEnabled) {
            if (forbiddenPackages.isNotEmpty()) {
                logger.info("Forbidden packages (${forbiddenPackages.size} total):")
                forbiddenPackages.sorted().forEach { pkg ->
                    logger.info("  $pkg")
                }
            }

            if (forbiddenClasses.isNotEmpty()) {
                logger.info("Forbidden classes (${forbiddenClasses.size} total):")
                forbiddenClasses.sorted().forEach { cls ->
                    logger.info("  $cls")
                }
            }
        }
    }
}