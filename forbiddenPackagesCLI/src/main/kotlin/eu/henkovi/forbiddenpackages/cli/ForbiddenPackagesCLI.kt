package eu.henkovi.forbiddenpackages.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.*
import com.github.ajalt.clikt.parameters.types.file
import java.io.File

class ForbiddenPackagesCLI : CliktCommand(
    name = "forbidden-packages-cli",
    help = "CLI tool to check for forbidden packages, duplicate classes, and forbidden references in JAR files"
) {
    override fun run() = Unit
}

class CheckForbiddenPackages : CliktCommand(
    name = "check-forbidden-packages",
    help = "Check JAR files for forbidden packages and classes"
) {
    private val directory by option("-d", "--directory", help = "Directory containing JAR files")
        .file(mustExist = true, canBeFile = false, mustBeReadable = true)
        .required()

    private val forbiddenPrefixes by option("-f", "--forbidden-prefix", help = "Forbidden package prefix")
        .multiple()

    private val exceptionPrefixes by option("-e", "--exception-prefix", help = "Exception package prefix")
        .multiple()

    private val jarExceptions by option("-j", "--jar-exception", help = "JAR file to exclude from checks")
        .multiple()

    private val checkJavaEE by option("--check-javaee", help = "Automatically add all JavaEE 8 packages to forbidden prefixes")
        .flag()

    private val verbose by option("-v", "--verbose", help = "Enable verbose output")
        .flag()

    override fun run() {
        val checker = ForbiddenPackagesChecker()
        checker.checkDirectory(
            directory = directory,
            forbiddenPrefixes = forbiddenPrefixes,
            exceptionPrefixes = exceptionPrefixes,
            jarExceptions = jarExceptions,
            checkJavaEE = checkJavaEE,
            verbose = verbose
        )
    }
}

class CheckDuplicateClasses : CliktCommand(
    name = "check-duplicate-classes",
    help = "Check JAR files for duplicate classes"
) {
    private val directory by option("-d", "--directory", help = "Directory containing JAR files")
        .file(mustExist = true, canBeFile = false, mustBeReadable = true)
        .required()

    private val classExceptions by option("-e", "--class-exception", help = "Class name to exclude from duplicate checks")
        .multiple()

    private val jarExceptions by option("-j", "--jar-exception", help = "JAR file to exclude from checks")
        .multiple()

    private val checkJavaEE by option("--check-javaee", help = "For consistency with other commands (no effect on duplicate class checking)")
        .flag()

    private val verbose by option("-v", "--verbose", help = "Enable verbose output")
        .flag()

    override fun run() {
        val checker = DuplicateClassesChecker()
        checker.checkDirectory(
            directory = directory,
            classExceptions = classExceptions,
            jarExceptions = jarExceptions,
            checkJavaEE = checkJavaEE,
            verbose = verbose
        )
    }
}

class CheckForbiddenReferences : CliktCommand(
    name = "check-forbidden-references",
    help = "Check JAR files for forbidden package references in bytecode"
) {
    private val directory by option("-d", "--directory", help = "Directory containing JAR files")
        .file(mustExist = true, canBeFile = false, mustBeReadable = true)
        .required()

    private val forbiddenPrefixes by option("-f", "--forbidden-prefix", help = "Forbidden package prefix")
        .multiple()

    private val exceptionPrefixes by option("-e", "--exception-prefix", help = "Exception package prefix")
        .multiple()

    private val jarExceptions by option("-j", "--jar-exception", help = "JAR file to exclude from checks")
        .multiple()

    private val checkJavaEE by option("--check-javaee", help = "Automatically add all JavaEE 8 packages to forbidden prefixes")
        .flag()

    private val verbose by option("-v", "--verbose", help = "Enable verbose output")
        .flag()

    override fun run() {
        val checker = ForbiddenReferencesChecker()
        checker.checkDirectory(
            directory = directory,
            forbiddenPrefixes = forbiddenPrefixes,
            exceptionPrefixes = exceptionPrefixes,
            jarExceptions = jarExceptions,
            checkJavaEE = checkJavaEE,
            verbose = verbose
        )
    }
}

fun main(args: Array<String>) {
    ForbiddenPackagesCLI()
        .subcommands(CheckForbiddenPackages(), CheckDuplicateClasses(), CheckForbiddenReferences())
        .main(args)
}