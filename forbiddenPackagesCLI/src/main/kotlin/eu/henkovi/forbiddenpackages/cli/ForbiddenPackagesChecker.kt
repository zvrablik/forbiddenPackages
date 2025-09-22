package eu.henkovi.forbiddenpackages.cli

import eu.henkovi.forbiddenpackages.ForbiddenPackagesAnalyzer
import eu.henkovi.forbiddenpackages.JavaEEPackages
import java.io.File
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

        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = forbiddenPrefixes,
            exceptionPrefixes = exceptionPrefixes,
            jarExceptions = jarExceptions,
            checkJavaEE = checkJavaEE
        )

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

        val analyzer = ForbiddenPackagesAnalyzer()

        try {
            val result = analyzer.analyzeJarFiles(jarFiles, config)

            if (verbose) {
                println("Analysis completed: ${result.analyzedJarCount} JARs analyzed, ${result.skippedJarCount} JARs skipped")

                // Show individual JAR analysis results
                jarFiles.forEach { jarFile ->
                    if (config.jarExceptions.any { exception ->
                        jarFile.name == exception || jarFile.name.startsWith("$exception-") ||
                        jarFile.name.removeSuffix(".jar") == exception ||
                        jarFile.name.removeSuffix(".jar").substringBefore("-") == exception
                    }) {
                        println("Skipped ${jarFile.name} due to jar exceptions")
                    } else {
                        println("Analyzed ${jarFile.name}")
                    }
                }
                println()
            }

            // Report results
            if (result.hasViolations) {
                println("❌ FORBIDDEN PACKAGES VIOLATION DETECTED")
                println("Forbidden prefixes: ${allForbiddenPrefixes.joinToString(", ")}")

                if (config.exceptionPrefixes.isNotEmpty()) {
                    println("Exception prefixes: ${config.exceptionPrefixes.joinToString(", ")}")
                }

                if (result.dependenciesWithForbidden.isNotEmpty()) {
                    println("\nJAR files containing forbidden packages/classes:")
                    result.dependenciesWithForbidden.forEach { (jar, forbidden) ->
                        println("  - $jar: ${forbidden.size} violations")
                        if (verbose) {
                            println("    Violations: ${forbidden.sorted().take(10).joinToString(", ")}${if (forbidden.size > 10) "..." else ""}")
                        }
                    }
                }

                println("\nSummary:")
                println("  Forbidden packages: ${result.forbiddenPackages.size}")
                println("  Forbidden classes: ${result.forbiddenClasses.size}")

                if (verbose) {
                    if (result.forbiddenPackages.isNotEmpty()) {
                        println("\nForbidden packages found:")
                        result.forbiddenPackages.sorted().forEach { pkg ->
                            println("  $pkg")
                        }
                    }

                    if (result.forbiddenClasses.isNotEmpty()) {
                        println("\nForbidden classes found:")
                        result.forbiddenClasses.sorted().take(20).forEach { cls ->
                            println("  $cls")
                        }
                        if (result.forbiddenClasses.size > 20) {
                            println("  ... and ${result.forbiddenClasses.size - 20} more classes")
                        }
                    }
                }

                exitProcess(1)
            } else {
                println("✅ No forbidden packages or classes found.")
            }
        } catch (e: RuntimeException) {
            System.err.println("Error during analysis: ${e.message}")
            exitProcess(1)
        }
    }

}