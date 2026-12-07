package domox.webapp.integtests.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import domox.webapp.integtests.ApplicationIntegTestAbstract;
import domox.webapp.mcp.ModelAuthoringMcpTools;

/**
 * Verifies that the model-authoring MCP tools are declared for auto-registration, that the catalogue
 * read tool returns the shipped patterns, and that every <em>write</em> tool enforces the rule the MCP
 * API is built on: <b>whenever something is changed, the client must give the reason</b>.
 * <p>
 * The reason assertions need no fixture: the guard runs before the database is touched, so a blank
 * reason is refused whatever the ids — which is exactly the property being pinned.  That the reason
 * then reaches {@code Candidate.rationale} is covered by {@code ReviewsTest} (unit).
 */
@Transactional
class ModelAuthoringMcpToolsIntegTest extends ApplicationIntegTestAbstract {

    @Autowired
    private ModelAuthoringMcpTools modelAuthoringMcpTools;

    @Test
    void modelAuthoringMcpTools_isManagedBean() {
        assertThat(modelAuthoringMcpTools).isNotNull();
    }

    @Test
    void mcpTool_annotations_arePresent() {
        // when
        final List<String> toolNames = Arrays.stream(modelAuthoringMcpTools.getClass().getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(McpTool.class))
                .map(m -> m.getAnnotation(McpTool.class).name())
                .sorted()
                .toList();

        // then — one catalogue read tool plus three write tools
        assertThat(toolNames).containsExactly(
                "createAssociation",
                "createClassCandidate",
                "createGeneralization",
                "listPatternCatalogue");
    }

    @Test
    void listPatternCatalogue_returnsTheShippedPatterns() {
        // when
        final var patterns = modelAuthoringMcpTools.listPatternCatalogue();

        // then — all four patterns, each naming its root, archetype and reason
        assertThat(patterns).extracting("pattern")
                .containsExactly("pet-state", "product-state", "product-type", "service-type");
        assertThat(patterns).allSatisfy(pattern -> {
            assertThat(pattern.root()).isNotBlank();
            assertThat(pattern.archetype()).isNotNull();
            assertThat(pattern.reason()).isNotBlank();
        });
    }

    @Test
    void createClassCandidate_withoutAReason_isRefused() {
        // when / then
        assertThatThrownBy(() -> modelAuthoringMcpTools.createClassCandidate("PetState", "MOMENT_INTERVAL", "  "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("A reason is required");
    }

    @Test
    void createClassCandidate_withAnUnknownArchetype_isRefused() {
        // when / then — the archetype vocabulary is fixed
        assertThatThrownBy(() -> modelAuthoringMcpTools.createClassCandidate(
                "PetState", "not-a-real-type", "trying an unknown archetype"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown class type");
    }

    @Test
    void createGeneralization_withoutAReason_isRefused() {
        // when / then
        assertThatThrownBy(() -> modelAuthoringMcpTools.createGeneralization(1L, 2L, ""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("A reason is required");
    }

    @Test
    void createAssociation_withoutAReason_isRefused() {
        // when / then — a missing argument is the same as a blank one
        assertThatThrownBy(() -> modelAuthoringMcpTools.createAssociation("Pet has PetState", 1L, 2L, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("A reason is required");
    }

    @Test
    void createAssociation_withoutAName_isRefused() {
        // when / then
        assertThatThrownBy(() -> modelAuthoringMcpTools.createAssociation("  ", 1L, 2L, "linking the pattern root"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("association name is required");
    }
}
