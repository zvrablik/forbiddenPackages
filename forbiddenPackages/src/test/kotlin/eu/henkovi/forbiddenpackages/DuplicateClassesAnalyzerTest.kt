package eu.henkovi.forbiddenpackages

import org.junit.jupiter.api.Test
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import java.io.File

class DuplicateClassesAnalyzerTest {

    private lateinit var analyzer: DuplicateClassesAnalyzer
    private lateinit var testJars: List<File>

    @BeforeEach
    fun setUp() {
        analyzer = DuplicateClassesAnalyzer()

        // Load test JAR files from resources
        val forbiddenJar = File(this::class.java.classLoader.getResource("jars/forbidden-lib-1.0.jar")!!.toURI())
        val allowedJar = File(this::class.java.classLoader.getResource("jars/allowed-lib-1.0.jar")!!.toURI())
        val duplicateJar = File(this::class.java.classLoader.getResource("jars/duplicate-lib-1.0.jar")!!.toURI())

        testJars = listOf(forbiddenJar, allowedJar, duplicateJar)
    }

    @Test
    fun `analyzeJarFiles should detect duplicate classes`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.hasViolations).isTrue()
        assertThat(result.duplicatesAfterExceptions).containsKey("com.example.Service")
        assertThat(result.duplicatesAfterExceptions["com.example.Service"]).containsExactlyInAnyOrder(
            "allowed-lib-1.0.jar", "duplicate-lib-1.0.jar"
        )
    }

    @Test
    fun `analyzeJarFiles should build correct mappings`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        // Check class to jars mapping
        assertThat(result.classToJarsMap["com.example.Service"]).containsExactlyInAnyOrder(
            "allowed-lib-1.0.jar", "duplicate-lib-1.0.jar"
        )

        // Check jar to classes mapping
        assertThat(result.jarToClassesMap["allowed-lib-1.0.jar"]).contains("com.example.Service")
        assertThat(result.jarToClassesMap["duplicate-lib-1.0.jar"]).contains("com.example.Service")
        assertThat(result.jarToClassesMap["forbidden-lib-1.0.jar"]).contains("javax.mail.Message")
    }

    @Test
    fun `analyzeJarFiles should handle duplicate class exceptions`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            duplicateClassExceptions = listOf("com.example.Service")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.allDuplicates).containsKey("com.example.Service")
        assertThat(result.duplicatesAfterExceptions).doesNotContainKey("com.example.Service")
        assertThat(result.hasViolations).isFalse()
    }

    @Test
    fun `analyzeJarFiles should include default exceptions`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            includeDefaultExceptions = true
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.defaultExceptions).containsAll(DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS)
        assertThat(result.exceptions).containsAll(DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS)
    }

    @Test
    fun `analyzeJarFiles should exclude default exceptions when requested`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            includeDefaultExceptions = false
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.defaultExceptions).isEmpty()
        assertThat(result.exceptions).doesNotContainAnyElementsOf(DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS)
    }

    @Test
    fun `analyzeJarFiles should respect JAR exceptions`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            jarExceptions = listOf("duplicate-lib-1.0.jar")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.analyzedJarCount).isEqualTo(2)
        assertThat(result.skippedJarCount).isEqualTo(1)
        assertThat(result.jarToClassesMap).doesNotContainKey("duplicate-lib-1.0.jar")
        assertThat(result.hasViolations).isFalse() // No duplicates since duplicate-lib is excluded
    }

    @Test
    fun `analyzeJarFiles should handle JAR exceptions with name patterns`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            jarExceptions = listOf("duplicate-lib") // Without version
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.skippedJarCount).isEqualTo(1)
        assertThat(result.jarToClassesMap).doesNotContainKey("duplicate-lib-1.0.jar")
    }

    @Test
    fun `analyzeJarFiles should handle empty JAR list`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(emptyList(), config)

        assertThat(result.hasViolations).isFalse()
        assertThat(result.analyzedJarCount).isEqualTo(0)
        assertThat(result.skippedJarCount).isEqualTo(0)
        assertThat(result.classToJarsMap).isEmpty()
        assertThat(result.jarToClassesMap).isEmpty()
    }

    @Test
    fun `analyzeJarFiles should distinguish between all duplicates and filtered duplicates`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            duplicateClassExceptions = listOf("com.example.Service")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.totalDuplicatesFound).isGreaterThan(0)
        assertThat(result.totalDuplicateClasses).isEqualTo(0) // After exceptions
        assertThat(result.allDuplicates).containsKey("com.example.Service")
        assertThat(result.duplicatesAfterExceptions).doesNotContainKey("com.example.Service")
    }

    @Test
    fun `analyzeJarFiles should combine configured and default exceptions`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig(
            duplicateClassExceptions = listOf("custom.Exception"),
            includeDefaultExceptions = true
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.exceptions).contains("custom.Exception")
        assertThat(result.exceptions).containsAll(DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS)
        assertThat(result.configuredExceptions).containsExactly("custom.Exception")
        assertThat(result.defaultExceptions).containsExactlyElementsOf(DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS)
    }

    @Test
    fun `AnalysisResult should provide correct metrics`() {
        val config = DuplicateClassesAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.totalDuplicateClasses).isEqualTo(result.duplicatesAfterExceptions.size)
        assertThat(result.totalDuplicatesFound).isEqualTo(result.allDuplicates.size)
        assertThat(result.hasViolations).isEqualTo(result.duplicatesAfterExceptions.isNotEmpty())

        // Total jars with violations should count unique jars
        val expectedJarsWithViolations = result.duplicatesAfterExceptions.values.flatten().toSet().size
        assertThat(result.totalJarsWithViolations).isEqualTo(expectedJarsWithViolations)
    }

    @Test
    fun `DEFAULT_EXCEPTIONS should contain expected values`() {
        assertThat(DuplicateClassesAnalyzer.DEFAULT_EXCEPTIONS).contains(
            "module-info",
            "META-INF.versions.9.module-info"
        )
    }

    @Test
    fun `analyzeJarFiles should handle no duplicates scenario`() {
        // Test with only one JAR to ensure no false duplicates
        val singleJar = listOf(testJars[0])
        val config = DuplicateClassesAnalyzer.AnalysisConfig()

        val result = analyzer.analyzeJarFiles(singleJar, config)

        assertThat(result.hasViolations).isFalse()
        assertThat(result.allDuplicates).isEmpty()
        assertThat(result.duplicatesAfterExceptions).isEmpty()
        assertThat(result.totalDuplicateClasses).isEqualTo(0)
        assertThat(result.totalDuplicatesFound).isEqualTo(0)
    }
}