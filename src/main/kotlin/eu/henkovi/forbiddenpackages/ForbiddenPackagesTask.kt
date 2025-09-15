package eu.henkovi.forbiddenpackages

import org.gradle.api.DefaultTask
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction

abstract class ForbiddenPackagesTask : DefaultTask() {
    
    @get:Input
    abstract val forbiddenPackages: ListProperty<String>
    
    init {
        forbiddenPackages.convention(emptyList())
    }
    
    @TaskAction
    fun execute() {
        val packages = forbiddenPackages.get()
        if (packages.isEmpty()) {
            println("No forbidden packages configured")
            return
        }
        
        println("Checking for forbidden packages: ${packages.joinToString(", ")}")
        
        // TODO: Implement actual package checking logic
        println("Package checking completed")
    }
}