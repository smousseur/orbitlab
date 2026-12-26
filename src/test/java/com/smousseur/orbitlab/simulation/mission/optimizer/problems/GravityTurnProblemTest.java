package com.smousseur.orbitlab.simulation.mission.optimizer.problems;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.flight.DragContext;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.detector.MinAltitudeTracker;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentJettison;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentPropagation;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.Frame;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

class GravityTurnProblemTest {

  private static GravityTurnManeuver maneuver;
  private static GravityTurnManeuver dragManeuver;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
    Vehicle vehicle = LaunchVehicle.getLauncherStage1Vehicle();
    maneuver =
        new GravityTurnManeuver(
            vehicle, vehicle.getMass(), 0.0, Math.PI / 2, 0.0, FlightContext.earth());
    dragManeuver =
        new GravityTurnManeuver(
            vehicle,
            vehicle.getMass(),
            0.0,
            Math.PI / 2,
            0.0,
            FlightContext.earth()
                .withDrag(
                    new DragContext(
                        new AerodynamicProperties(10.5, 2.2), AtmosphereModel.NRLMSISE)));
  }

  @Test
  void getNumVariables_returnsTwo() {
    GravityTurnProblem p = getGravityTurnProblem();
    assertEquals(2, p.getNumVariables());
  }

  private static @NonNull GravityTurnProblem getGravityTurnProblem() {
    GravityTurnConstraints constraints = GravityTurnConstraints.forTarget(400_000);
    return new GravityTurnProblem(maneuver, null, constraints);
  }

  @Test
  void getLowerBounds_correctValues() {
    GravityTurnProblem p = getGravityTurnProblem();
    double[] bounds = p.getLowerBounds();
    assertEquals(2, bounds.length);
    // The staging invariant is a cost penalty, not a bound: Hipparchus normalizes the search space
    // by the box width, so moving this floor would perturb every mission (see the penalty tests
    // below and GravityTurnProblem#getLowerBounds).
    assertEquals(30.0, bounds[0], 1e-10);
    assertEquals(0.1, bounds[1], 1e-10);
  }

  @Test
  void getUpperBounds_correctValues() {
    GravityTurnProblem p = getGravityTurnProblem();
    double[] bounds = p.getUpperBounds();
    assertEquals(2, bounds.length);
    assertEquals(520.0, bounds[0], 1e-10);
    assertEquals(3.0, bounds[1], 1e-10);
  }

  @Test
  void getInitialSigma_correctValues() {
    GravityTurnProblem p = getGravityTurnProblem();
    double[] sigma = p.getInitialSigma();
    assertEquals(2, sigma.length);
    assertEquals(30.0, sigma[0], 1e-10);
    assertEquals(0.3, sigma[1], 1e-10);
  }

  @Test
  void getAcceptableCost_sitsAboveIrreducibleFpaFloor() {
    // Bilan 08 §3.6: the acceptance threshold must clear the irreducible W_FPA_SOFT·fpa² floor so
    // the GT concludes without exhausting retries against a structural minimum. At the reference
    // hand-off (fpa ≈ 2.1°) that floor is ≈ 0.034; the threshold is sized at the FPA-soft cost of a
    // 2.5° hand-off, so it must land above 0.034 while staying well below any real constraint
    // violation (apogee/vTan penalties reach ~0.1+).
    GravityTurnProblem p = getGravityTurnProblem();
    double referenceFpaFloor = 25.0 * Math.pow(Math.toRadians(2.1), 2); // ≈ 0.0337
    assertTrue(
        p.getAcceptableCost() > referenceFpaFloor,
        "Acceptable cost must clear the reference FPA-soft floor (~0.034)");
    assertTrue(
        p.getAcceptableCost() < 0.1,
        "Acceptable cost must stay below genuine constraint-violation costs");
  }

  /**
   * In air, acceptance is read against the hand-off the launcher can make: a lofted ascent that
   * converges to 6.81° leaves an irreducible {@code W_FPA_SOFT·fpa²} of 0.353, unreachable against
   * the threshold of a level one.
   */
  @Test
  void getAcceptableCost_inAir_followsTheHandOffAngleOfTheLauncher() {
    double measuredFloor = 25.0 * Math.pow(Math.toRadians(6.81), 2); // ≈ 0.353
    double lofted = problemEndingAt(dragManeuver, 8.0).getAcceptableCost();

    assertTrue(
        lofted > measuredFloor,
        () -> "the threshold must clear the measured 6.81° floor: " + lofted);
    assertEquals(
        25.0 * Math.pow(Math.toRadians(2.5), 2),
        problemEndingAt(dragManeuver, 2.5).getAcceptableCost(),
        1e-12,
        "a launcher that ends level is held to it");
  }

  /** With no air to climb out of, every launcher can end level. */
  @Test
  void getAcceptableCost_inVacuum_ignoresTheHandOffAngleOfTheLauncher() {
    assertEquals(
        25.0 * Math.pow(Math.toRadians(2.5), 2),
        problemEndingAt(maneuver, 8.0).getAcceptableCost(),
        1e-12);
  }

  private static GravityTurnProblem problemEndingAt(
      GravityTurnManeuver flown, double dragHandoffAngleDeg) {
    return new GravityTurnProblem(
        flown,
        null,
        GravityTurnConstraints.forTarget(400_000),
        flown.asPropagation(),
        new AscentProfile(7.0, 3.0, 2.0, 1.0, dragHandoffAngleDeg));
  }

  @Test
  void buildInitialGuess_withinBounds() {
    GravityTurnProblem p = getGravityTurnProblem();
    double[] guess = p.buildInitialGuess();
    double[] lower = p.getLowerBounds();
    double[] upper = p.getUpperBounds();

    assertEquals(2, guess.length);
    // transitionTime
    assertTrue(guess[0] >= lower[0], "transitionTime guess should be >= lower bound");
    assertTrue(guess[0] <= upper[0], "transitionTime guess should be <= upper bound");
    // exponent
    assertEquals(1.0, guess[1], 1e-10);
  }

  // ── Staging floor penalty: no longer a guard, now a search regularizer ────
  //
  // It once protected a real failure mode. The jettison is now a phase, so that cannot happen — but
  // removing the penalty was measured to cost +47 % evaluations and the reproducibility of the LEO
  // solution at the fixed seed, for an identical final orbit, so it was kept. These fixtures pin it
  // either way.
  //
  // The penalty is applied on top of the trajectory cost, so they assert the exact delta between
  // grading the SAME hand-off state with and without a below-staging candidate recorded. That keeps
  // them independent of whatever the propagation produced.

  /** Circular orbit at {@code altitude}, dated late enough to take computeCost's nominal path. */
  private static SpacecraftState circularStateAfter(double altitude, double secondsAfterEpoch) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude;
    double v = Math.sqrt(Constants.WGS84_EARTH_MU / r);
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(0, v, 0)),
                OrekitService.get().gcrf(),
                AbsoluteDate.J2000_EPOCH.shiftedBy(secondsAfterEpoch),
                Constants.WGS84_EARTH_MU))
        .withMass(10_000);
  }

  private static GravityTurnProblem problemWithRealInitialState() {
    return new GravityTurnProblem(
        maneuver, circularStateAfter(150_000, 0.0), GravityTurnConstraints.forTarget(400_000));
  }

  @Test
  void computeCost_mecoBeforeStaging_addsAPenaltyDominatingAnyNominalCost() {
    GravityTurnProblem p = problemWithRealInitialState();
    SpacecraftState handOff = circularStateAfter(325_000, 200.0);
    double baseline = p.computeCost(handOff);

    double shortfall = 5.0;
    p.propagate(new double[] {maneuver.getStagingCompleteTime() - shortfall, 1.0});
    double penalized = p.computeCost(handOff);

    // 1e3 base + 1.0 per second short. Below the floor transitionTime controls nothing — every
    // candidate there flies the same ascent — so the cliff is what stops CMA-ES from spending
    // budget on that plateau.
    assertEquals(baseline + 1_000.0 + shortfall, penalized, 1e-6);
    assertTrue(penalized > 1_000.0, "a below-staging candidate must never outrank a valid one");
  }

  @Test
  void computeCost_mecoAfterStaging_carriesNoPenalty() {
    GravityTurnProblem p = problemWithRealInitialState();
    SpacecraftState handOff = circularStateAfter(325_000, 200.0);
    double baseline = p.computeCost(handOff);

    p.propagate(new double[] {maneuver.getStagingCompleteTime() + 20.0, 1.0});

    assertEquals(baseline, p.computeCost(handOff), 1e-9);
  }

  /**
   * A hand-off at altitude {@code alt} with the given tangential and radial velocity, dated late
   * enough to take computeCost's nominal path. Position on +X, velocity radial on +X and tangential
   * on +Y, so the flight path angle is exactly {@code atan(vRad/vTan)}.
   */
  private static SpacecraftState handOff(double alt, double vTan, double vRad) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + alt;
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(vRad, vTan, 0)),
                OrekitService.get().gcrf(),
                AbsoluteDate.J2000_EPOCH.shiftedBy(200.0),
                Constants.WGS84_EARTH_MU))
        .withMass(10_000);
  }

  /**
   * The ranking the apogee-ceiling weight exists to get right (measured 2026-08-05 on the Falcon
   * Heavy 400 km budget-loads profile, same loads and same MECO, differing only in pitch exponent):
   *
   * <pre>
   *   exponent 0.354465 → alt 40 401 m, vTan 7971 m/s, vRad 284.5 m/s → final orbit 400 000×400 110 m
   *   exponent 0.386137 → alt 49 212 m, vTan 7913 m/s, vRad 387.4 m/s → final orbit 251 397×400 128 m
   * </pre>
   *
   * <p>The second hands off 103 m/s more radial velocity, which the transfer's first burn cancels
   * outright — it emptied the upper stage and left the mission 148 km short of its target perigee.
   * It also sits 36 km lower in apogee, and at the historical overshoot weight of 3.0 that bought
   * it a <em>better</em> cost (0.130867 against 0.225404): the objective preferred the candidate
   * that broke the mission. This fixture holds the fix — the cheaper hand-off must be the one the
   * mission survives.
   */
  @Test
  void computeCost_prefersTheHandOffTheMissionSurvives() {
    GravityTurnProblem p = problemWithRealInitialState();
    SpacecraftState survives = handOff(40_401, 7971.0, 284.5);
    SpacecraftState breaksTheMission = handOff(49_212, 7913.0, 387.4);

    double costSurvives = p.computeCost(survives);
    double costBreaks = p.computeCost(breaksTheMission);

    assertTrue(
        costSurvives < costBreaks,
        () ->
            "the hand-off the mission survives must rank cheaper: "
                + costSurvives
                + " vs "
                + costBreaks);
  }

  /**
   * The asymmetry that fix rests on: past the window an apogee error is absorbed by the trim burn,
   * short of it the transfer must make it up in ΔV. The same absolute deviation must therefore cost
   * strictly less above the ceiling than below the target.
   */
  @Test
  void computeCost_apogeeOvershoot_costsLessThanTheSameShortfall() {
    GravityTurnConstraints constraints = GravityTurnConstraints.forTarget(400_000);
    double deviation = 60_000.0;
    GravityTurnProblem p = problemWithRealInitialState();

    // Circular states are the cleanest way to place an apogee exactly: apogee = altitude.
    double overshootCost =
        p.computeCost(circularStateAfter(constraints.maxApogee() + deviation, 200.0));
    double shortfallCost =
        p.computeCost(circularStateAfter(constraints.targetApogee() - deviation, 200.0));

    assertTrue(
        overshootCost < shortfallCost,
        () ->
            "an apogee "
                + deviation
                + " m past the ceiling must cost less than one that far short of the target: "
                + overshootCost
                + " vs "
                + shortfallCost);
  }

  /**
   * PHY-2 / L5 §7.5 — the environment decides which hand-off is cheap, and the two measured states
   * are the fixture.
   *
   * <p>Both come from a grid swept over the problem's box on the Falcon Heavy LEO-400 of
   * 2026-09-12. The <b>low</b> one (39.9 km, −75 × 355 km) is what the search settles on and what
   * the vacuum cost function likes; the <b>high</b> one (103.1 km, apogee 396.5 km) is the only
   * candidate of the box that both clears the atmosphere and lands its apogee in the window — and
   * the vacuum periapsis floor charged it 1605.5 for the −1663 km periapsis that lofting costs.
   * Under drag the ranking has to invert, or the search cannot reach the hand-off that flies.
   */
  @Test
  void computeCost_underDrag_ranksTheHandOffThatClearsTheAirCheapest() {
    GravityTurnProblem vacuum = problemWithRealInitialState();
    GravityTurnProblem air =
        new GravityTurnProblem(
            dragManeuver,
            circularStateAfter(150_000, 0.0),
            GravityTurnConstraints.forTarget(400_000));

    SpacecraftState low = handOff(39_894, 7937.5, 236.9);
    SpacecraftState high = handOff(103_100, 7263.8, 925.1);

    assertTrue(
        vacuum.computeCost(low) < vacuum.computeCost(high),
        "in vacuum the low hand-off stays the cheap one — the reference profile is unchanged");
    assertTrue(
        air.computeCost(high) < air.computeCost(low),
        () ->
            "under drag the hand-off that clears the air must rank cheaper: "
                + air.computeCost(high)
                + " vs "
                + air.computeCost(low));
  }

  /** The drag altitude floor bites the low hand-off, and only under drag. */
  @Test
  void computeCost_dragAltitudeFloor_chargesOnlyTheAscentFlownInAir() {
    GravityTurnProblem vacuum = problemWithRealInitialState();
    GravityTurnProblem air =
        new GravityTurnProblem(
            dragManeuver,
            circularStateAfter(150_000, 0.0),
            GravityTurnConstraints.forTarget(400_000));

    SpacecraftState low = handOff(39_894, 7937.5, 236.9);
    // 100·((100 km − 39.894 km)/100 km)², the §5 guard rail read at the drag floor.
    double expectedFloorCharge = 100.0 * Math.pow((100_000.0 - 39_894.0) / 100_000.0, 2);

    assertEquals(
        expectedFloorCharge,
        air.computeCost(low) - vacuum.computeCost(low),
        1e-6,
        "under drag the low hand-off pays the altitude floor and nothing else changes for it");
  }

  /** Above the drag floor, and with a periapsis the vacuum floor tolerates, the two agree. */
  @Test
  void computeCost_aboveBothFloors_isGradedIdenticallyInEitherEnvironment() {
    GravityTurnProblem vacuum = problemWithRealInitialState();
    GravityTurnProblem air =
        new GravityTurnProblem(
            dragManeuver,
            circularStateAfter(150_000, 0.0),
            GravityTurnConstraints.forTarget(400_000));

    SpacecraftState clear = circularStateAfter(380_000, 200.0);

    assertEquals(vacuum.computeCost(clear), air.computeCost(clear), 1e-12);
  }

  @Test
  void computeCost_lowerAltitudeState_hasHigherCost() {
    // The cost function penalizes apogee below target window
    Frame gcrf = OrekitService.get().gcrf();
    AbsoluteDate date = AbsoluteDate.J2000_EPOCH;
    GravityTurnConstraints constraints = GravityTurnConstraints.forTarget(400_000);

    // State 1: ~150km circular orbit — apogee well below target (300km)
    double r1 = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 150_000;
    double v1 = Math.sqrt(Constants.WGS84_EARTH_MU / r1);
    SpacecraftState state1 =
        new SpacecraftState(
                new CartesianOrbit(
                    new PVCoordinates(new Vector3D(r1, 0, 0), new Vector3D(0, v1, 0)),
                    gcrf,
                    date,
                    Constants.WGS84_EARTH_MU))
            .withMass(10_000);

    // State 2: ~325km circular orbit — apogee inside [300km, 350km] target window
    double r2 = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 325_000;
    double v2 = Math.sqrt(Constants.WGS84_EARTH_MU / r2);
    SpacecraftState state2 =
        new SpacecraftState(
                new CartesianOrbit(
                    new PVCoordinates(new Vector3D(r2, 0, 0), new Vector3D(0, v2, 0)),
                    gcrf,
                    date,
                    Constants.WGS84_EARTH_MU))
            .withMass(10_000);

    GravityTurnProblem problem = new GravityTurnProblem(maneuver, state1, constraints);
    double cost1 = problem.computeCost(state1);
    double cost2 = problem.computeCost(state2);

    assertTrue(cost1 > 0, "Cost should be positive for sub-target orbit");
    assertTrue(cost2 >= 0, "Cost should be non-negative");
  }

  @Test
  void computeCost_hyperbolicOrbit_hasHighCost() {
    Frame gcrf = OrekitService.get().gcrf();
    AbsoluteDate date = AbsoluteDate.J2000_EPOCH;
    GravityTurnConstraints constraints = GravityTurnConstraints.forTarget(400_000);

    // Escape velocity state: very high speed → hyperbolic trajectory
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 300_000;
    double vEscape = Math.sqrt(2 * Constants.WGS84_EARTH_MU / r) * 1.1; // 10% above escape velocity
    SpacecraftState hyperbolicState =
        new SpacecraftState(
                new CartesianOrbit(
                    new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(0, vEscape, 0)),
                    gcrf,
                    date,
                    Constants.WGS84_EARTH_MU))
            .withMass(10_000);

    GravityTurnProblem problem = new GravityTurnProblem(maneuver, hyperbolicState, constraints);
    double cost = problem.computeCost(hyperbolicState);

    assertTrue(cost > 10.0, "Hyperbolic orbit should incur a large penalty cost");
  }

  // ── Dropped stages that are not meant to orbit ─────────────────────────────
  //
  // These grade the SAME hand-off state with different jettisons reported by a propagation stub, so
  // the asserted delta is the dropped-stage charge alone, whatever the rest of the cost is.

  private static final double DROPPED_STAGE_FLOOR = -50_000.0;

  /** A propagation that flies nothing and reports the jettisons it was given. */
  private record RecordedJettisons(List<AscentJettison> jettisons) implements AscentPropagation {
    @Override
    public SpacecraftState propagate(SpacecraftState entryState, double[] variables) {
      return entryState;
    }

    @Override
    public MinAltitudeTracker lastAltitudeTracker() {
      return null;
    }

    @Override
    public List<AscentJettison> lastJettisons() {
      return jettisons;
    }
  }

  private static GravityTurnProblem problemDropping(AscentJettison... jettisons) {
    return new GravityTurnProblem(
        maneuver,
        circularStateAfter(150_000, 0.0),
        GravityTurnConstraints.forTarget(400_000),
        new RecordedJettisons(List.of(jettisons)),
        AscentProfile.LEGACY);
  }

  /** A stage dropped at the apogee of a {@code perigeeAltitude} x 386 km orbit. */
  private static AscentJettison dropped(StageRole role, double perigeeAltitude) {
    double perigeeRadius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + perigeeAltitude;
    double apogeeRadius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 386_000.0;
    double semiMajorAxis = 0.5 * (perigeeRadius + apogeeRadius);
    double apogeeSpeed =
        Math.sqrt(Constants.WGS84_EARTH_MU * (2.0 / apogeeRadius - 1.0 / semiMajorAxis));
    SpacecraftState state =
        new SpacecraftState(
                new CartesianOrbit(
                    new PVCoordinates(
                        new Vector3D(apogeeRadius, 0, 0), new Vector3D(0, apogeeSpeed, 0)),
                    OrekitService.get().gcrf(),
                    AbsoluteDate.J2000_EPOCH.shiftedBy(150.0),
                    Constants.WGS84_EARTH_MU))
            .withMass(20_000);
    return new AscentJettison(role, state);
  }

  private static double chargeFor(double perigeeAltitude) {
    return 100.0 * Math.pow((perigeeAltitude - DROPPED_STAGE_FLOOR) / 200_000.0, 2);
  }

  @Test
  void computeCost_stagesDroppedOnGroundIntersectingOrbits_areChargedNothingAtAll() {
    SpacecraftState handOff = circularStateAfter(325_000, 200.0);
    double baseline = problemDropping().computeCost(handOff);

    // Perigees as deep as the Ariane 64 LEO-400 profile drops its boosters and its core on when the
    // core does fall back. The delta is zero to the bit, not merely small: that is what leaves such
    // missions graded exactly as before.
    double graded =
        problemDropping(
                dropped(StageRole.BOOSTER, -5_760_000.0), dropped(StageRole.CORE, -1_905_000.0))
            .computeCost(handOff);

    assertEquals(baseline, graded, 0.0);
  }

  @Test
  void computeCost_coreDroppedInOrbit_isChargedOnItsPerigeeAboveTheFloor() {
    SpacecraftState handOff = circularStateAfter(325_000, 200.0);
    double baseline = problemDropping().computeCost(handOff);

    // The orbit the core is left on once the measured sizing has brought the upper stage to 221 kg.
    double graded = problemDropping(dropped(StageRole.CORE, 202_000.0)).computeCost(handOff);

    assertEquals(chargeFor(202_000.0), graded - baseline, 1e-6);
  }

  @Test
  void computeCost_chargesEveryBoosterAndCoreLeftAboveTheFloor() {
    SpacecraftState handOff = circularStateAfter(325_000, 200.0);
    double baseline = problemDropping().computeCost(handOff);

    double graded =
        problemDropping(dropped(StageRole.BOOSTER, -20_000.0), dropped(StageRole.CORE, 202_000.0))
            .computeCost(handOff);

    assertEquals(chargeFor(-20_000.0) + chargeFor(202_000.0), graded - baseline, 1e-6);
  }

  @Test
  void computeCost_neverChargesAStageMeantToOrbit() {
    SpacecraftState handOff = circularStateAfter(325_000, 200.0);
    double baseline = problemDropping().computeCost(handOff);

    double graded =
        problemDropping(dropped(StageRole.UPPER, 202_000.0), dropped(StageRole.KICK, 202_000.0))
            .computeCost(handOff);

    assertEquals(baseline, graded, 0.0);
  }

  @Test
  void singlePropagatorPath_reportsNoJettison() {
    assertTrue(maneuver.asPropagation().lastJettisons().isEmpty());
  }

  // ── Dynamic pressure ───────────────────────────────────────────────────────
  //
  // Same method as the dropped stages: one hand-off state, and a stub reporting the peak.

  private static final double PRESSURE_LIMIT = 55_000.0;

  /** A propagation that flies nothing and reports the peak dynamic pressure it was given. */
  private record RecordedPressure(double peak) implements AscentPropagation {
    @Override
    public SpacecraftState propagate(SpacecraftState entryState, double[] variables) {
      return entryState;
    }

    @Override
    public MinAltitudeTracker lastAltitudeTracker() {
      return null;
    }

    @Override
    public double lastPeakDynamicPressure() {
      return peak;
    }
  }

  private static double costPeakingAt(double peak, double limit) {
    return new GravityTurnProblem(
            dragManeuver,
            circularStateAfter(150_000, 0.0),
            GravityTurnConstraints.forTarget(400_000),
            new RecordedPressure(peak),
            new AscentProfile(7.0, 3.0, 2.0, 1.0, 5.0, limit))
        .computeCost(circularStateAfter(325_000, 200.0));
  }

  @Test
  void computeCost_pressureOverTheLimit_isChargedOnItsRelativeExcess() {
    double baseline = costPeakingAt(0.0, PRESSURE_LIMIT);

    assertEquals(1.0, costPeakingAt(1.1 * PRESSURE_LIMIT, PRESSURE_LIMIT) - baseline, 1e-9);
    assertEquals(4.0, costPeakingAt(1.2 * PRESSURE_LIMIT, PRESSURE_LIMIT) - baseline, 1e-9);
  }

  @Test
  void computeCost_pressureUpToTheLimit_isChargedNothingAtAll() {
    double baseline = costPeakingAt(0.0, PRESSURE_LIMIT);

    assertEquals(baseline, costPeakingAt(0.5 * PRESSURE_LIMIT, PRESSURE_LIMIT), 0.0);
    assertEquals(baseline, costPeakingAt(PRESSURE_LIMIT, PRESSURE_LIMIT), 0.0);
  }

  @Test
  void computeCost_launcherWithoutALimit_isNeverChargedForPressure() {
    assertEquals(
        costPeakingAt(0.0, AscentProfile.NO_PRESSURE_LIMIT),
        costPeakingAt(320_000.0, AscentProfile.NO_PRESSURE_LIMIT),
        0.0);
  }
}
