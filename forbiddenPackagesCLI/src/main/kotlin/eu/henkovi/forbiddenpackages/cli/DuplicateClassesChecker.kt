package eu.henkovi.forbiddenpackages.cli

import eu.henkovi.forbiddenpackages.DuplicateClassesAnalyzer
import java.io.File
import kotlin.system.exitProcess

class DuplicateClassesChecker {

    fun checkDirectory(
        directory: File,
        classExceptions: List<String>,
        jarExceptions: List<String>,
        checkJavaEE: Boolean,
        verbose: Boolean
    ) {
        println("Analyzing JAR files for duplicate classes in directory: ${directory.absolutePath}")

        if (checkJavaEE && verbose) {
            println("Note: --check-javaee flag has no effect on duplicate class checking")
        }

        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            duplicateClassExceptions = classExceptions,
            jarExceptions = jarExceptions,
            includeDefaultExceptions = true
        )

        if (config.duplicateClassExceptions.isNotEmpty()) {
            println("Default duplicate class exceptions: ${DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS.joinToString(", ")}")
            println("Configured duplicate class exceptions: ${config.duplicateClassExceptions.joinToString(", ")}")
        } else {
            println("Using default duplicate class exceptions: ${DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS.joinToString(", ")}")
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

        val analyzer = DuplicateClassesAnalyzer()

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
                        val classCount = result.jarToClassesMap[jarFile.name]?.size ?: 0
                        println("Analyzed ${jarFile.name}: ${classCount} classes")
                    }
                }
                println()
            }

            if (result.totalDuplicatesFound > 0) {
                logDuplicateSummary(result, verbose)

                if (result.hasViolations) {
                    System.err.println("❌ Build failed: Found ${result.totalDuplicateClasses} duplicate class violations across ${result.totalJarsWithViolations} JAR files.")
                    exitProcess(1)
                } else {
                    println("✅ All duplicate classes are configured as exceptions.")
                }
            } else {
                println("✅ No duplicate classes found across JAR files.")
            }
        } catch (e: RuntimeException) {
            System.err.println("Error during analysis: ${e.message}")
            exitProcess(1)
        }
    }


    private fun logDuplicateSummary(
        result: DuplicateClassesAnalyzer.AnalysisResult,
        verbose: Boolean
    ) {
        println("\n📋 DUPLICATE CLASS ANALYSIS RESULTS")

        if (verbose) {
            println("\nAll duplicate classes found:")
            result.allDuplicates.forEach { (className, jars) ->
                val status = if (result.exceptions.contains(className)) " (EXCEPTION)" else ""
                println("  $className$status → found in: ${jars.sorted().joinToString(", ")}")
            }
        }

        // Only show JAR files that contain non-excepted duplicates
        val jarsWithViolations = mutableMapOf<String, Int>()
        result.duplicatesAfterExceptions.forEach { (_, jars) ->
            jars.forEach { jarName ->
                jarsWithViolations[jarName] = jarsWithViolations.getOrDefault(jarName, 0) + 1
            }
        }

        if (jarsWithViolations.isNotEmpty()) {
            println("\n⚠️  JAR files with duplicate classes that are NOT configured as exceptions:")
            jarsWithViolations.toList().sortedBy { it.first }.forEach { (jarName, count) ->
                println("  - $jarName: $count duplicate classes")

                if (verbose) {
                    val duplicatesInJar = result.duplicatesAfterExceptions.filter { (_, jars) -> jars.contains(jarName) }
                    val duplicateClassesInJar = duplicatesInJar.keys.sorted().take(10)
                    println("    Duplicate classes: ${duplicateClassesInJar.joinToString(", ")}${if (duplicatesInJar.size > 10) "..." else ""}")
                }
            }
        }

        if (result.hasViolations) {
            println("\n❌ Found ${result.totalDuplicateClasses} duplicate classes across ${result.totalJarsWithViolations} JAR files!")

            if (!verbose) {
                println("\n📝 Generated exception configuration:")
                println("Add these to your configuration to ignore the conflicts:")
                println()
                result.duplicatesAfterExceptions.keys.sorted().forEach { className ->
                    println("    --class-exception \"$className\"")
                }
                println()
            }
        } else {
            println("\n✅ No duplicate class violations found!")
        }

        if (result.totalDuplicateClasses < result.totalDuplicatesFound) {
            println("ℹ️  ${result.totalDuplicatesFound - result.totalDuplicateClasses} duplicate classes are configured as exceptions and were ignored.")
        }
    }

}