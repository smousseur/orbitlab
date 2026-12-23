package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * What "Watch" does to the clock, the missions and the windows, and when it sends the camera. The
 * camera, the renderers and the windows are stood in for: a flight is a recorded request, a drawn
 * mission a flag, a window an open flag with a depth.
 */
class MissionWatchTest {

  /** The synthetic flight leaves at J2000 and lands sixty seconds later. */
  private static final AbsoluteDate DEPARTURE = AbsoluteDate.J2000_EPOCH;

  private static final ScreenRect SOMEWHERE = new ScreenRect(0f, 0f, 100f, 100f);

  private ApplicationContext context;
  private SimulationClock clock;
  private MissionWatch watch;
  private final List<FollowedObject> flights = new ArrayList<>();
  private final Map<String, Float> depths = new HashMap<>();
  private final AtomicBoolean drawn = new AtomicBoolean();
  private final AtomicBoolean cameraBusy = new AtomicBoolean();
  private boolean managementOpen = true;

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @BeforeEach
  void mount() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    clock = context.clock();
    register(HudWindow.TELEMETRY, () -> context.displaySettings().isTelemetryVisible(), () -> {});
    register(
        HudWindow.MISSION_TIMELINE,
        () -> context.displaySettings().isMissionTimelineVisible(),
        () -> {});
    register(
        HudWindow.MISSION_MANAGEMENT,
        () -> managementOpen,
        () -> {
          managementOpen = false;
          context.hudWindows().sendToBack(HudWindow.MISSION_MANAGEMENT);
        });
    context.hudWindows().bringToFront(HudWindow.MISSION_MANAGEMENT);
    watch = new MissionWatch(context, id -> drawn.get(), cameraBusy::get, flights::add);
  }

  // ---------------------------------------------------------------------------------------------
  // Clock
  // ---------------------------------------------------------------------------------------------

  @Test
  void aMissionInFlightLeavesTheClockAsItIs() {
    MissionEntry mission = ready("Relay");
    clockAt(DEPARTURE.shiftedBy(30.0), 50.0, false);

    watch.start(mission.id());

    assertEquals(0.0, clock.now().durationFrom(DEPARTURE.shiftedBy(30.0)), 1e-9);
    assertEquals(50.0, clock.speed());
    assertFalse(clock.isPlaying());
  }

  @Test
  void aMissionStillToLeaveIsPlayedFromTenSecondsBeforeItsDeparture() {
    MissionEntry mission = ready("Relay");
    clockAt(DEPARTURE.shiftedBy(-3_600.0), 100.0, false);

    watch.start(mission.id());

    assertEquals(0.0, clock.now().durationFrom(DEPARTURE.shiftedBy(-10.0)), 1e-9);
    assertEquals(1.0, clock.speed());
    assertTrue(clock.isPlaying());
  }

  @Test
  void aMissionOverIsPlayedAgainFromTenSecondsBeforeItsDeparture() {
    MissionEntry mission = ready("Relay");
    clockAt(DEPARTURE.shiftedBy(3_600.0), -20.0, true);

    watch.start(mission.id());

    assertEquals(0.0, clock.now().durationFrom(DEPARTURE.shiftedBy(-10.0)), 1e-9);
    assertEquals(1.0, clock.speed());
    assertTrue(clock.isPlaying());
  }

  // ---------------------------------------------------------------------------------------------
  // Missions and windows
  // ---------------------------------------------------------------------------------------------

  @Test
  void aMissionNotReadyOrWithoutItsTrajectoryChangesNothing() {
    MissionEntry draft = add("Draft", MissionStatus.DRAFT);
    MissionEntry announced = add("Announced", MissionStatus.READY);
    clockAt(DEPARTURE.shiftedBy(-3_600.0), 100.0, false);
    drawn.set(true);

    watch.start(draft.id());
    watch.start(announced.id());
    watch.update();

    assertEquals(0.0, clock.now().durationFrom(DEPARTURE.shiftedBy(-3_600.0)), 1e-9);
    assertFalse(draft.isVisible());
    assertFalse(announced.isVisible());
    assertTrue(managementOpen);
    assertTrue(flights.isEmpty());
  }

  @Test
  void aWatchThatCannotBeServedLeavesTheOneUnderWay() {
    MissionEntry relay = ready("Relay");
    MissionEntry draft = add("Draft", MissionStatus.DRAFT);

    watch.start(relay.id());
    watch.start(draft.id());
    drawn.set(true);
    watch.update();

    assertEquals(List.of(new FollowedObject.Primary(relay.id())), flights);
  }

  @Test
  void theMissionIsShownAndFollowedWhileTheOthersStayShown() {
    MissionEntry followed = ready("Followed");
    followed.setVisible(true);
    context.missionContext().setTelemetryFocusMissionId(followed.id());
    MissionEntry watched = ready("Watched");

    watch.start(watched.id());

    assertTrue(watched.isVisible());
    assertEquals(watched.id(), context.missionContext().getTelemetryFocusMissionId());
    assertTrue(followed.isVisible());
  }

  @Test
  void bothMissionWindowsReopenAndTheTelemetryComesToTheFront() {
    MissionEntry mission = ready("Relay");
    context.displaySettings().setTelemetryVisible(false);
    context.displaySettings().setMissionTimelineVisible(false);

    watch.start(mission.id());

    assertTrue(context.displaySettings().isTelemetryVisible());
    assertTrue(context.displaySettings().isMissionTimelineVisible());
    assertEquals(
        depths.values().stream().max(Float::compare).orElseThrow(),
        depths.get(HudWindow.TELEMETRY));
  }

  @Test
  void theManagementWindowIsClosed() {
    MissionEntry mission = ready("Relay");

    watch.start(mission.id());

    assertFalse(managementOpen);
  }

  // ---------------------------------------------------------------------------------------------
  // Camera
  // ---------------------------------------------------------------------------------------------

  @Test
  void theCameraIsSentOnALaterFrameOnceTheMissionIsDrawn() {
    MissionEntry mission = ready("Relay");
    drawn.set(true);

    watch.start(mission.id());
    assertTrue(flights.isEmpty());

    drawn.set(false);
    watch.update();
    assertTrue(flights.isEmpty());

    drawn.set(true);
    watch.update();
    watch.update();
    assertEquals(List.of(new FollowedObject.Primary(mission.id())), flights);
  }

  @Test
  void aCameraFlightUnderWayIsWaitedFor() {
    MissionEntry mission = ready("Relay");
    drawn.set(true);
    cameraBusy.set(true);

    watch.start(mission.id());
    watch.update();
    assertTrue(flights.isEmpty());

    cameraBusy.set(false);
    watch.update();
    assertEquals(List.of(new FollowedObject.Primary(mission.id())), flights);
  }

  @Test
  void aMissionThatStopsBeingReadyIsGivenUp() {
    MissionEntry mission = ready("Relay");
    cameraBusy.set(true);
    drawn.set(true);
    watch.start(mission.id());

    mission.mission().setStatus(MissionStatus.COMPUTING);
    watch.update();
    mission.mission().setStatus(MissionStatus.READY);
    cameraBusy.set(false);
    watch.update();

    assertTrue(flights.isEmpty());
  }

  @Test
  void theLastWatchWins() {
    MissionEntry first = ready("First");
    MissionEntry second = ready("Second");
    drawn.set(true);

    watch.start(first.id());
    watch.start(second.id());
    watch.update();

    assertEquals(List.of(new FollowedObject.Primary(second.id())), flights);
  }

  // ---------------------------------------------------------------------------------------------
  // Fixtures
  // ---------------------------------------------------------------------------------------------

  private void register(String name, BooleanSupplier open, Runnable closeAction) {
    context
        .hudWindows()
        .register(
            new HudWindow(
                name, open, () -> SOMEWHERE, () -> {}, z -> depths.put(name, z), closeAction));
  }

  private void clockAt(AbsoluteDate date, double speed, boolean playing) {
    clock.seek(date);
    clock.setSpeed(speed);
    clock.setPlaying(playing);
  }

  private MissionEntry ready(String name) {
    MissionEntry entry = add(name, MissionStatus.READY);
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    return entry;
  }

  private MissionEntry add(String name, MissionStatus status) {
    Mission mission = new StubMission(name);
    mission.setStatus(status);
    MissionEntry entry = new MissionEntry(mission);
    context.missionContext().addMission(entry);
    return entry;
  }

  /** Only a name and a status: "Watch" never asks a mission to fly. */
  private static final class StubMission extends Mission {
    StubMission(String name) {
      super(name, null, null, null);
    }

    @Override
    public SpacecraftState getInitialState(AbsoluteDate initialDate) {
      throw new UnsupportedOperationException("Stub mission has no propagation");
    }
  }
}
