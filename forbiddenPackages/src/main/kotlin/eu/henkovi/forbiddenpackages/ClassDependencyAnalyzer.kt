package eu.henkovi.forbiddenpackages

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File
import java.util.jar.JarFile

/**
 * Core business logic for analyzing JAR files to extract detailed class dependency information.
 * This class contains the shared logic used by both the Gradle plugin and CLI application.
 */
class ClassDependencyAnalyzer : JarAnalyzerBase() {

    /**
     * Data class representing the configuration for class dependency analysis.
     */
    data class AnalysisConfig(
        val jarExceptions: List<String> = emptyList(),
        val includeInternalReferences: Boolean = false
    )

    /**
     * Data class representing class information extracted from JAR files.
     */
    data class JarClassInfo(
        val jarFileName: String,
        val className: String
    )

    /**
     * Data class representing class dependency information.
     */
    data class ClassDependencyInfo(
        val jarFileName: String,
        val className: String,
        val referencedClass: String
    )

    /**
     * Data class representing the results of class dependency analysis.
     */
    data class AnalysisResult(
        val classInfo: List<JarClassInfo>,
        val dependencies: List<ClassDependencyInfo>,
        val classToJarsMap: Map<String, Set<String>>, // class -> set of jars containing it
        val jarToClassesMap: Map<String, Set<String>>, // jar -> set of classes in it
        val analyzedJarCount: Int,
        val skippedJarCount: Int
    ) {
        val totalClasses: Int get() = classInfo.size
        val totalDependencies: Int get() = dependencies.size
        val totalJars: Int get() = analyzedJarCount + skippedJarCount
    }

    /**
     * Analyzes a list of JAR files for class information and dependencies.
     */
    fun analyzeJarFiles(jarFiles: List<File>, config: AnalysisConfig): AnalysisResult {
        val classInfo = mutableListOf<JarClassInfo>()
        val dependencies = mutableListOf<ClassDependencyInfo>()
        val classToJarsMap = mutableMapOf<String, MutableSet<String>>()
        val jarToClassesMap = mutableMapOf<String, MutableSet<String>>()
        var analyzedJarCount = 0
        var skippedJarCount = 0

        jarFiles.forEach { jarFile ->
            if (isJarExcepted(jarFile.name, config.jarExceptions)) {
                skippedJarCount++
                return@forEach
            }

            try {
                val jarClasses = extractClassesFromJar(jarFile)
                classInfo.addAll(jarClasses)

                val jarDependencies = analyzeClassDependencies(jarFile, config.includeInternalReferences)
                dependencies.addAll(jarDependencies)

                // Build mapping structures
                val classNames = jarClasses.map { it.className }.toSet()
                jarToClassesMap[jarFile.name] = classNames.toMutableSet()

                classNames.forEach { className ->
                    classToJarsMap.computeIfAbsent(className) { mutableSetOf() }.add(jarFile.name)
                }

                analyzedJarCount++
            } catch (e: Exception) {
                // Error handling is delegated to the caller for appropriate logging
                throw RuntimeException("Error analyzing JAR ${jarFile.name}: ${e.message}", e)
            }
        }

        return AnalysisResult(
            classInfo = classInfo,
            dependencies = dependencies,
            classToJarsMap = classToJarsMap,
            jarToClassesMap = jarToClassesMap,
            analyzedJarCount = analyzedJarCount,
            skippedJarCount = skippedJarCount
        )
    }

    /**
     * Extracts all class information from a JAR file.
     */
    private fun extractClassesFromJar(jarFile: File): List<JarClassInfo> {
        return withJarFile(jarFile) { jar ->
            jar.entries().asSequence()
                .filter { entry -> isClassFile(entry.name) }
                .map { entry ->
                    val className = convertPathToClassName(entry.name)
                    JarClassInfo(jarFile.name, className)
                }
                .toList()
        }
    }

    /**
     * Analyzes class dependencies in a JAR file using ASM bytecode analysis.
     */
    private fun analyzeClassDependencies(jarFile: File, includeInternalReferences: Boolean): List<ClassDependencyInfo> {
        return withJarFile(jarFile) { jar ->
            jar.entries().asSequence()
                .filter { entry -> isClassFile(entry.name) }
                .mapNotNull { entry ->
                    try {
                        val classBytes = jar.getInputStream(entry).readBytes()
                        val className = convertPathToClassName(entry.name)
                        val referencedClasses = extractClassReferences(classBytes)

                        referencedClasses.mapNotNull { referencedClass ->
                            // Filter internal references if not requested
                            if (includeInternalReferences || !isInternalReference(className, referencedClass)) {
                                ClassDependencyInfo(
                                    jarFileName = jarFile.name,
                                    className = className,
                                    referencedClass = referencedClass
                                )
                            } else null
                        }
                    } catch (e: Exception) {
                        // Continue with other classes if one fails
                        emptyList()
                    }
                }
                .flatten()
                .toList()
        }
    }

    /**
     * Extracts class references from bytecode using ASM.
     */
    private fun extractClassReferences(classBytes: ByteArray): Set<String> {
        val references = mutableSetOf<String>()
        val classReader = ClassReader(classBytes)

        val classVisitor = object : ClassVisitor(Opcodes.ASM9) {
            override fun visit(
                version: Int,
                access: Int,
                name: String,
                signature: String?,
                superName: String?,
                interfaces: Array<out String>?
            ) {
                superName?.let { references.add(convertInternalNameToClassName(it)) }
                interfaces?.forEach { references.add(convertInternalNameToClassName(it)) }
            }

            override fun visitMethod(
                access: Int,
                name: String,
                descriptor: String,
                signature: String?,
                exceptions: Array<out String>?
            ): MethodVisitor {
                exceptions?.forEach { references.add(convertInternalNameToClassName(it)) }

                return object : MethodVisitor(Opcodes.ASM9) {
                    override fun visitTypeInsn(opcode: Int, type: String) {
                        references.add(convertInternalNameToClassName(type))
                    }

                    override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) {
                        references.add(convertInternalNameToClassName(owner))
                        extractTypesFromDescriptor(descriptor).forEach { references.add(it) }
                    }

                    override fun visitMethodInsn(
                        opcode: Int,
                        owner: String,
                        name: String,
                        descriptor: String,
                        isInterface: Boolean
                    ) {
                        references.add(convertInternalNameToClassName(owner))
                        extractTypesFromDescriptor(descriptor).forEach { references.add(it) }
                    }

                    override fun visitLdcInsn(value: Any?) {
                        if (value is org.objectweb.asm.Type) {
                            when (value.sort) {
                                org.objectweb.asm.Type.OBJECT -> references.add(convertInternalNameToClassName(value.internalName))
                                org.objectweb.asm.Type.ARRAY -> extractTypesFromDescriptor(value.descriptor).forEach { references.add(it) }
                            }
                        }
                    }
                }
            }
        }

        classReader.accept(classVisitor, 0)
        return references.filter { isValidClassName(it) }.toSet()
    }


    /**
     * Converts an ASM internal name to a class name.
     */
    private fun convertInternalNameToClassName(internalName: String): String {
        return internalName.replace('/', '.')
    }

    /**
     * Extracts class names from type descriptors.
     */
    private fun extractTypesFromDescriptor(descriptor: String): List<String> {
        val types = mutableListOf<String>()
        var i = 0

        while (i < descriptor.length) {
            when (descriptor[i]) {
                'L' -> {
                    val endIndex = descriptor.indexOf(';', i)
                    if (endIndex != -1) {
                        val className = descriptor.substring(i + 1, endIndex)
                        types.add(convertInternalNameToClassName(className))
                        i = endIndex + 1
                    } else {
                        i++
                    }
                }
                '[' -> i++
                else -> i++
            }
        }

        return types
    }

    /**
     * Validates if a string is a valid class name.
     */
    private fun isValidClassName(className: String): Boolean {
        return className.isNotEmpty() &&
                !className.contains('[') &&
                !className.contains('/') &&
                className.matches(Regex("[a-zA-Z_][a-zA-Z0-9_]*(?:\\.[a-zA-Z_][a-zA-Z0-9_]*)*"))
    }

    /**
     * Checks if a reference is internal (within the same package hierarchy).
     */
    private fun isInternalReference(sourceClass: String, referencedClass: String): Boolean {
        val sourcePackage = sourceClass.substringBeforeLast('.', "")
        val referencedPackage = referencedClass.substringBeforeLast('.', "")
        return sourcePackage.isNotEmpty() && referencedPackage.isNotEmpty() &&
               (sourcePackage == referencedPackage || referencedPackage.startsWith("$sourcePackage."))
    }

}