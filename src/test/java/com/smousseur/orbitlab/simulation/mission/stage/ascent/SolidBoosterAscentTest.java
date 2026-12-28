package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageModel;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;

/** An ascent flown on solids, from the start of their thrust curve on the pad to its end. */
class SolidBoosterAscentTest {

  private static final double GROUND_PRESSURE = 101_325.0;

  /** What the engines do not burn on the pad: they are lit a millisecond after the clock starts. */
  private static final double LATE_IGNITION = 10.0;

  private static final PropulsionSystem BOOSTERS =
      Launchers.ARIANE_64.stages().getFirst().propulsion();
  private static final StageModel CORE = Launchers.ARIANE_64.stages().get(1);

  private static Mission mission;
  private static SpacecraftState pad;
  private static SpacecraftState turnEntry;

  @BeforeAll
  static void climbVertically() {
    OrekitService.get().initialize();
    mission =
        new EarthOrbitMission(
            "solids",
            LaunchConfiguration.fullyLoaded(Launchers.ARIANE_64, Spacecraft.LEGACY),
            400_000.0);
    mission.setAtmosphere(AtmosphereModel.NRLMSISE);
    pad = mission.getInitialState(AbsoluteDate.J2000_EPOCH);
    mission.setCurrentState(pad);
    turnEntry = mission.getStages().getFirst().propagateStandalone(pad, mission);
  }

  @Test
  void theVerticalClimbBurnsWhatTheCurveBurns() {
    double seconds = turnEntry.getDate().durationFrom(pad.getDate());

    assertEquals(burntAfter(seconds), pad.getMass() - turnEntry.getMass(), LATE_IGNITION);
  }

  @Test
  void theVerticalClimbPushesAgainstTheAir() {
    double seconds = turnEntry.getDate().durationFrom(pad.getDate());
    double step = 0.01;
    double speed = 0.0;
    for (double t = 0.5 * step; t < seconds; t += step) {
      double thrust =
          BOOSTERS.thrust() * BOOSTERS.profile().thrustLevel(t)
              + CORE.propulsion().thrust()
              - (BOOSTERS.nozzleExitArea() + CORE.propulsion().nozzleExitArea()) * GROUND_PRESSURE;
      speed += (thrust / (pad.getMass() - burntAfter(t)) - 9.80) * step;
    }

    Vector3D up = turnEntry.getPosition().normalize();
    assertEquals(speed, turnEntry.getPVCoordinates().getVelocity().dotProduct(up), 0.02 * speed);
  }

  /**
   * The boosters are dropped at the end of their curve, with the core still burning beside them.
   */
  @Test
  void theBoostersRunDryWhenTheScheduleDropsThem() {
    GravityTurnFirstBurnStage blockBurn =
        mission.getStages().stream()
            .filter(GravityTurnFirstBurnStage.class::isInstance)
            .map(GravityTurnFirstBurnStage.class::cast)
            .findFirst()
            .orElseThrow();
    blockBurn.applyOptimization(
        new OptimizationResult(new double[] {400.0, 0.45, 0.75}, 0.0, turnEntry, 1, turnEntry));
    NumericalPropagator propagator = propagatorOf(blockBurn);
    AscentPlan plan = blockBurn.planRef.require(blockBurn.getName());
    double floor = plan.firstStage().depletionFloor();

    double tenSecondsBefore =
        propagator.propagate(plan.jettisonDate().shiftedBy(-10.0)).getMass() - floor;
    double after = propagator.propagate(plan.jettisonDate()).getMass() - floor;

    assertEquals(140.0, plan.jettisonDate().durationFrom(pad.getDate()), 0.05);
    assertTrue(
        tenSecondsBefore > 10.0 * CORE.propulsion().massFlow(),
        () -> "the tail-off is already over: " + tenSecondsBefore + " kg");
    assertTrue(after < LATE_IGNITION, () -> "left in the tanks: " + after + " kg");
  }

  private static double burntAfter(double seconds) {
    return BOOSTERS.massFlow() * BOOSTERS.profile().curve().burnt(seconds)
        + CORE.propulsion().massFlow() * seconds;
  }

  private static NumericalPropagator propagatorOf(MissionStage stage) {
    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(
                stage.flightContext(turnEntry, mission), stage.maxStepSeconds(turnEntry, mission));
    propagator.setInitialState(turnEntry);
    stage.configure(propagator, mission);
    return propagator;
  }
}
