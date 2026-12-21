package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
