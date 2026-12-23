package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.WindowPlaces.Place;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceStore;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSite;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceVehicle;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.io.IOException;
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

/** What is shown, saved with a workspace and put back when it is opened, by the real browser. */
class WorkspaceDisplayTest {

  private static final String NAME = "Tuesday";

  private static HeadlessInterface app;

  @TempDir private Path home;

  private WorkspaceStore workspaces;
  private SettingsStore settings;
  private Node gui;
  private ApplicationContext context;
  private WorkspaceAppState state;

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
  void mountTheState() {
    workspaces = new WorkspaceStore(home.resolve("workspaces"));
    settings = new SettingsStore(home.resolve("settings.json"));
    gui = new Node("gui");
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    state = new WorkspaceAppState(context, workspaces, settings);
    state.initialize(app.getStateManager(), app);
  }

  @AfterEach
  void unmountTheState() {
    state.cleanup();
  }

  @Test
  void savingKeepsWhatIsShownInTheWorkspaceAndInTheSettings() {
    context.displaySettings().setDebrisVisible(true);
    context.displaySettings().setTimelineVisible(false);

    save();

    assertEquals(shown(), workspaces.read(NAME).display());
    assertEquals(shown(), settings.read().display());
  }

  @Test
  void savingKeepsThePlacesOfTheWindowsInTheSettingsAlone() throws IOException {
    context.windowPlaces().keep(HudWindow.TELEMETRY, 900f, 640f);

    save();

    assertEquals(Map.of(HudWindow.TELEMETRY, new Place(900f, 640f)), settings.read().windows());
    Path workspace = home.resolve("workspaces").resolve(NAME + ".json");
    assertFalse(Files.readString(workspace).contains("windows"));
  }

  @Test
  void settingsThatCannotBeWrittenDoNotKeepTheWorkspaceFromBeingSaved() throws IOException {
    Files.createDirectories(home.resolve("settings.json").resolve("in-the-way"));

    save();

    assertTrue(workspaces.exists(NAME));
    assertFalse(context.hudSurfaces().isOpen(HudSurface.WORKSPACE_BROWSER));
  }

  @Test
  void openingShowsWhatWasShownWhenItWasSaved() {
    SavedDisplay saved = new SavedDisplay(false, false, true, false, false, false, false);
    workspaces.write(NAME, workspace(WorkspaceFile.CURRENT_FORMAT_VERSION, saved));

    open();

    assertEquals(saved, shown());
  }

  @Test
  void openingShowsItEvenWhenAMissionIsNotRestored() {
    SavedDisplay saved = new SavedDisplay(false, false, true, false, false, false, false);
    workspaces.write(
        NAME, workspace(WorkspaceFile.CURRENT_FORMAT_VERSION, saved, fromALauncherThatIsGone()));

    open();

    assertTrue(context.missionContext().getMissions().isEmpty());
    assertEquals(saved, shown());
  }

  @Test
  void openingLeavesAloneWhatTheFileSaysNothingOf() {
    context.displaySettings().setDebrisVisible(true);
    context.displaySettings().setTelemetryVisible(false);
    SavedDisplay onlyTheLabels = new SavedDisplay(null, null, null, false, null, null, null);
    workspaces.write(NAME, workspace(WorkspaceFile.CURRENT_FORMAT_VERSION, onlyTheLabels));

    open();

    assertEquals(new SavedDisplay(true, true, true, false, false, true, true), shown());
  }

  @Test
  void aWorkspaceThatCannotBeOpenedChangesNothing() {
    SavedDisplay saved = new SavedDisplay(false, false, true, false, false, false, false);
    workspaces.write(NAME, workspace(WorkspaceFile.CURRENT_FORMAT_VERSION + 1, saved));

    open();

    assertEquals(SavedDisplay.of(new DisplaySettings()), shown());
  }

  private SavedDisplay shown() {
    return SavedDisplay.of(context.displaySettings());
  }

  private static WorkspaceFile workspace(
      int version, SavedDisplay display, WorkspaceMission... missions) {
    return new WorkspaceFile(version, "2026-12-23T10:00:00Z", null, display, List.of(missions));
  }

  private static WorkspaceMission fromALauncherThatIsGone() {
    return new WorkspaceMission.Geo(
        MissionType.GEO,
        "GEO sat",
        "2030-03-01T12:00:00Z",
        new WorkspaceSite("Kourou - French Guiana", 5.236, -52.769, 14.0),
        new WorkspaceVehicle("LEFT_THE_CATALOG", "GEO_SAT", 2_000.0),
        null,
        "NONE",
        "FAST",
        "#FFAA00",
        true,
        null,
        300.0);
  }

  private void save() {
    browse(WorkspaceBrowserMode.SAVE);
    modal().descendantMatches(TextField.class).getFirst().setText(NAME);
    frame();
    press("Save");
  }

  private void open() {
    browse(WorkspaceBrowserMode.OPEN);
    press(NAME);
    press("Open");
  }

  private void browse(WorkspaceBrowserMode mode) {
    context
        .eventBus()
        .publishUiNavigation(new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(mode));
    frame();
  }

  private void press(String text) {
    Label label =
        modal().descendantMatches(Label.class).stream()
            .filter(candidate -> text.equals(candidate.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("nothing reads " + text));
    if (label instanceof Button button) {
      button.click();
    } else {
      Spatial target = label;
      while (target.getControl(MouseEventControl.class) == null) {
        target = target.getParent();
      }
      SimulatedPointer.click(target);
    }
    frame();
  }

  private Node modal() {
    return context.guiGraph().getModalNode();
  }

  private void frame() {
    state.update(0.016f);
    gui.updateLogicalState(0.016f);
    gui.updateGeometricState();
  }
}
