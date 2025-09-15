package eu.henkovi.forbiddenpackages

import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.Configuration
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.jar.JarFile
import java.util.zip.ZipEntry

abstract class ListJarsTask : DefaultTask() {
    
    init {
        description = "Lists all JAR dependencies of the project"
        group = "help"
    }
    
    @TaskAction
    fun execute() {
        val project = project
        
        println("JAAR Dependencies for project: ${project.name}")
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
            listJarsInConfiguration(configuration)
        }
    }
    
    private fun listJarsInConfiguration(configuration: Configuration) {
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
                    printJarContents(jar)
                }
                
                println("\nTotal JARs in ${configuration.name}: ${jarFiles.size}")
            }
        } catch (e: Exception) {
            println("\nSkipping configuration '${configuration.name}': ${e.message}")
        }
    }

    private fun printJarContents(jarFile: File) {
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

                            // Extract package name
                            val packageName = className.substringBeforeLast('.', "")
                            if (packageName.isNotEmpty()) {
                                packages.add(packageName)
                            }
                        }

                        // Also collect packages from directory structure
                        val pathParts = entryName.split('/')
                        if (pathParts.size > 1) {
                            for (i in 1 until pathParts.size) {
                                val packagePath = pathParts.subList(0, i).joinToString(".")
                                if (packagePath.isNotEmpty() && packagePath.all { it.isLetter() || it == '.' }) {
                                    packages.add(packagePath)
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
    }
}