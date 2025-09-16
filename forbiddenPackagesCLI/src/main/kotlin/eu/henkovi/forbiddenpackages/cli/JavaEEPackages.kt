package eu.henkovi.forbiddenpackages.cli

/**
 * Utility object containing JavaEE 8 package prefixes for automatic forbidden package detection.
 */
object JavaEEPackages {

    /**
     * Complete list of JavaEE 8 package prefixes.
     * These packages are part of the JavaEE 8 specification and should typically
     * be avoided in modern applications in favor of Jakarta EE equivalents.
     */
    val JAVAEE_8_PACKAGES = listOf(
        // Core JavaEE APIs
        "javax.annotation",
        "javax.decorator",
        "javax.ejb",
        "javax.el",
        "javax.enterprise",
        "javax.faces",
        "javax.inject",
        "javax.interceptor",
        "javax.jms",
        "javax.json",
        "javax.jws",
        "javax.mail",
        "javax.persistence",
        "javax.resource",
        "javax.security.auth.message",
        "javax.security.enterprise",
        "javax.security.jacc",
        "javax.servlet",
        "javax.transaction",
        "javax.validation",
        "javax.websocket",
        "javax.ws.rs",
        "javax.xml.bind",
        "javax.xml.soap",
        "javax.xml.ws",

        // Additional JavaEE related packages
        "javax.activation",
        "javax.batch",
        "javax.jaxb",
        "javax.jaxr",
        "javax.jaxrpc",
        "javax.management.j2ee",
        "javax.xml.messaging",
        "javax.xml.registry",
        "javax.xml.rpc",

        // JCA (Java Connector Architecture)
        "javax.resource.cci",
        "javax.resource.spi",

        // JAX-WS and related
        "javax.xml.ws.handler",
        "javax.xml.ws.http",
        "javax.xml.ws.soap",
        "javax.xml.ws.spi",
        "javax.xml.ws.wsaddressing",

        // CDI (Contexts and Dependency Injection)
        "javax.enterprise.context",
        "javax.enterprise.event",
        "javax.enterprise.inject",
        "javax.enterprise.util",

        // Bean Validation
        "javax.validation.constraints",
        "javax.validation.groups",
        "javax.validation.metadata",
        "javax.validation.spi",

        // JPA (Java Persistence API)
        "javax.persistence.criteria",
        "javax.persistence.metamodel",
        "javax.persistence.spi",

        // JSF (JavaServer Faces)
        "javax.faces.application",
        "javax.faces.bean",
        "javax.faces.component",
        "javax.faces.context",
        "javax.faces.convert",
        "javax.faces.el",
        "javax.faces.event",
        "javax.faces.lifecycle",
        "javax.faces.model",
        "javax.faces.render",
        "javax.faces.validator",
        "javax.faces.view",
        "javax.faces.webapp",

        // Servlet API
        "javax.servlet.annotation",
        "javax.servlet.descriptor",
        "javax.servlet.http"
    )

    /**
     * Returns the complete list of JavaEE 8 package prefixes.
     */
    fun getJavaEEPackages(): List<String> = JAVAEE_8_PACKAGES
}