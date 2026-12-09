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
 * The viewer's page header, plus a <b>persistent vertical navigation sidebar</b> down the left.
 *
 * <p><b>Why this exists.</b>  The viewer's own {@code HeaderPanel} puts the whole application menu
 * along the top of the page; DoMoX wants the primary (application) menu — the one a reviewer works
 * from — always visible down the left-hand side.  A Causeway layout cannot do that: the header is
 * not part of any layout XML, it is the component rendered for {@link UiComponentType#HEADER}.  So
 * the component type is taken over by {@link DomoxHeaderPanelFactory}, and this panel is what
 * renders.</p>
 *
 * <p><b>Where the sidebar lives in the DOM.</b>  The header placeholder in the viewer's
 * {@code PageAbstract.html} is a {@code <body>} child placed <em>before</em> {@code <div
 * id="container">}, and this panel's markup has two top-level elements — an {@code <aside>}
 * <em>first</em>, then a {@code <nav>} — so both land at body level as siblings of {@code #container}.
 * That is what makes the layout work without any wrapper of our own: the sidebar can be
 * {@code position: fixed}, the page container and the navbar are offset from it by two sibling rules
 * ({@code .domox-sidebar ~ #container} / {@code .domox-sidebar ~ .domox-topbar} in
 * {@code static/css/domox.css}), and the {@code <nav>} stays a body child — which {@code sticky-top}
 * needs, since a sticky element cannot travel outside its containing block.</p>
 *
 * <p><b>The order of the two roots is load-bearing.</b>  A {@code ~} combinator only matches
 * <em>following</em> siblings, so the {@code <aside>} is emitted first in order that both offsets
 * reach what they offset.  It costs nothing visually (a fixed {@code <aside>} is out of flow) and it
 * keeps the two offsets one mechanism, so they disappear together — the error page renders the navbar
 * but hides the sidebar, and gets an un-offset, full-width bar rather than one indented by 15rem with
 * nothing to its left.  Pinned by {@code scripts/verify-sidebar-render.sh}.</p>
 *
 * <p><b>The primary menu moves, it is not copied.</b>  {@link #addServiceActionMenuBars} renders the
 * navbar's <em>secondary</em> menu bar and the <em>tertiary</em> (user) dropdown in the top bar, and
 * the <em>primary</em> menu bar in the sidebar.  The menu items themselves are still Causeway's own:
 * each bar is built by the {@link UiComponentType#SERVICE_ACTIONS} component factory (its
 * {@code ServiceActionsPanel}), exactly as the viewer's header builds them — so icons, interaction
 * vetoes, section labels and sub-menus all keep working, and this class never has to know how a menu
 * action becomes a link.</p>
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

        addApplicationName(headerUiModel.branding());
        addUserName(headerUiModel.userProfile());
        addServiceActionMenuBars(headerUiModel);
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

    protected void addApplicationName(final BrandingUiModel branding) {
        var homePage = getApplication().getHomePage();
        var applicationNameLink = new BookmarkablePageLink<Void>("applicationName", homePage);
        applicationNameLink.add(
                new BrandName("brandText", branding),
                new BrandLogo("brandLogo", branding));

        add(applicationNameLink);
    }

    protected void addUserName(final UserProfileUiModel userProfile) {
        add(new WebMarkupContainer(ID_USER_ICON){
            private static final long serialVersionUID = 1L;

            @Override
            protected void onConfigure() {
                super.onConfigure();
                setVisible(! userProfile.avatarUrl().isPresent());
            }
        });
        add(new AvatarImage(ID_USER_AVATAR, userProfile));
        Wkt.labelAdd(this, ID_USER_NAME, userProfile.getUserProfileName());
    }

    /**
     * The three menu bars, each rendered where the layout wants it: the primary one in the sidebar,
     * the secondary and tertiary in the top navbar.
     *
     * <p>On the error page the primary menu is not rendered at all and the sidebar is hidden — the
     * same choice the viewer's {@code HeaderPanel} makes (an error page carries no application
     * menus).  That is also why the sidebar is a container this method holds rather than a branch in
     * the markup: hiding it also skips the rendering of its body, so the sidebar's
     * {@code primaryMenuBar} placeholder never needs a component on that path.</p>
     */
    protected void addServiceActionMenuBars(final HeaderUiModel headerUiModel) {
        var navbar = headerUiModel.navbar();

        var sidebar = new WebMarkupContainer(ID_SIDEBAR);
        add(sidebar);

        if (getPage() instanceof ErrorPage) {
            sidebar.setVisible(false);
            WktComponents.permanentlyHide(this, ID_SECONDARY_MENU_BAR);
            addMenuBar(this, ID_TERTIARY_MENU_BAR, navbar.tertiary());
        } else {
            addMenuBar(sidebar, ID_PRIMARY_MENU_BAR, navbar.primary());
            addMenuBar(this, ID_SECONDARY_MENU_BAR, navbar.secondary());
            addMenuBar(this, ID_TERTIARY_MENU_BAR, navbar.tertiary());
        }
    }

    /**
     * Builds one menu bar through the {@link UiComponentType#SERVICE_ACTIONS} component factory —
     * the same call the viewer's own header makes, so a menu item is a Causeway action link here
     * too.
     *
     * @param container where the bar's markup lives — {@code this} for a navbar bar, the sidebar
     *                  container for the primary one (Wicket resolves a child id against the
     *                  container whose markup is being rendered, so this is not interchangeable)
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
