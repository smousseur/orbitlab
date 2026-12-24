package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitTail;
import com.smousseur.orbitlab.simulation.mission.disposal.DisposalFixtures;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.simulation.mission.stage.CoastingStage;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/** What launching a computation does to a mission, and what is kept of the one that ends. */
class MissionOrchestratorAppStateTest {

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  private ApplicationContext context;
  private MissionOrchestratorAppState state;

  @BeforeEach
  void mountTheState() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    context.setNearCamera(new Camera(1280, 720));
    state = new MissionOrchestratorAppState(context);
    state.initialize(app.getStateManager(), app);
  }

  /** The state is stopped first, so that the computation is asked for and none is started. */
  @Test
  void aLaunchInAnotherModeComputesTheMissionComposedForIt() {
    MissionEntry mission = computed();
    Mission composedInFast = mission.mission();
    mission.chooseOptimizationType(OptimizationType.BALANCED);
    state.cleanup();

    assertThrows(RejectedExecutionException.class, () -> launch(mission));

    assertNotSame(composedInFast, mission.mission());
    assertEquals(OptimizationType.BALANCED, mission.getOptimizationType());
    assertEquals(MissionStatus.COMPUTING, mission.mission().getStatus());
    assertTrue(mission.getEphemeris().isEmpty());
  }

  /** The solutions carry one load, for a launcher of several stages: they are refused at once. */
  @Test
  void aFailedLaunchLeavesNothingOfTheLastResultNorOfItsSolutions() throws InterruptedException {
    MissionEntry mission = computed();
    Map<String, double[]> vectors = new HashMap<>();
    mission.mission().getStages().stream()
        .filter(OptimizableMissionStage.class::isInstance)
        .map(stage -> ((OptimizableMissionStage<?>) stage).optimizationKey())
        .forEach(key -> vectors.put(key, new double[] {1}));
    mission.setPendingSolutions(new MissionSolutions(vectors, new double[] {1}));

    launch(mission);
    for (int i = 0; i < 200 && mission.getLastError().isEmpty(); i++) {
      Thread.sleep(20);
    }
    state.cleanup();

    assertTrue(mission.getLastError().isPresent());
    assertEquals(MissionStatus.FAILED, mission.mission().getStatus());
    assertTrue(mission.getEphemeris().isEmpty());
    assertTrue(mission.getPendingSolutions().isEmpty());
  }

  @Test
  void aStopGivesTheMissionBackAsADraft() throws InterruptedException {
    MissionEntry mission = computed();
    launch(mission);
    awaitUnderWay(mission);
    Mission underWay = mission.mission();

    stop(mission);
    await(() -> mission.mission().getStatus() != MissionStatus.COMPUTING);
    await(() -> mission.getProgress().isEmpty());
    state.cleanup();

    assertEquals(MissionStatus.DRAFT, mission.mission().getStatus());
    assertNotSame(underWay, mission.mission());
    assertTrue(mission.getEphemeris().isEmpty());
    assertTrue(mission.getLastError().isEmpty());
  }

  @Test
  void aMissionWaitingItsTurnStopsAtOnceAndNeverHasIt() throws InterruptedException {
    MissionEntry first = computed();
    MissionEntry second = computed();
    launch(first);
    launch(second);
    awaitUnderWay(first);

    stop(second);

    assertEquals(MissionStatus.DRAFT, second.mission().getStatus());
    assertTrue(second.getProgress().isEmpty());
    assertEquals(MissionStatus.COMPUTING, first.mission().getStatus(), "the other one goes on");

    MissionEntry third = computed();
    launch(third);
    stop(first);
    awaitUnderWay(third);
    state.cleanup();

    assertEquals(MissionStatus.DRAFT, second.mission().getStatus());
  }

  /** Deleted, or replaced by the missions of another workspace. */
  @Test
  void aMissionThatLeavesTheSessionGivesItsTurnToTheNext() throws InterruptedException {
    MissionEntry first = computed();
    MissionEntry second = computed();
    launch(first);
    launch(second);
    awaitUnderWay(first);

    context.missionContext().removeMission(first.id());
    state.update(0.016f);

    awaitUnderWay(second);
    state.cleanup();
  }

  /** The first computation may still be giving up when the second one is asked for. */
  @Test
  void aStoppedMissionCanBeComputedAgainAtOnce() throws InterruptedException {
    MissionEntry mission = computed();
    launch(mission);
    awaitUnderWay(mission);
    stop(mission);
    await(() -> mission.mission().getStatus() == MissionStatus.DRAFT);

    launch(mission);
    awaitUnderWay(mission);

    assertEquals(MissionStatus.COMPUTING, mission.mission().getStatus());
    state.cleanup();
  }

  @Test
  void leavingTheApplicationEndsTheComputationUnderWay() throws InterruptedException {
    MissionEntry mission = computed();
    launch(mission);
    awaitUnderWay(mission);

    state.cleanup();

    await(() -> mission.getProgress().isEmpty());
  }

  @Test
  void aStopThatComesAfterTheEndChangesNothing() {
    MissionEntry mission = computed();
    Mission flown = mission.mission();

    stop(mission);
    state.cleanup();

    assertSame(flown, mission.mission());
    assertEquals(MissionStatus.READY, flown.getStatus());
    assertTrue(mission.getEphemeris().isPresent());
  }

  /**
   * The payload falls to the ground after its horizon, which is flown once the optimizer is done
   * with the mission: its status must not say so before the fall is part of the trajectory.
   */
  @Test
  void aMissionIsReadyOnlyOnceItsTrajectoryIsThere() throws InterruptedException {
    List<String> announced = new CopyOnWriteArrayList<>();
    Deque<MissionEntry> listed = new ArrayDeque<>();
    Mission falling =
        new FallingPayload() {
          @Override
          public void setStatus(MissionStatus status) {
            super.setStatus(status);
            boolean flown = listed.getFirst().getEphemeris().isPresent();
            announced.add(status + (flown ? " with" : " without") + " a trajectory");
          }
        };
    falling.setHorizon(new MissionHorizon.TrailingCoast(60.0));
    falling.setAtmosphere(AtmosphereModel.NRLMSISE);
    MissionEntry mission = new MissionEntry(falling);
    listed.add(mission);
    mission.setScheduledDate(DisposalFixtures.epoch());
    context.missionContext().addMission(mission);

    launch(mission);
    await(() -> mission.getProgress().isEmpty());
    state.cleanup();

    assertEquals(Optional.empty(), mission.getLastError());
    assertEquals(
        List.of("COMPUTING without a trajectory", "READY with a trajectory"),
        announced.stream().distinct().toList());
    assertEquals(StageNames.REENTRY, mission.getEphemeris().orElseThrow().lastPoint().stageName());
  }

  private void stop(MissionEntry mission) {
    context.eventBus().publishMissionAction(mission.id(), EventBus.MissionAction.STOP);
    state.update(0.016f);
  }

  /** Waits for the search itself, past the preparation of the computation. */
  private static void awaitUnderWay(MissionEntry mission) throws InterruptedException {
    await(() -> mission.getProgress().map(p -> p.evaluations() > 0).orElse(false));
  }

  /**
   * The limit only bounds a failure. It is far above what is waited for because the first flight of
   * a JVM pays for reading Orekit's data: nine seconds were measured for a flight of half a second.
   */
  private static void await(BooleanSupplier condition) throws InterruptedException {
    for (int i = 0; i < 6_000 && !condition.getAsBoolean(); i++) {
      Thread.sleep(10);
    }
    assertTrue(condition.getAsBoolean(), "still not so after a minute");
  }

  private MissionEntry computed() {
    MissionEntry mission = mission();
    mission.setEphemeris(SyntheticFlight.overOneMinute());
    mission.mission().setStatus(MissionStatus.READY);
    mission.setVisible(false);
    context.missionContext().addMission(mission);
    return mission;
  }

  private void launch(MissionEntry mission) {
    context.eventBus().publishMissionAction(mission.id(), EventBus.MissionAction.OPTIMIZE);
    state.update(0.016f);
  }

  @Test
  void theLoadsOfAFlightThatWasReplayedAreThoseItWasReplayedWith() {
    MissionEntry mission = mission();
    double[] loads = {400_000, 800_000, 90_000};
    mission.setPendingSolutions(new MissionSolutions(Map.of(), loads));

    assertArrayEquals(loads, MissionOrchestratorAppState.flownLoads(mission, null));
  }

  @Test
  void budgetedLoadsAreNotKept() {
    MissionEntry mission = mission();
    assertEquals(0, MissionOrchestratorAppState.flownLoads(mission, null).length);

    mission.setPendingSolutions(new MissionSolutions(Map.of(), null));
    assertEquals(0, MissionOrchestratorAppState.flownLoads(mission, null).length);
  }

  /**
   * A payload carrying a disposal reserve, on an orbit so low that it falls before its first
   * disposal burn: its tail is the fall alone, the shortest one there is to fly.
   */
  private static class FallingPayload extends Mission {
    private static final Spacecraft PAYLOAD =
        Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(2_000.0, 0, 300.0);

    private FallingPayload() {
      super(
          "Falling payload",
          new VehicleStack(List.of(PAYLOAD)),
          List.of(new CoastingStage(StageNames.TERMINAL_COAST, 60.0)),
          null);
      setDisposalTail(new DeorbitTail());
    }

    @Override
    public SpacecraftState getInitialState(AbsoluteDate initialDate) {
      return DisposalFixtures.orbitState(20_000.0, 400_000.0, 300.0, 2_300.0);
    }
  }

  private static MissionEntry mission() {
    return new MissionEntry(spec());
  }

  private static MissionSpec spec() {
    return MissionSpec.EarthOrbit.dueEast(
        "Launched",
        LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
        400_000.0,
        400_000.0,
        "Kourou",
        5.23,
        -52.77,
        0.0,
        null);
  }
}
