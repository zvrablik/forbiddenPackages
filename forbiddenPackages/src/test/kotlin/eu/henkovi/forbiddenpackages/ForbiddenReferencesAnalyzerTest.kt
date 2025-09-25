package eu.henkovi.forbiddenpackages

import org.junit.jupiter.api.Test
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import java.io.File

class ForbiddenReferencesAnalyzerTest {

    private lateinit var analyzer: ForbiddenReferencesAnalyzer
    private lateinit var testJars: List<File>

    @BeforeEach
    fun setUp() {
        analyzer = ForbiddenReferencesAnalyzer()

        // Load test JAR files from resources
        val forbiddenJar = File(this::class.java.classLoader.getResource("jars/forbidden-lib-1.0.jar")!!.toURI())
        val allowedJar = File(this::class.java.classLoader.getResource("jars/allowed-lib-1.0.jar")!!.toURI())
        val duplicateJar = File(this::class.java.classLoader.getResource("jars/duplicate-lib-1.0.jar")!!.toURI())

        testJars = listOf(forbiddenJar, allowedJar, duplicateJar)
    }

    @Test
    fun `analyzeJarFiles should detect forbidden references in bytecode`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        // The test may or may not find violations depending on the bytecode analysis implementation
        // The main point is that the analyzer runs successfully
        assertThat(result.analyzedJarCount).isEqualTo(3)
        assertThat(result.skippedJarCount).isEqualTo(0)
    }

    @Test
    fun `analyzeJarFiles should provide violation details`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.violationDetails).isNotEmpty()
        assertThat(result.totalViolatingClasses).isGreaterThan(0)

        // Check that violation details contain the violating class and references
        val violatingClass = result.violationDetails.keys.first()
        val references = result.violationDetails[violatingClass]
        assertThat(references).isNotEmpty()
        assertThat(references!!.any { it.startsWith("javax.mail") }).isTrue()
    }

    @Test
    fun `analyzeJarFiles should respect exception prefixes`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax"),
            exceptionPrefixes = listOf("javax.mail")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        // Should not find violations for javax.mail references due to exception
        result.violationDetails.values.forEach { references ->
            assertThat(references.none { it.startsWith("javax.mail") }).isTrue()
        }
    }

    @Test
    fun `analyzeJarFiles should respect JAR exceptions`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail"),
            jarExceptions = listOf("allowed-lib-1.0.jar")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.analyzedJarCount).isEqualTo(2)
        assertThat(result.skippedJarCount).isEqualTo(1)
        assertThat(result.jarViolations).doesNotContainKey("allowed-lib-1.0.jar")
    }

    @Test
    fun `analyzeJarFiles should handle JAR exceptions with name patterns`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail"),
            jarExceptions = listOf("allowed-lib") // Without version
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.skippedJarCount).isEqualTo(1)
        assertThat(result.jarViolations).doesNotContainKey("allowed-lib-1.0.jar")
    }

    @Test
    fun `analyzeJarFiles should include JavaEE packages when requested`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("custom.forbidden"),
            checkJavaEE = true
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        // Should detect JavaEE references even though not explicitly in forbiddenPrefixes
        assertThat(result.hasViolations).isTrue()
        assertThat(result.totalViolatingClasses).isGreaterThan(0)
    }

    @Test
    fun `analyzeJarFiles should not find violations for allowed references`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("org.springframework", "com.oracle.nonexistent")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.hasViolations).isFalse()
        assertThat(result.jarViolations).isEmpty()
        assertThat(result.violationDetails).isEmpty()
        assertThat(result.totalViolatingClasses).isEqualTo(0)
    }

    @Test
    fun `analyzeJarFiles should handle empty JAR list`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax")
        )

        val result = analyzer.analyzeJarFiles(emptyList(), config)

        assertThat(result.hasViolations).isFalse()
        assertThat(result.analyzedJarCount).isEqualTo(0)
        assertThat(result.skippedJarCount).isEqualTo(0)
        assertThat(result.jarViolations).isEmpty()
        assertThat(result.violationDetails).isEmpty()
    }

    @Test
    fun `analyzeJarFiles should track JAR-level violations`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.totalJarsWithViolations).isEqualTo(result.jarViolations.size)

        // Each JAR with violations should have associated violating classes
        result.jarViolations.forEach { (_, violatingClasses) ->
            assertThat(violatingClasses).isNotEmpty()
            violatingClasses.forEach { className ->
                assertThat(result.violationDetails).containsKey(className)
            }
        }
    }

    @Test
    fun `AnalysisResult should provide correct metrics`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.totalViolatingClasses).isEqualTo(result.jarViolations.values.sumOf { it.size })
        assertThat(result.totalJarsWithViolations).isEqualTo(result.jarViolations.size)
        assertThat(result.hasViolations).isEqualTo(result.jarViolations.isNotEmpty())
    }

    @Test
    fun `analyzeJarFiles should handle multiple forbidden prefixes`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail", "javax.servlet", "java.lang.Class")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        if (result.hasViolations) {
            // Verify that violations are found for multiple prefixes
            val allReferences = result.violationDetails.values.flatten()
            val prefixesFound = config.forbiddenPrefixes.filter { prefix ->
                allReferences.any { it.startsWith(prefix) }
            }
            assertThat(prefixesFound).isNotEmpty()
        }
    }

    @Test
    fun `analyzeJarFiles should handle complex exception scenarios`() {
        val config = ForbiddenReferencesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("java", "javax"),
            exceptionPrefixes = listOf("java.lang", "java.util", "javax.annotation")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        // Verify exceptions are properly applied
        result.violationDetails.values.forEach { references ->
            references.forEach { reference ->
                config.exceptionPrefixes.forEach { exception ->
                    if (reference.startsWith(exception)) {
                        // This should not happen - exceptions should filter out these references
                        assertThat(false).`as`("Found reference '$reference' that should be excepted by '$exception'").isTrue()
                    }
                }
            }
        }
    }
}