package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;

/**
 * An ascent flown on engines its launcher holds back. Every jettison is dated before the ascent is
 * flown, from a burn duration that is integrated apart: a stage dropped too early leaves propellant
 * behind, one dropped too late is carried empty.
 */
class ThrottledAscentTest {

  /** Low enough a limit to be reached by the block as well as by the core alone. */
  private static final ThrottleProgram PROGRAM = new ThrottleProgram(0.7, 37.0, 82.0, 3.0);

  private static final double JUST_BEFORE = 0.05;

  private static Mission mission;
  private static GravityTurnFirstBurnStage blockBurn;
  private static SpacecraftState turnEntry;

  @BeforeAll
  static void climbVertically() {
    OrekitService.get().initialize();
    mission =
        new EarthOrbitMission(
            "throttled",
            LaunchConfiguration.fullyLoaded(throttled(), Spacecraft.LEGACY),
            400_000.0);
    SpacecraftState pad = mission.getInitialState(AbsoluteDate.J2000_EPOCH);
    mission.setCurrentState(pad);
    turnEntry = mission.getStages().getFirst().propagateStandalone(pad, mission);
    blockBurn = stage(GravityTurnFirstBurnStage.class);
    blockBurn.applyOptimization(
        new OptimizationResult(new double[] {400.0, 1.0}, 0.0, turnEntry, 1, turnEntry));
  }

  @Test
  void theBoostersRunDryWhenTheScheduleDropsThem() {
    NumericalPropagator propagator = propagatorOf(blockBurn, turnEntry);
    AscentPlan plan = planOf(blockBurn);

    assertRunsDryAt(plan.jettisonDate(), plan.firstStage(), propagator);
  }

  @Test
  void theCoreRunsDryWhenTheScheduleDropsIt() {
    GravityTurnCoreBurnStage coreBurn = stage(GravityTurnCoreBurnStage.class);
    List<MissionStage> stages = mission.getStages();
    List<MissionStage> before = stages.subList(stages.indexOf(blockBurn), stages.indexOf(coreBurn));
    SpacecraftState coreEntry = StageChainRunner.plain().run(before, turnEntry, mission);
    NumericalPropagator propagator = propagatorOf(coreBurn, coreEntry);
    AscentPlan plan = planOf(coreBurn);

    assertRunsDryAt(plan.coreJettisonDate(), plan.coreStage(), propagator);
  }

  private static void assertRunsDryAt(
      AbsoluteDate jettison, ActiveStageInfo stage, NumericalPropagator propagator) {
    double floor = stage.depletionFloor();
    double before = propagator.propagate(jettison.shiftedBy(-JUST_BEFORE)).getMass() - floor;
    double after = propagator.propagate(jettison).getMass() - floor;

    double flow = 3.0 * floor / stage.propulsion().isp();
    assertEquals(flow * JUST_BEFORE, before, 0.05 * flow * JUST_BEFORE, "still burning before");
    assertTrue(after < 1.0, () -> "left in the tanks: " + after + " kg");
  }

  private static NumericalPropagator propagatorOf(MissionStage stage, SpacecraftState entry) {
    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(
                FlightContext.earth(), stage.maxStepSeconds(entry, mission));
    propagator.setInitialState(entry);
    stage.configure(propagator, mission);
    return propagator;
  }

  private static AscentPlan planOf(GravityTurnBurnStage stage) {
    return stage.planRef.require(stage.getName());
  }

  private static <T extends MissionStage> T stage(Class<T> type) {
    return mission.getStages().stream()
        .filter(type::isInstance)
        .map(type::cast)
        .findFirst()
        .orElseThrow();
  }

  private static LauncherModel throttled() {
    AscentProfile profile = Launchers.FALCON_HEAVY.ascentProfile();
    return new LauncherModel(
        "FALCON_HEAVY_THROTTLED",
        "Falcon Heavy with a throttle program of its own",
        Launchers.FALCON_HEAVY.stages(),
        new AscentProfile(
            profile.verticalAscentDuration(),
            profile.pitchKickAngleDeg(),
            profile.interstageCoastDuration(),
            profile.coreThrottle(),
            profile.dragHandoffAngleDeg(),
            profile.maxDynamicPressure(),
            PROGRAM));
  }
}
