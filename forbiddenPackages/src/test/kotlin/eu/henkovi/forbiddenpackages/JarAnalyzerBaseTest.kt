package eu.henkovi.forbiddenpackages

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.assertj.core.api.Assertions.assertThat
import java.io.File

class JarAnalyzerBaseTest {

    private class TestableJarAnalyzerBase : JarAnalyzerBase() {
        public override fun isJarExcepted(jarName: String, jarExceptions: List<String>): Boolean {
            return super.isJarExcepted(jarName, jarExceptions)
        }

        public override fun isForbiddenButNotException(
            item: String,
            forbiddenPrefixes: List<String>,
            exceptionPrefixes: List<String>
        ): Boolean {
            return super.isForbiddenButNotException(item, forbiddenPrefixes, exceptionPrefixes)
        }

        public override fun isClassFile(fileName: String): Boolean {
            return super.isClassFile(fileName)
        }

        public override fun convertPathToClassName(path: String): String {
            return super.convertPathToClassName(path)
        }

        public override fun extractClassNamesFromJar(jarFile: File): Set<String> {
            return super.extractClassNamesFromJar(jarFile)
        }

        public override fun combineForbiddenPrefixes(
            forbiddenPrefixes: List<String>,
            includeJavaEE: Boolean
        ): List<String> {
            return super.combineForbiddenPrefixes(forbiddenPrefixes, includeJavaEE)
        }

        public override fun <T> withJarFile(jarFile: File, operation: (java.util.jar.JarFile) -> T): T {
            return super.withJarFile(jarFile, operation)
        }
    }

    private val analyzer = TestableJarAnalyzerBase()

    @Test
    fun `isJarExcepted should handle exact matches`() {
        val jarExceptions = listOf("forbidden-lib-1.0.jar", "test.jar")

        assertThat(analyzer.isJarExcepted("forbidden-lib-1.0.jar", jarExceptions)).isTrue()
        assertThat(analyzer.isJarExcepted("test.jar", jarExceptions)).isTrue()
        assertThat(analyzer.isJarExcepted("allowed-lib-1.0.jar", jarExceptions)).isFalse()
    }

    @Test
    fun `isJarExcepted should handle name-without-version matches`() {
        val jarExceptions = listOf("forbidden-lib", "test")

        assertThat(analyzer.isJarExcepted("forbidden-lib-1.0.jar", jarExceptions)).isTrue()
        assertThat(analyzer.isJarExcepted("forbidden-lib-2.1.jar", jarExceptions)).isTrue()
        assertThat(analyzer.isJarExcepted("test-1.jar", jarExceptions)).isTrue()
        assertThat(analyzer.isJarExcepted("allowed-lib-1.0.jar", jarExceptions)).isFalse()
    }

    @Test
    fun `isJarExcepted should handle mixed exception formats`() {
        val jarExceptions = listOf("exact-match-1.0.jar", "prefix-match")

        assertThat(analyzer.isJarExcepted("exact-match-1.0.jar", jarExceptions)).isTrue()
        assertThat(analyzer.isJarExcepted("prefix-match-2.0.jar", jarExceptions)).isTrue()
        assertThat(analyzer.isJarExcepted("other-lib.jar", jarExceptions)).isFalse()
    }

    @Test
    fun `isForbiddenButNotException should identify forbidden items`() {
        val forbiddenPrefixes = listOf("javax.mail", "javax.servlet")
        val exceptionPrefixes = listOf("javax.annotation")

        assertThat(analyzer.isForbiddenButNotException("javax.mail.Message", forbiddenPrefixes, exceptionPrefixes)).isTrue()
        assertThat(analyzer.isForbiddenButNotException("javax.servlet.HttpServlet", forbiddenPrefixes, exceptionPrefixes)).isTrue()
    }

    @Test
    fun `isForbiddenButNotException should handle exceptions`() {
        val forbiddenPrefixes = listOf("javax")
        val exceptionPrefixes = listOf("javax.annotation")

        assertThat(analyzer.isForbiddenButNotException("javax.annotation.Nonnull", forbiddenPrefixes, exceptionPrefixes)).isFalse()
        assertThat(analyzer.isForbiddenButNotException("javax.annotation.concurrent.ThreadSafe", forbiddenPrefixes, exceptionPrefixes)).isFalse()
        assertThat(analyzer.isForbiddenButNotException("javax.mail.Message", forbiddenPrefixes, exceptionPrefixes)).isTrue()
    }

    @Test
    fun `isForbiddenButNotException should handle non-forbidden items`() {
        val forbiddenPrefixes = listOf("javax.mail", "javax.servlet")
        val exceptionPrefixes = listOf<String>()

        assertThat(analyzer.isForbiddenButNotException("com.example.Service", forbiddenPrefixes, exceptionPrefixes)).isFalse()
        assertThat(analyzer.isForbiddenButNotException("java.util.List", forbiddenPrefixes, exceptionPrefixes)).isFalse()
    }

    @Test
    fun `isClassFile should identify class files correctly`() {
        assertThat(analyzer.isClassFile("com/example/Service.class")).isTrue()
        assertThat(analyzer.isClassFile("javax/mail/Message.class")).isTrue()

        // Should exclude inner classes
        assertThat(analyzer.isClassFile("com/example/Service\$InnerClass.class")).isFalse()

        // Should exclude non-class files
        assertThat(analyzer.isClassFile("META-INF/MANIFEST.MF")).isFalse()
        assertThat(analyzer.isClassFile("com/example/Service.java")).isFalse()
    }

    @Test
    fun `convertPathToClassName should convert paths correctly`() {
        assertThat(analyzer.convertPathToClassName("com/example/Service.class")).isEqualTo("com.example.Service")
        assertThat(analyzer.convertPathToClassName("javax/mail/Message.class")).isEqualTo("javax.mail.Message")
        assertThat(analyzer.convertPathToClassName("SimpleClass.class")).isEqualTo("SimpleClass")
    }

    @Test
    fun `extractClassNamesFromJar should extract classes from test JAR`() {
        val testJarPath = this::class.java.classLoader.getResource("jars/forbidden-lib-1.0.jar")
        assertThat(testJarPath).isNotNull()

        val jarFile = File(testJarPath!!.toURI())
        val classNames = analyzer.extractClassNamesFromJar(jarFile)

        assertThat(classNames).contains(
            "javax.mail.Message",
            "javax.servlet.HttpServlet"
        )
        // Inner classes should be excluded
        assertThat(classNames).doesNotContain(
            "javax.servlet.HttpServlet.HttpServletRequest",
            "javax.servlet.HttpServlet.HttpServletResponse"
        )
    }

    @Test
    fun `combineForbiddenPrefixes should combine with JavaEE when requested`() {
        val customPrefixes = listOf("com.forbidden")

        val withJavaEE = analyzer.combineForbiddenPrefixes(customPrefixes, true)
        val withoutJavaEE = analyzer.combineForbiddenPrefixes(customPrefixes, false)

        assertThat(withJavaEE).contains("com.forbidden")
        assertThat(withJavaEE.size).isGreaterThan(withoutJavaEE.size)
        assertThat(withJavaEE).contains("javax.mail")
        assertThat(withoutJavaEE).containsExactly("com.forbidden")
    }

    @Test
    fun `withJarFile should handle file operations correctly`() {
        val testJarPath = this::class.java.classLoader.getResource("jars/allowed-lib-1.0.jar")
        assertThat(testJarPath).isNotNull()

        val jarFile = File(testJarPath!!.toURI())
        val result = analyzer.withJarFile(jarFile) { jar ->
            jar.entries().asSequence().count()
        }

        assertThat(result).isGreaterThan(0)
    }

    @Test
    fun `withJarFile should handle non-existent files`() {
        val nonExistentFile = File("non-existent.jar")

        assertThrows<RuntimeException> {
            analyzer.withJarFile(nonExistentFile) { jar ->
                jar.entries().asSequence().count()
            }
        }
    }
}