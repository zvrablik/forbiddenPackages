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
                }
                
                println("\nTotal JARs in ${configuration.name}: ${jarFiles.size}")
            }
        } catch (e: Exception) {
            println("\nSkipping configuration '${configuration.name}': ${e.message}")
        }
    }
}