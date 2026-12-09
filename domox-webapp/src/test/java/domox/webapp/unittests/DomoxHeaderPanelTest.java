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
 * Guardrail for {@link DomoxHeaderPanel} — the header, which is the persistent left navigation
 * sidebar.
 *
 * <p><b>What this pins.</b>  That the panel has exactly <em>one</em> root — the {@code <aside>} — and
 * that the whole header (the brand, the primary application menu, the secondary menu and the user
 * menu) is stacked <em>inside</em> it, in that order.  There is no top navbar any more, so the thing
 * a reader cannot see from the markup alone is which container each menu bar was added to: the bars
 * are built in Java by the component registry, and Wicket resolves a child id against the container
 * whose markup is being rendered.</p>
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

    /** The position of the {@code nth} (1-based) occurrence of {@code needle}, or {@code -1}. */
    private static int nthIndexOf(final String html, final String needle, final int nth) {
        int at = -1;
        for (int i = 0; i < nth; i++) {
            at = html.indexOf(needle, at + 1);
            if (at < 0) {
                return -1;
            }
        }
        return at;
    }

    /** How often {@code needle} occurs. */
    private static int countOf(final String html, final String needle) {
        int count = 0;
        for (int at = html.indexOf(needle); at >= 0; at = html.indexOf(needle, at + needle.length())) {
            count++;
        }
        return count;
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
    void rendersTheWholeHeaderInOneSidebar() {
        final String html = render().getLastResponse().getDocument();

        assertThat(countOf(html, "<aside")).as("the header has exactly one root").isEqualTo(1);
        assertThat(html).as("the sidebar is rendered, under its own class")
                .contains("class=\"domox-sidebar\"");
        assertThat(html).as("and the top navbar is gone")
                .doesNotContain("domox-topbar")
                .doesNotContain("navbar navbar-expand-md");
    }

    @Test
    void stacksTheBrandAndAllThreeMenusInsideTheSidebar() {
        final String sidebar = sidebarOf(render().getLastResponse().getDocument());

        final int brand = sidebar.indexOf("domox-sidebar-brand");
        final int primary = nthIndexOf(sidebar, "domox-sidebar-nav-wrap", 1);
        final int secondary = nthIndexOf(sidebar, "domox-sidebar-nav-wrap", 2);
        final int user = nthIndexOf(sidebar, "domox-sidebar-nav-wrap", 3);

        assertThat(brand).as("the brand block is inside the sidebar").isGreaterThanOrEqualTo(0);
        assertThat(user).as("the sidebar holds three menu blocks").isGreaterThan(0);
        assertThat(brand).as("the brand comes before the menus").isLessThan(primary);

        assertThat(sidebar.substring(primary, secondary)).as("the primary menu is the first block")
                .contains("primary");
        assertThat(sidebar.substring(secondary, user)).as("the secondary menu is the second block")
                .contains("secondary");
        assertThat(sidebar.substring(user))
                .as("the user menu is the last block, pinned to the sidebar's foot")
                .contains("tertiary")
                .contains("domox-sidebar-user");

        assertThat(sidebar).as("the brand and the current user are still shown")
                .contains("DoMoX")
                .contains("sven");
    }

    @Test
    void theBrandRowCarriesTheCollapseToggle() {
        final String sidebar = sidebarOf(render().getLastResponse().getDocument());

        final int brand = sidebar.indexOf("domox-sidebar-brand");
        final int toggle = sidebar.indexOf("domox-sidebar-toggle");
        final int primary = nthIndexOf(sidebar, "domox-sidebar-nav-wrap", 1);

        assertThat(toggle).as("the collapse/expand toggle sits in the brand row")
                .isGreaterThan(brand);
        assertThat(toggle).as("and before the menu blocks — it is part of the brand row, not a menu row")
                .isLessThan(primary);

        // The mechanism, not the styling: a <label> WRAPPING the checkbox.  That nesting is what makes a
        // click on the glyph tick the box, and it is why this webapp needs no JavaScript for the feature —
        // a `for=`/`id=` pair, or a <button>, would put the state somewhere the stylesheet's
        // `:has(input:checked)` (rule 6 of domox.css) could not read it from.
        final String brandRow = sidebar.substring(brand, primary);
        final int label = brandRow.indexOf("<label");
        final int input = brandRow.indexOf("domox-sidebar-toggle-input");
        final int closeLabel = brandRow.indexOf("</label>");

        assertThat(label).as("the toggle is a <label>").isGreaterThanOrEqualTo(0);
        assertThat(input).as("wrapping a checkbox").isGreaterThan(label);
        assertThat(closeLabel).as("with the checkbox INSIDE it — that nesting is the whole mechanism")
                .isGreaterThan(input);

        assertThat(brandRow).as("and it points the way the first click will take the sidebar")
                .contains("fa-angles-left");
    }

}
