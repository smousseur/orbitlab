package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertFalse;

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
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedKeyboard;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.component.TextFit;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/**
 * The real menu and the real list of workspaces, without a window, and the gestures that play on
 * them.
 */
abstract class WorkspaceScreen {

  private static final float FRAME = 0.016f;

  private static HeadlessInterface app;

  @TempDir Path home;

  WorkspaceStore workspaces;
  Node gui;
  ApplicationContext context;
  SimulatedKeyboard keyboard;
  private List<BaseAppState> states;

  /** What the application last asked its window to be called. */
  String title;

  int titlesAsked;

  /** Where the application runs, or {@code null} while no test looks at its window. */
  JmeContext shownIn;

  /** How many times the application was stopped. */
  int stops;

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
  // Gestures
  // -----------------------------------------------------------------------------------------------

  void create(String name) {
    context.missionContext().addMission(new MissionEntry(spec(name)));
  }

  /** What the orchestrator of the missions does on the frame after an opening. */
  void removeTheReplacedMissions() {
    for (EventBus.MissionActionRequest request = context.eventBus().pollMissionAction();
        request != null;
        request = context.eventBus().pollMissionAction()) {
      if (request.action() == EventBus.MissionAction.DELETE) {
        context.missionContext().removeMission(request.missionId());
      }
    }
  }

  void ctrlS() {
    keyboard.typeHolding(KeyInput.KEY_LCONTROL, KeyInput.KEY_S);
    frame();
  }

  void saveAs(String name) {
    choose("Save workspace as...");
    context.guiGraph().getModalNode().descendantMatches(TextField.class).getFirst().setText(name);
    frame();
    press("Save");
  }

  void open(String name) {
    context
        .eventBus()
        .publishUiNavigation(
            new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(WorkspaceBrowserMode.OPEN));
    frame();
    SimulatedPointer.click(rowOf(name));
    frame();
    press("Open");
  }

  void choose(String entry) {
    clickText(context.guiGraph().getMissionPanelNode(), "ORBITLAB");
    frame();
    clickText(context.guiGraph().getMissionPanelNode(), entry);
    frame();
    assertFalse(context.hudSurfaces().isOpen(HudSurface.APP_MENU));
  }

  void press(String text) {
    clickText(context.guiGraph().getModalNode(), text);
    frame();
  }

  static void clickText(Node surface, String text) {
    Label label =
        surface.descendantMatches(Label.class).stream()
            .filter(candidate -> text.equals(candidate.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("nothing reads " + text));
    if (label instanceof Button button) {
      button.click();
      return;
    }
    SimulatedPointer.click(listeningUnder(label));
  }

  /** The row of a workspace, whose name is told by its tooltip when it is cut. */
  private Node rowOf(String workspace) {
    return context.guiGraph().getModalNode().descendantMatches(Label.class).stream()
        .filter(
            label ->
                workspace.equals(label.getText())
                    || label.getText().endsWith(TextFit.MARK)
                        && ShownTooltips.saidBy(listeningUnder(label)).contains(workspace))
        .findFirst()
        .map(WorkspaceScreen::listeningUnder)
        .orElseThrow(() -> new AssertionError("no row for " + workspace));
  }

  private static Node listeningUnder(Label label) {
    Node target = label;
    while (target.getControl(MouseEventControl.class) == null) {
      target = target.getParent();
    }
    return target;
  }

  void frame() {
    frame(FRAME);
  }

  void aSecondLater() {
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

  List<String> missionsOf(String workspace) {
    return workspaces.read(workspace).missions().stream().map(WorkspaceMission::name).toList();
  }

  /** What is open at this depth, or {@code null}. */
  Spatial modal(float layer) {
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
        return shownIn == null ? titled : shownIn;
      }

      @Override
      public void stop() {
        stops++;
      }
    };
  }

  static MissionSpec.EarthOrbit spec(String name) {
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

  static WorkspaceFile workspace(WorkspaceMission... missions) {
    return new WorkspaceFile(
        WorkspaceFile.CURRENT_FORMAT_VERSION,
        "2026-12-23T10:00:00Z",
        null,
        SavedDisplay.NONE,
        List.of(missions));
  }

  static WorkspaceMission geo(String launcher, WorkspaceSolution solution) {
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
