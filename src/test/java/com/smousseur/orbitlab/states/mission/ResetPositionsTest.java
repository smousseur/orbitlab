package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.jme3.app.state.BaseAppState;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.WindowPlaces.Place;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.objective.OrbitInsertionObjective;
import com.smousseur.orbitlab.states.help.HelpAppState;
import com.smousseur.orbitlab.states.time.MissionTimelineAppState;
import com.smousseur.orbitlab.states.time.TimelineWidgetAppState;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/** The last entry of the WINDOWS menu, over the real windows, on a screen of 1280 by 720. */
class ResetPositionsTest {

  private static final Map<String, Place> FIRST =
      Map.of(
          HudWindow.MISSION_MANAGEMENT, new Place(280f, 675f),
          HudWindow.MISSION_PANEL, new Place(16f, 676f),
          HudWindow.TELEMETRY, new Place(996f, 676f),
          HudWindow.TIMELINE, new Place(340f, 78f),
          HudWindow.MISSION_TIMELINE, new Place(340f, 158f));

  private static final Map<String, Place> MOVED =
      Map.of(
          HudWindow.MISSION_MANAGEMENT, new Place(120f, 640f),
          HudWindow.MISSION_PANEL, new Place(400f, 500f),
          HudWindow.TELEMETRY, new Place(30f, 600f),
          HudWindow.TIMELINE, new Place(100f, 300f),
          HudWindow.MISSION_TIMELINE, new Place(200f, 400f));

  private static HeadlessInterface app;

  private Node gui;
  private ApplicationContext context;
  private List<BaseAppState> states;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  /** The windows open where the user had moved them, a mission being followed. */
  @BeforeEach
  void launch() {
    gui = new Node("gui");
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    context.windowPlaces().putBack(MOVED);
    states =
        List.of(
            new TimelineWidgetAppState(context),
            new TelemetryWidgetAppState(context),
            new MissionTimelineAppState(context),
            new AppMenuBarAppState(context),
            new MissionDisplayPanelAppState(context),
            new MissionPanelWidgetAppState(context),
            new HelpAppState(context));
    states.forEach(state -> state.initialize(app.getStateManager(), app));
    MissionEntry entry = new MissionEntry(new StubMission());
    entry.mission().setStatus(MissionStatus.READY);
    entry.mission().setInitialDate(AbsoluteDate.J2000_EPOCH);
    entry.setVisible(true);
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    context.missionContext().addMission(entry);
    context.missionContext().setTelemetryFocusMissionId(entry.id());
    openTheWindows();
  }

  @AfterEach
  void unmountTheStates() {
    states.reversed().forEach(BaseAppState::cleanup);
  }

  @Test
  void theOpenWindowsGoBackWhereTheyFirstOpen() {
    assertEquals(MOVED, windowsOnScreen());

    chooseReset();

    assertEquals(FIRST, windowsOnScreen());
    assertEquals(Map.of(), context.windowPlaces().all(), "none is saved as moved any more");
  }

  @Test
  void theClosedWindowsStayClosedAndOpenAgainWhereTheyFirstDid() {
    FIRST.keySet().forEach(context.hudWindows()::close);
    frame();

    chooseReset();
    assertEquals(Map.of(), windowsOnScreen());

    openTheWindows();
    assertEquals(FIRST, windowsOnScreen());
  }

  /**
   * Its window moves on the frame that follows the click: placed before, it would hide its cross.
   */
  @Test
  void theHelpIsPlacedForItsWindowOnceThatOneIsBack() {
    context.hudWindows().bringToFront(HudWindow.MISSION_MANAGEMENT);
    context.helpState().toggle();
    frame();

    chooseReset();

    assertEquals(new Place(864f, 639f), placeOf(helpOnScreen()));
  }

  @Test
  void theWindowsKeepTheirOrder() {
    context.hudWindows().bringToFront(HudWindow.TIMELINE);
    Map<String, Float> before = depths();

    chooseReset();

    assertEquals(before, depths());
    assertFalse(context.hudSurfaces().isOpen("appMenu"));
  }

  private void openTheWindows() {
    context.displaySettings().setTelemetryVisible(true);
    context.displaySettings().setTimelineVisible(true);
    context.displaySettings().setMissionTimelineVisible(true);
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionDisplay());
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionManagement());
    frame();
  }

  private void chooseReset() {
    clickOnBar("WINDOWS");
    clickOnBar("Reset positions");
    frame();
  }

  private void clickOnBar(String text) {
    SimulatedPointer.click(
        context.guiGraph().getMissionPanelNode().descendantMatches(Button.class).stream()
            .filter(candidate -> text.equals(candidate.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("nothing on the bar reads " + text)));
  }

  private void frame() {
    states.forEach(state -> state.update(0.016f));
    gui.updateLogicalState(0.016f);
    gui.updateGeometricState();
  }

  private Map<String, Place> windowsOnScreen() {
    Map<String, Place> places = new TreeMap<>();
    roots().forEach(root -> places.put(HudWindowRoot.nameOf(root), placeOf(root)));
    return places;
  }

  private Spatial helpOnScreen() {
    return context.guiGraph().getModalNode().getChildren().stream()
        .filter(child -> HudWindowRoot.containing(child).isPresent())
        .findFirst()
        .orElseThrow(() -> new AssertionError("the help is not on screen"));
  }

  private static Place placeOf(Spatial root) {
    Vector3f at = root.getLocalTranslation();
    return new Place(at.x, at.y);
  }

  private Map<String, Float> depths() {
    Map<String, Float> depths = new TreeMap<>();
    roots().forEach(root -> depths.put(HudWindowRoot.nameOf(root), root.getLocalTranslation().z));
    return depths;
  }

  private Stream<Spatial> roots() {
    return Stream.of(
            context.guiGraph().getMissionPanelNode(),
            context.guiGraph().getTelemetryNode(),
            context.guiGraph().getTimelineNode())
        .flatMap(node -> node.getChildren().stream())
        .filter(child -> HudWindowRoot.containing(child).orElse(null) == child);
  }

  private static final class StubMission extends Mission {
    StubMission() {
      super(
          "Relay",
          null,
          null,
          new OrbitInsertionObjective(SolarSystemBody.EARTH, 400_000, 400_000, 0.0));
    }

    @Override
    public SpacecraftState getInitialState(AbsoluteDate initialDate) {
      throw new UnsupportedOperationException("Stub mission has no propagation");
    }
  }
}
