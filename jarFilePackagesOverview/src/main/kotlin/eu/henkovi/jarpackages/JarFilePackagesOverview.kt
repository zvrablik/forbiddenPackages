package eu.henkovi.jarpackages

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.file
import eu.henkovi.forbiddenpackages.ClassDependencyAnalyzer
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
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

            val classAnalyzer = ClassDependencyAnalyzer()
            val csvWriter = CsvWriter()

            if (verbose) {
                echo("Analyzing ${jarFiles.size} JAR files...")
            }

            val config = ClassDependencyAnalyzer.AnalysisConfig(
                jarExceptions = emptyList(),
                includeInternalReferences = true
            )

            val analysisResult = classAnalyzer.analyzeJarFiles(jarFiles, config)

            val outputDir = File(".")
            val timestamp = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
            csvWriter.writeJarFileClasses(analysisResult.classInfo, File(outputDir, "jarFileClasses_$timestamp.csv"))
            csvWriter.writeClassDependencies(analysisResult.dependencies, File(outputDir, "classDependencies_$timestamp.csv"))

            echo("Analysis complete!")
            echo("Generated jarFileClasses_$timestamp.csv with ${analysisResult.classInfo.size} entries")
            echo("Generated classDependencies_$timestamp.csv with ${analysisResult.dependencies.size} entries")

        } catch (e: Exception) {
            echo("Error: ${e.message}", err = true)
            exitProcess(1)
        }
    }
}

fun main(args: Array<String>) = JarFilePackagesOverviewCommand().main(args)