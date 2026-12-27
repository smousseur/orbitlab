package com.smousseur.orbitlab.simulation.mission.stage;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.operation.ParkingAscentMission;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;
import org.orekit.utils.TimeStampedPVCoordinates;

/**
 * Guard on the raising-Hohmann geometry the stage assumes. An entry state whose apoapsis already
 * sits above the target needs a retrograde burn, which {@code Physics.computeBurnDuration} turns
 * into a <em>negative</em> duration — the propagator then gets a maneuver ending before it starts
 * and the plan predicts a mass gain. Observed on the I7 GEO loop at λ=0.3 (ΔV1 = −57 m/s, dt1 =
 * −0.61 s), where the burns silently did nothing.
 */
class AnalyticParkingInsertionStageTest {

  private static final double TARGET_ALTITUDE = 400_000.0;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  private static Mission missionWith(Vehicle vehicle) {
    return new Mission("parking insertion test", vehicle, List.of(), null) {
      @Override
      public SpacecraftState getInitialState(AbsoluteDate initialDate) {
        return null;
      }
    };
  }

  /** Circular orbit at {@code altitude} — the entry radius is what drives the burn signs. */
  private static SpacecraftState circularStateAt(double altitude, double mass) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude;
    double v = Math.sqrt(Constants.WGS84_EARTH_MU / r);
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(0, v, 0)),
                OrekitService.get().gcrf(),
                AbsoluteDate.J2000_EPOCH,
                Constants.WGS84_EARTH_MU))
        .withMass(mass);
  }

  /**
   * A state at {@code altitude} with an explicit radial and tangential velocity — the off-periapsis
   * hand-off the circular fixtures above cannot express. Position on +X, velocity in the XY plane,
   * so {@code vRad} points radially out (+X) and {@code vTan} is prograde (+Y).
   */
  private static SpacecraftState stateAt(double altitude, double vRad, double vTan, double mass) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude;
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(vRad, vTan, 0)),
                OrekitService.get().gcrf(),
                AbsoluteDate.J2000_EPOCH,
                Constants.WGS84_EARTH_MU))
        .withMass(mass);
  }

  private static double periapsisKm(SpacecraftState state) {
    KeplerianOrbit orbit = new KeplerianOrbit(state.getOrbit());
    return (orbit.getA() * (1 - orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS) / 1000.0;
  }

  private static double apoapsisKm(SpacecraftState state) {
    KeplerianOrbit orbit = new KeplerianOrbit(state.getOrbit());
    return (orbit.getA() * (1 + orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS) / 1000.0;
  }

  private static VehicleStack stack() {
    LaunchVehicle upperStage =
        new LaunchVehicle(4_000, 107_500, 12_000, new PropulsionSystem(348, 981_000));
    Spacecraft payload = new Spacecraft(2_000, 2_000, 0, new PropulsionSystem(320, 400));
    return new VehicleStack(List.of(upperStage, payload));
  }

  /**
   * <b>This used to be a refusal, and it is now a flight.</b> An entry above the target needs burn
   * 1 to brake rather than push, and the stage refused it because negating a burn taken at the
   * entry point drops the periapsis underground — measured, on the Falcon Heavy lunar cells, as an
   * integrator that gives up at its minimum step. The descending plan takes both burns to an apsis
   * instead, which flies this geometry and the sub-orbital one with the same arithmetic.
   *
   * <p>Entering on a 600 km circle for a 400 km target, that means: brake at 600 to put the
   * periapsis on the target, coast half a transfer period, brake again at 400 to circularize. Two
   * retrograde burns, and the mission arrives at its parking orbit instead of being refused.
   */
  @Test
  void entryAboveTarget_fliesADescendingPlanToTheTarget() {
    VehicleStack stack = stack();
    SpacecraftState tooHigh = circularStateAt(600_000, stack.getMass());
    AnalyticParkingInsertionStage stage =
        new AnalyticParkingInsertionStage("Parking", TARGET_ALTITUDE);

    SpacecraftState arrived = stage.propagateStandalone(tooHigh, missionWith(stack));

    KeplerianOrbit orbit = new KeplerianOrbit(arrived.getOrbit());
    double perigee = orbit.getA() * (1 - orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    double apogee = orbit.getA() * (1 + orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    // 28 km is the repository's own insertion bar, ORBIT_MARGIN_RATIO = 7 % of the target. The
    // flight lands 18.6 km low on both apsides, which is what two finite braking burns at 981 kN
    // cost against the impulsive plan — inside the bar, and not pretended to be exact.
    double bar = 0.07 * TARGET_ALTITUDE;
    assertEquals(TARGET_ALTITUDE, perigee, bar, "perigee on the target");
    assertEquals(TARGET_ALTITUDE, apogee, bar, "apogee on the target");
    assertTrue(
        arrived.getMass() < stack.getMass(), "the two braking burns must have spent propellant");
  }

  /**
   * <b>How far the descending plan widened this stage, stated because it is wider than the lunar
   * cells needed.</b> A target well below the entry is flown too — a 600 km circle brought down to
   * 150 km — because the plan asks only that an apoapsis exist, and a descent satisfies that as
   * readily as a sub-orbital hand-over does. The stage is shared by the GEO and both lunar chains,
   * so this is a deliberate scope note rather than a discovered capability.
   *
   * <p>The refusal it replaced is therefore gone, and the two that remain reachable are below: a
   * plan the propellant cannot fly, and a parking orbit too low to hold.
   */
  @Test
  void aTargetFarBelowTheEntryIsFlownAsADescentToo() {
    VehicleStack stack = stack();
    AnalyticParkingInsertionStage stage = new AnalyticParkingInsertionStage("Parking", 150_000.0);
    SpacecraftState wayAbove = circularStateAt(600_000, stack.getMass());

    SpacecraftState arrived = stage.propagateStandalone(wayAbove, missionWith(stack));

    KeplerianOrbit orbit = new KeplerianOrbit(arrived.getOrbit());
    double perigee = orbit.getA() * (1 - orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    assertTrue(perigee < 200_000.0, () -> "the descent must reach low, got " + perigee + " m");
    assertTrue(arrived.getMass() < stack.getMass(), "and it must spend propellant doing it");
  }

  /**
   * Capability sibling of the test above. The geometry is nominal — entry below the target, both
   * burns prograde — but the active stage sits exactly on its dry mass, so {@code
   * Physics.computeBurnDurationCapped} caps both burns to 0 s while the plan still asks for real
   * ΔV. Before the guard, the stage flew that plan: a 2 666 s ballistic coast from a sub-orbital
   * state, i.e. a re-entry no detector on this chain stops, on which the integrator's step control
   * collapses and the propagation never returns. Observed on the I7 GEO multi-stage sweep at {@code
   * λ(S1) = 0.3}, where it hung for four hours instead of reporting an infeasible λ in seconds.
   */
  @Test
  void depletedStage_refusesThePlanInsteadOfFlyingZeroLengthBurns() {
    VehicleStack stack = stack();
    // Upper stage dry (4 t) + payload (2 t): the mass the DepletionGuard leaves behind when the
    // ascent has burnt the stage out. resolveActiveStage reads 0 kg of propellant aboard.
    SpacecraftState dry = circularStateAt(200_000, stack.dryMass());
    AnalyticParkingInsertionStage stage =
        new AnalyticParkingInsertionStage("Parking", TARGET_ALTITUDE);

    OrbitlabException thrown =
        assertThrows(
            OrbitlabException.class, () -> stage.propagateStandalone(dry, missionWith(stack)));

    assertTrue(
        thrown.getMessage().contains("out of reach"),
        () -> "message must name the cause, got: " + thrown.getMessage());
    assertTrue(
        thrown.getMessage().contains("Parking"),
        () -> "message must name the stage, got: " + thrown.getMessage());
    assertFalse(
        thrown.getMessage().contains("retrograde"),
        () -> "the geometry is sound here; this is a capability limit: " + thrown.getMessage());
  }

  @Test
  void entryBelowTarget_plansAProgradeInsertion() {
    VehicleStack stack = stack();
    // Entering at 200 km for a 400 km target: both burns are prograde (burn 1 ≈ +58 m/s).
    SpacecraftState nominal = circularStateAt(200_000, stack.getMass());
    AnalyticParkingInsertionStage stage =
        new AnalyticParkingInsertionStage("Parking", TARGET_ALTITUDE);

    SpacecraftState afterInsertion = stage.propagateStandalone(nominal, missionWith(stack));

    assertTrue(
        afterInsertion.getMass() < nominal.getMass(),
        "a prograde insertion must consume propellant, never gain mass");
    assertTrue(
        afterInsertion.getDate().durationFrom(nominal.getDate()) > 0,
        "the plan must advance time through the transfer coast");
  }

  /**
   * The off-periapsis hand-off the circular fixtures above cannot express, and the flaw it hides
   * (BUG-26). The GEO gravity turn hands off still climbing — FPA 6.83° (vRad 886.8, vTan 7400.8)
   * at 99 km — on an orbit whose apogee (~428 km) already exceeds the 400 km target but whose
   * perigee is sub-surface (~-1378 km). The branch decision is taken on {@code vTransferPerigee −
   * |v|}, which reads that climbing state as a periapsis: it comes out positive, the raising branch
   * burns prograde at the entry, and the parking orbit it leaves is itself sub-orbital (perigee
   * well below the surface). The coast that then flies it re-enters, and under drag the downstream
   * planning propagation collapses at the integrator's minimum step. The branch must be chosen on
   * the orbit's <em>actual</em> apogee, not on a periapsis assumption.
   */
  @Test
  void climbingHandoffWithApogeeAboveTarget_reachesASustainableParkingOrbit() {
    VehicleStack stack = stack();
    SpacecraftState handoff = stateAt(99_376, 886.8, 7400.8, stack.getMass());
    AnalyticParkingInsertionStage stage =
        new AnalyticParkingInsertionStage("Parking", TARGET_ALTITUDE);

    SpacecraftState parked = stage.propagateStandalone(handoff, missionWith(stack));

    KeplerianOrbit orbit = new KeplerianOrbit(parked.getOrbit());
    double perigee = orbit.getA() * (1 - orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    assertTrue(
        perigee > 100_000,
        () ->
            "the parking orbit must be sustainable (perigee well above the surface), not the "
                + "sub-orbital ellipse the raising branch leaves; got perigee "
                + Math.round(perigee / 1000.0)
                + " km");
    assertTrue(
        parked.getMass() < stack.getMass(), "the insertion burns must have spent propellant");
  }

  /**
   * <b>A hand-over still climbing at 6 or 7 degrees, whichever side of the target it peaks on.</b>
   * The three states the Falcon Heavy hands its insertion from Kourou when it is asked for a
   * parking orbit at 550, 600 and 1 000 km. The ascent aims its apoapsis at the target, so on which
   * side it lands is a matter of kilometres, and each side used to go wrong its own way:
   *
   * <ul>
   *   <li>550 km: the osculating apoapsis is 555 km and the flown one 549.6 km, so the plan was
   *       chosen on the first and refused on the second;
   *   <li>600 km: the apoapsis is 2 km short, so the insertion burned at once, as if at a
   *       periapsis, and left −157 × 1 342 km;
   *   <li>1 000 km: the same burn left 247 × 1 728 km, which the rest of the mission flew from
   *       without a word.
   * </ul>
   */
  @ParameterizedTest(name = "{0} km")
  @CsvSource({
    "550, 99446, 889.4, 7576.5",
    "600, 99345, 889.0, 7621.3",
    "1000, 99550, 896.8, 7818.0"
  })
  void aHandOverStillClimbingParksOnItsTarget(
      double targetKm, double altitude, double vRad, double vTan) {
    VehicleStack stack = stack();
    SpacecraftState handOver = stateAt(altitude, vRad, vTan, stack.getMass());
    AnalyticParkingInsertionStage stage =
        new AnalyticParkingInsertionStage("Parking", targetKm * 1000.0);

    SpacecraftState parked = stage.propagateStandalone(handOver, missionWith(stack));

    double bar = 0.07 * targetKm;
    assertEquals(targetKm, periapsisKm(parked), bar, "periapsis on the target");
    assertEquals(targetKm, apoapsisKm(parked), bar, "apoapsis on the target");
  }

  /**
   * <b>A hand-over close enough to its periapsis keeps burning at once.</b> The state the Ariane 64
   * hands its insertion on the medium Earth orbit mission from Canaveral: 1.3 degrees of climb, and
   * a first burn that leaves a periapsis of 178 km. Waiting for the apoapsis would fly it too, but
   * would move every Ariane mission that parks; what tells the two plans apart is that this one
   * takes half a revolution, and the other waits for the apoapsis first.
   */
  @Test
  void aHandOverNearItsPeriapsisStillBurnsAtOnce() {
    VehicleStack stack = stack();
    SpacecraftState handOver = stateAt(289_547, 179.2, 7648.5, stack.getMass());
    AnalyticParkingInsertionStage stage =
        new AnalyticParkingInsertionStage("Parking", TARGET_ALTITUDE);

    SpacecraftState parked = stage.propagateStandalone(handOver, missionWith(stack));

    double revolutions =
        parked.getDate().durationFrom(handOver.getDate()) / parked.getOrbit().getKeplerianPeriod();
    assertEquals(0.5, revolutions, 0.02, "a burn at the entry, then half a revolution");
  }

  /**
   * <b>A hand-over on top of an arc that falls back to the ground.</b> The states the Ariane 64
   * hands its insertion on the medium Earth orbit mission from its five sites, once its upper stage
   * leaves full: 1 700 to 2 100 m/s short of an orbit, level or already falling. The apoapsis is
   * where the vehicle stands or just behind it, so waiting for the next one flies the re-entry; the
   * insertion has to burn at once. From Vandenberg that search did not even return: the atmosphere
   * model throws on the way down.
   *
   * <p>The last two rows move the first state to either side of the second under which the search
   * takes an apoapsis for the one the vehicle has just left.
   */
  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "Kourou, 462032, 0.033, 6981.3, 31493",
    "Canaveral, 455600, -9.3, 7067.7, 30881",
    "Tanegashima, 448576, -17.4, 7149.6, 30457",
    "Vandenberg, 436379, -27.4, 7267.5, 29882",
    "Baikonur, 419105, -35.5, 7418.8, 29124",
    "just under a second to climb, 462032, 1.2, 6981.3, 31493",
    "just over a second to climb, 462032, 1.8, 6981.3, 31493"
  })
  void aHandOverOnTopOfAFallingArcBurnsAtOnce(
      String handOverName, double altitude, double vRad, double vTan, double mass) {
    AerodynamicProperties ariane = new AerodynamicProperties(22.9, 2.2);
    VehicleStack stack =
        new VehicleStack(
            List.of(
                new LaunchVehicle(
                    6_000, 31_000, 31_000, new PropulsionSystem(457, 180_000), ariane),
                new Spacecraft(2_000, 2_000, 1_241, new PropulsionSystem(320, 400), ariane)));
    Mission mission = missionWith(stack);
    mission.setAtmosphere(AtmosphereModel.NRLMSISE);
    SpacecraftState handOver = stateAt(altitude, vRad, vTan, mass);
    AnalyticParkingInsertionStage stage =
        new AnalyticParkingInsertionStage("Parking", TARGET_ALTITUDE);

    SpacecraftState parked = stage.propagateStandalone(handOver, mission);

    double bar = 0.07 * TARGET_ALTITUDE / 1000.0;
    assertEquals(TARGET_ALTITUDE / 1000.0, periapsisKm(parked), bar, "periapsis on the target");
    assertEquals(TARGET_ALTITUDE / 1000.0, apoapsisKm(parked), bar, "apoapsis on the target");
  }

  /**
   * A parking orbit that dips into the atmosphere is refused here, by name. The stage used to hand
   * it over, and the mission failed one or two stages later on the integrator's minimum step, which
   * says nothing of the insertion.
   */
  @Test
  void aParkingOrbitTooLowToHoldIsRefused() {
    VehicleStack stack = stack();
    AnalyticParkingInsertionStage stage = new AnalyticParkingInsertionStage("Parking", 90_000.0);
    SpacecraftState wayAbove = circularStateAt(600_000, stack.getMass());

    OrbitlabException thrown =
        assertThrows(
            OrbitlabException.class, () -> stage.propagateStandalone(wayAbove, missionWith(stack)));

    assertTrue(
        thrown.getMessage().contains("Parking") && thrown.getMessage().contains("periapsis"),
        () -> "message must name the stage and the cause, got: " + thrown.getMessage());
  }

  /**
   * <b>A hand-over whose apoapsis search flew on into the atmosphere.</b> The state the Falcon
   * Heavy lunar ascent lifting off from Canaveral at 2026-10-09T09:57:11Z hands its insertion,
   * recorded at full precision: 99.4 km up and still climbing, to an apoapsis of 428.6 km reached
   * 686.6 s later. The descending plan brakes there, so it searches for that apoapsis; a search
   * that keeps flying past it flies the re-entry that follows, and on this one NRLMSISE00 throws
   * before the coast ends. Its neighbouring dates hand over the same way and park — so must this
   * one.
   */
  @Test
  void aHandOverWhoseApoapsisSearchFliesIntoTheAtmosphereStillParks() {
    MissionSpec.LunarOrbit spec =
        (MissionSpec.LunarOrbit)
            MissionFactory.specFromWizardValues(canaveralLunarOrbiter(), MissionType.LUNAR_ORBIT);
    ParkingAscentMission mission =
        new ParkingAscentMission(
            "hand-over",
            spec.configuration(),
            spec.parkingAltitude(),
            spec.latitude(),
            spec.longitude(),
            spec.altitude(),
            LaunchPlane.dueEast(spec.latitude()));
    mission.setAtmosphere(spec.atmosphere());
    AnalyticParkingInsertionStage insertion =
        mission.getStages().stream()
            .filter(AnalyticParkingInsertionStage.class::isInstance)
            .map(AnalyticParkingInsertionStage.class::cast)
            .findFirst()
            .orElseThrow();
    SpacecraftState handOver =
        new SpacecraftState(
                new CartesianOrbit(
                    new TimeStampedPVCoordinates(
                        new AbsoluteDate(
                            "2026-10-09T10:00:14.437157740779298368Z", TimeScalesFactory.getUTC()),
                        new Vector3D(-73782.7125245034, 5701621.533842627, 3073150.7288524527),
                        new Vector3D(-7349.5547727345875, 848.7651958881276, 210.79567451595983)),
                    OrekitService.get().gcrf(),
                    Constants.WGS84_EARTH_MU))
            .withMass(24470.14669829041);

    SpacecraftState parked = insertion.propagateStandalone(handOver, mission);

    KeplerianOrbit orbit = new KeplerianOrbit(parked.getOrbit());
    double perigee = orbit.getA() * (1 - orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    double apogee = orbit.getA() * (1 + orbit.getE()) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    double bar = 0.07 * spec.parkingAltitude();
    assertEquals(spec.parkingAltitude(), perigee, bar, "perigee on the parking altitude");
    assertEquals(spec.parkingAltitude(), apogee, bar, "apogee on the parking altitude");
  }

  private static Map<String, Object> canaveralLunarOrbiter() {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", "hand-over");
    values.put("LAUNCH_SITE_LAT", 28.562);
    values.put("LAUNCH_SITE_LONG", -80.577);
    values.put("LAUNCH_SITE_ALT", 3.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", "LUNAR_ORBITER");
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("LUNAR_ORBIT_ALT", 100.0);
    return values;
  }
}
