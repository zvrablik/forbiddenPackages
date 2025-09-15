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
            logger.info("No forbidden packages configured.")
            return
        }

        logger.lifecycle("Checking for forbidden packages: ${packages.joinToString(", ")}")

        if (logger.isInfoEnabled) {
            logger.info("Configured forbidden packages:")
            packages.sorted().forEach { pkg ->
                logger.info("  - $pkg")
            }
        }

        // TODO: Implement actual package checking logic
        logger.info("Package checking completed. Use forbiddenPackagesInJars or forbiddenReferences tasks for actual dependency analysis.")
    }
}