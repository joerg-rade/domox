package domox.webapp.mcp;

import java.io.IOException;

import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;

/**
 * Serves the <em>identify-subdomains</em> method to LLM clients over MCP (Model Context Protocol).
 *
 * <p>It is the generic method behind pass 2 of the review pipeline ({@link SubDomainMcpTools}): how to
 * partition a business domain into cohesive sub-domains and classify each as core, supporting or
 * generic. The tool class exposes the <em>evidence</em>; this skill carries the <em>reasoning</em> —
 * the cohesion cues, the clustering pass, the boundary tests and the classification signals.</p>
 *
 * <p>The skill is served three times over: its steps as a <b>prompt</b> and a <b>resource</b> (both
 * reading {@code mcp/skills/identify-subdomains.md}, so they cannot disagree), and its disclosed
 * reference — the catalogue the steps point at — as a second <b>resource</b>
 * ({@code domox://skills/identify-subdomains/references/identification-catalogue}), so the relative
 * link inside the skill resolves on the endpoint.</p>
 */
@Component
public class IdentifySubdomainsMcp {

    @McpPrompt(
            name = "identify-subdomains",
            title = "Identify Sub-domains",
            description = """
                    How to partition a business domain into subdomains and classify each as core,
                    supporting or generic. Read this before running the sub-domain pass: it explains
                    the cohesion cues that merge two concepts, the boundary tests that keep them
                    apart, and why core-vs-supporting is a judgement about the business rather than
                    something the corpus states.""")
    public String identifySubdomainsPrompt() throws IOException {
        return McpSkills.read(McpSkills.IDENTIFY_SUBDOMAINS);
    }

    @McpResource(
            uri = "domox://skills/identify-subdomains",
            name = "identify-subdomains",
            title = "Identify Sub-domains",
            description = "The subdomain-identification method: cohesion cues, clustering, boundary tests, "
                    + "classification (Markdown).",
            mimeType = "text/markdown")
    public String identifySubdomainsResource() throws IOException {
        return McpSkills.read(McpSkills.IDENTIFY_SUBDOMAINS);
    }

    @McpResource(
            uri = "domox://skills/identify-subdomains/references/identification-catalogue",
            name = "identify-subdomains/identification-catalogue",
            title = "Sub-domain identification catalogue",
            description = "The disclosed reference of the identify-subdomains skill: the cue and test tables, "
                    + "the clustering pass, the output template and the failure modes (Markdown).",
            mimeType = "text/markdown")
    public String identificationCatalogueResource() throws IOException {
        return McpSkills.read(McpSkills.IDENTIFICATION_CATALOGUE);
    }
}
