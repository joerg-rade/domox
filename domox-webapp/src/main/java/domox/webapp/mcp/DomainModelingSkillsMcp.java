package domox.webapp.mcp;

import java.io.IOException;

import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;

/**
 * Serves <em>every</em> bundled domain-modelling skill in one payload, over MCP
 * (Model Context Protocol).
 *
 * <p>The per-skill classes ({@link DddMcp}, {@link IdentifySubdomainsMcp},
 * {@link EnterpriseDomainModelingMcp}, {@link AnalysisPatternsMcp}) each publish one skill. This is
 * the combined endpoint: an agent that wants the whole modelling vocabulary — Fowler's analysis
 * patterns, Evans's DDD, the sub-domain method (with its catalogue) and the Hay &amp; Silverston
 * archetypes — reads one prompt or one resource instead of five.</p>
 *
 * <p>Each skill arrives under a {@code ## Skill: &lt;id&gt;} heading, in the fixed order stated by
 * {@link McpSkills#ALL}, so the payload is deterministic and a client can split it by heading. The
 * members are read from the classpath, exactly as the per-skill classes read them, so the combined
 * payload is the concatenation of the individual ones rather than a second copy.</p>
 */
@Component
public class DomainModelingSkillsMcp {

    @McpPrompt(
            name = "domain-modeling-skills",
            title = "Domain modelling skills (all)",
            description = """
                    Every domain-modelling skill bundled with DoMoX, concatenated: Fowler's analysis
                    patterns, Eric Evans's Domain-Driven Design, the sub-domain identification method
                    with its catalogue, and the Hay & Silverston enterprise archetypes. Read this when
                    the whole modelling vocabulary is wanted at once rather than one skill at a time;
                    each skill also has its own prompt and resource under its own name.""")
    public String domainModelingSkillsPrompt() throws IOException {
        return McpSkills.readAll();
    }

    @McpResource(
            uri = "domox://skills",
            name = "domain-modeling-skills",
            title = "Domain modelling skills (all)",
            description = "Every domain-modelling skill bundled with DoMoX, concatenated under one heading per "
                    + "skill (Markdown).",
            mimeType = "text/markdown")
    public String domainModelingSkillsResource() throws IOException {
        return McpSkills.readAll();
    }
}
