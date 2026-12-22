package com.smousseur.orbitlab.states.time;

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
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.HudWindowRoot;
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
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * The mission timeline following a mission, and the gestures a user makes on it.
 *
 * <p>The flight has three transitions its track cannot separate, the first two a millisecond apart,
 * then one that stands alone.
 */
abstract class MissionTimelineTestBase {

  static final String PREVIOUS = "glyph-phase-previous";
  static final String NEXT = "glyph-phase-next";
  static final double LENGTH = 10_000.0;
  static final double[] TRANSITIONS = {100.0, 100.001, 102.0, 5_000.0};

  private static HeadlessInterface app;

  final ViewPort view =
      new ViewPort(
          "gui", new Camera(HeadlessInterface.SCREEN_WIDTH, HeadlessInterface.SCREEN_HEIGHT));

  ApplicationContext context;
  MissionTimelineAppState state;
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

  void goTo(double seconds) {
    context.clock().seek(launch.shiftedBy(seconds));
    state.update(0.016f);
  }

  double elapsed() {
    return context.clock().now().durationFrom(launch);
  }

  List<Double> pressUntilGrey(String glyph) {
    List<Double> stops = new ArrayList<>();
    while (wearing(glyph) instanceof TimelineButton button) {
      SimulatedPointer.click(button);
      state.update(0.016f);
      stops.add(elapsed());
      assertTrue(stops.size() <= TRANSITIONS.length, "the button never greys: " + stops);
    }
    return stops;
  }

  /** Lets the clock run, one frame at a time. */
  void play(double seconds) {
    for (int frame = 0; frame < seconds * 60; frame++) {
      context.clock().update(1.0 / 60.0);
      state.update(1f / 60f);
    }
  }

  /** Half a second of play between two clicks. */
  List<Double> pressWhilePlaying(String glyph, int clicks) {
    List<Double> stops = new ArrayList<>();
    for (int i = 0; i < clicks; i++) {
      SimulatedPointer.click(wearing(glyph));
      stops.add(elapsed());
      play(0.5);
    }
    return stops;
  }

  Label wearing(String glyph) {
    return window().descendantMatches(Label.class).stream()
        .filter(
            label ->
                label.getIcon() instanceof IconComponent icon
                    && glyph.equals(HeadlessInterface.drawing(icon.getImageTexture())))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing wears " + glyph));
  }

  Node window() {
    return (Node)
        context.guiGraph().getTimelineNode().getChildren().stream()
            .filter(child -> HudWindowRoot.containing(child).isPresent())
            .findFirst()
            .orElseThrow();
  }

  Node list() {
    return (Node) context.guiGraph().getTimelineNode().getChild("phaseTransitions");
  }

  void clickOnTrackAt(double seconds) {
    button(seconds, true);
    button(seconds, false);
  }

  void button(double seconds, boolean pressed) {
    Spatial track = track();
    track
        .getControl(CursorEventControl.class)
        .cursorButtonEvent(
            new CursorButtonEvent(0, pressed, view, track, screenX(seconds), 0f, null),
            track,
            track);
  }

  void move(double seconds) {
    Spatial track = track();
    track
        .getControl(CursorEventControl.class)
        .cursorMoved(
            new CursorMotionEvent(view, track, screenX(seconds), 0f, 0, 0, null), track, track);
  }

  float screenX(double seconds) {
    return track().getWorldTranslation().x
        + (float) (seconds / LENGTH * MissionTimelineWidget.TRACK_WIDTH);
  }

  Spatial track() {
    Node window = window();
    return window.descendantMatches(Panel.class).stream()
        .filter(panel -> panel != window && panel.getControl(CursorEventControl.class) != null)
        .findFirst()
        .orElseThrow();
  }

  MissionEphemeris flight() {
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
