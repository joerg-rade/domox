package domox.webapp.mcp;

import java.io.IOException;

import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;

/**
 * Serves the Hay &amp; Silverston <em>enterprise domain modelling</em> guidance to LLM clients over
 * MCP (Model Context Protocol).
 *
 * <p>The universal conceptual archetypes behind an enterprise model — Party and role, knowledge vs
 * operation, validity intervals and status transitions — stated as a business ontology rather than a
 * database schema. An agent reads this when the candidate vocabulary is thin and the missing concept
 * has a standard shape (a role, a rule, a temporal fact).</p>
 *
 * <p>Published twice — as a <b>prompt</b> ({@link McpPrompt}) and as a <b>resource</b>
 * ({@link McpResource}) — both reading {@code mcp/skills/enterprise-domain-modeling.md} from the
 * classpath, so the two can never disagree.</p>
 */
@Component
public class EnterpriseDomainModelingMcp {

    @McpPrompt(
            name = "enterprise-domain-modeling",
            title = "Enterprise Domain Modeling (Hay & Silverston)",
            description = """
                    Conceptual enterprise-domain archetypes from David C. Hay and Len Silverston,
                    as a universal business ontology rather than a physical schema: model domain
                    truths not storage mechanics, separate who-you-are from what-you-do (identity
                    vs role), separate definitions from occurrences (knowledge vs operation), and
                    treat time as a first-class concept. Read this when a candidate looks like a role
                    baked into an entity, or when the model needs a catalogue/rule the corpus never
                    names outright.""")
    public String enterpriseDomainModelingPrompt() throws IOException {
        return McpSkills.read(McpSkills.ENTERPRISE_DOMAIN_MODELING);
    }

    @McpResource(
            uri = "domox://skills/enterprise-domain-modeling",
            name = "enterprise-domain-modeling",
            title = "Enterprise Domain Modeling (Hay & Silverston)",
            description = "Hay & Silverston's conceptual enterprise-domain archetypes for domain modelling "
                    + "(Markdown).",
            mimeType = "text/markdown")
    public String enterpriseDomainModelingResource() throws IOException {
        return McpSkills.read(McpSkills.ENTERPRISE_DOMAIN_MODELING);
    }
}
