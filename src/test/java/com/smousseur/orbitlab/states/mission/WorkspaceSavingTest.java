package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.LegacyApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.JmeContext;
import com.jme3.system.NullContext;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceStore;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSite;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSolution;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceVehicle;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedKeyboard;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiLayers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Saving the open workspace again, by the menu or by Ctrl+S, and what the window says of it: played
 * on the real menu and the real browser.
 */
class WorkspaceSavingTest {

  private static final float FRAME = 0.016f;

  private static HeadlessInterface app;

  @TempDir private Path home;

  private WorkspaceStore workspaces;
  private Node gui;
  private ApplicationContext context;
  private SimulatedKeyboard keyboard;
  private List<BaseAppState> states;

  /** What the application last asked its window to be called. */
  private String title;

  private int titlesAsked;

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
    workspaces = new WorkspaceStore(home.resolve("workspaces"));
    gui = new Node("gui");
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    keyboard = new SimulatedKeyboard(SimulatedKeyboard.Layout.AZERTY);
    Application window = window();
    HeadlessInterface.hear(window);
    states =
        List.of(
            new AppMenuBarAppState(context),
            new WorkspaceAppState(
                context, workspaces, new SettingsStore(home.resolve("settings.json"))));
    states.forEach(state -> state.initialize(app.getStateManager(), window));
  }

  @AfterEach
  void unmountTheStates() {
    GuiGlobals.getInstance().requestFocus(null);
    states.reversed().forEach(BaseAppState::cleanup);
  }

  // -----------------------------------------------------------------------------------------------
  // Saving again
  // -----------------------------------------------------------------------------------------------

  @Test
  void ctrlSWritesTheOpenWorkspaceWithoutAWindow() {
    saveAs("w1");
    create("Alpha");

    ctrlS();

    assertEquals(List.of("Alpha"), missionsOf("w1"));
    assertNull(modal(UiLayers.MODAL));
    assertNull(modal(UiLayers.DIALOG));
  }

  @Test
  void theMenuWritesTheOpenWorkspaceWithoutAWindow() {
    saveAs("w1");
    create("Alpha");

    choose("Save workspace");

    assertEquals(List.of("Alpha"), missionsOf("w1"));
    assertNull(modal(UiLayers.MODAL));
    assertNull(modal(UiLayers.DIALOG));
  }

  /** The clock and what is shown may have changed, and nothing tells the user they did not. */
  @Test
  void theOpenWorkspaceIsWrittenEvenWhenItsMissionsAreTheSame() {
    saveAs("w1");
    context.displaySettings().setDebrisVisible(true);

    ctrlS();

    assertEquals(SavedDisplay.of(context.displaySettings()), workspaces.read("w1").display());
  }

  @Test
  void withoutAnOpenWorkspaceSavingAsksForAName() {
    create("Alpha");

    ctrlS();

    assertNotNull(modal(UiLayers.MODAL));
    assertEquals(List.of(), workspaces.list());
  }

  @Test
  void anOpenedWorkspaceIsTheOneSavedAgain() {
    workspaces.write("w1", workspace());
    open("w1");
    create("Alpha");

    ctrlS();

    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  @Test
  void theSaveKeyAloneWritesNothing() {
    saveAs("w1");
    ctrlS();
    create("Alpha");

    keyboard.type(KeyInput.KEY_S);
    keyboard.typeHolding(KeyInput.KEY_LSHIFT, KeyInput.KEY_S);
    frame();

    assertEquals(List.of(), missionsOf("w1"));
  }

  @Test
  void eitherCtrlKeySaves() {
    saveAs("w1");
    create("Alpha");

    keyboard.typeHolding(KeyInput.KEY_RCONTROL, KeyInput.KEY_S);
    frame();

    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  @Test
  void ctrlSIsMutedInAFieldAndBehindAModal() {
    saveAs("w1");
    create("Alpha");

    TextField field = new TextField("");
    gui.attachChild(field);
    GuiGlobals.getInstance().requestFocus(field);
    ctrlS();
    assertEquals(List.of(), missionsOf("w1"), "typed in a field");

    GuiGlobals.getInstance().requestFocus(null);
    choose("Save workspace as...");
    ctrlS();
    assertEquals(List.of(), missionsOf("w1"), "behind a modal");
  }

  // -----------------------------------------------------------------------------------------------
  // Saving under a name
  // -----------------------------------------------------------------------------------------------

  @Test
  void theNameSavedUnderBecomesTheOpenWorkspace() {
    saveAs("w1");
    saveAs("w2");
    create("Alpha");

    ctrlS();

    assertEquals(List.of(), missionsOf("w1"));
    assertEquals(List.of("Alpha"), missionsOf("w2"));
  }

  @Test
  void onlyAnotherWorkspaceIsAskedAboutBeforeItIsReplaced() {
    workspaces.write("w1", workspace());
    saveAs("w2");
    create("Alpha");

    saveAs("w2");
    assertNull(modal(UiLayers.DIALOG));
    assertEquals(List.of("Alpha"), missionsOf("w2"));

    saveAs("w1");
    assertNotNull(modal(UiLayers.DIALOG));
    assertEquals(List.of(), missionsOf("w1"));
  }

  @Test
  void aNameInAnotherCaseIsAskedAboutAndKeepsTheOneOnDisk() {
    workspaces.write("w1", workspace());
    create("Alpha");

    saveAs("W1");
    assertNotNull(modal(UiLayers.DIALOG));
    press("Overwrite");

    assertEquals(List.of("w1"), workspaces.list());
    assertEquals(List.of("Alpha"), missionsOf("w1"));
  }

  // -----------------------------------------------------------------------------------------------
  // What could be lost
  // -----------------------------------------------------------------------------------------------

  @Test
  void aWorkspaceRestoredInPartIsNotWrittenBySavingAgain() {
    workspaces.write("mixed", workspace(geo("LEFT_THE_CATALOG", null)));
    open("mixed");

    ctrlS();

    assertNotNull(modal(UiLayers.MODAL));
    assertEquals(List.of("GEO sat"), missionsOf("mixed"));
  }

  /** The mission comes back, but the hours its trajectory took are only in the file. */
  @Test
  void aTrajectoryThatNoLongerFitsItsMissionIsNotErasedBySavingAgain() {
    WorkspaceSolution old = new WorkspaceSolution(Map.of("a stage gone", new double[] {1.0}), null);
    workspaces.write("old", workspace(geo("FALCON_HEAVY", old)));
    open("old");
    assertEquals(1, context.missionContext().getMissions().size());

    ctrlS();

    assertNotNull(modal(UiLayers.MODAL));
    assertNotNull(workspaces.read("old").missions().getFirst().solution());
  }

  @Test
  void aSaveThatFailsKeepsTheWorkspaceToBeSaved() throws Exception {
    saveAs("w1");
    assertNotNull(context.eventBus().pollWorkspaceSaved());
    create("Alpha");
    Files.createDirectories(
        home.resolve("workspaces").resolve("w1.json.tmp").resolve("in-the-way"));

    ctrlS();
    aSecondLater();

    assertEquals("OrbitLab - w1 *", title);
    assertNull(context.eventBus().pollWorkspaceSaved());
    assertEquals("w1", context.eventBus().pollNotice().name());
  }

  // -----------------------------------------------------------------------------------------------
  // What the window says
  // -----------------------------------------------------------------------------------------------

  @Test
  void theTitleFollowsTheWorkspaceAndItsMissions() {
    aSecondLater();
    assertEquals("OrbitLab", title);

    create("Alpha");
    aSecondLater();
    assertEquals("OrbitLab *", title);

    saveAs("w1");
    assertEquals("OrbitLab - w1", title, "at once");

    create("Bravo");
    aSecondLater();
    assertEquals("OrbitLab - w1 *", title);

    ctrlS();
    assertEquals("OrbitLab - w1", title, "at once");
  }

  /** The missions it replaces are still there for a frame, and are not to be saved. */
  @Test
  void theTitleOfAnOpenedWorkspaceHasNoStarFromTheStart() {
    create("Alpha");
    workspaces.write("w1", workspace());

    open("w1");
    press("Replace");
    assertEquals("OrbitLab - w1", title, "at once");

    removeTheReplacedMissions();
    aSecondLater();
    assertEquals("OrbitLab - w1", title, "once they are gone");
  }

  @Test
  void theTitleIsAskedForOnlyWhenItChanges() {
    saveAs("w1");
    int asked = titlesAsked;

    aSecondLater();
    aSecondLater();

    assertEquals(asked, titlesAsked);
  }

  @Test
  void everySaveThatSucceedsIsTold() {
    saveAs("w1");
    assertEquals("w1", context.eventBus().pollWorkspaceSaved().name());

    ctrlS();
    assertEquals("w1", context.eventBus().pollWorkspaceSaved().name());
    assertNull(context.eventBus().pollWorkspaceSaved());
  }

  /** The card that names them speaks for this save: "saved" beside it would deny it. */
  @Test
  void aSaveThatLeavesAMissionOutIsNotToldAsASuccess() {
    context
        .missionContext()
        .addMission(new MissionEntry(new MissionEntry(spec("Alpha")).mission()));

    saveAs("w1");

    assertTrue(context.eventBus().pollNotice().before().startsWith("1 mission left out"));
    assertNull(context.eventBus().pollWorkspaceSaved());
  }

  // -----------------------------------------------------------------------------------------------
  // Gestures
  // -----------------------------------------------------------------------------------------------

  private void create(String name) {
    context.missionContext().addMission(new MissionEntry(spec(name)));
  }

  /** What the orchestrator of the missions does on the frame after an opening. */
  private void removeTheReplacedMissions() {
    for (EventBus.MissionActionRequest request = context.eventBus().pollMissionAction();
        request != null;
        request = context.eventBus().pollMissionAction()) {
      if (request.action() == EventBus.MissionAction.DELETE) {
        context.missionContext().removeMission(request.missionId());
      }
    }
  }

  private void ctrlS() {
    keyboard.typeHolding(KeyInput.KEY_LCONTROL, KeyInput.KEY_S);
    frame();
  }

  private void saveAs(String name) {
    choose("Save workspace as...");
    context.guiGraph().getModalNode().descendantMatches(TextField.class).getFirst().setText(name);
    frame();
    press("Save");
  }

  private void open(String name) {
    context
        .eventBus()
        .publishUiNavigation(
            new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(WorkspaceBrowserMode.OPEN));
    frame();
    press(name);
    press("Open");
  }

  private void choose(String entry) {
    clickText(context.guiGraph().getMissionPanelNode(), "ORBITLAB");
    frame();
    clickText(context.guiGraph().getMissionPanelNode(), entry);
    frame();
    assertFalse(context.hudSurfaces().isOpen(HudSurface.APP_MENU));
  }

  private void press(String text) {
    clickText(context.guiGraph().getModalNode(), text);
    frame();
  }

  private static void clickText(Node surface, String text) {
    Label label =
        surface.descendantMatches(Label.class).stream()
            .filter(candidate -> text.equals(candidate.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("nothing reads " + text));
    if (label instanceof Button button) {
      button.click();
      return;
    }
    Spatial target = label;
    while (target.getControl(MouseEventControl.class) == null) {
      target = target.getParent();
    }
    SimulatedPointer.click(target);
  }

  private void frame() {
    frame(FRAME);
  }

  private void aSecondLater() {
    frame(1.01f);
  }

  private void frame(float seconds) {
    states.forEach(state -> state.update(seconds));
    gui.updateLogicalState(seconds);
    gui.updateGeometricState();
  }

  // -----------------------------------------------------------------------------------------------
  // What is read
  // -----------------------------------------------------------------------------------------------

  private List<String> missionsOf(String workspace) {
    return workspaces.read(workspace).missions().stream().map(WorkspaceMission::name).toList();
  }

  /** What is open at this depth, or {@code null}. */
  private Spatial modal(float layer) {
    return context.guiGraph().getModalNode().getChildren().stream()
        .filter(child -> child.getLocalTranslation().z == layer)
        .findFirst()
        .orElse(null);
  }

  private Application window() {
    InputManager keys = keyboard.application().getInputManager();
    JmeContext titled =
        new NullContext() {
          @Override
          public void setTitle(String asked) {
            title = asked;
            titlesAsked++;
          }
        };
    return new LegacyApplication() {
      @Override
      public InputManager getInputManager() {
        return keys;
      }

      @Override
      public Camera getCamera() {
        return app.getCamera();
      }

      @Override
      public JmeContext getContext() {
        return titled;
      }
    };
  }

  private static MissionSpec.EarthOrbit spec(String name) {
    return MissionSpec.EarthOrbit.dueEast(
        name,
        LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
        400_000.0,
        400_000.0,
        "Kourou",
        5.23,
        -52.77,
        0.0,
        null);
  }

  private static WorkspaceFile workspace(WorkspaceMission... missions) {
    return new WorkspaceFile(
        WorkspaceFile.CURRENT_FORMAT_VERSION,
        "2026-12-23T10:00:00Z",
        null,
        SavedDisplay.NONE,
        List.of(missions));
  }

  private static WorkspaceMission geo(String launcher, WorkspaceSolution solution) {
    return new WorkspaceMission.Geo(
        MissionType.GEO,
        "GEO sat",
        "2030-03-01T12:00:00Z",
        new WorkspaceSite("Kourou - French Guiana", 5.236, -52.769, 14.0),
        new WorkspaceVehicle(launcher, "GEO_SAT", 2_000.0),
        null,
        "NONE",
        "FAST",
        "#FFAA00",
        true,
        solution,
        300.0);
  }
}
