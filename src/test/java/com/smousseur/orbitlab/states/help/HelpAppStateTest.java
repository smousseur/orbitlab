package com.smousseur.orbitlab.states.help;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.state.BaseAppState;
import com.jme3.collision.CollisionResults;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HelpState;
import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceStore;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.states.mission.MissionWizardAppState;
import com.smousseur.orbitlab.states.mission.WorkspaceAppState;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.HudInputRelay;
import com.smousseur.orbitlab.ui.HudWindowRoot;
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

  /** On a plain spot of the wizard, which goes from 200 to 1080 px. */
  private static final Vector3f ON_THE_WIZARD = new Vector3f(215f, 300f, 0f);

  private static final Vector3f ON_THE_HELP_BESIDE_THE_WIZARD = new Vector3f(1100f, 600f, 0f);

  private static final Map<String, ScreenRect> AREAS =
      Map.of(
          HudWindow.MISSION_PANEL, new ScreenRect(16f, 449f, 366f, 671f),
          HudWindow.MISSION_MANAGEMENT, new ScreenRect(280f, 87f, 1000f, 675f),
          HudWindow.TELEMETRY, new ScreenRect(1010f, 425f, 1250f, 664f),
          HudWindow.MISSION_TIMELINE, new ScreenRect(340f, 86f, 940f, 158f),
          HudWindow.TIMELINE, new ScreenRect(340f, 26f, 940f, 78f));

  private static HeadlessInterface app;

  @TempDir private Path home;

  private Node gui;
  private ApplicationContext context;
  private HelpState help;
  private List<BaseAppState> states;
  private HudInputRelay relay;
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
                      () -> {},
                      depth -> {},
                      () -> {
                        open.put(name, false);
                        context.hudWindows().sendToBack(name);
                      }));
        });
    states =
        List.of(
            new AppMenuBarAppState(context),
            new WorkspaceAppState(
                context,
                new WorkspaceStore(home.resolve("workspaces")),
                new SettingsStore(home.resolve("settings.json"))),
            new MissionWizardAppState(context),
            new HelpAppState(context));
    states.forEach(state -> state.initialize(app.getStateManager(), app));
    relay = new HudInputRelay();
    relay.connect(
        gui, modal(), context.hudWindows(), context.windowPlaces(), new Camera(1280, 720));
    frame();
  }

  @AfterEach
  void unmountTheStates() {
    states.reversed().forEach(BaseAppState::cleanup);
  }

  // -----------------------------------------------------------------------------------------------
  // The menu of the band and the marks of the modals
  // -----------------------------------------------------------------------------------------------

  @Test
  void theEntryOfTheMenuOpensAndClosesTheHelp() {
    assertFalse(isShown());

    chooseHelp();
    assertEquals(GENERAL, title());

    chooseHelp();
    assertFalse(isShown());
  }

  @Test
  void theEntryIsTickedWhileTheHelpIsOpen() {
    clickOnBar("?");
    assertFalse(isTicked("Help"));
    clickOnBar("Help");

    clickOnBar("?");
    assertTrue(isTicked("Help"));
    clickOnBar("Help");

    clickOnBar("?");
    assertFalse(isTicked("Help"));
  }

  @Test
  void theQuestionMarkTakesOverFromAnotherOpenMenu() {
    clickOnBar("WINDOWS");

    clickOnBar("?");
    assertTrue(context.hudSurfaces().isOpen(HudSurface.APP_MENU));

    clickOnBar("Help");
    assertFalse(context.hudSurfaces().isOpen(HudSurface.APP_MENU));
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

  /** The backdrop of the wizard covers the band, which is why the wizard has a "?" of its own. */
  @Test
  void theMenuOfTheBandIsOutOfReachUnderAModal() {
    openTheWizard();

    clickOnBar("?");

    assertFalse(context.hudSurfaces().isOpen(HudSurface.APP_MENU));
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
    chooseHelp();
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
    chooseHelp();
    assertEquals(TIMELINE, title());

    press(panel(), "General help >");
    assertEquals(GENERAL, title());

    press(panel(), "< Mission timeline");
    assertEquals(TIMELINE, title());
  }

  @Test
  void aClickOnTheWindowComesBackToItsHelp() {
    focus(HudWindow.MISSION_TIMELINE);
    chooseHelp();
    press(panel(), "General help >");

    focus(HudWindow.MISSION_TIMELINE);

    assertEquals(TIMELINE, title());
  }

  /** Nothing to come back to. */
  @Test
  void theGeneralHelpHasNoLinkWhenNoWindowIsFocused() {
    chooseHelp();

    assertEquals(GENERAL, title());
    assertTrue(panel().descendantMatches(Button.class).isEmpty());
  }

  // -----------------------------------------------------------------------------------------------
  // Closing
  // -----------------------------------------------------------------------------------------------

  @Test
  void theCrossClosesTheHelp() {
    chooseHelp();
    Vector3f corner = panel().getWorldTranslation();

    clickAt(corner.add(400f - 16f - 7f, -18f, 0f));

    assertFalse(isShown());
  }

  @Test
  void escapeSendsAwayTheWizardFirstWhenItIsInFrontOfTheHelp() {
    openTheWizard();
    pressTheMark();
    clickAt(ON_THE_WIZARD);

    escape();

    assertTrue(context.hudSurfaces().isOpen(HudSurface.DISCARD_DIALOG), "the wizard asks first");
    assertTrue(isShown());
  }

  /** The click on the cross of the wizard turned to it: the help is asked for again. */
  @Test
  void escapeSendsAwayTheConfirmationThenTheHelpThenTheWizard() {
    openTheWizard();
    pressTheMark();
    clickAt(new Vector3f(1080f - 16f - 7f, 700f - 18f, 0f));
    assertTrue(context.hudSurfaces().isOpen(HudSurface.DISCARD_DIALOG));

    escape();
    assertFalse(context.hudSurfaces().isOpen(HudSurface.DISCARD_DIALOG));
    assertTrue(isShown());
    clickAt(ON_THE_HELP_BESIDE_THE_WIZARD);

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

    chooseHelp();

    assertStandsAt(left, top);
    assertEquals(hiddenWidth, hiddenWidthOf(AREAS.get(window)));
  }

  @Test
  void overTheModalsItLeavesTheirTitleBarInSight() {
    openTheWizard();
    pressTheMark();
    assertStandsAt(864f, 664f);
    pressTheMark();
    escape();
    press(modal(), "Discard");

    openTheBrowser();
    pressTheMark();
    assertStandsAt(864f, 556f);
  }

  /** Left where it was, it would lie over the cross and the "?" of the wizard. */
  @Test
  void alreadyOpenItStepsAsideForAWizardThatOpens() {
    chooseHelp();
    assertEquals(676f, panel().getLocalTranslation().y);

    openTheWizard();
    frame();

    assertStandsAt(864f, 664f);
  }

  @Test
  void alreadyOpenItStaysWhereItIsWhenItHidesNothing() {
    focus(HudWindow.TELEMETRY);
    chooseHelp();
    assertEquals(16f, panel().getLocalTranslation().x);

    focus(HudWindow.MISSION_TIMELINE);
    frame();

    assertEquals(16f, panel().getLocalTranslation().x);
  }

  /** Even over the window it explains: the user put it there. */
  @Test
  void movedByTheUserItComesBackWhereItWasLeft() {
    chooseHelp();
    panel().setLocalTranslation(800f, 600f, depthOfTheHelp());
    frame();

    focus(HudWindow.TELEMETRY);
    frame();
    assertStandsAt(800f, 600f);

    chooseHelp();
    assertTrue(isShown(), "the telemetry was hiding it");
    chooseHelp();
    assertFalse(isShown());
    chooseHelp();
    assertStandsAt(800f, 600f);
  }

  /** Forgotten with the places of the others: it steps aside again, until it is moved again. */
  @Test
  void theResetOfThePositionsLetsItFindItsPlaceAgain() {
    chooseHelp();
    panel().setLocalTranslation(300f, 500f, depthOfTheHelp());
    frame();

    chooseReset();
    assertStandsAt(864f, 676f);

    openTheWizard();
    frame();
    assertStandsAt(864f, 664f);
  }

  @Test
  void theResetOfThePositionsHoldsForTheHelpClosedToo() {
    chooseHelp();
    panel().setLocalTranslation(300f, 500f, depthOfTheHelp());
    frame();
    chooseHelp();

    chooseReset();
    assertFalse(isShown());

    chooseHelp();
    assertStandsAt(864f, 676f);
  }

  private void assertStandsAt(float left, float top) {
    Vector3f at = panel().getLocalTranslation();
    assertEquals(new Vector3f(left, top, at.z), at);
  }

  // -----------------------------------------------------------------------------------------------
  // In front or behind
  // -----------------------------------------------------------------------------------------------

  /** The help keeps 184 px in sight beside the wizard, enough to click it back. */
  @Test
  void theUserGoesFromTheWizardToItsHelpAndBack() {
    openTheWizard();
    pressTheMark();
    assertTrue(depthOfTheHelp() > UiLayers.MODAL);

    clickAt(ON_THE_WIZARD);
    assertTrue(isShown());
    assertTrue(depthOfTheHelp() < UiLayers.MODAL);
    assertTrue(depthOfTheHelp() > UiLayers.MODAL_BACKDROP, "neither darkened nor out of reach");

    clickAt(ON_THE_HELP_BESIDE_THE_WIZARD);
    assertTrue(depthOfTheHelp() > UiLayers.MODAL);
    assertEquals(HelpTopic.WIZARD_MISSION, help.subject());
  }

  /**
   * The lists of the wizard open far in front of it, and stay open when the user goes elsewhere.
   */
  @Test
  void anOpenListOfTheWizardGoesBehindTheHelpWithIt() {
    openTheWizard();
    press(modal(), "SITE");
    float closed = frontOfTheWizard();
    press(modal(), "Kourou - French Guiana");
    assertTrue(frontOfTheWizard() > closed, "the list is open");

    pressTheMark();

    assertTrue(frontOfTheWizard() < depthOfTheHelp());
  }

  @Test
  void theWizardThatOpensStandsInFrontOfTheHelp() {
    chooseHelp();

    openTheWizard();

    assertTrue(isShown());
    assertTrue(depthOfTheHelp() < UiLayers.MODAL);
  }

  @Test
  void theMarkOfTheWizardBringsTheHelpBackInFront() {
    openTheWizard();
    pressTheMark();
    clickAt(ON_THE_WIZARD);

    pressTheMark();

    assertTrue(isShown());
    assertTrue(depthOfTheHelp() > UiLayers.MODAL);
  }

  @Test
  void amongTheWindowsTheHelpTakesItsTurnToo() {
    chooseHelp();
    float front = depthOfTheHelp();

    focus(HudWindow.TELEMETRY);

    assertEquals(front - UiLayers.WINDOW_STEP, depthOfTheHelp());
    assertEquals("HELP - TELEMETRY", title());
  }

  /** Depth of the front-most part of the wizard. */
  private float frontOfTheWizard() {
    Node wizard =
        (Node)
            modal().getChildren().stream()
                .filter(surface -> surface.getLocalTranslation().z == UiLayers.MODAL)
                .findFirst()
                .orElseThrow();
    return (float)
        wizard.descendantMatches(Geometry.class).stream()
            .mapToDouble(part -> part.getWorldTranslation().z)
            .max()
            .orElseThrow();
  }

  private float depthOfTheHelp() {
    return panel().getLocalTranslation().z;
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

  /** Opens the menu at the right end of the band, and chooses the help in it. */
  private void chooseHelp() {
    clickOnBar("?");
    clickOnBar("Help");
  }

  private void chooseReset() {
    clickOnBar("WINDOWS");
    clickOnBar("Reset positions");
  }

  /** Clicks a title or an entry of the menu bar where it is drawn, whatever covers it. */
  private void clickOnBar(String text) {
    Button button = onBar(text);
    Vector3f corner = button.getWorldTranslation();
    Vector3f size = button.getSize();
    clickAt(new Vector3f(corner.x + size.x / 2f, corner.y - size.y / 2f, 0f));
  }

  private boolean isTicked(String entry) {
    return onBar(entry).getControl(GuiControl.class).getComponent("trailing") != null;
  }

  private Button onBar(String text) {
    return context.guiGraph().getMissionPanelNode().descendantMatches(Button.class).stream()
        .filter(candidate -> text.equals(candidate.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing on the bar reads " + text));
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

  /**
   * Clicks a point of the screen: the relay sees the press first, then Lemur hands the click to the
   * front-most element that listens.
   */
  private void clickAt(Vector3f point) {
    relay.onMouseButtonEvent(
        new MouseButtonEvent(MouseInput.BUTTON_LEFT, true, (int) point.x, (int) point.y));
    gui.updateGeometricState();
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
    return HudWindow.HELP.equals(HudWindowRoot.nameOf(surface));
  }

  private String title() {
    return panel().descendantMatches(Label.class).stream()
        .map(Label::getText)
        .filter(text -> text.startsWith("HELP"))
        .findFirst()
        .orElseThrow();
  }
}
