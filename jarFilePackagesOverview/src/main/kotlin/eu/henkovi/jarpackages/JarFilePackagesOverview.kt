package eu.henkovi.jarpackages

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.file
import java.io.File
import kotlin.system.exitProcess

class JarFilePackagesOverviewCommand : CliktCommand(
    name = "jar-packages-overview",
    help = "Scans JAR files and produces CSV reports with class information and dependencies"
) {
    private val target by argument(help = "JAR file or directory containing JAR files").file(mustExist = true)
    private val verbose by option("-v", "--verbose", help = "Enable verbose output").flag(default = false)

    override fun run() {
        try {
            val jarFiles = if (target.isFile) {
                listOf(target)
            } else {
                target.listFiles { _, name -> name.endsWith(".jar") }?.toList() ?: emptyList()
            }

            if (jarFiles.isEmpty()) {
                echo("No JAR files found in ${target.absolutePath}")
                exitProcess(1)
            }

            if (verbose) {
                echo("Found ${jarFiles.size} JAR file(s) to analyze")
            }

            val jarScanner = JarScanner(verbose)
            val classAnalyzer = ClassDependencyAnalyzer(verbose)
            val csvWriter = CsvWriter()

            val jarFileClasses = mutableListOf<JarClassInfo>()
            val classDependencies = mutableListOf<ClassDependencyInfo>()

            jarFiles.forEach { jarFile ->
                if (verbose) {
                    echo("Analyzing ${jarFile.name}...")
                }

                val classes = jarScanner.scanJarForClasses(jarFile)
                jarFileClasses.addAll(classes)

                val dependencies = classAnalyzer.analyzeClassDependencies(jarFile)
                classDependencies.addAll(dependencies)
            }

            val outputDir = File(".")
            csvWriter.writeJarFileClasses(jarFileClasses, File(outputDir, "jarFileClasses.csv"))
            csvWriter.writeClassDependencies(classDependencies, File(outputDir, "classDependencies.csv"))

            echo("Analysis complete!")
            echo("Generated jarFileClasses.csv with ${jarFileClasses.size} entries")
            echo("Generated classDependencies.csv with ${classDependencies.size} entries")

        } catch (e: Exception) {
            echo("Error: ${e.message}", err = true)
            exitProcess(1)
        }
    }
}

fun main(args: Array<String>) = JarFilePackagesOverviewCommand().main(args)