package eu.henkovi.forbiddenpackages

import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property

abstract class ForbiddenPackagesExtension {
    abstract val forbiddenPackages: ListProperty<String>
    abstract val forbiddenPrefixes: ListProperty<String>
    abstract val exceptionPrefixes: ListProperty<String>
    abstract val duplicateClassExceptions: ListProperty<String>
    abstract val jarExceptions: ListProperty<String>
    abstract val checkJavaEE: Property<Boolean>

    init {
        forbiddenPackages.convention(emptyList())
        forbiddenPrefixes.convention(emptyList())
        exceptionPrefixes.convention(emptyList())
        duplicateClassExceptions.convention(emptyList())
        jarExceptions.convention(emptyList())
        checkJavaEE.convention(false)
    }
}