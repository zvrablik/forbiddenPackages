package eu.henkovi.forbiddenpackages.cli

import java.io.File
import java.util.jar.JarFile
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

        // Default exceptions for common duplicate classes
        val defaultExceptions = listOf(
            "module-info",
            "META-INF.versions.9.module-info"
        )

        val exceptions = (defaultExceptions + classExceptions).distinct()

        if (exceptions.isNotEmpty()) {
            println("Default duplicate class exceptions: ${defaultExceptions.joinToString(", ")}")
            if (classExceptions.isNotEmpty()) {
                println("Configured duplicate class exceptions: ${classExceptions.joinToString(", ")}")
            }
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

        // Map from class name to list of JAR files containing it
        val classToJarsMap = mutableMapOf<String, MutableSet<String>>()
        val jarToClassesMap = mutableMapOf<String, Set<String>>()

        jarFiles.forEach { jarFile ->
            if (isJarExcepted(jarFile.name, jarExceptions)) {
                if (verbose) {
                    println("Skipping ${jarFile.name} due to jar exceptions")
                }
                return@forEach
            }

            val classes = extractClassesFromJar(jarFile, verbose)
            jarToClassesMap[jarFile.name] = classes

            classes.forEach { className ->
                classToJarsMap.computeIfAbsent(className) { mutableSetOf() }.add(jarFile.name)
            }
        }

        // Find duplicates
        val duplicates = classToJarsMap.filter { (_, jars) -> jars.size > 1 }
        val duplicatesAfterExceptions = duplicates.filter { (className, _) ->
            !exceptions.contains(className)
        }

        if (duplicates.isNotEmpty()) {
            logDuplicateSummary(duplicates, duplicatesAfterExceptions, exceptions, jarToClassesMap, verbose)

            if (duplicatesAfterExceptions.isNotEmpty()) {
                val jarsWithViolations = duplicatesAfterExceptions.values.flatten().toSet().size
                System.err.println("❌ Build failed: Found ${duplicatesAfterExceptions.size} duplicate class violations across ${jarsWithViolations} JAR files.")
                exitProcess(1)
            } else {
                println("✅ All duplicate classes are configured as exceptions.")
            }
        } else {
            println("✅ No duplicate classes found across JAR files.")
        }
    }

    private fun extractClassesFromJar(jarFile: File, verbose: Boolean): Set<String> {
        val classes = mutableSetOf<String>()

        try {
            JarFile(jarFile).use { jar ->
                jar.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".class") && !it.name.contains("$") }
                    .forEach { entry ->
                        val className = entry.name.removeSuffix(".class").replace('/', '.')
                        classes.add(className)
                    }
            }
        } catch (e: Exception) {
            System.err.println("Error reading JAR ${jarFile.name}: ${e.message}")
        }

        if (verbose) {
            println("Found ${classes.size} classes in ${jarFile.name}")
        }

        return classes
    }

    private fun logDuplicateSummary(
        allDuplicates: Map<String, Set<String>>,
        duplicatesAfterExceptions: Map<String, Set<String>>,
        exceptions: List<String>,
        jarToClassesMap: Map<String, Set<String>>,
        verbose: Boolean
    ) {
        println("\n📋 DUPLICATE CLASS ANALYSIS RESULTS")

        if (verbose) {
            println("\nAll duplicate classes found:")
            allDuplicates.forEach { (className, jars) ->
                val status = if (exceptions.contains(className)) " (EXCEPTION)" else ""
                println("  $className$status → found in: ${jars.sorted().joinToString(", ")}")
            }
        }

        // Only show JAR files that contain non-excepted duplicates
        val jarsWithViolations = mutableMapOf<String, Int>()
        duplicatesAfterExceptions.forEach { (className, jars) ->
            jars.forEach { jarName ->
                jarsWithViolations[jarName] = jarsWithViolations.getOrDefault(jarName, 0) + 1
            }
        }

        if (jarsWithViolations.isNotEmpty()) {
            println("\n⚠️  JAR files with duplicate classes that are NOT configured as exceptions:")
            jarsWithViolations.toList().sortedBy { it.first }.forEach { (jarName, count) ->
                println("  - $jarName: $count duplicate classes")

                if (verbose) {
                    val duplicatesInJar = duplicatesAfterExceptions.filter { (_, jars) -> jars.contains(jarName) }
                    val duplicateClassesInJar = duplicatesInJar.keys.sorted().take(10)
                    println("    Duplicate classes: ${duplicateClassesInJar.joinToString(", ")}${if (duplicatesInJar.size > 10) "..." else ""}")
                }
            }
        }

        if (duplicatesAfterExceptions.isNotEmpty()) {
            val violationJarCount = duplicatesAfterExceptions.values.flatten().toSet().size
            println("\n❌ Found ${duplicatesAfterExceptions.size} duplicate classes across ${violationJarCount} JAR files!")

            if (!verbose) {
                println("\n📝 Generated exception configuration:")
                println("Add these to your configuration to ignore the conflicts:")
                println()
                duplicatesAfterExceptions.keys.sorted().forEach { className ->
                    println("    --class-exception \"$className\"")
                }
                println()
            }
        } else {
            println("\n✅ No duplicate class violations found!")
        }

        if (duplicatesAfterExceptions.size < allDuplicates.size) {
            println("ℹ️  ${allDuplicates.size - duplicatesAfterExceptions.size} duplicate classes are configured as exceptions and were ignored.")
        }
    }

    private fun isJarExcepted(jarName: String, jarExceptions: List<String>): Boolean {
        return jarExceptions.any { exception ->
            jarName == exception || jarName.startsWith("$exception-") ||
            jarName.removeSuffix(".jar") == exception ||
            jarName.removeSuffix(".jar").substringBefore("-") == exception
        }
    }
}