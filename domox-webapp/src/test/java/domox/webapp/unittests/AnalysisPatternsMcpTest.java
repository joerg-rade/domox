package domox.webapp.unittests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springaicommunity.mcp.annotation.McpPrompt;
import org.springaicommunity.mcp.annotation.McpResource;
import org.springframework.core.io.ClassPathResource;

import domox.webapp.mcp.AnalysisPatternsMcp;

/**
 * Pins the two halves of the analysis-patterns skill: that the Markdown actually ships on the
 * classpath, and that it is declared to the MCP server.
 *
 * <h2>Why this exists</h2>
 * The skill text lives outside the repository (a Cline skill under {@code ~/.agents/skills/}), and
 * it is easy to make the bundle look right while shipping nothing: a file placed under
 * {@code .clinerules/} or {@code docs/} is <strong>never</strong> packaged, and a renamed file
 * silently makes the MCP prompt return an {@code IOException} at call time rather than at build
 * time.  Nothing else in the build reads this resource — the annotation scanner only records the
 * <em>method</em>, so a missing resource would surface as a failed MCP call on a running instance.
 * This test is the cheap, local, container-free half.
 *
 * <h2>Deliberate limits</h2>
 * <ul>
 *   <li>The resource path is spelled out here rather than read from
 *       {@code AnalysisPatternsMcp#RESOURCE}: a test that reads the constant it is checking proves
 *       nothing.  Moving the file therefore means updating both, which is the point.</li>
 *   <li>Spring wiring is <em>not</em> asserted (that needs the full context); it is covered for the
 *       same annotation scanner by {@code ReviewMcpToolsIntegTest}.  What is asserted here is the
 *       declaration and the payload.</li>
 * </ul>
 */
class AnalysisPatternsMcpTest {

    /** The classpath location the application reads. Must stay under {@code src/main/resources}. */
    private static final String RESOURCE = "mcp/skills/analysis-patterns.md";

    /**
     * A floor on the payload size.  The bundled skill is ~10 kB; a few hundred bytes means the copy
     * was truncated or a stub was committed in its place, which no content assertion would notice.
     */
    private static final int MIN_SIZE = 4_000;

    private final AnalysisPatternsMcp mcp = new AnalysisPatternsMcp();

    // --- the packaging guarantee: the text is on the classpath, in the jar ---

    @Test
    void skill_isOnTheClasspath_atThePathTheApplicationReads() throws IOException {
        // given
        final var resource = new ClassPathResource(RESOURCE);

        // when / then
        assertThat(resource.exists())
                .as("the skill must live under src/main/resources so domox-webapp/pom.xml copies it into the jar")
                .isTrue();
        assertThat(read())
                .as("a truncated or stub copy would satisfy exists() and fail every reader")
                .hasSizeGreaterThan(MIN_SIZE);
    }

    @Test
    void skill_carriesTheExpectedContent() throws IOException {
        // when
        final String text = read();

        // then — the title and the patterns the review tools are pointed at
        assertThat(text).contains("Martin Fowler's Analysis Patterns");
        assertThat(text).contains("Accountability", "Observation", "Quantity");
    }

    // --- the MCP declaration: both members, named and addressed ---

    @Test
    void mcpPrompt_isDeclared() {
        // when
        final Optional<McpPrompt> prompt = Arrays.stream(AnalysisPatternsMcp.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(McpPrompt.class))
                .map(m -> m.getAnnotation(McpPrompt.class))
                .findFirst();

        // then
        assertThat(prompt).isPresent();
        assertThat(prompt.get().name()).isEqualTo("analysis-patterns");
    }

    @Test
    void mcpResource_isDeclared_withUriAndMimeType() {
        // when
        final Optional<McpResource> resource = Arrays.stream(AnalysisPatternsMcp.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(McpResource.class))
                .map(m -> m.getAnnotation(McpResource.class))
                .findFirst();

        // then
        assertThat(resource).isPresent();
        assertThat(resource.get().uri()).isEqualTo("domox://skills/analysis-patterns");
        assertThat(resource.get().mimeType()).isEqualTo("text/markdown");
    }

    // --- the two members serve one payload, so they cannot disagree ---

    @Test
    void promptAndResource_returnTheSameText() throws IOException {
        // when
        final String fromPrompt = mcp.analysisPatternsPrompt();
        final String fromResource = mcp.analysisPatternsResource();

        // then
        assertThat(fromPrompt).isEqualTo(fromResource);
        assertThat(fromPrompt).isEqualTo(read());
    }

    private static String read() throws IOException {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // --- the copy outside the repository, which is what the agent itself reads ---

    /**
     * The same text also lives outside the repository as a Cline skill
     * ({@code ~/.agents/skills/analysis-patterns/SKILL.md}), and that copy is the one the agent
     * reads while reviewing.  The bundled copy is the one MCP clients read.  They can therefore
     * drift in one direction only — the skill is edited, the bundled copy is forgotten, and the MCP
     * prompt answers with patterns the agent no longer follows.
     * <p>
     * Skipped when that file is absent: it is a developer-machine path, so CI and every other
     * checkout simply do not have it (the same reason the schema-drift and doc-drift steps of
     * {@code scripts/check.sh} are local-only).  Prefer making one of the two a symlink to the
     * other if this ever actually fires.
     */
    @Test
    void matchesTheClineSkill_whenThatCopyIsPresent() throws IOException {
        // given
        final Path skill = Path.of(System.getProperty("user.home"), ".agents", "skills",
                "analysis-patterns", "SKILL.md");
        assumeTrue(Files.isRegularFile(skill), "no Cline skill at " + skill + " - nothing to compare");

        // when / then
        assertThat(read())
                .as("the bundled skill and the Cline skill must be the same text")
                .isEqualTo(Files.readString(skill, StandardCharsets.UTF_8));
    }
}
