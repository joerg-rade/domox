package domox.webapp.unittests;

import domox.webapp.config.DomoxHeaderPanel;
import org.apache.causeway.applib.annotation.DomainServiceLayout;
import org.apache.causeway.commons.collections.Can;
import org.apache.causeway.viewer.commons.applib.services.branding.BrandingUiModel;
import org.apache.causeway.viewer.commons.applib.services.header.HeaderUiModel;
import org.apache.causeway.viewer.commons.applib.services.menu.model.NavbarSection;
import org.apache.causeway.viewer.commons.applib.services.menu.model.NavbarUiModel;
import org.apache.causeway.viewer.commons.applib.services.userprof.UserProfileUiModel;
import org.apache.causeway.viewer.commons.model.components.UiComponentType;
import org.apache.causeway.viewer.wicket.model.models.ServiceActionsModel;
import org.apache.causeway.viewer.wicket.ui.ComponentFactoryAbstract;
import org.apache.causeway.viewer.wicket.ui.app.registry.ComponentFactoryList;
import org.apache.causeway.viewer.wicket.ui.app.registry.ComponentFactoryRegistry;
import org.apache.causeway.viewer.wicket.ui.app.registry.HasComponentFactoryRegistry;
import org.apache.wicket.Component;
import org.apache.wicket.markup.html.WebPage;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.protocol.http.WebApplication;
import org.apache.wicket.util.tester.WicketTester;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guardrail for {@link DomoxHeaderPanel} — the header plus the persistent left navigation sidebar.
 *
 * <p><b>What this pins.</b>  That the panel renders the sidebar, and — the whole point of the
 * component — that the <em>primary</em> (application) menu is what lands in it, while the secondary
 * menu bar and the tertiary (user) dropdown stay in the top navbar.  Moving the primary menu is the
 * one thing a reader cannot see from the markup alone, because the menu bars are built in Java by
 * the component registry.</p>
 *
 * <p><b>How it runs without a Causeway session.</b>  The real panel is built from two things that
 * only exist inside a running viewer: the application's {@code HeaderUiModel} (via
 * {@code HeaderUiService}) and its {@link ComponentFactoryRegistry}.  This test supplies both, in
 * the smallest form that works:</p>
 *
 * <ul>
 *   <li>a plain Wicket application implementing {@link HasComponentFactoryRegistry}, whose registry
 *       holds one stub {@link UiComponentType#SERVICE_ACTIONS} factory.  The stub renders the
 *       section's {@code cssClass()} as text, so the rendered document says <em>which</em>
 *       {@link NavbarSection} each menu bar was built from — the association under test — without
 *       needing a metamodel to turn a menu action into a link;</li>
 *   <li>a panel subclass that returns a hand-built {@link HeaderUiModel} — the seam
 *       {@code PanelBase#getHeaderModel()} exists for.</li>
 * </ul>
 *
 * <p>No Spring context, no Causeway session, no browser and no containers, so this runs in the local
 * {@code scripts/check.sh} bundle.</p>
 */
class DomoxHeaderPanelTest {

    /** The brand link's home page.  Never rendered, so it needs no markup of its own. */
    public static class HomeStubPage extends WebPage {
    }

    /**
     * Stands in for the viewer's {@code ServiceActionsPanel}: renders the {@link NavbarSection} it
     * was asked for as its own {@code cssClass()} — i.e. the word {@code primary}, {@code secondary}
     * or {@code tertiary} — so the document records which section each menu bar carries.
     */
    static class StubServiceActionsFactory extends ComponentFactoryAbstract {

        StubServiceActionsFactory() {
            super(UiComponentType.SERVICE_ACTIONS, Label.class);
        }

        @Override
        protected ApplicationAdvice appliesTo(final IModel<?> model) {
            return ApplicationAdvice.APPLIES;
        }

        @Override
        public Component createComponent(final String id, final IModel<?> model) {
            final NavbarSection section = ((ServiceActionsModel) model).getObject();
            return new Label(id, Model.of(section.cssClass()));
        }
    }

    /** A Wicket application with the one thing the panel asks it for: a component factory registry. */
    public static class HeaderTestApp extends WebApplication implements HasComponentFactoryRegistry {

        // transient: Wicket serializes the session and its pages, not the application — and a
        // ComponentFactoryRegistry is not serializable (its factories hold metamodel state)
        private transient ComponentFactoryRegistry registry;

        @Override
        protected void init() {
            super.init();

            final var factories = new ComponentFactoryList();
            factories.add(new StubServiceActionsFactory());
            registry = new ComponentFactoryRegistry(
                    factories.asFactoriesByComponentType(), factories.asFactoriesByType());
        }

        @Override
        public ComponentFactoryRegistry getComponentFactoryRegistry() {
            return registry;
        }

        @Override
        public Class<? extends WebPage> getHomePage() {
            return HomeStubPage.class;
        }
    }

    /** The panel, with the header model injected instead of resolved from a Causeway service. */
    private static DomoxHeaderPanel panel(final HeaderUiModel headerUiModel) {
        return new DomoxHeaderPanel("header") {
            private static final long serialVersionUID = 1L;

            @Override
            protected HeaderUiModel getHeaderModel() {
                return headerUiModel;
            }
        };
    }

    private static HeaderUiModel headerUiModel() {
        return new HeaderUiModel(
                BrandingUiModel.of("DoMoX", null),
                UserProfileUiModel.of("sven", null),
                new NavbarUiModel(
                        section(DomainServiceLayout.MenuBar.PRIMARY),
                        section(DomainServiceLayout.MenuBar.SECONDARY),
                        section(DomainServiceLayout.MenuBar.TERTIARY)));
    }

    private static NavbarSection section(final DomainServiceLayout.MenuBar menuBar) {
        return new NavbarSection(menuBar, Can.empty());
    }

    private static WicketTester render() {
        final var tester = new WicketTester(new HeaderTestApp());
        tester.startComponentInPage(panel(headerUiModel()));
        return tester;
    }

    /** The rendered markup of the sidebar element, i.e. what the sidebar itself contains. */
    private static String sidebarOf(final String html) {
        return elementOf(html, "<aside", "</aside>", "sidebar");
    }

    /**
     * The rendered markup of the top navbar.  Anchored on the navbar's own class, <b>not</b> on the
     * first {@code <nav>}: the header's first root is an {@code <aside>} that contains a {@code <nav>}
     * of its own, so a positional lookup would silently return the sidebar's.
     */
    private static String navbarOf(final String html) {
        return elementOf(html, "<nav class=\"domox-topbar", "</nav>", "top navbar");
    }

    private static String elementOf(
            final String html, final String openTag, final String closeTag, final String what) {
        final int start = html.indexOf(openTag);
        final int end = html.indexOf(closeTag, start);
        assertThat(start).as("the %s element is rendered", what).isGreaterThanOrEqualTo(0);
        assertThat(end).as("the %s element is closed", what).isGreaterThan(start);
        return html.substring(start, end);
    }

    @Test
    void rendersTheHeaderAndThePersistentLeftSidebar() {
        final String html = render().getLastResponse().getDocument();

        assertThat(html).as("the top navbar is still rendered")
                .contains("domox-topbar");
        assertThat(html).as("the sidebar is rendered, under its own id")
                .contains("class=\"domox-sidebar\"");
        assertThat(html).as("the brand and the current user are still shown")
                .contains("DoMoX").contains("sven");
    }

    @Test
    void putsThePrimaryApplicationMenuInTheSidebar() {
        final String sidebar = sidebarOf(render().getLastResponse().getDocument());

        assertThat(sidebar).as("the primary menu bar is rendered inside the sidebar")
                .contains("domox-sidebar-nav");
        assertThat(sidebar).as("the sidebar carries the PRIMARY section")
                .contains("primary");
        assertThat(sidebar).as("and neither of the two sections that belong to the navbar")
                .doesNotContain("secondary")
                .doesNotContain("tertiary");
    }

    @Test
    void leavesTheSecondaryAndTertiaryMenusInTheTopNavbar() {
        final String navbar = navbarOf(render().getLastResponse().getDocument());

        assertThat(navbar).as("the secondary menu bar stays in the top navbar")
                .contains("navbar-wrap secondary");
        assertThat(navbar).as("the tertiary (user) menu bar stays in the top navbar")
                .contains("dropdown-menu-right tertiary");
        assertThat(navbar).as("and the primary menu bar is not in the navbar as well")
                .doesNotContain("domox-sidebar-nav");
    }

}
