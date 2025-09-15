package eu.henkovi.forbiddenpackages

import org.gradle.api.provider.ListProperty

abstract class ForbiddenPackagesExtension {
    abstract val forbiddenPackages: ListProperty<String>
    abstract val forbiddenPrefixes: ListProperty<String>

    init {
        forbiddenPackages.convention(emptyList())
        forbiddenPrefixes.convention(emptyList())
    }
}