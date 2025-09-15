package eu.henkovi.forbiddenpackages

import org.gradle.api.Plugin
import org.gradle.api.Project

class ForbiddenPackagesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("forbiddenPackages", ForbiddenPackagesExtension::class.java)
        
        project.tasks.register("checkForbiddenPackages", ForbiddenPackagesTask::class.java) { task ->
            task.group = "verification"
            task.description = "Checks for usage of forbidden packages"
            task.forbiddenPackages.set(extension.forbiddenPackages)
        }
        
        project.tasks.register("forbiddenPackagesInJars", ForbiddenPackagesInJarsTask::class.java) { task ->
            task.forbiddenPrefixes.set(extension.forbiddenPrefixes)
            task.exceptionPrefixes.set(extension.exceptionPrefixes)
        }

        project.tasks.register("forbiddenReferences", ForbiddenReferencesTask::class.java) { task ->
            task.forbiddenPrefixes.set(extension.forbiddenPrefixes)
            task.exceptionPrefixes.set(extension.exceptionPrefixes)
        }
        
        project.logger.info("Forbidden Packages Plugin applied to project: ${project.name}")
    }
}