package eu.henkovi.forbiddenpackages.cli

import eu.henkovi.forbiddenpackages.ForbiddenReferencesAnalyzer
import eu.henkovi.forbiddenpackages.JavaEEPackages
import java.io.File
import kotlin.system.exitProcess

class ForbiddenReferencesChecker {

    fun checkDirectory(
        directory: File,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        jarExceptions: List<String>,
        checkJavaEE: Boolean,
        verbose: Boolean
    ) {
        println("Analyzing bytecode references for forbidden packages in directory: ${directory.absolutePath}")

        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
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

        val analyzer = ForbiddenReferencesAnalyzer()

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
                        val violatingClasses = result.jarViolations[jarFile.name]?.size ?: 0
                        println("Analyzed ${jarFile.name}: ${violatingClasses} violating classes")
                    }
                }
                println()
            }

            if (result.hasViolations) {
                logViolationSummary(config, result, verbose)
                System.err.println("❌ Build failed: Found forbidden package references in ${result.totalViolatingClasses} classes across ${result.totalJarsWithViolations} JAR files.")
                exitProcess(1)
            } else {
                println("✅ No forbidden package references found in bytecode.")
            }
        } catch (e: RuntimeException) {
            System.err.println("Error during analysis: ${e.message}")
            exitProcess(1)
        }
    }


    private fun logViolationSummary(
        config: ForbiddenReferencesAnalyzer.AnalysisConfig,
        result: ForbiddenReferencesAnalyzer.AnalysisResult,
        verbose: Boolean
    ) {
        val allForbiddenPrefixes = if (config.checkJavaEE) {
            (config.forbiddenPrefixes + JavaEEPackages.getJavaEEPackages()).distinct()
        } else {
            config.forbiddenPrefixes
        }

        println("\n❌ FORBIDDEN PACKAGE REFERENCES VIOLATION DETECTED")
        println("Forbidden prefixes: ${allForbiddenPrefixes.joinToString(", ")}")

        if (config.exceptionPrefixes.isNotEmpty()) {
            println("Exception prefixes: ${config.exceptionPrefixes.joinToString(", ")}")
        }

        println("\nJAR files containing forbidden references:")
        result.jarViolations.forEach { (jar, violatingClasses) ->
            println("  - $jar: ${violatingClasses.size} violating classes")

            if (verbose) {
                val sortedClasses = violatingClasses.sorted()
                val classesToShow = sortedClasses.take(10)

                classesToShow.forEach { className ->
                    val refs = result.violationDetails[className] ?: emptySet()
                    val refsText = if (refs.size <= 3) refs.joinToString(", ")
                                  else "${refs.take(3).joinToString(", ")}... (+${refs.size - 3} more)"
                    println("    $className → $refsText")
                }

                if (violatingClasses.size > 10) {
                    println("    ... and ${violatingClasses.size - 10} more classes")
                }
            }
        }

        println("\n📊 Summary:")
        println("  Total violating classes: ${result.totalViolatingClasses}")
        println("  JAR files affected: ${result.totalJarsWithViolations}")

        if (verbose) {
            println("\n🔍 Complete violation details:")
            result.violationDetails.toList().sortedBy { it.first }.forEach { (className, refs) ->
                println("  $className → ${refs.sorted().joinToString(", ")}")
            }
        } else {
            println("\nUse --verbose flag to see detailed class-by-class violation information.")
        }
    }

}