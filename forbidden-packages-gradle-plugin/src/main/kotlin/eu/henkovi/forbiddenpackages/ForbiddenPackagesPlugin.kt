package eu.henkovi.forbiddenpackages

import org.gradle.api.Plugin
import org.gradle.api.Project

class ForbiddenPackagesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("forbiddenPackages", ForbiddenPackagesExtension::class.java)
        
        project.tasks.register("checkForbiddenPackages", ForbiddenPackagesTask::class.java) { task ->
            task.forbiddenPrefixes.set(extension.forbiddenPrefixes)
            task.exceptionPrefixes.set(extension.exceptionPrefixes)
            task.jarExceptions.set(extension.jarExceptions)
            task.checkJavaEE.set(extension.checkJavaEE)
        }

        project.tasks.register("checkForbiddenReferences", ForbiddenReferencesTask::class.java) { task ->
            task.forbiddenPrefixes.set(extension.forbiddenPrefixes)
            task.exceptionPrefixes.set(extension.exceptionPrefixes)
            task.jarExceptions.set(extension.jarExceptions)
            task.checkJavaEE.set(extension.checkJavaEE)
        }

        project.tasks.register("checkDuplicateClasses", CheckDuplicateClassesTask::class.java) { task ->
            task.duplicateClassExceptions.set(extension.duplicateClassExceptions)
            task.jarExceptions.set(extension.jarExceptions)
            task.checkJavaEE.set(extension.checkJavaEE)
        }

        project.logger.info("Forbidden Packages Plugin applied to project: ${project.name}")
    }
}