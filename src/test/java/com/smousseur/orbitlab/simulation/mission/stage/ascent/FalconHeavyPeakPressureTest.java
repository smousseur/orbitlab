package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.Physics;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;

/**
 * When the Falcon Heavy of the catalog meets its peak of dynamic pressure. The engines come back to
 * full thrust in air that is still dense: held back too much, the vehicle is then too low and too
 * slow to be past the peak, and the pressure climbs to a second one, higher and some 20 s late.
 *
 * <p>The mass of the upper stage decides it as much as the reduction does, so a heavier launcher
 * brings the second peak back.
 */
class FalconHeavyPeakPressureTest {

  /**
   * The ascent the search retains for 10 t to 400 km from Kourou: its end (s), exponent and hold.
   */
  private static final double[] LOW_ORBIT_TURN = {347.29, 0.5555, 0.8599};

  private static final Spacecraft PAYLOAD =
      new Spacecraft(10_000, 0, new PropulsionSystem(300, 400));

  private static final AscentProfile PROFILE = Launchers.FALCON_HEAVY.ascentProfile();

  private static double peakPressure;
  private static double peakSeconds;

  @BeforeAll
  static void climb() {
    OrekitService.get().initialize();
    Mission mission =
        new EarthOrbitMission(
            "peak", LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, PAYLOAD), 400_000.0);
    mission.setAtmosphere(AtmosphereModel.NRLMSISE);
    SpacecraftState pad = mission.getInitialState(AbsoluteDate.J2000_EPOCH);
    mission.setCurrentState(pad);
    SpacecraftState entry = mission.getStages().getFirst().propagateStandalone(pad, mission);
    GravityTurnFirstBurnStage burn =
        mission.getStages().stream()
            .filter(GravityTurnFirstBurnStage.class::isInstance)
            .map(GravityTurnFirstBurnStage.class::cast)
            .findFirst()
            .orElseThrow();
    burn.applyOptimization(new OptimizationResult(LOW_ORBIT_TURN, 0.0, entry, 1, entry));

    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(
                burn.flightContext(entry, mission), burn.maxStepSeconds(entry, mission));
    propagator.setInitialState(entry);
    burn.configure(propagator, mission);
    Atmosphere air =
        OrekitService.get().atmosphere(AtmosphereModel.NRLMSISE, GravitationalContext.earth());
    propagator
        .getMultiplexer()
        .add(1.0, state -> record(state, pad.getDate(), Physics.dynamicPressure(state, air)));
    propagator.propagate(pad.getDate().shiftedBy(130.0));
  }

  private static void record(SpacecraftState state, AbsoluteDate liftoff, double pressure) {
    if (pressure > peakPressure) {
      peakPressure = pressure;
      peakSeconds = state.getDate().durationFrom(liftoff);
    }
  }

  /** The press kits of two flights date it 66 and 69 s after lift-off. */
  @Test
  void thePeakIsMetWhenTheRealVehicleMeetsIt() {
    assertEquals(67.5, peakSeconds, 5.0);
  }

  @Test
  void thePeakIsPassedWhileTheEnginesAreHeldBack() {
    double reductionEnd = PROFILE.throttle().reductionEnd();

    assertTrue(peakSeconds < reductionEnd, () -> peakSeconds + " s, reduced to " + reductionEnd);
  }

  @Test
  void thePeakStaysWithinWhatTheLauncherStands() {
    assertTrue(peakPressure <= 1.01 * PROFILE.maxDynamicPressure(), () -> peakPressure + " Pa");
  }
}
