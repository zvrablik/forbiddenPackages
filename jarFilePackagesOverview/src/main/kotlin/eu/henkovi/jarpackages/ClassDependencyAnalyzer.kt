package eu.henkovi.jarpackages

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File
import java.util.zip.ZipFile

data class ClassDependencyInfo(
    val jarFileName: String,
    val className: String,
    val referencedClass: String
)

class ClassDependencyAnalyzer(private val verbose: Boolean = false) {

    fun analyzeClassDependencies(jarFile: File): List<ClassDependencyInfo> {
        val dependencies = mutableListOf<ClassDependencyInfo>()

        try {
            ZipFile(jarFile).use { zip ->
                zip.entries().asSequence()
                    .filter { entry -> entry.name.endsWith(".class") && !entry.isDirectory }
                    .forEach { entry ->
                        try {
                            val classBytes = zip.getInputStream(entry).readBytes()
                            val className = convertPathToClassName(entry.name)
                            val referencedClasses = extractClassReferences(classBytes)

                            referencedClasses.forEach { referencedClass ->
                                dependencies.add(ClassDependencyInfo(
                                    jarFileName = jarFile.name,
                                    className = className,
                                    referencedClass = referencedClass
                                ))

                                if (verbose) {
                                    println("$className references $referencedClass in ${jarFile.name}")
                                }
                            }
                        } catch (e: Exception) {
                            if (verbose) {
                                println("Error analyzing class ${entry.name} in ${jarFile.name}: ${e.message}")
                            }
                        }
                    }
            }
        } catch (e: Exception) {
            if (verbose) {
                println("Error analyzing dependencies in ${jarFile.name}: ${e.message}")
            }
        }

        return dependencies
    }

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

    private fun convertInternalNameToClassName(internalName: String): String {
        return internalName.replace('/', '.')
    }

    private fun convertPathToClassName(path: String): String {
        return path.removeSuffix(".class").replace('/', '.')
    }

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

    private fun isValidClassName(className: String): Boolean {
        return className.isNotEmpty() &&
                !className.contains('[') &&
                !className.contains('/') &&
                className.matches(Regex("[a-zA-Z_][a-zA-Z0-9_]*(?:\\.[a-zA-Z_][a-zA-Z0-9_]*)*"))
    }
}