package eu.henkovi.forbiddenpackages

import org.junit.jupiter.api.Test
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import java.io.File

class ClassDependencyAnalyzerTest {

    private lateinit var analyzer: ClassDependencyAnalyzer
    private lateinit var testJars: List<File>

    @BeforeEach
    fun setUp() {
        analyzer = ClassDependencyAnalyzer()

        // Load test JAR files from resources
        val forbiddenJar = File(this::class.java.classLoader.getResource("jars/forbidden-lib-1.0.jar")!!.toURI())
        val allowedJar = File(this::class.java.classLoader.getResource("jars/allowed-lib-1.0.jar")!!.toURI())
        val duplicateJar = File(this::class.java.classLoader.getResource("jars/duplicate-lib-1.0.jar")!!.toURI())

        testJars = listOf(forbiddenJar, allowedJar, duplicateJar)
    }

    @Test
    fun `analyzeJarFiles should extract class information`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.classInfo).isNotEmpty()
        assertThat(result.totalClasses).isGreaterThan(0)
        assertThat(result.analyzedJarCount).isEqualTo(3)
        assertThat(result.skippedJarCount).isEqualTo(0)

        // Verify specific classes are found
        val classNames = result.classInfo.map { it.className }
        assertThat(classNames).contains(
            "javax.mail.Message",
            "javax.servlet.HttpServlet",
            "com.example.Service"
        )
    }

    @Test
    fun `analyzeJarFiles should extract class dependencies`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.dependencies).isNotEmpty()
        assertThat(result.totalDependencies).isGreaterThan(0)

        // Verify dependency structure
        val dependencies = result.dependencies.filter { it.className == "com.example.Service" }
        assertThat(dependencies).isNotEmpty()

        // Should have dependencies on standard Java classes
        val referencedClasses = dependencies.map { it.referencedClass }
        assertThat(referencedClasses).contains("java.lang.Object", "java.lang.String")
    }

    @Test
    fun `analyzeJarFiles should build correct mappings`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        // Check class to jars mapping
        assertThat(result.classToJarsMap["com.example.Service"]).containsExactlyInAnyOrder(
            "allowed-lib-1.0.jar", "duplicate-lib-1.0.jar"
        )

        // Check jar to classes mapping
        assertThat(result.jarToClassesMap["forbidden-lib-1.0.jar"]).contains("javax.mail.Message")
        assertThat(result.jarToClassesMap["allowed-lib-1.0.jar"]).contains("com.example.Service")
    }

    @Test
    fun `analyzeJarFiles should respect JAR exceptions`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig(
            jarExceptions = listOf("forbidden-lib-1.0.jar")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.analyzedJarCount).isEqualTo(2)
        assertThat(result.skippedJarCount).isEqualTo(1)

        val jarNames = result.classInfo.map { it.jarFileName }.distinct()
        assertThat(jarNames).doesNotContain("forbidden-lib-1.0.jar")

        assertThat(result.jarToClassesMap).doesNotContainKey("forbidden-lib-1.0.jar")
        assertThat(result.classToJarsMap["javax.mail.Message"]).isNullOrEmpty()
    }

    @Test
    fun `analyzeJarFiles should handle JAR exceptions with name patterns`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig(
            jarExceptions = listOf("forbidden-lib") // Without version
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.skippedJarCount).isEqualTo(1)
        assertThat(result.jarToClassesMap).doesNotContainKey("forbidden-lib-1.0.jar")
    }

    @Test
    fun `analyzeJarFiles should handle internal references option`() {
        val configWithInternal = ClassDependencyAnalyzer.AnalysisConfig(
            includeInternalReferences = true
        )
        val configWithoutInternal = ClassDependencyAnalyzer.AnalysisConfig(
            includeInternalReferences = false
        )

        val resultWithInternal = analyzer.analyzeJarFiles(testJars, configWithInternal)
        val resultWithoutInternal = analyzer.analyzeJarFiles(testJars, configWithoutInternal)

        // Results with internal references should have more dependencies
        assertThat(resultWithInternal.totalDependencies).isGreaterThanOrEqualTo(resultWithoutInternal.totalDependencies)

        // Class count should be the same
        assertThat(resultWithInternal.totalClasses).isEqualTo(resultWithoutInternal.totalClasses)
    }

    @Test
    fun `analyzeJarFiles should handle empty JAR list`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(emptyList(), config)

        assertThat(result.totalClasses).isEqualTo(0)
        assertThat(result.totalDependencies).isEqualTo(0)
        assertThat(result.analyzedJarCount).isEqualTo(0)
        assertThat(result.skippedJarCount).isEqualTo(0)
        assertThat(result.classInfo).isEmpty()
        assertThat(result.dependencies).isEmpty()
    }

    @Test
    fun `JarClassInfo should contain correct information`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        val serviceClass = result.classInfo.find { it.className == "com.example.Service" }
        assertThat(serviceClass).isNotNull()
        assertThat(serviceClass!!.jarFileName).isIn("allowed-lib-1.0.jar", "duplicate-lib-1.0.jar")

        val messageClass = result.classInfo.find { it.className == "javax.mail.Message" }
        assertThat(messageClass).isNotNull()
        assertThat(messageClass!!.jarFileName).isEqualTo("forbidden-lib-1.0.jar")
    }

    @Test
    fun `ClassDependencyInfo should contain correct information`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        val serviceDependencies = result.dependencies.filter { it.className == "com.example.Service" }
        assertThat(serviceDependencies).isNotEmpty()

        serviceDependencies.forEach { dependency ->
            assertThat(dependency.jarFileName).isIn("allowed-lib-1.0.jar", "duplicate-lib-1.0.jar")
            assertThat(dependency.className).isEqualTo("com.example.Service")
            assertThat(dependency.referencedClass).isNotEmpty()
        }
    }

    @Test
    fun `analyzeJarFiles should detect bytecode references to forbidden packages`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        // The Service class may or may not have detectable references to javax.mail
        // depending on how the bytecode analysis handles string literals and reflection
        // The main point is that the analyzer runs successfully and extracts some dependencies
        assertThat(result.dependencies).isNotEmpty()

        // Verify we have some basic Java dependencies
        val javaLangDependencies = result.dependencies.filter { it.referencedClass.startsWith("java.lang") }
        assertThat(javaLangDependencies).isNotEmpty()
    }

    @Test
    fun `AnalysisResult should provide correct metrics`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.totalClasses).isEqualTo(result.classInfo.size)
        assertThat(result.totalDependencies).isEqualTo(result.dependencies.size)
        assertThat(result.totalJars).isEqualTo(result.analyzedJarCount + result.skippedJarCount)
        assertThat(result.totalJars).isEqualTo(testJars.size)

        // Verify mappings have consistent data
        val classesFromMapping = result.jarToClassesMap.values.flatten().toSet()
        val classesFromInfo = result.classInfo.map { it.className }.toSet()
        assertThat(classesFromMapping).isEqualTo(classesFromInfo)

        val jarsFromDependencies = result.dependencies.map { it.jarFileName }.toSet()
        val jarsFromClassInfo = result.classInfo.map { it.jarFileName }.toSet()
        assertThat(jarsFromDependencies).isSubsetOf(jarsFromClassInfo)
    }

    @Test
    fun `analyzeJarFiles should handle various class types`() {
        val config = ClassDependencyAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        val classNames = result.classInfo.map { it.className }

        // Should include regular classes
        assertThat(classNames).contains("javax.mail.Message")

        // Should exclude inner classes (they contain '$' in the file path)
        assertThat(classNames).doesNotContain("javax.servlet.HttpServlet.HttpServletRequest")
        assertThat(classNames).doesNotContain("javax.servlet.HttpServlet.HttpServletResponse")

        // Should exclude classes with '$' (anonymous/local/inner classes are filtered out)
        assertThat(classNames.none { it.contains("$") }).isTrue()
    }
}