package com.smousseur.orbitlab.simulation.mission.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticApogeeCircularizationStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticGtoInjectionStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticHohmannTransferStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticParkingInsertionStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticPlaneTrimAtNodeStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticTrimBurnStage;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.attitudes.FrameAlignedProvider;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;

/** The step a stage is replayed with: its burn's all along, or its burn's while it burns only. */
class StageStepTest {

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void theStageThatSaysSo_isReplayedWithTheStepsOfACoastUntilItsBurn() {
    assertTrue(longestReplayedStep(true) > 1_000.0);
  }

  @Test
  void anyOtherBurningStage_isReplayedWithItsShortStepAllAlong() {
    assertTrue(longestReplayedStep(false) <= OrekitService.SAFE_MAX_STEP + 1e-6);
  }

  @Test
  void theSixAnalyticStages_sayIt() {
    List<MissionStage> analytic =
        List.of(
            new AnalyticParkingInsertionStage("Parking", 400_000.0),
            new AnalyticGtoInjectionStage("GTO injection", 35_786_000.0),
            new AnalyticApogeeCircularizationStage("Circularization", 35_786_000.0, 0.0),
            new AnalyticHohmannTransferStage("Transfer", 400_000.0, 400_000.0, 0.0),
            new AnalyticTrimBurnStage("Trim", 400_000.0, 0.0),
            new AnalyticPlaneTrimAtNodeStage("Plane trim", 0.0));

    for (MissionStage stage : analytic) {
      assertTrue(stage.stepFollowsBurns(), stage.getName());
    }
  }

  @Test
  void aStageIsSilentByDefault() {
    MissionStage stage =
        new MissionStage("silent") {
          @Override
          public void configure(NumericalPropagator propagator, Mission mission) {
            throw new UnsupportedOperationException("never flown");
          }
        };

    assertFalse(stage.stepFollowsBurns());
  }

  private static double longestReplayedStep(boolean stepFollowsBurns) {
    LateBurn stage = new LateBurn(stepFollowsBurns);
    SpacecraftState perigee = transferOrbit();
    Mission mission = new OneStageMission(perigee, stage);
    mission.setCurrentState(perigee);
    StageLegRunner.StageFlight flight =
        new StageLegRunner(
                null,
                true,
                (s, entry) -> new StageLegRunner.EndDate(s.getConfiguredEndDate(), true))
            .fly(stage, perigee, mission);
    assertTrue(flight.failure() == null, "the stage must fly to its cutoff");
    return stage.longestStep;
  }

  /** Coasts from perigee to apogee, then burns ten minutes. */
  private static final class LateBurn extends MissionStage {
    private static final double IGNITION = 18_925.0;
    private static final double DURATION = 600.0;

    private final boolean stepFollowsBurns;
    private double longestStep;

    private LateBurn(boolean stepFollowsBurns) {
      super("late burn");
      this.stepFollowsBurns = stepFollowsBurns;
    }

    @Override
    public boolean stepFollowsBurns() {
      return stepFollowsBurns;
    }

    @Override
    public void configure(NumericalPropagator propagator, Mission mission) {
      SpacecraftState entry = mission.getCurrentState();
      AbsoluteDate ignition = entry.getDate().shiftedBy(IGNITION);
      Vector3D direction = entry.getPVCoordinates().getVelocity().normalize();
      propagator.addForceModel(
          new ConstantThrustManeuver(
              ignition,
              DURATION,
              30_000.0,
              320.0,
              new FrameAlignedProvider(new Rotation(direction, Vector3D.PLUS_I), entry.getFrame()),
              Vector3D.PLUS_I));
      propagator
          .getMultiplexer()
          .add(
              interpolator ->
                  longestStep =
                      FastMath.max(
                          longestStep,
                          interpolator
                              .getCurrentState()
                              .getDate()
                              .durationFrom(interpolator.getPreviousState().getDate())));
      configuredEndDate = ignition.shiftedBy(DURATION);
    }
  }

  /** A minimal mission: the stage reads nothing else off it. */
  private static final class OneStageMission extends Mission {
    private final SpacecraftState initial;

    private OneStageMission(SpacecraftState initial, MissionStage stage) {
      super("one stage", null, List.of(stage), null);
      this.initial = initial;
    }

    @Override
    public SpacecraftState getInitialState(AbsoluteDate initialDate) {
      return initial;
    }
  }

  private static SpacecraftState transferOrbit() {
    double perigee = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 400e3;
    double apogee = 42_164e3;
    return new SpacecraftState(
            new KeplerianOrbit(
                (perigee + apogee) / 2,
                (apogee - perigee) / (apogee + perigee),
                FastMath.toRadians(28.5),
                0.0,
                0.0,
                0.0,
                PositionAngleType.TRUE,
                OrekitService.get().gcrf(),
                new AbsoluteDate(2026, 12, 24, 0, 0, 0.0, TimeScalesFactory.getUTC()),
                Constants.WGS84_EARTH_MU))
        .withMass(16_000.0);
  }
}
