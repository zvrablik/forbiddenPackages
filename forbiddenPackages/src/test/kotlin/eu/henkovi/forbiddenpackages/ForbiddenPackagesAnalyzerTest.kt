package eu.henkovi.forbiddenpackages

import org.junit.jupiter.api.Test
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import java.io.File

class ForbiddenPackagesAnalyzerTest {

    private lateinit var analyzer: ForbiddenPackagesAnalyzer
    private lateinit var testJars: List<File>

    @BeforeEach
    fun setUp() {
        analyzer = ForbiddenPackagesAnalyzer()

        // Load test JAR files from resources
        val forbiddenJar = File(this::class.java.classLoader.getResource("jars/forbidden-lib-1.0.jar")!!.toURI())
        val allowedJar = File(this::class.java.classLoader.getResource("jars/allowed-lib-1.0.jar")!!.toURI())
        val duplicateJar = File(this::class.java.classLoader.getResource("jars/duplicate-lib-1.0.jar")!!.toURI())

        testJars = listOf(forbiddenJar, allowedJar, duplicateJar)
    }

    @Test
    fun `analyzeJarFiles should detect forbidden packages`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail", "javax.servlet")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.hasViolations).isTrue()
        assertThat(result.forbiddenPackages).contains("javax.mail", "javax.servlet")
        assertThat(result.forbiddenClasses).contains("javax.mail.Message", "javax.servlet.HttpServlet")
        assertThat(result.analyzedJarCount).isEqualTo(3)
        assertThat(result.skippedJarCount).isEqualTo(0)
    }

    @Test
    fun `analyzeJarFiles should detect forbidden classes`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail.Message")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.hasViolations).isTrue()
        assertThat(result.forbiddenClasses).contains("javax.mail.Message")
        assertThat(result.dependenciesWithForbidden).containsKey("forbidden-lib-1.0.jar")
    }

    @Test
    fun `analyzeJarFiles should respect exception prefixes`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax"),
            exceptionPrefixes = listOf("javax.mail")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.forbiddenClasses).doesNotContain("javax.mail.Message")
        assertThat(result.forbiddenClasses).contains("javax.servlet.HttpServlet")
    }

    @Test
    fun `analyzeJarFiles should respect JAR exceptions`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax"),
            jarExceptions = listOf("forbidden-lib-1.0.jar")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.analyzedJarCount).isEqualTo(2)
        assertThat(result.skippedJarCount).isEqualTo(1)
        assertThat(result.dependenciesWithForbidden).doesNotContainKey("forbidden-lib-1.0.jar")
    }

    @Test
    fun `analyzeJarFiles should handle JAR exceptions with name patterns`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax"),
            jarExceptions = listOf("forbidden-lib") // Without version
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.skippedJarCount).isEqualTo(1)
        assertThat(result.dependenciesWithForbidden).doesNotContainKey("forbidden-lib-1.0.jar")
    }

    @Test
    fun `analyzeJarFiles should include JavaEE packages when requested`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("custom.forbidden"),
            checkJavaEE = true
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.hasViolations).isTrue()
        assertThat(result.forbiddenPackages).contains("javax.mail", "javax.servlet")
    }

    @Test
    fun `analyzeJarFiles should not find violations for allowed packages`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("org.springframework", "com.oracle")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.hasViolations).isFalse()
        assertThat(result.forbiddenClasses).isEmpty()
        assertThat(result.forbiddenPackages).isEmpty()
        assertThat(result.dependenciesWithForbidden).isEmpty()
    }

    @Test
    fun `analyzeJarFiles should handle empty JAR list`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax")
        )

        val result = analyzer.analyzeJarFiles(emptyList(), config)

        assertThat(result.hasViolations).isFalse()
        assertThat(result.analyzedJarCount).isEqualTo(0)
        assertThat(result.skippedJarCount).isEqualTo(0)
    }

    @Test
    fun `analyzeJarFiles should track dependencies with forbidden content`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax.mail")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.dependenciesWithForbidden).containsKey("forbidden-lib-1.0.jar")
        assertThat(result.dependenciesWithForbidden["forbidden-lib-1.0.jar"]).contains("javax.mail.Message")
        assertThat(result.dependenciesWithForbidden).doesNotContainKey("allowed-lib-1.0.jar")
    }

    @Test
    fun `AnalysisResult should provide correct metrics`() {
        val config = ForbiddenPackagesAnalyzer.AnalysisConfig(
            forbiddenPrefixes = listOf("javax")
        )

        val result = analyzer.analyzeJarFiles(testJars, config)

        assertThat(result.totalViolations).isEqualTo(result.forbiddenClasses.size + result.forbiddenPackages.size)
        assertThat(result.hasViolations).isEqualTo(result.totalViolations > 0)
    }
}