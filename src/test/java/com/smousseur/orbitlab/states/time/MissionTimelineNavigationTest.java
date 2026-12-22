package com.smousseur.orbitlab.states.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * Going from phase to phase on the mission timeline: by a click on its track, by the list of a
 * group of markers and by the two buttons of its header.
 *
 * <p>The flight has three transitions its track cannot separate, the first two a millisecond apart,
 * then one that stands alone.
 */
class MissionTimelineNavigationTest {

  private static final String PREVIOUS = "glyph-phase-previous";
  private static final String NEXT = "glyph-phase-next";
  private static final double LENGTH = 10_000.0;
  private static final double[] TRANSITIONS = {100.0, 100.001, 102.0, 5_000.0};

  private static HeadlessInterface app;

  private final ViewPort view =
      new ViewPort(
          "gui", new Camera(HeadlessInterface.SCREEN_WIDTH, HeadlessInterface.SCREEN_HEIGHT));

  private ApplicationContext context;
  private MissionTimelineAppState state;
  private AbsoluteDate launch;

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
  void followAMission() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    context.clock().pause();
    launch = context.clock().now();
    state = new MissionTimelineAppState(context);
    state.initialize(app.getStateManager(), app);

    MissionEntry entry = new MissionEntry(new StubMission());
    entry.mission().setStatus(MissionStatus.READY);
    entry.setVisible(true);
    entry.setEphemeris(flight());
    context.missionContext().addMission(entry);
    context.missionContext().setTelemetryFocusMissionId(entry.id());
    goTo(-10.0);
  }

  @AfterEach
  void unmountTheState() {
    state.cleanup();
  }

  @Test
  void aClickOnALoneMarkerGoesToItsTransition() {
    clickOnTrackAt(5_000.0 + 40.0);

    assertEquals(5_000.0, elapsed());
    assertNull(list());
  }

  @Test
  void aClickOnAGroupListsItsTransitionsAndLeavesTheClock() {
    clickOnTrackAt(100.0);

    assertEquals(-10.0, elapsed());
    assertEquals(
        List.of("B", "T+1 min 40 s", "C", "T+1 min 40 s", "D", "T+1 min 42 s"),
        list().descendantMatches(Label.class).stream().map(Label::getText).toList());
  }

  @Test
  void aRowGoesToItsTransitionAndTheClockGoesOnPlaying() {
    context.clock().play();
    clickOnTrackAt(100.0);

    SimulatedPointer.click(SimulatedPointer.targets(list()).getLast());

    assertEquals(102.0, elapsed());
    assertTrue(context.clock().isPlaying());
    assertNull(list());
  }

  @Test
  void escapeClosesTheListBeforeTheWindow() {
    clickOnTrackAt(100.0);
    assertTrue(context.hudSurfaces().isOpen(HudSurface.TRACK_LIST));

    context.hudSurfaces().dismissTopmost();
    assertNull(list());
    assertTrue(context.hudWindows().isOpen(HudWindow.MISSION_TIMELINE));

    context.hudSurfaces().dismissTopmost();
    assertFalse(context.hudWindows().isOpen(HudWindow.MISSION_TIMELINE));
  }

  @Test
  void theListGoesWithItsWindow() {
    clickOnTrackAt(100.0);

    context.hudWindows().close(HudWindow.MISSION_TIMELINE);

    assertNull(list());
  }

  @Test
  void theButtonsGoFromStopToStopAndBack() {
    assertEquals(List.of(100.0, 102.0, 5_000.0), pressUntilGrey(NEXT));
    assertEquals(List.of(102.0, 100.0), pressUntilGrey(PREVIOUS));
  }

  /** Between two clicks the clock runs on, past the stop, and past several at a high speed. */
  @ParameterizedTest
  @ValueSource(doubles = {1.0, 10.0, 10_000.0})
  void previousGoesOnBackWhileTheClockPlays(double speed) {
    goTo(9_000.0);
    context.clock().setSpeed(speed);
    context.clock().play();

    assertEquals(List.of(5_000.0, 102.0, 100.0), pressWhilePlaying(PREVIOUS, 3));
  }

  @Test
  void nextGoesOnForwardWhileTheClockRewinds() {
    context.clock().setSpeed(-10.0);
    context.clock().play();

    assertEquals(List.of(100.0, 102.0, 5_000.0), pressWhilePlaying(NEXT, 3));
  }

  @Test
  void theButtonsLeaveTheClockPlaying() {
    context.clock().play();
    SimulatedPointer.click(wearing(NEXT));

    assertTrue(context.clock().isPlaying());
  }

  /** Grey, a button leaves the pointer to the window it stands on, which can be moved by it. */
  @Test
  void aButtonWithNowhereToGoListensToNothing() {
    assertNull(wearing(PREVIOUS).getControl(MouseEventControl.class));
    assertNotNull(wearing(NEXT).getControl(MouseEventControl.class));

    goTo(6_000.0);

    assertNotNull(wearing(PREVIOUS).getControl(MouseEventControl.class));
    assertNull(wearing(NEXT).getControl(MouseEventControl.class));
  }

  @Test
  void theButtonsSayWhereTheyGo() {
    goTo(1_000.0);

    assertEquals(List.of("Previous phase"), ShownTooltips.saidBy(wearing(PREVIOUS)));
    assertEquals(List.of("Next phase"), ShownTooltips.saidBy(wearing(NEXT)));
  }

  @Test
  void aDragPausesTheClockAndGivesItsPlayStateBack() {
    context.clock().play();
    button(1_000.0, true);
    move(3_000.0);
    assertFalse(context.clock().isPlaying());
    assertEquals(3_000.0, elapsed(), 0.01);

    button(100.0, false);

    assertTrue(context.clock().isPlaying());
    assertEquals(100.0, elapsed(), 0.01);
    assertNull(list(), "a drag released on a group is not a click on it");
  }

  @Test
  void aWindowClosedDuringADragGivesThePlayStateBack() {
    context.clock().play();
    button(1_000.0, true);
    move(3_000.0);

    context.hudWindows().close(HudWindow.MISSION_TIMELINE);

    assertTrue(context.clock().isPlaying());
  }

  // ---------------------------------------------------------------------------------------------

  private void goTo(double seconds) {
    context.clock().seek(launch.shiftedBy(seconds));
    state.update(0.016f);
  }

  private double elapsed() {
    return context.clock().now().durationFrom(launch);
  }

  private List<Double> pressUntilGrey(String glyph) {
    List<Double> stops = new ArrayList<>();
    while (wearing(glyph) instanceof TimelineButton button) {
      SimulatedPointer.click(button);
      state.update(0.016f);
      stops.add(elapsed());
      assertTrue(stops.size() <= TRANSITIONS.length, "the button never greys: " + stops);
    }
    return stops;
  }

  /** Half a second of play between two clicks. */
  private List<Double> pressWhilePlaying(String glyph, int clicks) {
    List<Double> stops = new ArrayList<>();
    for (int i = 0; i < clicks; i++) {
      SimulatedPointer.click(wearing(glyph));
      stops.add(elapsed());
      for (int frame = 0; frame < 30; frame++) {
        context.clock().update(1.0 / 60.0);
        state.update(1f / 60f);
      }
    }
    return stops;
  }

  private Label wearing(String glyph) {
    return window().descendantMatches(Label.class).stream()
        .filter(
            label ->
                label.getIcon() instanceof IconComponent icon
                    && glyph.equals(HeadlessInterface.drawing(icon.getImageTexture())))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing wears " + glyph));
  }

  private Node window() {
    return (Node)
        context.guiGraph().getTimelineNode().getChildren().stream()
            .filter(child -> HudWindowRoot.containing(child).isPresent())
            .findFirst()
            .orElseThrow();
  }

  private Node list() {
    return (Node) context.guiGraph().getTimelineNode().getChild("phaseTransitions");
  }

  private void clickOnTrackAt(double seconds) {
    button(seconds, true);
    button(seconds, false);
  }

  private void button(double seconds, boolean pressed) {
    Spatial track = track();
    track
        .getControl(CursorEventControl.class)
        .cursorButtonEvent(
            new CursorButtonEvent(0, pressed, view, track, screenX(seconds), 0f, null),
            track,
            track);
  }

  private void move(double seconds) {
    Spatial track = track();
    track
        .getControl(CursorEventControl.class)
        .cursorMoved(
            new CursorMotionEvent(view, track, screenX(seconds), 0f, 0, 0, null), track, track);
  }

  private float screenX(double seconds) {
    return track().getWorldTranslation().x
        + (float) (seconds / LENGTH * MissionTimelineWidget.TRACK_WIDTH);
  }

  private Spatial track() {
    Node window = window();
    return window.descendantMatches(Panel.class).stream()
        .filter(panel -> panel != window && panel.getControl(CursorEventControl.class) != null)
        .findFirst()
        .orElseThrow();
  }

  private MissionEphemeris flight() {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    points.add(point(0.0, "A"));
    for (int i = 0; i < TRANSITIONS.length; i++) {
      points.add(point(TRANSITIONS[i], String.valueOf((char) ('B' + i))));
    }
    points.add(point(LENGTH, "E"));
    return new MissionEphemeris(points);
  }

  private MissionEphemerisPoint point(double seconds, String stage) {
    return new MissionEphemerisPoint(
        launch.shiftedBy(seconds),
        new Vector3D(7.0e6, seconds, 0),
        new Vector3D(0, 7500, 0),
        stage,
        false,
        5.0e5,
        0,
        TrajectoryArc.earth());
  }

  private static final class StubMission extends Mission {
    StubMission() {
      super("stub", null, null, null);
    }

    @Override
    public SpacecraftState getInitialState(AbsoluteDate initialDate) {
      throw new UnsupportedOperationException("Stub mission has no propagation");
    }
  }
}
