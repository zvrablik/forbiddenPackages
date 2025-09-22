package eu.henkovi.forbiddenpackages.cli

import eu.henkovi.forbiddenpackages.JavaEEPackages
import java.io.File
import java.util.jar.JarFile
import java.io.InputStream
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

        val allViolations = mutableMapOf<String, MutableSet<String>>() // jar -> set of violating classes
        val violationDetails = mutableMapOf<String, MutableSet<String>>() // class -> set of forbidden references

        jarFiles.forEach { jarFile ->
            if (isJarExcepted(jarFile.name, jarExceptions)) {
                if (verbose) {
                    println("Skipping ${jarFile.name} due to jar exceptions")
                }
                return@forEach
            }

            val jarViolations = analyzeJarBytecode(jarFile, allForbiddenPrefixes, exceptionPrefixes, violationDetails, verbose)
            if (jarViolations.isNotEmpty()) {
                allViolations[jarFile.name] = jarViolations
            }
        }

        if (allViolations.isNotEmpty()) {
            logViolationSummary(allForbiddenPrefixes, exceptionPrefixes, allViolations, violationDetails, verbose)
            System.err.println("❌ Build failed: Found forbidden package references in ${allViolations.values.sumOf { it.size }} classes across ${allViolations.size} JAR files.")
            exitProcess(1)
        } else {
            println("✅ No forbidden package references found in bytecode.")
        }
    }

    private fun analyzeJarBytecode(
        jarFile: File,
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        violationDetails: MutableMap<String, MutableSet<String>>,
        verbose: Boolean
    ): MutableSet<String> {
        val jarViolations = mutableSetOf<String>()

        try {
            JarFile(jarFile).use { jar ->
                val classEntries = jar.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".class") && !it.name.contains("$") }
                    .toList()

                if (verbose) {
                    println("Analyzing ${classEntries.size} classes in ${jarFile.name}")
                }

                classEntries.forEach { entry ->
                    val className = entry.name.removeSuffix(".class").replace('/', '.')

                    try {
                        jar.getInputStream(entry).use { inputStream ->
                            val references = extractClassReferences(inputStream)
                            val forbiddenRefs = references.filter { ref ->
                                isForbiddenButNotException(ref, forbiddenPrefixes, exceptionPrefixes)
                            }.toSet()

                            if (forbiddenRefs.isNotEmpty()) {
                                jarViolations.add(className)
                                violationDetails.computeIfAbsent(className) { mutableSetOf() }.addAll(forbiddenRefs)

                                if (verbose) {
                                    println("  $className → ${forbiddenRefs.take(3).joinToString(", ")}${if (forbiddenRefs.size > 3) "..." else ""}")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        if (verbose) {
                            System.err.println("Error analyzing class $className in ${jarFile.name}: ${e.message}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            System.err.println("Error reading JAR ${jarFile.name}: ${e.message}")
        }

        return jarViolations
    }

    private fun extractClassReferences(inputStream: InputStream): Set<String> {
        val references = mutableSetOf<String>()

        try {
            val bytes = inputStream.readBytes()

            // Simple bytecode analysis - look for class references in the constant pool
            // This is a simplified approach that looks for class name patterns
            val content = String(bytes, Charsets.ISO_8859_1)

            // Look for patterns that match Java class names (package.Class format)
            val classNameRegex = Regex("[a-z][a-zA-Z0-9_]*(?:\\.[a-z][a-zA-Z0-9_]*)*\\.[A-Z][a-zA-Z0-9_]*")
            val matches = classNameRegex.findAll(content)

            matches.forEach { match ->
                val className = match.value
                // Extract package name from class name
                val packageName = className.substringBeforeLast('.', "")
                if (packageName.isNotEmpty()) {
                    references.add(packageName)
                }
            }

            // Also look for package references directly
            val packageRegex = Regex("[a-z][a-zA-Z0-9_]*(?:\\.[a-z][a-zA-Z0-9_]*)+")
            val packageMatches = packageRegex.findAll(content)

            packageMatches.forEach { match ->
                val packageName = match.value
                if (packageName.contains('.') && packageName.all { it.isLetterOrDigit() || it == '.' || it == '_' }) {
                    references.add(packageName)
                }
            }

        } catch (e: Exception) {
            // Ignore errors in bytecode analysis
        }

        return references
    }

    private fun logViolationSummary(
        forbiddenPrefixes: List<String>,
        exceptionPrefixes: List<String>,
        allViolations: Map<String, Set<String>>,
        violationDetails: Map<String, Set<String>>,
        verbose: Boolean
    ) {
        println("\n❌ FORBIDDEN PACKAGE REFERENCES VIOLATION DETECTED")
        println("Forbidden prefixes: ${forbiddenPrefixes.joinToString(", ")}")

        if (exceptionPrefixes.isNotEmpty()) {
            println("Exception prefixes: ${exceptionPrefixes.joinToString(", ")}")
        }

        println("\nJAR files containing forbidden references:")
        allViolations.forEach { (jar, violatingClasses) ->
            println("  - $jar: ${violatingClasses.size} violating classes")

            if (verbose) {
                val sortedClasses = violatingClasses.sorted()
                val classesToShow = sortedClasses.take(10)

                classesToShow.forEach { className ->
                    val refs = violationDetails[className] ?: emptySet()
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
        println("  Total violating classes: ${allViolations.values.sumOf { it.size }}")
        println("  JAR files affected: ${allViolations.size}")

        if (verbose) {
            println("\n🔍 Complete violation details:")
            violationDetails.toList().sortedBy { it.first }.forEach { (className, refs) ->
                println("  $className → ${refs.sorted().joinToString(", ")}")
            }
        } else {
            println("\nUse --verbose flag to see detailed class-by-class violation information.")
        }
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