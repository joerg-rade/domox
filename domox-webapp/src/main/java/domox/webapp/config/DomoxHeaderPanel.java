package domox.webapp.config;

import org.apache.causeway.viewer.commons.applib.services.branding.BrandingUiModel;
import org.apache.causeway.viewer.commons.applib.services.header.HeaderUiModel;
import org.apache.causeway.viewer.commons.applib.services.menu.model.NavbarSection;
import org.apache.causeway.viewer.commons.applib.services.userprof.UserProfileUiModel;
import org.apache.causeway.viewer.commons.model.components.UiComponentType;
import org.apache.causeway.viewer.wicket.model.models.ServiceActionsModel;
import org.apache.causeway.viewer.wicket.model.util.PageParameterUtils;
import org.apache.causeway.viewer.wicket.ui.components.widgets.navbar.AvatarImage;
import org.apache.causeway.viewer.wicket.ui.components.widgets.navbar.BrandLogo;
import org.apache.causeway.viewer.wicket.ui.components.widgets.navbar.BrandName;
import org.apache.causeway.viewer.wicket.ui.pages.error.ErrorPage;
import org.apache.causeway.viewer.wicket.ui.panels.PanelAbstract;
import org.apache.causeway.viewer.wicket.ui.util.Wkt;
import org.apache.causeway.viewer.wicket.ui.util.WktComponents;
import org.apache.wicket.MarkupContainer;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.link.BookmarkablePageLink;
import org.apache.wicket.model.Model;
import org.apache.wicket.request.mapper.parameter.PageParameters;

/**
 * The viewer's page header: a <b>persistent vertical navigation sidebar</b> down the left, holding
 * the whole header.
 *
 * <p><b>Why this exists.</b>  The viewer's own {@code HeaderPanel} puts the whole application menu
 * along the top of the page; DoMoX wants the chrome a reviewer works from — the brand, the primary
 * (application) menu, the secondary menu and the user menu — always visible down the left-hand side.
 * A Causeway layout cannot do that: the header is not part of any layout XML, it is the component
 * rendered for {@link UiComponentType#HEADER}.  So the component type is taken over by
 * {@link DomoxHeaderPanelFactory}, and this panel is what renders.</p>
 *
 * <p><b>One root, and where it lands in the DOM.</b>  The header placeholder in the viewer's
 * {@code PageAbstract.html} is a {@code <body>} child placed <em>before</em> {@code <div
 * id="container">}, and this panel's markup has a single top-level element — an {@code <aside>} — so
 * it lands at body level as a sibling of {@code #container}.  That is what makes the layout work
 * without any wrapper of our own: the sidebar can be {@code position: fixed} and the page container
 * is offset from it by one sibling rule ({@code .domox-sidebar ~ #container} in
 * {@code static/css/domox.css}).  A wrapper added between the two would break that rule silently,
 * which is why {@code scripts/verify-sidebar-render.sh} asserts the DOM shape as well as the
 * offsets.</p>
 *
 * <p><b>Everything is in the sidebar — there is no top navbar any more.</b>  {@link
 * #addServiceActionMenuBars} renders all three menu bars (primary, secondary and tertiary) inside the
 * sidebar, under the brand.  The menu items themselves are still Causeway's own: each bar is built by
 * the {@link UiComponentType#SERVICE_ACTIONS} component factory (its {@code ServiceActionsPanel}),
 * exactly as the viewer's header builds them — so icons, interaction vetoes, section labels and
 * sub-menus all keep working, and this class never has to know how a menu action becomes a link.</p>
 *
 * <p><b>The sidebar's ids deliberately avoid Causeway's own.</b>  The viewer already owns
 * {@code #sidebar-wrapper} and {@code #wrapper} for its slide-out action-prompt panel
 * ({@code ActionPromptSidebar}); this panel's sidebar is {@code #domoxSidebar} so the two can never
 * be confused by markup, CSS or JavaScript.</p>
 */
public class DomoxHeaderPanel extends PanelAbstract<String, Model<String>> {

    private static final long serialVersionUID = 1L;

    /**
     * The sidebar's own id — and, through {@code .domox-sidebar} in {@code static/css/domox.css},
     * the hook the page container is offset by.
     */
    static final String ID_SIDEBAR = "domoxSidebar";

    private static final String ID_USER_NAME = "userName";
    private static final String ID_USER_ICON = "userIcon";
    private static final String ID_USER_AVATAR = "userAvatar";
    private static final String ID_PRIMARY_MENU_BAR = "primaryMenuBar";
    private static final String ID_SECONDARY_MENU_BAR = "secondaryMenuBar";
    private static final String ID_TERTIARY_MENU_BAR = "tertiaryMenuBar";

    /**
     * Constructor.
     *
     * @param id The component id
     */
    public DomoxHeaderPanel(final String id) {
        super(id);
    }

    @Override
    protected void onInitialize() {
        super.onInitialize();

        // deliberately the overridable getHeaderModel(), not super.getHeaderModel(): the header
        // model comes from a Causeway service, so leaving the call virtual is the seam a test uses
        // to render this panel without a metamodel (see DomoxHeaderPanelTest)
        var headerUiModel = getHeaderModel();

        // the sidebar is the panel's ONE root, so every other component is added to it rather than
        // to this panel: Wicket resolves a child id against the container whose markup is being
        // rendered, and the brand, the menu bars and the user menu all live inside the <aside>
        var sidebar = new WebMarkupContainer(ID_SIDEBAR);
        add(sidebar);

        addApplicationName(sidebar, headerUiModel.branding());
        addUserName(sidebar, headerUiModel.userProfile());
        addServiceActionMenuBars(sidebar, headerUiModel);
    }

    /**
     * Hidden when the page asks for no header, exactly as the viewer's own {@code HeaderPanel} does
     * — and because the sidebar and the page-container offset are wired to the sidebar element
     * being present, hiding this panel hides the sidebar and its offset together.
     */
    @Override
    protected void onConfigure() {
        super.onConfigure();

        PageParameters parameters = getPage().getPageParameters();
        setVisible(parameters.get(PageParameterUtils.CAUSEWAY_NO_HEADER_PARAMETER_NAME).isNull());
    }

    protected void addApplicationName(
            final MarkupContainer container, final BrandingUiModel branding) {
        var homePage = getApplication().getHomePage();
        var applicationNameLink = new BookmarkablePageLink<Void>("applicationName", homePage);
        applicationNameLink.add(
                new BrandName("brandText", branding),
                new BrandLogo("brandLogo", branding));

        container.add(applicationNameLink);
    }

    protected void addUserName(
            final MarkupContainer container, final UserProfileUiModel userProfile) {
        container.add(new WebMarkupContainer(ID_USER_ICON){
            private static final long serialVersionUID = 1L;

            @Override
            protected void onConfigure() {
                super.onConfigure();
                setVisible(! userProfile.avatarUrl().isPresent());
            }
        });
        container.add(new AvatarImage(ID_USER_AVATAR, userProfile));
        Wkt.labelAdd(container, ID_USER_NAME, userProfile.getUserProfileName());
    }

    /**
     * All three menu bars, rendered inside the sidebar under the brand.
     *
     * <p>On the error page the two application menus are not rendered — the same choice the viewer's
     * {@code HeaderPanel} makes (an error page carries no application menus).  The sidebar itself
     * stays visible: it carries the brand and the user menu, and the page container's offset is wired
     * to the sidebar element being present, so hiding it would take the whole header with it.</p>
     */
    protected void addServiceActionMenuBars(
            final MarkupContainer sidebar, final HeaderUiModel headerUiModel) {
        var navbar = headerUiModel.navbar();

        if (getPage() instanceof ErrorPage) {
            WktComponents.permanentlyHide(sidebar, ID_PRIMARY_MENU_BAR);
            WktComponents.permanentlyHide(sidebar, ID_SECONDARY_MENU_BAR);
            addMenuBar(sidebar, ID_TERTIARY_MENU_BAR, navbar.tertiary());
        } else {
            addMenuBar(sidebar, ID_PRIMARY_MENU_BAR, navbar.primary());
            addMenuBar(sidebar, ID_SECONDARY_MENU_BAR, navbar.secondary());
            addMenuBar(sidebar, ID_TERTIARY_MENU_BAR, navbar.tertiary());
        }
    }

    /**
     * Builds one menu bar through the {@link UiComponentType#SERVICE_ACTIONS} component factory —
     * the same call the viewer's own header makes, so a menu item is a Causeway action link here
     * too.
     *
     * @param container where the bar's markup lives — always the sidebar, because every menu bar's
     *                  {@code <ul>} placeholder is inside the sidebar's markup (Wicket resolves a
     *                  child id against the container whose markup is being rendered, so this is not
     *                  interchangeable)
     */
    private void addMenuBar(
            final MarkupContainer container,
            final String id,
            final NavbarSection menuUiModel) {

        var menuModel = new ServiceActionsModel(menuUiModel);
        var menuBarComponent = getComponentFactoryRegistry()
                .createComponent(id, UiComponentType.SERVICE_ACTIONS, menuModel);
        Wkt.cssAppend(menuBarComponent, menuUiModel.cssClass());
        container.add(menuBarComponent);
    }

}
