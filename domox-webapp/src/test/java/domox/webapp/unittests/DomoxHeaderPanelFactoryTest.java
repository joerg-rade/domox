package domox.webapp.unittests;

import domox.webapp.config.DomoxHeaderPanel;
import domox.webapp.config.DomoxHeaderPanelFactory;
import org.apache.causeway.viewer.commons.model.components.UiComponentType;
import org.apache.causeway.viewer.wicket.ui.ComponentFactory.ApplicationAdvice;
import org.apache.wicket.model.Model;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guardrail for {@link DomoxHeaderPanelFactory} — which component type it takes over, and how.
 *
 * <p><b>Why this needs pinning.</b>  The factory replaces the viewer's page header with
 * {@link DomoxHeaderPanel} (header + left sidebar), and it does so by answering
 * {@code APPLIES_EXCLUSIVELY} for {@link UiComponentType#HEADER}.  Every half of that matters and
 * each fails silently on its own:</p>
 *
 * <ul>
 *   <li>the <em>component type</em> — a factory registered for the wrong type is simply never
 *       consulted, so the app keeps the viewer's header and no sidebar appears;</li>
 *   <li>the <em>exclusive</em> advice — a plugged-in factory is registered <em>before</em> the
 *       built-ins, but a plain {@code APPLIES} would let the registry keep looking and the viewer's
 *       own {@code HeaderPanelFactory} would render a <em>second</em> header;</li>
 *   <li>the <em>other</em> component types — a factory that answers for types it was not registered
 *       for would be reachable from any of them.</li>
 * </ul>
 *
 * <p>No mocks and no Wicket application: the advice is a pure function of the model's component
 * type, so it is pinned here directly.  What the panel then renders is pinned by
 * {@link DomoxHeaderPanelTest}.</p>
 */
class DomoxHeaderPanelFactoryTest {

    private final DomoxHeaderPanelFactory factory = new DomoxHeaderPanelFactory();

    @Test
    void takesOverTheHeaderComponentType() {
        assertThat(factory.getComponentType())
                .as("the page header is the component type this factory replaces")
                .isEqualTo(UiComponentType.HEADER);
    }

    @Test
    void appliesExclusivelyToTheHeader() {
        assertThat(factory.appliesTo(UiComponentType.HEADER, Model.of("anything")))
                .as("exclusively, so the registry stops looking and the viewer's own header factory "
                        + "never renders a second header")
                .isEqualTo(ApplicationAdvice.APPLIES_EXCLUSIVELY);
    }

    @Test
    void doesNotApplyToAnyOtherComponentType() {
        assertThat(factory.appliesTo(UiComponentType.FOOTER, Model.of("anything")))
                .as("a component factory answers only for the component type it was registered for")
                .isEqualTo(ApplicationAdvice.DOES_NOT_APPLY);
    }

    @Test
    void createsTheSidebarHeaderPanel() {
        assertThat(factory.getComponentTypeClass())
                .as("the header is rendered by the panel that carries the sidebar")
                .isEqualTo(DomoxHeaderPanel.class);
    }

}
