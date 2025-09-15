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

abstract class ListJarsTask : DefaultTask() {

    @get:Input
    abstract val forbiddenPrefixes: ListProperty<String>

    @get:Input
    abstract val exceptionPrefixes: ListProperty<String>

    init {
        description = "Lists all JAR dependencies of the project"
        group = "help"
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

        println("JAR Dependencies for project: ${project.name}")
        println("=".repeat(50))

        val configurations = project.configurations.filter { config ->
            config.isCanBeResolved &&
            (config.name.contains("classpath", ignoreCase = true) ||
             config.name.contains("compile", ignoreCase = true) ||
             config.name.contains("runtime", ignoreCase = true) ||
             config.name.contains("implementation", ignoreCase = true))
        }

        if (configurations.isEmpty()) {
            println("No resolvable configurations found.")
            return
        }

        configurations.forEach { configuration ->
            val (forbiddenClasses, forbiddenPackages) = listJarsInConfiguration(configuration, prefixes, exceptions)
            allForbiddenClasses.addAll(forbiddenClasses)
            allForbiddenPackages.addAll(forbiddenPackages)
        }

        // Print summary of forbidden items at the end
        if (prefixes.isNotEmpty() && (allForbiddenClasses.isNotEmpty() || allForbiddenPackages.isNotEmpty())) {
            printForbiddenSummary(prefixes, exceptions, allForbiddenPackages, allForbiddenClasses)

            // Fail the build if forbidden items are found
            throw GradleException(
                "Build failed: Found ${allForbiddenPackages.size} forbidden packages and ${allForbiddenClasses.size} forbidden classes. " +
                "Remove these dependencies or update your forbidden prefixes configuration."
            )
        }
    }
    
    private fun listJarsInConfiguration(configuration: Configuration, forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>): Pair<Set<String>, Set<String>> {
        val configForbiddenClasses = mutableSetOf<String>()
        val configForbiddenPackages = mutableSetOf<String>()

        try {
            val jarFiles = configuration.resolvedConfiguration.files.filter {
                it.extension.equals("jar", ignoreCase = true)
            }

            if (jarFiles.isNotEmpty()) {
                println("\nConfiguration: ${configuration.name}")
                println("-".repeat(30))

                jarFiles.sortedBy { it.name }.forEach { jar ->
                    val sizeInKB = jar.length() / 1024
                    println("  ${jar.name} (${sizeInKB} KB)")
                    println("    Path: ${jar.absolutePath}")

                    // Extract and print classes and packages from JAR
                    val (jarForbiddenClasses, jarForbiddenPackages) = printJarContents(jar, forbiddenPrefixes, exceptionPrefixes)
                    configForbiddenClasses.addAll(jarForbiddenClasses)
                    configForbiddenPackages.addAll(jarForbiddenPackages)
                }

                println("\nTotal JARs in ${configuration.name}: ${jarFiles.size}")
            }
        } catch (e: Exception) {
            println("\nSkipping configuration '${configuration.name}': ${e.message}")
        }

        return Pair(configForbiddenClasses, configForbiddenPackages)
    }

    private fun printJarContents(jarFile: File, forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>): Pair<Set<String>, Set<String>> {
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

                // Print packages first
                if (packages.isNotEmpty()) {
                    println("    Packages:")
                    packages.sorted().forEach { pkg ->
                        println("      $pkg")
                    }
                }

                // Print classes
                if (classes.isNotEmpty()) {
                    println("    Classes:")
                    classes.sorted().forEach { cls ->
                        println("      $cls")
                    }
                }

                if (packages.isEmpty() && classes.isEmpty()) {
                    println("    No Java classes found in this JAR")
                }
            }
        } catch (e: Exception) {
            println("    Error reading JAR contents: ${e.message}")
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

    private fun printForbiddenSummary(forbiddenPrefixes: List<String>, exceptionPrefixes: List<String>, forbiddenPackages: Set<String>, forbiddenClasses: Set<String>) {
        println("\n" + "=".repeat(80))
        println("FORBIDDEN ITEMS SUMMARY")
        println("=".repeat(80))

        println("\nForbidden prefixes configured:")
        forbiddenPrefixes.forEach { prefix ->
            println("  - $prefix")
        }

        if (exceptionPrefixes.isNotEmpty()) {
            println("\nException prefixes configured (these override forbidden prefixes):")
            exceptionPrefixes.forEach { prefix ->
                println("  - $prefix")
            }
        }

        if (forbiddenPackages.isNotEmpty()) {
            println("\nPackages found with forbidden prefixes (after applying exceptions) (${forbiddenPackages.size} total):")
            forbiddenPackages.sorted().forEach { pkg ->
                println("  $pkg")
            }
        }

        if (forbiddenClasses.isNotEmpty()) {
            println("\nClasses found with forbidden prefixes (after applying exceptions) (${forbiddenClasses.size} total):")
            forbiddenClasses.sorted().forEach { cls ->
                println("  $cls")
            }
        }

        if (forbiddenPackages.isEmpty() && forbiddenClasses.isEmpty()) {
            println("\nNo packages or classes found with forbidden prefixes after applying exceptions.")
        } else {
            println("\nWARNING: Found ${forbiddenPackages.size} forbidden packages and ${forbiddenClasses.size} forbidden classes!")
        }

        println("=".repeat(80))
    }
}