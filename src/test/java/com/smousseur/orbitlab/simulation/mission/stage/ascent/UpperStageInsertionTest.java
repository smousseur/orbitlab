package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.operation.EarthOrbitMission;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.optimizer.problems.GravityTurnProblem;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticHohmannTransferStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticParkingInsertionStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticPlaneTrimAtNodeStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/** The propellant an ascent is graded on is the one its upper stage keeps. */
class UpperStageInsertionTest {

  private static final double KOUROU_LAT_DEG = 5.23;
  private static final double KOUROU_LON_DEG = -52.77;
  private static final double TARGET = 400_000.0;
  private static final double MU = Constants.WGS84_EARTH_MU;
  private static final double EARTH_RADIUS = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;

  /** Horizontal speed of a state that falls short of its orbit (m/s). */
  private static final double CLIMB_SPEED = 7_500.0;

  /** An ascent of an Ariane 64 that ends climbing, short of its orbit. */
  private static final double[] ASCENT = {800.0, 0.46, 0.72};

  private static final LaunchPlane POLAR = LaunchPlane.ofDegrees(90.0);

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  /** With the trim of the plane, which a polar mission commands and pays on the upper stage. */
  @Test
  void anAscentIsGradedOnWhatTheStagesOfTheMissionLeave() {
    Mission mission = analytic();
    GravityTurnProblem ascent = ascentOf(mission);
    SpacecraftState handOff = ascent.propagate(ASCENT);

    SpacecraftState delivered = handOff;
    for (MissionStage stage :
        List.of(
            stage(mission, AnalyticHohmannTransferStage.class),
            stage(mission, AnalyticPlaneTrimAtNodeStage.class))) {
      delivered = stage.propagateStandalone(delivered, mission);
    }
    double left =
        delivered.getMass()
            - mission.getVehicle().resolveActiveStage(handOff.getMass()).depletionFloor();

    assertTrue(left > 1_000.0, () -> "the ascent must reach its orbit: " + left);
    assertEquals(-left / 1_000.0, ascent.computeCost(handOff), 1e-9);
  }

  @Test
  void anOrbitOutOfReach_leavesLessThanNothing() {
    Mission mission = analytic();
    double floor = mission.getVehicle().resolveActiveStage(30_000.0).depletionFloor();
    SpacecraftState nearlyDry = circular(200_000.0).withMass(floor + 300.0);

    double left =
        UpperStageInsertion.direct(
                2_000_000.0, 2_000_000.0, LaunchPlane.dueEast(KOUROU_LAT_DEG), KOUROU_LAT_DEG)
            .propellantLeft(nearlyDry, mission);

    assertTrue(left < -10_000.0, () -> "left: " + left);
  }

  /** The upper stage pays for them when it leaves that orbit, after the insertion. */
  @Test
  void aParkingOrbitIsGradedOnceItsDefectsArePaid() {
    Mission mission = analytic();
    SpacecraftState handOff = climbingTo(TARGET);
    double floor = mission.getVehicle().resolveActiveStage(handOff.getMass()).depletionFloor();
    SpacecraftState parked =
        new AnalyticParkingInsertionStage("parking", TARGET, false)
            .propagateStandalone(handOff, mission);
    double defects = ideal(parked);

    double left = UpperStageInsertion.parking(TARGET).propellantLeft(handOff, mission);

    assertTrue(defects > 1.0, () -> "a parking orbit without a defect proves nothing: " + defects);
    double exhaustVelocity = 457.0 * Constants.G0_STANDARD_GRAVITY;
    assertEquals(parked.getMass() * FastMath.exp(-defects / exhaustVelocity) - floor, left, 1e-6);
  }

  // ── Too high to come back from ─────────────────────────────────────────────

  /**
   * Coming back from up there takes hours of coast and more propellant than any ascent that aims
   * right: the climb is worthless, and flying its insertion only costs time.
   */
  @Test
  void aClimbFarAboveItsOrbit_isNotFlownAnyFurther() {
    Mission mission = analytic();
    SpacecraftState tooHigh = risingTo(TARGET + 3_100_000.0);

    for (UpperStageInsertion insertion : List.of(direct(), UpperStageInsertion.parking(TARGET))) {
      assertThrows(OrbitlabException.class, () -> insertion.propellantLeft(tooHigh, mission));
    }
  }

  @Test
  void aClimbThatLeavesTheEarth_isNotFlownAnyFurther() {
    Mission mission = analytic();
    double radius = EARTH_RADIUS + 200_000.0;
    double escape = FastMath.sqrt(2.0 * MU / radius);
    SpacecraftState leaving = state(radius, new Vector3D(0, 1.02 * escape, 0)).withMass(30_000.0);

    assertThrows(OrbitlabException.class, () -> direct().propellantLeft(leaving, mission));
  }

  @Test
  void aClimbSomewhatAboveItsOrbit_isGradedLikeTheOthers() {
    Mission mission = analytic();

    double left = direct().propellantLeft(risingTo(TARGET + 2_900_000.0), mission);

    assertTrue(Double.isFinite(left), "left: " + left);
  }

  private static UpperStageInsertion direct() {
    return UpperStageInsertion.direct(
        TARGET, TARGET, LaunchPlane.dueEast(KOUROU_LAT_DEG), KOUROU_LAT_DEG);
  }

  /** A state at the perigee, 200 km up, of an orbit that rises to the given apogee. */
  private static SpacecraftState risingTo(double apogeeAltitude) {
    double radius = EARTH_RADIUS + 200_000.0;
    double apogee = EARTH_RADIUS + apogeeAltitude;
    double speed = FastMath.sqrt(2.0 * MU * apogee / (radius * (radius + apogee)));
    return state(radius, new Vector3D(0, speed, 0)).withMass(30_000.0);
  }

  // ── The ideal transfer ─────────────────────────────────────────────────────

  @Test
  void theIdealTransfer_betweenTwoCircularOrbits_isHohmanns() {
    assertEquals(hohmann(200_000.0, TARGET), ideal(circular(200_000.0)), 1e-3);
    assertEquals(hohmann(600_000.0, TARGET), ideal(circular(600_000.0)), 1e-3);
  }

  @Test
  void theIdealTransfer_toTheOrbitAlreadyFlown_isFree() {
    assertEquals(0.0, ideal(circular(TARGET)), 1e-3);
  }

  /** Nothing to pay before the apogee, whose speed is the one the burn there has to complete. */
  @Test
  void theIdealTransfer_whenAlreadyClimbingToTheOrbit_isPaidOnArrival() {
    SpacecraftState climbing = climbingTo(TARGET);
    double apogee = EARTH_RADIUS + TARGET;
    double speedAtApogee = CLIMB_SPEED * climbing.getPosition().getNorm() / apogee;

    assertEquals(FastMath.sqrt(MU / apogee) - speedAtApogee, ideal(climbing), 1e-3);
  }

  private static double ideal(SpacecraftState state) {
    return UpperStageInsertion.circularizationDeltaV(state, EARTH_RADIUS + TARGET);
  }

  private static double hohmann(double from, double to) {
    double r1 = EARTH_RADIUS + from;
    double r2 = EARTH_RADIUS + to;
    return FastMath.abs(FastMath.sqrt(MU / r1) * (FastMath.sqrt(2.0 * r2 / (r1 + r2)) - 1.0))
        + FastMath.abs(FastMath.sqrt(MU / r2) * (1.0 - FastMath.sqrt(2.0 * r1 / (r1 + r2))));
  }

  private static Mission analytic() {
    return new EarthOrbitMission(
        "analytic", ariane(), TARGET, TARGET, POLAR, KOUROU_LAT_DEG, KOUROU_LON_DEG, 0.0);
  }

  private static LaunchConfiguration ariane() {
    return LaunchConfiguration.fullyLoaded(Launchers.ARIANE_64, Spacecraft.LEGACY);
  }

  private static GravityTurnProblem ascentOf(Mission mission) {
    mission.setAtmosphere(AtmosphereModel.NRLMSISE);
    mission.setCurrentState(mission.getInitialState(AbsoluteDate.J2000_EPOCH));
    mission.setCurrentState(
        mission.getStages().getFirst().propagateStandalone(mission.getCurrentState(), mission));
    return stage(mission, GravityTurnFirstBurnStage.class).buildProblem(mission);
  }

  private static <T extends MissionStage> T stage(Mission mission, Class<T> type) {
    return mission.getStages().stream()
        .filter(type::isInstance)
        .map(type::cast)
        .findFirst()
        .orElseThrow();
  }

  private static SpacecraftState circular(double altitude) {
    double radius = EARTH_RADIUS + altitude;
    return state(radius, new Vector3D(0, FastMath.sqrt(MU / radius), 0)).withMass(30_000.0);
  }

  /** A state at 180 km, climbing to the given apogee on an orbit that falls back. */
  private static SpacecraftState climbingTo(double apogeeAltitude) {
    double radius = EARTH_RADIUS + 180_000.0;
    double apogee = EARTH_RADIUS + apogeeAltitude;
    double speedAtApogee = CLIMB_SPEED * radius / apogee;
    double radial =
        FastMath.sqrt(
            speedAtApogee * speedAtApogee
                - CLIMB_SPEED * CLIMB_SPEED
                + 2.0 * MU / radius
                - 2.0 * MU / apogee);
    return state(radius, new Vector3D(radial, CLIMB_SPEED, 0)).withMass(30_000.0);
  }

  private static SpacecraftState state(double radius, Vector3D velocity) {
    return new SpacecraftState(
        new CartesianOrbit(
            new PVCoordinates(new Vector3D(radius, 0, 0), velocity),
            OrekitService.get().gcrf(),
            AbsoluteDate.J2000_EPOCH,
            MU));
  }
}
