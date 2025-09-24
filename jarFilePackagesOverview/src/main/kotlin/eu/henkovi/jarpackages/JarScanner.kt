package eu.henkovi.jarpackages

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class JarClassInfo(
    val jarFileName: String,
    val className: String
)

class JarScanner(private val verbose: Boolean = false) {

    fun scanJarForClasses(jarFile: File): List<JarClassInfo> {
        val classes = mutableListOf<JarClassInfo>()

        try {
            ZipFile(jarFile).use { zip ->
                zip.entries().asSequence()
                    .filter { entry -> isClassFile(entry) }
                    .forEach { entry ->
                        val className = convertPathToClassName(entry.name)
                        classes.add(JarClassInfo(jarFile.name, className))

                        if (verbose) {
                            println("Found class: $className in ${jarFile.name}")
                        }
                    }
            }
        } catch (e: Exception) {
            if (verbose) {
                println("Error scanning ${jarFile.name}: ${e.message}")
            }
        }

        return classes
    }

    private fun isClassFile(entry: ZipEntry): Boolean {
        return entry.name.endsWith(".class") && !entry.isDirectory
    }

    private fun convertPathToClassName(path: String): String {
        return path.removeSuffix(".class").replace('/', '.')
    }
}