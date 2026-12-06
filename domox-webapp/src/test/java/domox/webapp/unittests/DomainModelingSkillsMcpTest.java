package domox.webapp.unittests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.core.io.ClassPathResource;

import domox.webapp.mcp.AnalysisPatternsMcp;
import domox.webapp.mcp.DddMcp;
import domox.webapp.mcp.DomainModelingSkillsMcp;
import domox.webapp.mcp.EnterpriseDomainModelingMcp;
import domox.webapp.mcp.IdentifySubdomainsMcp;

/**
 * Pins the domain-modelling skills added beside {@code analysis-patterns}: that each Markdown file
 * actually ships on the classpath, that each is declared to the MCP server under a <em>distinct</em>
 * name, and that the combined endpoint really concatenates them all.
 *
 * <h2>Why this exists</h2>
 * The skill text lives outside the repository (a Cline skill under {@code ~/.agents/skills/}), and it
 * is easy to make the bundle look right while shipping nothing: a file placed under
 * {@code .clinerules/} or {@code docs/} is <strong>never</strong> packaged, and a renamed file
 * silently makes the MCP member return an {@code IOException} at call time rather than at build time
 * — the annotation scanner only records the <em>method</em>, never opens the resource.  This is the
 * cheap, local, container-free half.  The same shape as {@code AnalysisPatternsMcpTest}, extended to
 * the set of skills so the new members cannot drift apart from one another.
 *
 * <h2>Deliberate limits</h2>
 * <ul>
 *   <li>The resource paths are spelled out here rather than read from {@code McpSkills}: a test that
 *       reads the registry it is checking proves nothing.  Moving a file means updating both.</li>
 *   <li>Spring wiring is <em>not</em> asserted (that needs the full context); it is covered for the
 *       same annotation scanner by {@code ReviewMcpToolsIntegTest}.  What is asserted here is the
 *       declaration and the payload.</li>
 * </ul>
 */
class DomainModelingSkillsMcpTest {

    /**
     * One bundled skill: the classpath path the application reads, its id (the heading
     * {@code McpSkills#readAll} writes), the MCP prompt name (the id, or {@code null} for the
     * catalogue, which is a reference and has no prompt), the resource URI, a size floor, and a
     * marker only that skill's text carries.
     */
    private record Skill(String path, String id, String promptName, String uri, int minSize,
            String marker) {
    }

    /** The new skills.  The floor catches a truncated or stub copy, which no content assertion would. */
    private static final List<Skill> SKILLS = List.of(
            new Skill("mcp/skills/ddd.md", "ddd", "ddd", "domox://skills/ddd", 4_000,
                    "Domain-Driven Design"),
            new Skill("mcp/skills/identify-subdomains.md", "identify-subdomains", "identify-subdomains",
                    "domox://skills/identify-subdomains", 2_000, "Identify Subdomains"),
            new Skill("mcp/skills/identify-subdomains-identification-catalogue.md",
                    "identify-subdomains/identification-catalogue", null,
                    "domox://skills/identify-subdomains/references/identification-catalogue", 1_000,
                    "Cohesion cues"),
            new Skill("mcp/skills/enterprise-domain-modeling.md", "enterprise-domain-modeling",
                    "enterprise-domain-modeling", "domox://skills/enterprise-domain-modeling", 4_000,
                    "Hay & Silverston"),
            new Skill("domox/patterns/pattern-catalogue.md", "pattern-catalogue", null,
                    "domox://skills/pattern-catalogue", 1_000, "Analysis-pattern catalogue"));

    /** The classes carrying the new members. */
    private static final List<Class<?>> CLASSES = List.of(
            DddMcp.class, IdentifySubdomainsMcp.class, EnterpriseDomainModelingMcp.class,
            DomainModelingSkillsMcp.class);

    private static final String CATALOGUE =
            "mcp/skills/identify-subdomains-identification-catalogue.md";

    // --- the packaging guarantee: every text is on the classpath, in the jar ---

    @Test
    void everySkill_isOnTheClasspath_withTheExpectedContent() throws IOException {
        for (final Skill skill : SKILLS) {
            assertThat(new ClassPathResource(skill.path()).exists())
                    .as("%s must live under src/main/resources so domox-webapp/pom.xml copies it into the jar",
                            skill.path())
                    .isTrue();
            assertThat(read(skill.path()))
                    .as("%s - a truncated or stub copy would satisfy exists() and fail every reader",
                            skill.path())
                    .hasSizeGreaterThan(skill.minSize())
                    .contains(skill.marker());
        }
    }

    // --- the MCP declaration: each member named and addressed, and none colliding ---

    @Test
    void everySkill_isDeclaredUnderItsOwnNameAndUri() {
        assertThat(promptNames(DddMcp.class)).containsExactly("ddd");
        assertThat(promptNames(IdentifySubdomainsMcp.class)).containsExactly("identify-subdomains");
        assertThat(promptNames(EnterpriseDomainModelingMcp.class))
                .containsExactly("enterprise-domain-modeling");
        assertThat(promptNames(DomainModelingSkillsMcp.class))
                .containsExactly("domain-modeling-skills");

        assertThat(resourceUris(DddMcp.class)).containsExactly("domox://skills/ddd");
        assertThat(resourceUris(IdentifySubdomainsMcp.class)).containsExactlyInAnyOrder(
                "domox://skills/identify-subdomains",
                "domox://skills/identify-subdomains/references/identification-catalogue");
        assertThat(resourceUris(EnterpriseDomainModelingMcp.class))
                .containsExactly("domox://skills/enterprise-domain-modeling");
        assertThat(resourceUris(DomainModelingSkillsMcp.class)).containsExactly("domox://skills");
    }

    @Test
    void theNewMembers_areDistinguishableByName() {
        final List<String> prompts = CLASSES.stream().flatMap(c -> promptNames(c).stream()).toList();
        final List<String> uris = CLASSES.stream().flatMap(c -> resourceUris(c).stream()).toList();

        assertThat(prompts).containsExactlyInAnyOrder(
                "ddd", "identify-subdomains", "enterprise-domain-modeling", "domain-modeling-skills");
        assertThat(prompts).doesNotHaveDuplicates();
        assertThat(uris).doesNotHaveDuplicates();
    }

    @Test
    void everyResource_declaresMarkdown() {
        CLASSES.stream()
                .flatMap(c -> Arrays.stream(c.getDeclaredMethods()))
                .filter(m -> m.isAnnotationPresent(McpResource.class))
                .forEach(m -> assertThat(m.getAnnotation(McpResource.class).mimeType())
                        .as(m.getName())
                        .isEqualTo("text/markdown"));
    }

    /** The pattern catalogue is a resource on the analysis-patterns class, with no prompt of its own. */
    @Test
    void thePatternCatalogue_isDeclaredAsAResourceOnly() {
        assertThat(promptNames(AnalysisPatternsMcp.class)).containsExactly("analysis-patterns");
        assertThat(resourceUris(AnalysisPatternsMcp.class)).containsExactlyInAnyOrder(
                "domox://skills/analysis-patterns", "domox://skills/pattern-catalogue");
    }

    // --- the two members of a skill serve one payload, so they cannot disagree ---

    @Test
    void promptAndResource_returnTheSameText() throws IOException {
        final var ddd = new DddMcp();
        assertThat(ddd.dddPrompt()).isEqualTo(ddd.dddResource())
                .isEqualTo(read("mcp/skills/ddd.md"));

        final var subdomains = new IdentifySubdomainsMcp();
        assertThat(subdomains.identifySubdomainsPrompt())
                .isEqualTo(subdomains.identifySubdomainsResource())
                .isEqualTo(read("mcp/skills/identify-subdomains.md"));
        assertThat(subdomains.identificationCatalogueResource()).isEqualTo(read(CATALOGUE));

        final var enterprise = new EnterpriseDomainModelingMcp();
        assertThat(enterprise.enterpriseDomainModelingPrompt())
                .isEqualTo(enterprise.enterpriseDomainModelingResource())
                .isEqualTo(read("mcp/skills/enterprise-domain-modeling.md"));

        final var all = new DomainModelingSkillsMcp();
        assertThat(all.domainModelingSkillsPrompt()).isEqualTo(all.domainModelingSkillsResource());
    }

    /** The catalogue resource reads the domain's own copy, so the served text cannot drift from it. */
    @Test
    void thePatternCatalogueResource_readsTheDomainResource() throws IOException {
        assertThat(new AnalysisPatternsMcp().patternCatalogueResource())
                .isEqualTo(read("domox/patterns/pattern-catalogue.md"));
    }

    // --- the combined endpoint is the concatenation of the individual ones ---

    @Test
    void combined_returnsEverySkillUnderItsOwnHeading() throws IOException {
        final String all = new DomainModelingSkillsMcp().domainModelingSkillsResource();

        for (final Skill skill : SKILLS) {
            assertThat(all).as(skill.path())
                    .contains("## Skill: " + skill.id())
                    .contains(read(skill.path()));
        }
        // and the pre-existing analysis-patterns skill, so "all" really means all
        assertThat(all).contains("## Skill: analysis-patterns")
                .contains(read("mcp/skills/analysis-patterns.md"));
    }

    // --- the copies outside the repository, which is what the agent itself reads ---

    /**
     * Each bundled skill is also a Cline skill outside the repository, and that copy is the one the
     * agent reads while reviewing; the bundled copy is the one MCP clients read.  They can therefore
     * drift in one direction only — the skill is edited, the bundled copy is forgotten, and the MCP
     * member answers with guidance the agent no longer follows.
     * <p>
     * Skipped when a file is absent: these are developer-machine paths, so CI and every other checkout
     * simply do not have them (the same reason the schema-drift and doc-drift steps of
     * {@code scripts/check.sh} are local-only).
     */
    @Test
    void matchesTheClineSkills_whenThoseCopiesArePresent() throws IOException {
        assertSameAsClineSkill("mcp/skills/ddd.md", ".agents/skills/ddd/SKILL.md");
        assertSameAsClineSkill("mcp/skills/identify-subdomains.md",
                ".agents/skills/identify-subdomains/SKILL.md");
        assertSameAsClineSkill(CATALOGUE,
                ".agents/skills/identify-subdomains/references/identification-catalogue.md");
        assertSameAsClineSkill("mcp/skills/enterprise-domain-modeling.md",
                ".agents/skills/enterprise-domain-modeling/SKILL.md");
    }

    private static void assertSameAsClineSkill(final String bundled, final String underHome)
            throws IOException {
        final Path cline = Path.of(System.getProperty("user.home"), underHome.split("/"));
        assumeTrue(Files.isRegularFile(cline), "no Cline skill at " + cline + " - nothing to compare");

        assertThat(read(bundled))
                .as("the bundled skill %s and the Cline skill %s must be the same text", bundled, underHome)
                .isEqualTo(Files.readString(cline, StandardCharsets.UTF_8));
    }

    // --- helpers ---

    private static List<String> promptNames(final Class<?> owner) {
        return Arrays.stream(owner.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(McpPrompt.class))
                .map(m -> m.getAnnotation(McpPrompt.class).name())
                .toList();
    }

    private static List<String> resourceUris(final Class<?> owner) {
        return Arrays.stream(owner.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(McpResource.class))
                .map(m -> m.getAnnotation(McpResource.class).uri())
                .toList();
    }

    private static String read(final String path) throws IOException {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
