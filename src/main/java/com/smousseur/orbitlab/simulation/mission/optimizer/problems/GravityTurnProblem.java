package com.smousseur.orbitlab.simulation.mission.optimizer.problems;

import static com.smousseur.orbitlab.simulation.Physics.sq;
import static org.orekit.utils.Constants.WGS84_EARTH_EQUATORIAL_RADIUS;

import com.smousseur.orbitlab.simulation.mission.detector.MinAltitudeTracker;
import com.smousseur.orbitlab.simulation.mission.detector.ReentryGuard;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.optimizer.TrajectoryProblem;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentJettison;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentPropagation;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/**
 * Trajectory optimization problem for the gravity turn phase of an ascent mission.
 *
 * <p>Optimizes two variables:
 *
 * <ul>
 *   <li><b>transitionTime</b> -- time at which the gravity turn ends (MECO)
 *   <li><b>exponent</b> -- pitch program exponent controlling the gravity turn profile
 * </ul>
 *
 * <p>The cost function penalizes deviations from the target apogee window, excessive flight path
 * angle, insufficient tangential velocity, unsafe altitudes, hyperbolic orbits, a booster or core
 * dropped on an orbit that does not reach the ground, a dynamic pressure the launcher does not
 * stand, and propellant consumption.
 */
public class GravityTurnProblem implements TrajectoryProblem {
  private static final double W_P = 9.e-5;
  // Soft target toward FPA=0° inside the admissible window. Without a
  // gradient inside [fpaMin, fpaMax] CMA-ES has no preference and may
  // settle on the lower bound (e.g. -0.5° at 200 km targets), handing off
  // a descending state that slows the downstream transfer phase by 2-5×.
  private static final double W_FPA_SOFT = 25.0;

  // Acceptance threshold. The W_FPA_SOFT·fpa² term is a tie-breaker toward a level
  // hand-off, not a constraint to drive to zero: at the reference FH mission the profile hands off
  // at fpa ≈ 2.1° while holding the apogee window, leaving an irreducible W_FPA_SOFT·(2.1°)² ≈
  // 0.034
  // that no GT solution can remove. Accept above that floor — sized at the FPA-soft cost of a 2.5°
  // hand-off — so the GT concludes on the first exploration instead of exhausting retries (and
  // logging a WARN) against a structural minimum. A positive residual FPA here is benign: the
  // CMA-ES
  // transfer absorbs it downstream. Derived from W_FPA_SOFT so it tracks a future
  // recalibration of that weight. If a mission ever hands off above 2.5°, the WARN returns — a
  // genuine anomaly worth seeing, not noise.
  //
  // Step 2 (make W_FPA_SOFT asymmetric — penalize only a descending fpa<0 hand-off) was built and
  // sweep-tested, then reverted: dropping the pull toward a level hand-off let the GT hand off
  // less level (FPA 0.23°→0.46° at 600 km), degrading final-orbit circularity ~6× (ecc
  // 1.4e-4→8.5e-4) even on the CMA-ES-optimized transfer — inside the ±7% test margin, but a real
  // regression. The symmetric pull earns its keep as a level-hand-off tie-breaker; the floor it
  // leaves is handled here by accepting above it, not by removing the pull.
  private static final double MAX_EXPECTED_HANDOFF_FPA_RAD = FastMath.toRadians(2.5);
  private static final double ACCEPTABLE_COST = W_FPA_SOFT * sq(MAX_EXPECTED_HANDOFF_FPA_RAD);

  // ── Staging floor penalty: no longer a guard, now a search regularizer ────
  //
  // ORIGINALLY this guarded a real failure mode. The jettison was a DateDetector
  // planted inside the ascent, so a MECO scheduled before it ended the propagation before it fired:
  // burn 1 truncated, the first stage never dropped, and it stayed active for every downstream
  // phase. On the GEO profile a 0.4 s shortfall against a 150 s burn 1 stranded 3.3 t in S1 and let
  // the "S2 separation" jettison S1 in its place — while scoring 0.0089 on the criteria below,
  // which is why the penalty had to dominate outright rather than merely nudge.
  //
  // THAT FAILURE MODE IS GONE. The jettison is a phase of its own ("S1 separation"), so it happens
  // whatever the MECO; a transition time below the floor now just yields a zero-length second burn
  //
  // THE PENALTY IS KEPT ANYWAY, for the reason the measurement gave when it was removed and the
  // optimization tests re-run. Below the floor, transitionTime
  // stops controlling anything — every candidate there flies the same ascent and ends at the same
  // jettison coast — so the region is a plateau of equally mediocre solutions. Without the cliff,
  // CMA-ES spends real budget exploring it: on the Falcon Heavy LEO profile, +47 % evaluations and
  // +57 % wall clock, and the retained solution stopped being reproducible at the fixed seed
  // (transitionTime varying ±0.007 s run to run: the searches raced each other then, settled by
  // thread scheduling). The final orbit was identical either way. So this is no longer a guard
  // rail — it is what keeps the search out of a degenerate flat region, and it earns its keep on
  // that ground alone.
  //
  // It remains a cost term rather than a search bound on the original grounds: Hipparchus
  // normalizes the search space by the box width, so raising the lower bound would re-encode every
  // candidate and rescale the effective sigma, perturbing missions the floor never binds.
  //
  // PHY-2/L3: the plateau it defends shrank. The floor is now maneuver.getStagingFloor() — the
  // booster-separation-plus-interstage time, a whole core burn below staging completion — because
  // between those two times the MECO commands an early core cutoff: every candidate there flies a
  // different
  // core burn and a different apogee, so it is a gradient the search must keep, not a plateau to
  // fence off. Only below getStagingFloor() does the core never fire, leaving the degenerate flat
  // region with the reproducibility hazard measured above — and that is all this penalty now
  // guards. On a launcher with no core-only phase getStagingFloor() is staging completion, the
  // pre-L3 floor unchanged.
  private static final double STAGING_PENALTY_BASE = 1e3;

  /**
   * Weight of an apogee <b>above</b> the admissible window, against {@link #W_APOGEE_SHORTFALL} =
   * 8.0 below it. The asymmetry is the point: the two errors do not cost the mission the same
   * thing.
   *
   * <p>An apogee short of the window must be made up by the transfer in real ΔV. An apogee past it
   * is absorbed by the trim burn at the next apside for nothing measurable — on the Falcon Heavy
   * 400 km profile, hand-offs 91 km apart in apogee both reached a final apogee of 400.128 km.
   *
   * <p><b>Why it was lowered from 3.0 (measured 2026-08-05).</b> When the first stage burns to
   * flame-out and over-delivers, the gravity turn cannot lower its apogee by thrusting less — its
   * only lever is to pitch up, trading tangential velocity for radial. That trade is a false
   * economy: the radial velocity is cancelled outright by the transfer's first burn, which the cost
   * function barely sees. At 3.0 the ceiling term outbid {@link #W_FPA_SOFT} and bought the trade.
   * Two candidates of the same mission, same loads, same MECO, differing only in pitch exponent:
   *
   * <pre>
   *   exponent 0.354465 → apogee 490 969 m, vRad 284.5 m/s → cost 0.225404 → final 400 000×400 110 m
   *   exponent 0.386137 → apogee 455 066 m, vRad 387.4 m/s → cost 0.130867 → final 251 397×400 128 m
   * </pre>
   *
   * The cost function preferred the candidate that emptied the upper stage 148 km short of target.
   * The apogee term accounted for 0.12259 of the 0.094537 gap, the FPA term for 0.02807 against it;
   * the ranking flips below a weight of 0.687. 0.5 is that threshold with margin, and it leaves the
   * ceiling doing its real job — discouraging an overshoot the vehicle <em>can</em> avoid — without
   * letting it pay for one it cannot.
   *
   * <p><b>PHY-2/L3 unlocks the lever that would let this rise, but leaves the value for flight
   * calibration.</b> The reasoning that pinned it at 0.5 — the gravity turn cannot lower an
   * over-delivered apogee except by pitching up, a false economy this weight must not reward — is
   * dissolved <em>only where the core-cutoff lever exists</em>: with the cutoff wired onto {@code
   * transitionTime} the turn can lower its apogee by cutting the core instead of pitching. Where
   * that lever is available — every core-phase launcher in the catalog — a higher weight drives the
   * optimizer to cut rather than overshoot; where it is not, raising this weight re-buys the false
   * economy, which {@code GravityTurnProblemTest#computeCost_prefersTheHandOffTheMissionSurvives}
   * pins on a no-core stage. The value is therefore posed by flying {@code
   * testFalconHeavyOptimizedTransfer} to its 400 ±7 % target with the lever open, one change at a
   * time; it is held at 0.5 until that measurement says how far it may rise.
   */
  private static final double W_APOGEE_OVERSHOOT = 0.5;

  /** Weight of an apogee short of the target window, which the transfer must make up in ΔV. */
  private static final double W_APOGEE_SHORTFALL = 8.0;

  /**
   * Weight of a dropped stage that is not an orbital stage left on an orbit whose perigee clears
   * {@link ReentryGuard#SUBSURFACE_FLOOR}, per {@link #DROPPED_STAGE_PERIGEE_SCALE} of perigee
   * above it, squared.
   *
   * <p><b>Why the cost has to look at the dropped stages at all.</b> Every other term grades the
   * hand-off state, and the hand-off terms were written for an upper stage making it: the apogee
   * window of §2 and the tangential velocity of §4, at 95 to 99 % of the Hohmann velocity, ask for
   * a nearly orbital hand-off. Since the core cutoff was wired onto {@code transitionTime}, a MECO
   * before staging completion cuts the core and leaves the second burn at zero, so the core itself
   * makes the hand-off — and those terms pull it into orbit whenever it can get there. Measured on
   * the Ariane 64 LEO-400 profile from Kourou, drag-on, with the measured sizing bringing the upper
   * stage down to 221 kg: the core was dropped at 202 km on a 202 × 386 km orbit and was still
   * aloft at the horizon with 6.9 t of propellant aboard, while the very same payload orbit flown
   * with an 18 t upper stage let the core fall back. Nothing in the hand-off state tells the two
   * apart, so the dropped stage has to be graded on its own.
   *
   * <p><b>Which stages.</b> {@link #NON_ORBITAL_ROLES}: a booster or a core. The upper stage is the
   * catalog's orbital stage and a kick motor rides with the payload, so neither is ever charged; a
   * role added to the catalog later is not charged until it is listed here.
   *
   * <p><b>Why the floor is {@link ReentryGuard#SUBSURFACE_FLOOR}.</b> A perigee 50 km under the
   * equatorial radius intersects the ground at every latitude despite the 21.4 km flattening, so
   * the stage falls within half a revolution whether or not the mission flies an atmosphere. An
   * atmospheric floor was rejected: a perigee aimed at 100 km was measured to take from 12 hours to
   * more than 3 days to re-enter, and it would not bring anything down in vacuum.
   *
   * <p><b>Why this shape.</b> Quadratic over a 200 km scale like the guard rails of §5 and §6, and
   * a cost term rather than a bound, for the reason every term of this class gives. It is exactly
   * zero while every dropped stage clears the floor downwards, so a mission whose boosters and core
   * already fall back is graded to the bit as before.
   *
   * <p><b>100 is enough, measured 2026-11-28</b> through the production computation from Kourou,
   * drag-on. On the Ariane 64 LEO-400 profile the retained core now leaves at 275.7 km on a −57.7 ×
   * 355 km orbit, just under the floor, and reaches the ground 44 minutes later; the measured
   * sizing grows the upper stage from 221 to 985 kg for the same payload orbit, 399.3 × 419.8 km.
   * The Falcon Heavy LEO-400 profile and both GEO profiles, whose dropped stages already fell back
   * from 1 384 km below the surface or deeper, flew to the bit as before.
   */
  private static final double W_DROPPED_STAGE_ORBIT = 100.0;

  /**
   * Perigee scale of {@link #W_DROPPED_STAGE_ORBIT} (m), the scale of the periapsis guard of §6.
   */
  private static final double DROPPED_STAGE_PERIGEE_SCALE = 200_000.0;

  /**
   * Roles of the dropped stages {@link #W_DROPPED_STAGE_ORBIT} charges: those not meant to orbit.
   */
  private static final Set<StageRole> NON_ORBITAL_ROLES =
      Collections.unmodifiableSet(EnumSet.of(StageRole.BOOSTER, StageRole.CORE));

  /**
   * Weight of the dynamic pressure met above what the launcher stands, as a fraction of that limit,
   * squared.
   *
   * <p><b>Why the cost has to look at the pressure at all.</b> The hand-off state does not say how
   * it was reached, and the cheapest way to reach it is to turn early: the search bought back
   * gravity losses by crossing the dense air fast, up to 76 kPa.
   *
   * <p><b>Why the weight of the other guard rails.</b> The pressure is a limit, not a preference.
   * At 100 an ascent limited to 55 kPa settles within 1 kPa of it; at 10 one limited to 45 settled
   * 3 kPa above.
   *
   * <p>Exactly zero up to the limit, and for an ascent flown in vacuum, which meets no pressure.
   */
  private static final double W_DYNAMIC_PRESSURE = 100.0;

  /**
   * Weight of the altitude already lost below the achieved apogee at hand-over. Same weight as the
   * apogee window it competes with, and that balance is the whole calibration: at 8.0 — the apogee
   * shortfall's weight — the search bought "no dip" by overshooting the apogee, which W_APOGEE_-
   * OVERSHOOT only charges 0.5 for. It handed over at 505 km on a 568 km apogee for a 400 km
   * target, and nothing downstream lowers an apogee.
   *
   * <p>Measured at 1.0: 1.7e-8 at the 0.15 km a Falcon Heavy dips, four orders below the acceptable
   * cost and therefore invisible; 0.119 at 138 km, still two and a half times acceptable and so
   * decisive, without outweighing the apogee window sixteen to one.
   */
  private static final double W_HANDOVER_DIP = 1.0;

  /** Gradient per second of shortfall, pushing CMA-ES back above the staging floor. */
  private static final double W_STAGING_SHORTFALL = 1.0;

  /** Fraction of the upper stage's full-tank burn the ceiling leaves above the staging floor. */
  private static final double UPPER_STAGE_HEADROOM = 0.7;

  /**
   * Altitude the hand-off must clear when the ascent is flown through vacuum. Historic value, and a
   * guard rail rather than a target: the reference Falcon Heavy LEO-400 profile settles exactly on
   * it, handing over at 29 998 m, because nothing downstream cares how low a ballistic coast starts
   * when there is nothing to rub against.
   */
  private static final double VACUUM_HANDOFF_ALTITUDE_FLOOR = 30_000.0;

  /**
   * Altitude the hand-off must clear when the ascent is flown against an atmosphere.
   *
   * <p><b>Why the hand-off altitude is the quantity that matters.</b> The analytic transfer burns
   * at the hand-off, then coasts to the apogee it aimed at — half an orbit, 2661 s on the reference
   * profile. That coast is the <em>ascending</em> branch: it climbs and never descends, so the
   * lowest altitude it ever flies is the hand-off's own. Floor that, and the whole coast is
   * bounded.
   *
   * <p><b>Why it has to be floored at all, and only under drag.</b> At S1 separation the ballistic
   * coefficient collapses — the stack is 1.27·10⁶ kg at {@code Cd 0.4}, the upper stage 23.6 t at
   * {@code Cd 2.2} for the same 10.5 m², a factor 300 — so the 30 km the vacuum profile settles on
   * becomes roughly 10 g of drag for the coasting stage, and {@code AnalyticHohmannTransferStage}
   * never finds its apogee. Under thrust, with the whole stack, the same altitude is benign, which
   * is why the ascent itself terminates normally and only the coast fails.
   *
   * <p><b>Why 100 km.</b> Measured by sweeping a grid over the problem's own box: the one candidate
   * that both clears the air and lands its apogee in the window hands over at 103.1 km on a 396.5
   * km apogee. 100 km sits just under it, and puts the density four orders of magnitude below the
   * 40 km the search used to settle at.
   */
  private static final double DRAG_HANDOFF_ALTITUDE_FLOOR = 100_000.0;

  private final GravityTurnManeuver maneuver;
  private final SpacecraftState initialState;
  private final GravityTurnConstraints constraints;
  private final AscentPropagation propagation;

  /**
   * The acceptance threshold of an ascent flown in air, read off the launcher.
   *
   * <p>{@link #ACCEPTABLE_COST} is sized on the irreducible angle of the reference profile, and
   * under drag that profile is a different one. The altitude floor of §5 forces the hand-off above
   * the atmosphere, which a Falcon Heavy reaches by lofting on a shortened core burn, and a lofted
   * hand-off is not level: measured, 6.81° against the 2.1° of the vacuum reference, leaving {@code
   * W_FPA_SOFT·(6.81°)²} = 0.353 of the 0.371 its search converges to. Against 0.048 that is
   * unreachable, and every ascent burned its whole budget to retain a solution four explorations
   * already agreed on to seven digits.
   *
   * <p><b>Why it belongs to the launcher.</b> An Ariane 64 clears the same floor closer to level:
   * under the pressure limit its ascents converge to 0.18 at most, against 0.64 for a Falcon Heavy.
   * Read against what a Falcon Heavy needs, its search kept the first mediocre ascent it met: one
   * at 0.372, with the core dropped 17.6 t of propellant early, that fell back to the ground.
   *
   * <p>Only acceptance depends on it. {@link #W_FPA_SOFT} is left alone deliberately: weakening it
   * would change which candidate wins rather than when the search stops.
   */
  private final double dragAcceptableCost;

  /** The dynamic pressure the launcher may climb through (Pa), infinite when it is not limited. */
  private final double maxDynamicPressure;

  // How far the candidate's MECO falls short of staging completion (s), handed from propagate() to
  // computeCost(). Per-thread so CMA-ES candidates evaluated in parallel cannot overwrite each
  // other's value, matching GravityTurnManeuver#lastAltitudeTracker.
  private final ThreadLocal<Double> stagingShortfall = ThreadLocal.withInitial(() -> 0.0);

  /**
   * Creates a gravity turn optimization problem flying candidates on the historical single
   * propagator (burn 1, jettison detector and burn 2 on one integration), for a launcher whose
   * ascent ends level and is not limited in dynamic pressure.
   *
   * @param maneuver the gravity turn maneuver that handles propagation
   * @param initialState the spacecraft state at the beginning of the gravity turn
   * @param constraints the target apogee, velocity, and flight path angle constraints
   */
  public GravityTurnProblem(
      GravityTurnManeuver maneuver,
      SpacecraftState initialState,
      GravityTurnConstraints constraints) {
    this(maneuver, initialState, constraints, maneuver.asPropagation(), AscentProfile.LEGACY);
  }

  /**
   * Creates a gravity turn optimization problem with an explicit way of flying a candidate — the
   * three explicit ascent phases, once the mission is built on {@code AscentSequence}. The cost
   * function is unchanged either way: only the propagation differs.
   *
   * @param maneuver the gravity turn maneuver decoding the variables (burn 1 duration, staging)
   * @param initialState the spacecraft state at the beginning of the gravity turn
   * @param constraints the target apogee, velocity, and flight path angle constraints
   * @param propagation how a candidate is flown from gravity-turn entry to MECO
   * @param profile the launcher's flight profile, read for the cost the search may stop at in air
   *     and for the dynamic pressure it must not exceed
   */
  public GravityTurnProblem(
      GravityTurnManeuver maneuver,
      SpacecraftState initialState,
      GravityTurnConstraints constraints,
      AscentPropagation propagation,
      AscentProfile profile) {
    this.maneuver = maneuver;
    this.initialState = initialState;
    this.constraints = constraints;
    this.propagation = propagation;
    this.dragAcceptableCost = W_FPA_SOFT * sq(FastMath.toRadians(profile.dragHandoffAngleDeg()));
    this.maxDynamicPressure = profile.maxDynamicPressure();
  }

  @Override
  public int getNumVariables() {
    return 2;
  }

  @Override
  public double[] buildInitialGuess() {
    double burn1Duration = maneuver.getBurn1Duration();
    return new double[] {burn1Duration + 20.0, 1.0};
  }

  @Override
  public double[] getLowerBounds() {
    // The staging invariant is enforced as a cost penalty, NOT as a bound: Hipparchus normalizes
    // the search space by the box width, so moving this floor would re-encode every candidate and
    // rescale the effective sigma, perturbing the search on missions the invariant never binds
    // (measured: a LEO 300 km hand-off degrading to 290×311 km). See computeCost.
    return new double[] {30.0, 0.1};
  }

  @Override
  public double[] getUpperBounds() {
    // Floor scales linearly between 550 s (≤250 km) and 500 s (500 km), then
    // returns to 450 s above. Combined with the tighter vTan ratio at low and
    // medium altitudes, this gives CMA-ES enough time to accumulate the
    // tangential velocity required by the new constraint.
    double altKm = constraints.targetAltitude() / 1000.0;
    double lowAltFloor;
    if (altKm <= 250.0) lowAltFloor = 550.0;
    else if (altKm <= 500.0) lowAltFloor = 550.0 + (500.0 - 550.0) * (altKm - 250.0) / 250.0;
    else lowAltFloor = 450.0;
    double transitionTimeMax =
        FastMath.max(lowAltFloor, 300.0 + 0.3 * FastMath.sqrt(constraints.targetAltitude()));
    // A launcher whose staging completes late needs a ceiling above it, or the box cannot express
    // a MECO at which the upper stage has done anything. Measured on the split Ariane 64: staging
    // completes at 479.8 s against this altitude-driven 520 s, the search saturates at 100 % of the
    // box and hands over underground.
    //
    // The added room is a fraction of the upper stage's own full-tank burn, not a constant: any
    // constant large enough for the Ariane also lifts the Falcon Heavy's box, and moving a bound
    // renormalizes a search that was not asking for it. 0.7 sits inside the measured bracket
    // [0.07, 0.89] — below it the Ariane is still capped, above it the Falcon Heavy GEO profile
    // starts to move.
    transitionTimeMax =
        FastMath.max(
            transitionTimeMax,
            maneuver.getStagingCompleteTime()
                + UPPER_STAGE_HEADROOM * maneuver.getUpperStageBurnCapacity());
    return new double[] {transitionTimeMax, 3.0};
  }

  @Override
  public double[] getInitialSigma() {
    return new double[] {30.0, 0.3};
  }

  @Override
  public double getAcceptableCost() {
    return maneuver.hasDrag() ? dragAcceptableCost : ACCEPTABLE_COST;
  }

  @Override
  public SpacecraftState propagate(double[] variables) {
    // Recorded for the computeCost() call the executor makes right after, on this same thread.
    // Floored at getStagingFloor(), not staging completion: a MECO between the two commands an
    // early core cutoff, a live lever the
    // penalty must not fence off.
    stagingShortfall.set(FastMath.max(0.0, maneuver.getStagingFloor() - variables[0]));
    return propagation.propagate(initialState, variables);
  }

  @Override
  public double computeCost(SpacecraftState state) {
    double shortfall = stagingShortfall.get();
    double stagingPenalty =
        shortfall > 0 ? STAGING_PENALTY_BASE + W_STAGING_SHORTFALL * shortfall : 0.0;
    return trajectoryCost(state) + stagingPenalty;
  }

  /** Cost of the hand-off state itself, before the staging floor penalty is applied. */
  private double trajectoryCost(SpacecraftState state) {
    // Detect penalty states: if propagation failed, the returned state is the initial state
    double elapsed = state.getDate().durationFrom(initialState.getDate());
    if (elapsed < 1.0) {
      // Graded penalty: still high enough to dominate any nominal cost (<100),
      // but proportional to how far underground the trajectory dipped, so CMA-ES
      // gets a usable gradient instead of a flat 1e6 wall.
      MinAltitudeTracker tracker = propagation.lastAltitudeTracker();
      if (tracker != null && tracker.getMinAltitude() != Double.MAX_VALUE) {
        double underground = FastMath.max(0.0, -tracker.getMinAltitude());
        return 1e3 + underground / 1000.0;
      }
      return 1e6;
    }

    PVCoordinates pv = state.getPVCoordinates();
    Vector3D pos = pv.getPosition();
    Vector3D vel = pv.getVelocity();

    double alt = pos.getNorm() - WGS84_EARTH_EQUATORIAL_RADIUS;
    double vNorm = vel.getNorm();

    Vector3D zenith = pos.normalize();
    double vRadial = Vector3D.dotProduct(vel, zenith);
    double vTangential = FastMath.sqrt(vNorm * vNorm - vRadial * vRadial);

    // Earth-fixed on purpose:
    // multi-arc optimization is out of PHY-4. This µ moves
    // when a CMA-ES cost function has to grade a candidate that crosses an SOI switch.
    KeplerianOrbit orb =
        new KeplerianOrbit(pv, state.getFrame(), state.getDate(), Constants.WGS84_EARTH_MU);
    double ecc = orb.getE();
    double apogee = orb.getA() * (1.0 + ecc) - WGS84_EARTH_EQUATORIAL_RADIUS;
    double periapsis = orb.getA() * (1.0 - ecc) - WGS84_EARTH_EQUATORIAL_RADIUS;

    double flightPathAngle = FastMath.atan2(vRadial, vTangential);

    double cost = 0.0;

    // 2. Apogee window — this is the key for staging. Asymmetric on purpose: see
    // W_APOGEE_OVERSHOOT.
    if (apogee < constraints.targetApogee()) {
      cost +=
          W_APOGEE_SHORTFALL
              * sq((constraints.targetApogee() - apogee) / constraints.targetApogee());
    } else if (apogee > constraints.maxApogee()) {
      cost +=
          W_APOGEE_OVERSHOOT * sq((apogee - constraints.maxApogee()) / constraints.targetApogee());
    }

    // 2b. How far the hand-over has already fallen below the apogee it reached. Every profile of
    // this catalog hands over just past its apogee — a Falcon Heavy LEO-400 by 0.15 km, an Ariane
    // 62 by 0.37 — so the sign of the flight path angle separates nothing and forbidding it would
    // move every mission. The depth does: a split Ariane 64 handed over 138 km below its own
    // apogee, and no downstream burn recovers that cheaply, because prograde thrust past apogee
    // raises the far apsis rather than the near one.
    if (vRadial < 0) {
      cost += W_HANDOVER_DIP * sq((apogee - alt) / constraints.targetApogee());
    }

    // 3. Flight path angle — penalize outside the [fpaMin, fpaMax] window
    double fpaMin = Math.toRadians(constraints.targetFlightPathAngleMinDeg());
    double fpaMax = Math.toRadians(constraints.targetFlightPathAngleMaxDeg());
    if (flightPathAngle < fpaMin) {
      cost += 2.0 * sq(fpaMin - flightPathAngle);
    } else if (flightPathAngle > fpaMax) {
      cost += 2.0 * sq(flightPathAngle - fpaMax);
    }
    // Soft pull toward FPA=0° (ideal Hohmann hand-off). Provides a gradient
    // inside the admissible window so CMA-ES does not stochastically settle
    // on edge solutions like FPA=-0.5° that slow transfer convergence.
    cost += W_FPA_SOFT * sq(flightPathAngle);

    // 4. Tangential velocity — must be high enough for orbit insertion
    double minVtan = constraints.minTangentialVelocity();
    if (vTangential < minVtan) {
      cost += 5.0 * sq((minVtan - vTangential) / minVtan);
    }

    // 5. Smooth guard rails. The altitude floor is the environment's, not a constant: a hand-off
    // the vacuum profile is free to make at 30 km is a drag wall for the stage that coasts from it.
    double altitudeFloor =
        maneuver.hasDrag() ? DRAG_HANDOFF_ALTITUDE_FLOOR : VACUUM_HANDOFF_ALTITUDE_FLOOR;
    if (alt < altitudeFloor) cost += 100.0 * sq((altitudeFloor - alt) / altitudeFloor);
    if (ecc > 1.0) cost += 100.0 * sq(ecc - 1.0);
    if (apogee < 100_000) cost += 50.0 * sq((100_000 - apogee) / 100_000);
    if (vNorm < 2000) cost += 100.0 * sq((2000 - vNorm) / 2000);

    // 6. Periapsis safety: a GT exit with periapsis far below ground gives the
    // transfer phase a near-impossible starting point (Earth-piercing orbit).
    // Penalize trajectories whose orbital periapsis falls more than 200 km
    // below sea level so CMA-ES is pushed towards a near-orbital hand-off.
    //
    // VACUUM ONLY, and that is not a precaution — measured, this term is what blocks the drag-on
    // solution. A hand-off high enough to
    // clear the atmosphere is reached by lofting on a shortened core burn, so it is steep and
    // eccentric and its periapsis is necessarily deep: the one candidate of the box that both
    // clears the air and holds the apogee window sits at 103 km on a −1663 km periapsis, and this
    // term charged it 1605.5 of its 1605.8. It has nothing to protect there either — the coast the
    // transfer flies from the hand-off is the ascending branch, so it never reaches that periapsis.
    // Under drag the altitude floor of §5 bounds the same coast, at the quantity drag reads.
    if (!maneuver.hasDrag()) {
      double periFloor = -200_000.0;
      if (periapsis < periFloor) {
        cost += 30.0 * sq((periFloor - periapsis) / 200_000.0);
      }
    }

    // 7. Dropped stages that are not meant to orbit: see W_DROPPED_STAGE_ORBIT.
    cost += droppedStagePenalty();

    // 8. Dynamic pressure above what the launcher stands: see W_DYNAMIC_PRESSURE.
    double excess = propagation.lastPeakDynamicPressure() / maxDynamicPressure - 1.0;
    if (excess > 0) cost += W_DYNAMIC_PRESSURE * sq(excess);

    cost += W_P * (initialState.getMass() - state.getMass()) / initialState.getMass();

    return cost;
  }

  /**
   * The {@link #W_DROPPED_STAGE_ORBIT} charge of the candidate just flown on this thread: one term
   * per booster or core dropped on an orbit whose perigee clears the floor, zero otherwise.
   */
  private double droppedStagePenalty() {
    double penalty = 0.0;
    for (AscentJettison jettison : propagation.lastJettisons()) {
      if (!NON_ORBITAL_ROLES.contains(jettison.role())) {
        continue;
      }
      double perigee = perigeeAltitude(jettison.preJettisonState());
      if (perigee > ReentryGuard.SUBSURFACE_FLOOR) {
        penalty +=
            W_DROPPED_STAGE_ORBIT
                * sq((perigee - ReentryGuard.SUBSURFACE_FLOOR) / DROPPED_STAGE_PERIGEE_SCALE);
      }
    }
    return penalty;
  }

  /**
   * Osculating perigee of {@code state} above the WGS84 equatorial radius (m), on the same
   * Earth-fixed µ as the hand-off grading. Finite on a hyperbola as well, where {@code a < 0}.
   */
  private static double perigeeAltitude(SpacecraftState state) {
    KeplerianOrbit orbit =
        new KeplerianOrbit(
            state.getPVCoordinates(), state.getFrame(), state.getDate(), Constants.WGS84_EARTH_MU);
    return orbit.getA() * (1.0 - orbit.getE()) - WGS84_EARTH_EQUATORIAL_RADIUS;
  }
}
