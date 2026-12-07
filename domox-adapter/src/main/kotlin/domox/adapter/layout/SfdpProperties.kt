package domox.adapter.layout

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Configuration

/**
 * Configuration properties for the Graphviz `sfdp` layout engine.
 *
 * Bound from `domox.layout.*` in `application.yml` (Spring Boot relaxed binding maps
 * `domox.layout.binary` and `domox.layout.timeout-seconds` onto [binary] and [timeoutSeconds]).
 *
 * The engine is a local binary, not a service, so there is no host/port here — the
 * counterpart of [domox.adapter.diagram.KrokiProperties], which configures the *remote* renderer this port
 * deliberately does not use: a layout is needed for every assembled diagram, and a diagram that
 * cannot be laid out is one the caller falls back to its own grid for, so an optional local
 * command is a better dependency than a network round trip.
 *
 * Example `application.yml`:
 * <pre>
 * domox:
 *   layout:
 *     binary: sfdp
 *     timeout-seconds: 20
 * </pre>
 *
 * The default binary is looked up on `PATH`; an absolute path (`/usr/bin/sfdp`) also works and is
 * what a deployment with a minimal `PATH` should set.
 */
@Configuration(proxyBeanMethods = false)
@ConfigurationProperties(prefix = "domox.layout")
class SfdpProperties {
    /** The Graphviz layout binary to run, by name on `PATH` or by absolute path. */
    var binary: String = "sfdp"

    /**
     * How long to wait for it, in seconds, before giving up on the layout and letting the caller fall
     * back to its own grid.  Generous: a large model takes seconds, and a *wrong* answer is much worse
     * than a slow one.
     */
    var timeoutSeconds: Long = 20
}
