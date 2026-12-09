package domox.webapp.config;

import org.apache.causeway.viewer.commons.model.components.UiComponentType;
import org.apache.causeway.viewer.wicket.ui.ComponentFactoryAbstract;
import org.apache.wicket.Component;
import org.apache.wicket.model.IModel;

/**
 * Renders {@link DomoxHeaderPanel} — the viewer's page header plus the persistent left-hand
 * navigation sidebar — for {@link UiComponentType#HEADER}.
 *
 * <p><b>Why a component factory at all.</b>  The page header is not part of any layout XML: the
 * viewer asks the component registry for a {@link UiComponentType#HEADER} component and renders
 * whatever comes back, which is normally the viewer's own {@code HeaderPanel}.  Replacing the
 * header therefore means registering a factory for that one component type — the same mechanism
 * the D3 extension uses to replace an object page, and {@link UmlDiagramTabsPanelComponentFactory}
 * uses to replace the diagram-set page.</p>
 *
 * <p><b>Exclusively.</b>  A plugged-in {@link org.apache.causeway.viewer.wicket.ui.ComponentFactory}
 * is registered <em>before</em> the built-ins (see
 * {@code ComponentFactoryConfigWkt#componentFactoryList}), so this factory is reached first; and
 * because it answers {@code APPLIES_EXCLUSIVELY}, the registry stops looking there.  The viewer's
 * {@code HeaderPanelFactory} is never consulted — which is the point, since two headers would
 * otherwise both be rendered.</p>
 */
// fully qualified: org.apache.wicket.Component is imported below, and this class creates one
@org.springframework.stereotype.Component
public class DomoxHeaderPanelFactory extends ComponentFactoryAbstract {

    public DomoxHeaderPanelFactory() {
        super(UiComponentType.HEADER, DomoxHeaderPanel.class);
    }

    /**
     * Exclusively, so the viewer's built-in header factory is never reached.
     *
     * <p>Stateless on purpose: the header component is wanted for <em>every</em> page, so there is
     * no model to inspect — and keeping it so means the rule can be pinned by a unit test that
     * needs no Wicket application.</p>
     */
    @Override
    protected ApplicationAdvice appliesTo(final IModel<?> model) {
        return ApplicationAdvice.APPLIES_EXCLUSIVELY;
    }

    @Override
    public Component createComponent(final String id, final IModel<?> model) {
        return new DomoxHeaderPanel(id);
    }

}
