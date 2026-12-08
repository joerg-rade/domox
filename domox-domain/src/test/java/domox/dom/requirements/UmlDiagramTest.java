package domox.dom.requirements;

import domox.dom.rdf.UmlDiagramLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit guardrail for {@link UmlDiagram} — the view model behind {@code OntologyDiagrams#openUmlDiagram}.
 * It carries the reconstructed picture (or the failure reason), and re-derives both on access when a
 * bookmark reload left them unset.
 */
@ExtendWith(MockitoExtension.class)
class UmlDiagramTest {

    @Mock private OntologyDiagrams ontologyDiagrams;

    @Test
    void titleNamesTheDiagramAndFallsBackToRichest() {
        assertThat(UmlDiagram.of("Inventory").title()).isEqualTo("UML diagram: Inventory");
        assertThat(UmlDiagram.of(null).title()).isEqualTo("UML diagram: (richest)");
        assertThat(UmlDiagram.of("").title()).isEqualTo("UML diagram: (richest)");
    }

    @Test
    void aRenderedDiagramIsReturnedAndTheMessageIsHidden() {
        final UmlDiagram diagram = UmlDiagram.of("Inventory");
        diagram.render("{\"layout\":\"uml\"}");

        assertThat(diagram.getDiagram()).isEqualTo("{\"layout\":\"uml\"}");
        assertThat(diagram.getMessage()).isNull();
        assertThat(diagram.hideMessage()).isTrue();
    }

    @Test
    void aFailedDiagramRendersEmptyAndReportsTheReason() {
        final UmlDiagram diagram = UmlDiagram.of("Inventory");
        diagram.fail("source unavailable");

        assertThat(diagram.getDiagram()).isEqualTo(UmlDiagramLayout.EMPTY_GRAPH);
        assertThat(diagram.getMessage()).isEqualTo("source unavailable");
        assertThat(diagram.hideMessage()).isFalse();
        assertThat(diagram.title()).contains("source unavailable");
    }

    @Test
    void changingTheDiagramNameInvalidatesTheCachedPicture() {
        final UmlDiagram diagram = UmlDiagram.of("Inventory");
        diagram.render("{\"cached\":true}");

        diagram.setDiagramName("Billing");

        // No injected service, so the re-derivation yields nothing and the empty graph is drawn.
        assertThat(diagram.getDiagram()).isEqualTo(UmlDiagramLayout.EMPTY_GRAPH);
    }

    @Test
    void reDerivesTheDiagramOnFirstAccess() throws Exception {
        final UmlDiagram derived = UmlDiagram.of("Inventory");
        derived.render("{\"re\":\"derived\"}");
        when(ontologyDiagrams.umlDiagram("Inventory")).thenReturn(derived);

        final UmlDiagram diagram = UmlDiagram.of("Inventory");
        final Field field = UmlDiagram.class.getDeclaredField("ontologyDiagrams");
        field.setAccessible(true);
        field.set(diagram, ontologyDiagrams);

        assertThat(diagram.getDiagram()).isEqualTo("{\"re\":\"derived\"}");
        assertThat(diagram.hideMessage()).isTrue();
    }

    @Test
    void reDerivesTheFailureOnFirstAccess() throws Exception {
        final UmlDiagram derived = UmlDiagram.of("Inventory");
        derived.fail("boom");
        when(ontologyDiagrams.umlDiagram("Inventory")).thenReturn(derived);

        final UmlDiagram diagram = UmlDiagram.of("Inventory");
        final Field field = UmlDiagram.class.getDeclaredField("ontologyDiagrams");
        field.setAccessible(true);
        field.set(diagram, ontologyDiagrams);

        assertThat(diagram.getMessage()).isEqualTo("boom");
        assertThat(diagram.getDiagram()).isEqualTo(UmlDiagramLayout.EMPTY_GRAPH);
    }
}
