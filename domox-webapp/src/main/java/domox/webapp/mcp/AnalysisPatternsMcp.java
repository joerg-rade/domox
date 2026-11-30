package domox.webapp.mcp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Serves the Martin Fowler <em>Analysis Patterns</em> guidance to LLM clients over MCP
 * (Model Context Protocol).
 * <p>
 * A review run ({@link ReviewMcpTools}) decides whether a candidate class is a valid
 * class-diagram element, and the decision quality depends on the modelling vocabulary
 * behind it: Party and Accountability instead of role subclasses, Observation and
 * Quantity instead of hard-coded attribute columns, knowledge level instead of
 * {@code if/else} policy. That text is the reusable skill shipped with this module, so an
 * agent can read it before deciding a batch rather than having it duplicated inside every
 * tool description.
 * <p>
 * It is published twice, because MCP clients differ in what they will fetch: as a
 * <b>prompt</b> ({@link McpPrompt} - user-invokable, and what an agent can pull in as
 * context) and as a <b>resource</b> ({@link McpResource} - addressable by URI). Both
 * return the same Markdown, read from the classpath, so the two can never disagree.
 * <p>
 * The text lives at {@code src/main/resources/mcp/skills/analysis-patterns.md}, i.e. on the
 * classpath, so it is packaged into the application jar by the standard resource copying in
 * {@code domox-webapp/pom.xml} - a copy under {@code .clinerules/} or {@code docs/} would
 * never ship. Like every other MCP member, the annotated methods are auto-scanned by
 * {@code McpServerAnnotationScannerAutoConfiguration} and exposed on the {@code /mcp}
 * endpoint with zero registration code.
 */
@Component
public class AnalysisPatternsMcp {

    /**
     * Classpath location of the skill. Must stay under
     * {@code domox-webapp/src/main/resources} - the module's resource block copies everything
     * there into {@code target/classes} and the jar.
     */
    static final String RESOURCE = "mcp/skills/analysis-patterns.md";

    @McpPrompt(
            name = "analysis-patterns",
            title = "Fowler Analysis Patterns",
            description = """
                    The reusable conceptual object models to consult while reviewing a candidate
                    class: Party / Party Role, Accountability, Observation, Quantity & Unit,
                    knowledge vs operational level, and temporal history. Read this before deciding
                    a batch - it explains why, for example, many 'XxxCustomer' role classes are one
                    Party plus roles rather than many subclasses, and why a measurement belongs in
                    an Observation rather than a column on the entity.""")
    public String analysisPatternsPrompt() throws IOException {
        return skillText();
    }

    @McpResource(
            uri = "domox://skills/analysis-patterns",
            name = "analysis-patterns",
            title = "Fowler Analysis Patterns",
            description = "Fowler's analysis patterns for domain-model review (Markdown).",
            mimeType = "text/markdown")
    public String analysisPatternsResource() throws IOException {
        return skillText();
    }

    /**
     * Reads the skill text from the classpath, so the bundled copy is the only source of truth.
     */
    private String skillText() throws IOException {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
