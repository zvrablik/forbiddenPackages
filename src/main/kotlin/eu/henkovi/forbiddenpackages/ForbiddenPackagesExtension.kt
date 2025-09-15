package eu.henkovi.forbiddenpackages

import org.gradle.api.provider.ListProperty

abstract class ForbiddenPackagesExtension {
    abstract val forbiddenPackages: ListProperty<String>
    
    init {
        forbiddenPackages.convention(emptyList())
    }
}