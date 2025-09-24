package eu.henkovi.jarpackages

import eu.henkovi.forbiddenpackages.ClassDependencyAnalyzer
import java.io.File
import java.io.FileWriter

class CsvWriter {

    fun writeJarFileClasses(jarFileClasses: List<ClassDependencyAnalyzer.JarClassInfo>, outputFile: File) {
        FileWriter(outputFile).use { writer ->
            writer.write("jar_file,class_name\n")

            jarFileClasses.forEach { jarClass ->
                writer.write("${escapeCsvField(jarClass.jarFileName)},${escapeCsvField(jarClass.className)}\n")
            }
        }
    }

    fun writeClassDependencies(classDependencies: List<ClassDependencyAnalyzer.ClassDependencyInfo>, outputFile: File) {
        FileWriter(outputFile).use { writer ->
            writer.write("jar_file,class_name,referenced_class\n")

            classDependencies.forEach { dependency ->
                writer.write("${escapeCsvField(dependency.jarFileName)},${escapeCsvField(dependency.className)},${escapeCsvField(dependency.referencedClass)}\n")
            }
        }
    }

    private fun escapeCsvField(field: String): String {
        return if (field.contains(',') || field.contains('"') || field.contains('\n')) {
            "\"${field.replace("\"", "\"\"")}\""
        } else {
            field
        }
    }
}