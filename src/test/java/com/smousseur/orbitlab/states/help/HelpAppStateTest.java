package com.smousseur.orbitlab.states.help;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.state.BaseAppState;
import com.jme3.collision.CollisionResults;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HelpState;
import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceStore;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.states.mission.MissionWizardAppState;
import com.smousseur.orbitlab.states.mission.WorkspaceAppState;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiLayers;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The help over the real wizard, workspace browser and menu bar, on a screen of 1280 by 720. The
 * free windows are stand-ins with the areas the real ones cover at their opening places.
 */
class HelpAppStateTest {

  private static final String GENERAL = "HELP - GENERAL";
  private static final String TIMELINE = "HELP - MISSION TIMELINE";

  /** The "?" of the band: its box is 14 px wide, 16 px from the right edge, in a 36 px band. */
  private static final Vector3f BAND_MARK = new Vector3f(1257f, 702f, 0f);

  private static final Map<String, ScreenRect> AREAS =
      Map.of(
          HudWindow.MISSION_PANEL, new ScreenRect(16f, 449f, 366f, 671f),
          HudWindow.MISSION_MANAGEMENT, new ScreenRect(280f, 87f, 1000f, 675f),
          HudWindow.TELEMETRY, new ScreenRect(1010f, 425f, 1250f, 664f),
          HudWindow.MISSION_TIMELINE, new ScreenRect(340f, 86f, 940f, 158f),
          HudWindow.TIMELINE, new ScreenRect(340f, 26f, 940f, 78f));

  private static HeadlessInterface app;

  @TempDir private Path workspaces;

  private Node gui;
  private ApplicationContext context;
  private HelpState help;
  private List<BaseAppState> states;
  private final Map<String, Boolean> open = new HashMap<>();

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void mountTheStates() {
    gui = new Node("gui");
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    help = context.helpState();
    AREAS.forEach(
        (name, area) -> {
          open.put(name, true);
          context
              .hudWindows()
              .register(
                  new HudWindow(
                      name,
                      () -> open.get(name),
                      () -> area,
                      depth -> {},
                      () -> {
                        open.put(name, false);
                        context.hudWindows().sendToBack(name);
                      }));
        });
    states =
        List.of(
            new AppMenuBarAppState(context),
            new WorkspaceAppState(context, new WorkspaceStore(workspaces)),
            new MissionWizardAppState(context),
            new HelpAppState(context));
    states.forEach(state -> state.initialize(app.getStateManager(), app));
    frame();
  }

  @AfterEach
  void unmountTheStates() {
    states.reversed().forEach(BaseAppState::cleanup);
  }

  // -----------------------------------------------------------------------------------------------
  // The marks
  // -----------------------------------------------------------------------------------------------

  @Test
  void theMarkOfTheBandOpensAndClosesTheHelp() {
    assertFalse(isShown());

    clickAt(BAND_MARK);
    assertEquals(GENERAL, title());

    clickAt(BAND_MARK);
    assertFalse(isShown());
  }

  @Test
  void theFirstClickOnTheMarkWhileAMenuIsOpenOnlyClosesTheMenu() {
    press(gui, "WINDOWS");
    assertTrue(context.hudSurfaces().isOpen(HudSurface.APP_MENU));

    clickAt(BAND_MARK);
    assertFalse(context.hudSurfaces().isOpen(HudSurface.APP_MENU));
    assertFalse(isShown());

    clickAt(BAND_MARK);
    assertTrue(isShown());
  }

  @Test
  void theMarkOfTheWizardOpensAndClosesTheHelpOnItsStep() {
    openTheWizard();

    pressTheMark();
    assertEquals(HelpTopic.WIZARD_MISSION, help.subject());
    assertTrue(isShown());

    pressTheMark();
    assertFalse(isShown());
  }

  @Test
  void theMarkOfTheWorkspaceBrowserOpensTheHelpOnIt() {
    openTheBrowser();

    pressTheMark();

    assertEquals(HelpTopic.WORKSPACES, help.subject());
    assertTrue(isShown());
  }

  /** The backdrop of the wizard covers the band: its "?" is why the wizard has one of its own. */
  @Test
  void theMarkOfTheBandIsOutOfReachUnderAModal() {
    openTheWizard();

    clickAt(BAND_MARK);

    assertFalse(isShown());
  }

  // -----------------------------------------------------------------------------------------------
  // The subject
  // -----------------------------------------------------------------------------------------------

  @ParameterizedTest
  @CsvSource({
    "MISSION, WIZARD_MISSION",
    "SITE, WIZARD_SITE",
    "PARAMETERS, WIZARD_PARAMETERS",
    "LAUNCHER, WIZARD_LAUNCHER"
  })
  void everyStepOfTheWizardGivesItsTopic(String step, HelpTopic expected) {
    openTheWizard();

    press(modal(), step);

    assertEquals(expected, help.subject());
  }

  @Test
  void aClosedModalGivesTheSubjectBackToTheFocusedWindow() {
    context.hudWindows().bringToFront(HudWindow.TELEMETRY);

    openTheBrowser();
    assertEquals(HelpTopic.WORKSPACES, help.subject());
    escape();
    assertEquals(HelpTopic.TELEMETRY, help.subject());

    openTheWizard();
    assertEquals(HelpTopic.WIZARD_MISSION, help.subject());
    escape();
    press(modal(), "Discard");
    assertEquals(HelpTopic.TELEMETRY, help.subject());
  }

  @Test
  void theHelpFollowsTheFocusedWindow() {
    clickAt(BAND_MARK);
    assertEquals(GENERAL, title());

    focus(HudWindow.MISSION_TIMELINE);
    assertEquals(TIMELINE, title());

    context.hudWindows().close(HudWindow.MISSION_TIMELINE);
    frame();
    assertEquals(GENERAL, title());
  }

  // -----------------------------------------------------------------------------------------------
  // The link at the foot
  // -----------------------------------------------------------------------------------------------

  @Test
  void theLinkGoesToTheGeneralHelpAndBack() {
    focus(HudWindow.MISSION_TIMELINE);
    clickAt(BAND_MARK);
    assertEquals(TIMELINE, title());

    press(panel(), "General help >");
    assertEquals(GENERAL, title());

    press(panel(), "< Mission timeline");
    assertEquals(TIMELINE, title());
  }

  @Test
  void aClickOnTheWindowComesBackToItsHelp() {
    focus(HudWindow.MISSION_TIMELINE);
    clickAt(BAND_MARK);
    press(panel(), "General help >");

    focus(HudWindow.MISSION_TIMELINE);

    assertEquals(TIMELINE, title());
  }

  /** Nothing to come back to: the general help stands in for a text that does not exist. */
  @Test
  void aWindowWithoutATextShowsTheGeneralHelpWithoutALink() {
    focus(HudWindow.TELEMETRY);
    clickAt(BAND_MARK);

    assertEquals(GENERAL, title());
    assertTrue(panel().descendantMatches(Button.class).isEmpty());
  }

  // -----------------------------------------------------------------------------------------------
  // Closing
  // -----------------------------------------------------------------------------------------------

  @Test
  void theCrossClosesTheHelp() {
    clickAt(BAND_MARK);
    Vector3f corner = panel().getWorldTranslation();

    clickAt(corner.add(400f - 16f - 7f, -18f, 0f));

    assertFalse(isShown());
  }

  @Test
  void escapeSendsAwayTheConfirmationThenTheHelpThenTheWizard() {
    openTheWizard();
    pressTheMark();
    clickAt(new Vector3f(1080f - 16f - 7f, 700f - 18f, 0f));
    assertTrue(context.hudSurfaces().isOpen(HudSurface.DISCARD_DIALOG));

    escape();
    assertFalse(context.hudSurfaces().isOpen(HudSurface.DISCARD_DIALOG));
    assertTrue(isShown());

    escape();
    assertFalse(isShown());
    assertTrue(context.hudSurfaces().isOpen(HudSurface.MISSION_WIZARD));
    assertFalse(context.hudSurfaces().isOpen(HudSurface.DISCARD_DIALOG));

    escape();
    assertTrue(context.hudSurfaces().isOpen(HudSurface.DISCARD_DIALOG), "the wizard asks first");
  }

  // -----------------------------------------------------------------------------------------------
  // The place
  // -----------------------------------------------------------------------------------------------

  /** The left edge and the top edge expected, and how much of the window's width is hidden. */
  @ParameterizedTest
  @CsvSource({
    HudWindow.MISSION_PANEL + ", 864, 676, 0",
    HudWindow.TELEMETRY + ", 16, 676, 0",
    HudWindow.MISSION_TIMELINE + ", 864, 676, 0",
    HudWindow.TIMELINE + ", 864, 676, 0",
    HudWindow.MISSION_MANAGEMENT + ", 864, 639, 136"
  })
  void itOpensWhereItHidesTheLeastOfEveryWindow(
      String window, float left, float top, float hiddenWidth) {
    focus(window);

    clickAt(BAND_MARK);

    assertEquals(new Vector3f(left, top, UiLayers.HELP), panel().getLocalTranslation());
    assertEquals(hiddenWidth, hiddenWidthOf(AREAS.get(window)));
  }

  @Test
  void overTheModalsItLeavesTheirTitleBarInSight() {
    openTheWizard();
    pressTheMark();
    assertEquals(new Vector3f(864f, 664f, UiLayers.HELP), panel().getLocalTranslation());
    pressTheMark();
    escape();
    press(modal(), "Discard");

    openTheBrowser();
    pressTheMark();
    assertEquals(new Vector3f(864f, 556f, UiLayers.HELP), panel().getLocalTranslation());
  }

  /** Left where it was, it would lie over the cross and the "?" of the wizard. */
  @Test
  void alreadyOpenItStepsAsideForAWizardThatOpens() {
    clickAt(BAND_MARK);
    assertEquals(676f, panel().getLocalTranslation().y);

    openTheWizard();
    frame();

    assertEquals(new Vector3f(864f, 664f, UiLayers.HELP), panel().getLocalTranslation());
  }

  @Test
  void alreadyOpenItStaysWhereItIsWhenItHidesNothing() {
    focus(HudWindow.TELEMETRY);
    clickAt(BAND_MARK);
    assertEquals(16f, panel().getLocalTranslation().x);

    focus(HudWindow.MISSION_TIMELINE);
    frame();

    assertEquals(16f, panel().getLocalTranslation().x);
  }

  /** Even over the window it explains: the user put it there. */
  @Test
  void movedByTheUserItComesBackWhereItWasLeft() {
    clickAt(BAND_MARK);
    Vector3f left = new Vector3f(800f, 600f, UiLayers.HELP);
    panel().setLocalTranslation(left);
    frame();

    focus(HudWindow.TELEMETRY);
    frame();
    assertEquals(left, panel().getLocalTranslation());

    clickAt(BAND_MARK);
    clickAt(BAND_MARK);
    assertEquals(left, panel().getLocalTranslation());
  }

  private float hiddenWidthOf(ScreenRect window) {
    Vector3f at = panel().getLocalTranslation();
    Vector3f size = panel().getPreferredSize();
    ScreenRect covered = new ScreenRect(at.x, at.y - size.y, at.x + size.x, at.y);
    return window.intersects(covered)
        ? Math.min(window.right(), covered.right()) - Math.max(window.left(), covered.left())
        : 0f;
  }

  // -----------------------------------------------------------------------------------------------
  // Gestures
  // -----------------------------------------------------------------------------------------------

  private void focus(String window) {
    context.hudWindows().bringToFront(window);
    frame();
  }

  private void openTheWizard() {
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionWizard());
    frame();
  }

  private void openTheBrowser() {
    context
        .eventBus()
        .publishUiNavigation(
            new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(WorkspaceBrowserMode.OPEN));
    frame();
  }

  private void escape() {
    context.hudSurfaces().dismissTopmost();
    frame();
  }

  /** Clicks the "?" of the modal on screen, which is drawn under the help. */
  private void pressTheMark() {
    press(modal(), "?");
  }

  /** Clicks what carries a text; the last one drawn when several do. */
  private void press(Node surface, String text) {
    Label label =
        surface.descendantMatches(Label.class).stream()
            .filter(candidate -> text.equals(candidate.getText()))
            .reduce((below, above) -> above)
            .orElseThrow(() -> new AssertionError("nothing reads " + text));
    if (label instanceof Button button) {
      button.click();
    } else {
      SimulatedPointer.click(listening(label));
    }
    frame();
  }

  /** Clicks a point of the screen: Lemur hands the click to the front-most element that listens. */
  private void clickAt(Vector3f point) {
    CollisionResults hits = new CollisionResults();
    gui.collideWith(new Ray(new Vector3f(point.x, point.y, 1000f), Vector3f.UNIT_Z.negate()), hits);
    assertTrue(hits.size() > 0, "nothing at " + point);
    SimulatedPointer.click(listening(hits.getClosestCollision().getGeometry()));
    frame();
  }

  private static Spatial listening(Spatial element) {
    Spatial target = element;
    while (target.getControl(MouseEventControl.class) == null) {
      target = target.getParent();
    }
    return target;
  }

  /** Two of them: what is clicked is sent as an event, and read by the next one. */
  private void frame() {
    for (int i = 0; i < 2; i++) {
      states.forEach(state -> state.update(0.016f));
      gui.updateLogicalState(0.016f);
      gui.updateGeometricState();
    }
  }

  private Node modal() {
    return context.guiGraph().getModalNode();
  }

  private boolean isShown() {
    return modal().getChildren().stream().anyMatch(HelpAppStateTest::isTheHelp);
  }

  private Panel panel() {
    return (Panel)
        modal().getChildren().stream()
            .filter(HelpAppStateTest::isTheHelp)
            .findFirst()
            .orElseThrow(() -> new AssertionError("the help is not on screen"));
  }

  private static boolean isTheHelp(Spatial surface) {
    return surface.getLocalTranslation().z == UiLayers.HELP;
  }

  private String title() {
    return panel().descendantMatches(Label.class).stream()
        .map(Label::getText)
        .filter(text -> text.startsWith("HELP"))
        .findFirst()
        .orElseThrow();
  }
}
