package domox.webapp.mcp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.core.io.ClassPathResource;

import domox.dom.crc.service.PatternCatalogue;

/**
 * The domain-modelling skills bundled with the application, served to LLM clients over MCP
 * (Model Context Protocol).
 *
 * <p><b>One registry, one path per skill.</b>  Almost every skill is a Markdown file on the classpath
 * ({@code src/main/resources/mcp/skills/}), so it ships inside the application jar by the standard
 * resource copying in {@code domox-webapp/pom.xml} — a copy under {@code .clinerules/} or
 * {@code docs/} would never ship.  The one exception is the pattern catalogue, which lives in
 * {@code domox-domain} because the pipeline reads it; a dependency's classpath resource is on this
 * module's classpath too, so the same reader serves it.  This class names each one once, so the path
 * a skill class reads and the path the combined endpoint reads cannot disagree.</p>
 *
 * <p><b>Why a helper rather than a private method per class.</b>  The per-skill classes
 * ({@link DddMcp}, {@link IdentifySubdomainsMcp}, {@link EnterpriseDomainModelingMcp}) each serve
 * <em>their own</em> skill; the combined endpoint ({@link DomainModelingSkillsMcp}) needs
 * <em>all</em> of them, including the pre-existing analysis-patterns skill.  Sharing the registry
 * keeps that list in one place.</p>
 *
 * <p><b>Nothing here is annotated.</b>  MCP registration happens on the annotated methods of the
 * per-skill classes, not on this registry — the annotation scanner records methods, not data.</p>
 */
final class McpSkills {

    /**
     * One bundled skill: a stable {@code id} (also the MCP prompt and resource name, so a client can
     * tell the skills apart by name), a human {@code title}, and the classpath {@code path} of its
     * Markdown.
     */
    record Skill(String id, String title, String path) {
    }

    /**
     * The analysis-patterns skill, whose path is owned by {@link AnalysisPatternsMcp#RESOURCE} — read
     * from there rather than repeated, so the two cannot drift.
     */
    static final Skill ANALYSIS_PATTERNS = new Skill(
            "analysis-patterns", "Fowler Analysis Patterns", AnalysisPatternsMcp.RESOURCE);

    /**
     * The pattern catalogue — the machine-readable half of the analysis-pattern vocabulary.  Its path
     * is owned by {@link PatternCatalogue#RESOURCE} (a domain resource, because the pipeline reads it),
     * which is on this module's classpath too.
     */
    static final Skill PATTERN_CATALOGUE = new Skill(
            "pattern-catalogue", "Analysis-pattern catalogue", PatternCatalogue.RESOURCE);

    static final Skill DDD = new Skill(
            "ddd", "Eric Evans Domain-Driven Design", "mcp/skills/ddd.md");

    static final Skill IDENTIFY_SUBDOMAINS = new Skill(
            "identify-subdomains", "Identify Sub-domains", "mcp/skills/identify-subdomains.md");

    /** The reference the identify-subdomains skill points at; served on its own so the link resolves. */
    static final Skill IDENTIFICATION_CATALOGUE = new Skill(
            "identify-subdomains/identification-catalogue", "Sub-domain identification catalogue",
            "mcp/skills/identify-subdomains-identification-catalogue.md");

    static final Skill ENTERPRISE_DOMAIN_MODELING = new Skill(
            "enterprise-domain-modeling", "Enterprise Domain Modeling (Hay & Silverston)",
            "mcp/skills/enterprise-domain-modeling.md");

    /**
     * Every skill served, in reading order; {@link #readAll()} concatenates them in exactly this
     * order, so the combined payload is deterministic.
     */
    static final List<Skill> ALL = List.of(
            ANALYSIS_PATTERNS, PATTERN_CATALOGUE, DDD, IDENTIFY_SUBDOMAINS, IDENTIFICATION_CATALOGUE,
            ENTERPRISE_DOMAIN_MODELING);

    private McpSkills() {
    }

    /**
     * Reads one skill from the classpath, so the bundled copy is the only source of truth.
     */
    static String read(final Skill skill) throws IOException {
        try (InputStream in = new ClassPathResource(skill.path()).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Every skill in one payload, each under a {@code ## Skill: <id>} heading — so a client that
     * wants the whole modelling vocabulary reads one resource rather than five.
     */
    static String readAll() throws IOException {
        final StringBuilder all = new StringBuilder();
        for (final Skill skill : ALL) {
            all.append("## Skill: ").append(skill.id()).append("\n\n");
            all.append(read(skill));
            all.append("\n\n");
        }
        return all.toString();
    }
}
