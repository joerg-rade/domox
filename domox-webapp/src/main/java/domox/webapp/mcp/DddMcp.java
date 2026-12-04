package domox.webapp.mcp;

import java.io.IOException;

import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;

/**
 * Serves the Eric Evans <em>Domain-Driven Design</em> guidance to LLM clients over MCP
 * (Model Context Protocol).
 *
 * <p>The modelling vocabulary behind a review: the ubiquitous language, bounded contexts, and the
 * tactical building blocks (entity, value object, aggregate, repository, service). An agent reads
 * this before deciding a batch, rather than having the reasoning duplicated inside every tool
 * description.</p>
 *
 * <p>Published twice — as a <b>prompt</b> ({@link McpPrompt} — user-invokable, and what an agent can
 * pull in as context) and as a <b>resource</b> ({@link McpResource} — addressable by URI). Both
 * return the same Markdown, read from the classpath, so the two can never disagree. The text lives
 * at {@code src/main/resources/mcp/skills/ddd.md}; the whole set of skills is listed by
 * {@link McpSkills} and served together by {@link DomainModelingSkillsMcp}.</p>
 */
@Component
public class DddMcp {

    @McpPrompt(
            name = "ddd",
            title = "Eric Evans Domain-Driven Design",
            description = """
                    Eric Evans's Domain-Driven Design: the strategic principles (focus on the core
                    domain, ubiquitous language, bounded contexts, context mapping) and the tactical
                    building blocks (entity, value object, aggregate, repository, domain service,
                    domain event). Read this when drawing a boundary between two areas, when naming a
                    domain concept, or when deciding whether a candidate is an entity or a value
                    object.""")
    public String dddPrompt() throws IOException {
        return McpSkills.read(McpSkills.DDD);
    }

    @McpResource(
            uri = "domox://skills/ddd",
            name = "ddd",
            title = "Eric Evans Domain-Driven Design",
            description = "Eric Evans's Domain-Driven Design guidance for domain modelling (Markdown).",
            mimeType = "text/markdown")
    public String dddResource() throws IOException {
        return McpSkills.read(McpSkills.DDD);
    }
}
