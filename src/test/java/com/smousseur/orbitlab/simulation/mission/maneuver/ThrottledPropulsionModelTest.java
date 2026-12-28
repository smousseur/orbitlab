package com.smousseur.orbitlab.simulation.mission.maneuver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.flight.DragContext;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.flight.StandardAtmosphere;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.bodies.GeodeticPoint;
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

  private static FlightContext inAir;

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
    inAir =
        FlightContext.earth()
            .withDrag(
                new DragContext(new AerodynamicProperties(10.0, 0.4), AtmosphereModel.NRLMSISE));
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

  /**
   * The pressure on the nozzle is thrust that is not there, for a propellant burnt all the same.
   */
  @Test
  void theAirTakesThrustAndNoPropellant() {
    PropulsionSystem propulsion = new PropulsionSystem(300.0, THRUST, 0.05);
    ThrottledPropulsionModel engine = engine(propulsion, inAir);
    SpacecraftState onThePad = stateAt(50.0, 250.0, onTheGround(Math.toRadians(45.0)));

    assertEquals(THRUST - 0.05 * 101_325.0, engine.getThrustVector(onThePad).getX(), 1.0);
    assertEquals(engine.getFlowRate(), engine.getFlowRate(onThePad), 0.0);
    assertEquals(THRUST, engine.getThrustVector(stateAt(50.0, 250.0)).getX(), 1e-8);
  }

  /** At 45 degrees the ground is 11 km closer to the centre than at the equator. */
  @Test
  void theAirThinsWithTheAltitudeAboveTheEllipsoid() {
    PropulsionSystem propulsion = new PropulsionSystem(300.0, THRUST, 0.05);
    SpacecraftState climbing = stateAt(50.0, 250.0, above(Math.toRadians(45.0), 5_000.0));

    double pressed = 0.05 * StandardAtmosphere.pressure(5_000.0);
    assertEquals(THRUST - pressed, engine(propulsion, inAir).getThrustVector(climbing).getX(), 1.0);
  }

  @Test
  void withoutAnAtmosphereTheNozzlePushesAsInVacuum() {
    PropulsionSystem propulsion = new PropulsionSystem(300.0, THRUST, 0.05);
    ThrottledPropulsionModel engine = engine(propulsion, FlightContext.earth());

    SpacecraftState onThePad = stateAt(50.0, 250.0, onTheGround(0.0));
    assertEquals(THRUST, engine.getThrustVector(onThePad).getX(), 0.0);
  }

  @Test
  void aSolidPushesAndBurnsAlongItsCurve() {
    PropulsionSystem solid =
        PropulsionSystem.solid(
            300.0, 6_000.0, 0.0, new ThrustCurve(new double[][] {{0, 2}, {600, 0}}));

    assertPushes(1.5, engine(solid, inAir), stateAt(150.0, 4_000.0));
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
    return engine(new PropulsionSystem(300.0, THRUST), program, inAir);
  }

  private static ThrottledPropulsionModel engine(
      PropulsionSystem propulsion, FlightContext context) {
    return engine(propulsion, ThrottleProgram.FULL_THRUST, context);
  }

  private static ThrottledPropulsionModel engine(
      PropulsionSystem propulsion, ThrottleProgram program, FlightContext context) {
    LaunchVehicle stage = new LaunchVehicle(100.0, 6_000.0, propulsion);
    return new ThrottledPropulsionModel(
        new ActiveStageInfo(0, stage, 0.0, 0.0, StageRole.CORE, program),
        LIFTOFF,
        context,
        "engine");
  }

  private static Vector3D onTheGround(double latitude) {
    return above(latitude, 0.0);
  }

  private static Vector3D above(double latitude, double altitude) {
    return GravitationalContext.earth()
        .shape()
        .transform(new GeodeticPoint(latitude, 0.0, altitude));
  }

  private static SpacecraftState stateAt(double seconds, double mass) {
    return stateAt(seconds, mass, new Vector3D(7.0e6, 0, 0));
  }

  private static SpacecraftState stateAt(double seconds, double mass, Vector3D position) {
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(position, new Vector3D(0, 7_500, 0)),
                OrekitService.get().gcrf(),
                LIFTOFF.shiftedBy(seconds),
                Constants.WGS84_EARTH_MU))
        .withMass(mass);
  }
}
