package eu.henkovi.forbiddenpackages.cli

import java.io.File
import java.util.jar.JarFile
import kotlin.system.exitProcess

class ForbiddenPackagesChecker {

    fun checkDirectory(
        directory: File,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        jarExceptions: List<String>,
        checkJavaEE: Boolean,
        verbose: Boolean
    ) {
        println("Analyzing JAR files in directory: ${directory.absolutePath}")

        // Combine configured prefixes with JavaEE packages if checkJavaEE is true
        val allForbiddenPrefixes = if (checkJavaEE) {
            (forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            forbiddenPrefixes
        }

        if (allForbiddenPrefixes.isEmpty()) {
            println("No forbidden prefixes specified. Use -f/--forbidden-prefix to specify prefixes to check, or use --check-javaee to check JavaEE packages.")
            return
        }

        if (checkJavaEE) {
            println("JavaEE checking enabled - added ${JavaEEPackages.getJavaEEPackages().size} JavaEE package prefixes")
        }

        val jarFiles = directory.listFiles { file ->
            file.isFile && file.extension.equals("jar", ignoreCase = true)
        }?.toList() ?: emptyList()

        if (jarFiles.isEmpty()) {
            println("No JAR files found in directory: ${directory.absolutePath}")
            return
        }

        if (verbose) {
            println("Found ${jarFiles.size} JAR files:")
            jarFiles.forEach { jar ->
                val sizeInKB = jar.length() / 1024
                println("  ${jar.name} (${sizeInKB} KB)")
            }
            println()
        }

        val allForbiddenClasses = mutableSetOf<String>()
        val allForbiddenPackages = mutableSetOf<String>()
        val dependenciesWithForbidden = mutableMapOf<String, Set<String>>()

        jarFiles.forEach { jarFile ->
            if (isJarExcepted(jarFile.name, jarExceptions)) {
                if (verbose) {
                    println("Skipping ${jarFile.name} due to jar exceptions")
                }
                return@forEach
            }

            val (jarForbiddenClasses, jarForbiddenPackages) = analyzeJarContents(
                jarFile, allForbiddenPrefixes, exceptionPrefixes, verbose
            )

            allForbiddenClasses.addAll(jarForbiddenClasses)
            allForbiddenPackages.addAll(jarForbiddenPackages)

            if (jarForbiddenClasses.isNotEmpty() || jarForbiddenPackages.isNotEmpty()) {
                dependenciesWithForbidden[jarFile.name] = jarForbiddenClasses + jarForbiddenPackages
            }
        }

        // Report results
        if (allForbiddenClasses.isNotEmpty() || allForbiddenPackages.isNotEmpty()) {
            println("❌ FORBIDDEN PACKAGES VIOLATION DETECTED")
            println("Forbidden prefixes: ${allForbiddenPrefixes.joinToString(", ")}")

            if (exceptionPrefixes.isNotEmpty()) {
                println("Exception prefixes: ${exceptionPrefixes.joinToString(", ")}")
            }

            if (dependenciesWithForbidden.isNotEmpty()) {
                println("\nJAR files containing forbidden packages/classes:")
                dependenciesWithForbidden.forEach { (jar, forbidden) ->
                    println("  - $jar: ${forbidden.size} violations")
                    if (verbose) {
                        println("    Violations: ${forbidden.sorted().take(10).joinToString(", ")}${if (forbidden.size > 10) "..." else ""}")
                    }
                }
            }

            println("\nSummary:")
            println("  Forbidden packages: ${allForbiddenPackages.size}")
            println("  Forbidden classes: ${allForbiddenClasses.size}")

            if (verbose) {
                if (allForbiddenPackages.isNotEmpty()) {
                    println("\nForbidden packages found:")
                    allForbiddenPackages.sorted().forEach { pkg ->
                        println("  $pkg")
                    }
                }

                if (allForbiddenClasses.isNotEmpty()) {
                    println("\nForbidden classes found:")
                    allForbiddenClasses.sorted().take(20).forEach { cls ->
                        println("  $cls")
                    }
                    if (allForbiddenClasses.size > 20) {
                        println("  ... and ${allForbiddenClasses.size - 20} more classes")
                    }
                }
            }

            exitProcess(1)
        } else {
            println("✅ No forbidden packages or classes found.")
        }
    }

    private fun analyzeJarContents(
        jarFile: File,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        verbose: Boolean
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
                            val className = entryName.removeSuffix(".class").replace('/', '.')
                            classes.add(className)

                            if (isForbiddenButNotException(className, forbiddenPrefixes, exceptionPrefixes)) {
                                jarForbiddenClasses.add(className)
                            }

                            val packageName = className.substringBeforeLast('.', "")
                            if (packageName.isNotEmpty()) {
                                packages.add(packageName)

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

                                    if (isForbiddenButNotException(packagePath, forbiddenPrefixes, exceptionPrefixes)) {
                                        jarForbiddenPackages.add(packagePath)
                                    }
                                }
                            }
                        }
                    }
                }

                if (verbose && (packages.isNotEmpty() || classes.isNotEmpty())) {
                    println("Analyzed ${jarFile.name}: ${classes.size} classes in ${packages.size} packages")
                }
            }
        } catch (e: Exception) {
            System.err.println("Error reading JAR contents from ${jarFile.name}: ${e.message}")
        }

        return Pair(jarForbiddenClasses, jarForbiddenPackages)
    }

    private fun isForbiddenButNotException(
        item: String,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>
    ): Boolean {
        val isForbidden = forbiddenPrefixes.any { prefix -> item.startsWith(prefix) }
        if (!isForbidden) {
            return false
        }

        val isException = exceptionPrefixes.any { prefix -> item.startsWith(prefix) }
        return !isException
    }

    private fun isJarExcepted(jarName: String, jarExceptions: List<String>): Boolean {
        return jarExceptions.any { exception ->
            jarName == exception || jarName.startsWith("$exception-") ||
            jarName.removeSuffix(".jar") == exception ||
            jarName.removeSuffix(".jar").substringBefore("-") == exception
        }
    }
}