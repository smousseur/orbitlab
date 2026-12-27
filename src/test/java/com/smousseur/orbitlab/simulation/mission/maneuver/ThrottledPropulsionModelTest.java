package com.smousseur.orbitlab.simulation.mission.maneuver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/** What the engine of a lower stage pushes and burns while its launcher holds it back. */
class ThrottledPropulsionModelTest {

  private static final double G0 = Constants.G0_STANDARD_GRAVITY;
  private static final double FLOW = 10.0;
  private static final double THRUST = FLOW * 300.0 * G0;
  private static final AbsoluteDate LIFTOFF = AbsoluteDate.J2000_EPOCH;

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void duringTheReductionThrustAndFlowAreReducedTogether() {
    assertPushes(0.7, engine(new ThrottleProgram(0.7, 30.0, 75.0, 6.0)), stateAt(50.0, 4_000.0));
  }

  @Test
  void asTheTanksEmptyTheThrustFollowsTheMass() {
    assertPushes(0.5, engine(new ThrottleProgram(0.7, 30.0, 75.0, 6.0)), stateAt(100.0, 250.0));
  }

  /** To the bit: a launcher declaring no program keeps its flown trajectories. */
  @Test
  void aStageHoldingNothingBackPushesAndBurnsExactlyItsFigures() {
    ThrottledPropulsionModel engine = engine(ThrottleProgram.FULL_THRUST);
    SpacecraftState state = stateAt(50.0, 250.0);

    assertEquals(new Vector3D(THRUST, 0.0, 0.0), engine.getThrustVector(state));
    assertEquals(engine.getFlowRate(), engine.getFlowRate(state), 0.0);
  }

  private static void assertPushes(
      double fraction, ThrottledPropulsionModel engine, SpacecraftState state) {
    double[] parameters = engine.getParameters();
    assertEquals(fraction * THRUST, engine.getThrustVector(state).getX(), 1e-8);
    assertEquals(fraction * THRUST, engine.getThrustVector(state, parameters).getX(), 1e-8);
    assertEquals(-fraction * FLOW, engine.getFlowRate(state), 1e-12);
    assertEquals(-fraction * FLOW, engine.getFlowRate(state, parameters), 1e-12);
  }

  private static ThrottledPropulsionModel engine(ThrottleProgram program) {
    LaunchVehicle stage = new LaunchVehicle(100.0, 6_000.0, new PropulsionSystem(300.0, THRUST));
    return new ThrottledPropulsionModel(
        new ActiveStageInfo(0, stage, 0.0, 0.0, StageRole.CORE, program), LIFTOFF, "engine");
  }

  private static SpacecraftState stateAt(double seconds, double mass) {
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(7.0e6, 0, 0), new Vector3D(0, 7_500, 0)),
                OrekitService.get().gcrf(),
                LIFTOFF.shiftedBy(seconds),
                Constants.WGS84_EARTH_MU))
        .withMass(mass);
  }
}
