package com.smousseur.orbitlab.simulation.mission.stage;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.Physics;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.detector.DepletionGuard;
import com.smousseur.orbitlab.simulation.mission.detector.ReentryGuard;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.ode.events.Action;
import org.hipparchus.util.FastMath;
import org.hipparchus.util.MathUtils;
import org.orekit.attitudes.LofOffset;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.frames.LOFType;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.events.DateDetector;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/**
 * Deterministic two-burn insertion from the hand-over of an ascent to a circular parking orbit at a
 * target altitude, preserving the current orbital plane. It flies one of two plans.
 *
 * <p><b>The raising plan</b> takes the entry for the periapsis of an ellipse whose apoapsis is
 * below the target, the end state of a gravity turn that levels off:
 *
 * <ul>
 *   <li>Burn 1 is a pure prograde tangential burn at the entry; the transfer ellipse's apoapsis
 *       reaches the target altitude.
 *   <li>Burn 2 is a pure prograde tangential burn half a transfer later; the orbit circularizes at
 *       the target altitude in the same plane.
 * </ul>
 *
 * <p><b>The plan from the apoapsis</b> coasts to the apoapsis the vehicle really reaches, and takes
 * both burns to an apsis (see {@code computePlanFromApoapsis}). It flies the entries the raising
 * plan cannot: the ones whose apoapsis is already above the target, and the ones that are nowhere
 * near a periapsis. Both halves of the raising plan's assumption are therefore <b>checked</b>, the
 * second by the periapsis its first burn would leave (see {@code LOWEST_PERIAPSIS}): a hand-over
 * within about two degrees of level leaves 160 km or more, one still climbing at 6 or 7 degrees
 * leaves it underground.
 *
 * <p>Separately from the geometry, the stage checks it can actually <b>fly</b> the plan it just
 * computed: a burn whose duration is capped by the propellant left aboard is refused (see {@code
 * BURN_CAPACITY_TOLERANCE}), the same verdict {@link AnalyticGtoInjectionStage} returns when the
 * injection is out of reach.
 *
 * <p>The stage does not implement {@link
 * com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage}; the mission optimizer
 * propagates it via {@link #propagateStandalone(SpacecraftState, Mission)} without running CMA-ES.
 *
 * <p>Accepted approximations (v1):
 *
 * <ul>
 *   <li>Burn 1 starts at {@code epoch + 1 ms}, not centered on periapsis — for a burn of a few
 *       seconds on an orbit with period ~2700 s the resulting phase slip is &lt;0.1%.
 *   <li>Burn 2 coast is half-period minus half of burn 2's duration to center burn 2 on the
 *       apoapsis passage.
 *   <li>J2 short-period altitude oscillation (~3 km) is not compensated.
 * </ul>
 */
public class AnalyticParkingInsertionStage extends MissionStage {
  private static final Logger logger = LogManager.getLogger(AnalyticParkingInsertionStage.class);
  private static final double EARTH_RADIUS = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;

  /**
   * Retrograde ΔV tolerated before a burn is rejected as an assumption violation (m/s). Sized to
   * separate "the entry apoapsis is numerically level with the target, so this burn is a no-op"
   * from a real geometry breakdown: on the reference GEO profile burn 1 runs at +20 to +59 m/s, and
   * the run that exposed the flaw sat at −57 m/s.
   */
  private static final double DV_SIGN_TOLERANCE = 1.0;

  /**
   * Lowest periapsis altitude (m) an orbit of this stage may have: under it, a burn at the entry is
   * not a burn at a periapsis, and a parking orbit does not hold.
   *
   * <p>The first use picks the plan, and 100 km falls in a wide gap. Measured on every mission that
   * parks, from all five sites, and on parking altitudes from 200 to 2 000 km: burning at the entry
   * leaves a periapsis of 162 to 325 km behind an Ariane 64, and of −685 to −204 km behind a Falcon
   * Heavy. A hand-over that falls under it by accident is flown all the same, the plan from the
   * apoapsis being correct from any phase.
   */
  private static final double LOWEST_PERIAPSIS = 100_000.0;

  /**
   * Fraction of a burn's required duration that may be lost to propellant capping before the plan
   * is refused. Covers rounding between the Tsiolkovsky duration and the depletion duration;
   * anything beyond it is a stage that cannot deliver the ΔV it just planned.
   *
   * <p><b>Why refusing rather than under-burning.</b> {@link Physics#computeBurnDurationCapped}
   * caps a burn at depletion on the premise that the shortfall shows up later as a missed
   * objective. That premise does not hold here. Observed on the I7 GEO multi-stage sweep at {@code
   * λ(S1) = 0.3}: the gravity turn tripped the {@code DepletionGuard} on its second burn and handed
   * this stage a stack sitting exactly on its dry mass, so both burns were capped to {@code 0 s}
   * while the plan still asked for 372 and 107 m/s. Nothing refused, and the phase went on to
   * propagate 2 666 s of pure ballistics from 36 km at 7 603 m/s — a re-entering trajectory, which
   * no detector on this chain stops: the integrator follows it below the surface, the step control
   * collapses as {@code r → 0} and the evaluation never returns. The outer loop would have read
   * this λ as infeasible in seconds; instead it hung for hours.
   *
   * <p>This is the capability sibling of {@code DV_SIGN_TOLERANCE}: that one guards the sign of the
   * ΔV, this one guards the ability to deliver it.
   */
  private static final double BURN_CAPACITY_TOLERANCE = 1.0e-3;

  /**
   * Passes that settle a leveling burn and the fall it cancels, to under a millimetre per second.
   */
  private static final int LEVELING_ITERATIONS = 10;

  private final double targetAltitude;
  private final Level planLevel;

  /**
   * @param name human-readable stage name
   * @param targetAltitude target circular orbit altitude (m, above Earth surface)
   */
  public AnalyticParkingInsertionStage(String name, double targetAltitude) {
    this(name, targetAltitude, true);
  }

  /**
   * @param name human-readable stage name
   * @param targetAltitude target circular orbit altitude (m, above Earth surface)
   * @param logPlan whether the plan is logged when it is computed; {@code false} on a candidate
   *     flight, of which a search makes dozens
   */
  public AnalyticParkingInsertionStage(String name, double targetAltitude, boolean logPlan) {
    super(name);
    this.targetAltitude = targetAltitude;
    this.planLevel = logPlan ? Level.INFO : Level.DEBUG;
  }

  @Override
  public void configure(NumericalPropagator propagator, Mission mission) {
    SpacecraftState state = mission.getCurrentState();
    BurnPlan plan = computeBurnPlan(state, mission.getVehicle(), flightContext(state, mission));

    addBurns(propagator, state, plan, mission.getVehicle());

    AbsoluteDate endDate = state.getDate().shiftedBy(plan.totalDuration());
    this.configuredEndDate = endDate;
    propagator.addEventDetector(
        new DateDetector(endDate)
            .withHandler(
                (s, detector, increasing) -> {
                  mission.transitionToNextStage(s);
                  return Action.STOP;
                }));
  }

  @Override
  public double maxStepSeconds(SpacecraftState entryState, Mission mission) {
    return burnAwareMaxStep(entryState, mission.getVehicle());
  }

  @Override
  public boolean stepFollowsBurns() {
    return true;
  }

  @Override
  public SpacecraftState propagateStandalone(SpacecraftState currentState, Mission mission) {
    FlightContext planContext = flightContext(currentState, mission);
    BurnPlan plan = computeBurnPlan(currentState, mission.getVehicle(), planContext);

    // 8×8 gravity, matching the ephemeris generator: this standalone flight
    // advances
    // the state the next stage plans from, so a Newtonian point-mass field here would diverge from
    // the flown 8×8 trajectory and break the apogee-node geometry the GEO plane change relies on.
    FlightContext context = planContext;
    NumericalPropagator propagator =
        OrekitService.get()
            .createBurnAwarePropagator(
                context, burnAwareMaxStep(currentState, mission.getVehicle()));
    propagator.setInitialState(currentState);
    ReentryGuard.armQuiet(propagator, context.gravity());
    addBurns(propagator, currentState, plan, mission.getVehicle());

    return requireSustainable(
        propagator.propagate(currentState.getDate().shiftedBy(plan.totalDuration())));
  }

  /**
   * Refuses a parking orbit that dips into the atmosphere. Handed over, it fails one or two stages
   * later on the integrator's minimum step, which says nothing of the insertion.
   */
  private SpacecraftState requireSustainable(SpacecraftState parked) {
    double periapsis = periapsisAltitude(new KeplerianOrbit(parked.getOrbit()));
    if (periapsis < LOWEST_PERIAPSIS) {
      throw new OrbitlabException(
          String.format(
              "[%s] the insertion to a %.0f km circular orbit leaves a periapsis at %.0f km, under "
                  + "the %.0f km a parking orbit needs to hold",
              getName(), targetAltitude / 1000.0, periapsis / 1000.0, LOWEST_PERIAPSIS / 1000.0));
    }
    return parked;
  }

  private static double periapsisAltitude(KeplerianOrbit orbit) {
    return orbit.getA() * (1.0 - orbit.getE()) - EARTH_RADIUS;
  }

  /**
   * The two burns and the coasts around them.
   *
   * <p><b>{@code dtLead} is zero on the raising plan and only there.</b> A raising insertion burns
   * at the entry point, which it takes for the periapsis; the other one has to reach the apoapsis
   * first, and that wait is what this holds. <b>{@code dv1} and {@code dv2} keep their sign</b>:
   * the magnitude sizes the burn, the sign points it. {@code angle1} is the in-plane angle of the
   * first thrust from the velocity (rad), which only a burn away from an apsis takes off the
   * velocity's own line.
   */
  private record BurnPlan(
      double dtLead,
      double dt1,
      double dtCoast,
      double dt2,
      double dv1,
      double dv2,
      double angle1,
      double totalDuration) {}

  private BurnPlan computeBurnPlan(SpacecraftState state, Vehicle vehicle, FlightContext context) {
    double mu = state.getOrbit().getMu();

    double r1 = state.getPVCoordinates().getPosition().getNorm();
    double v1 = state.getPVCoordinates().getVelocity().getNorm();

    double r2 = EARTH_RADIUS + targetAltitude;
    double aTransfer = (r1 + r2) / 2.0;
    double vTransferPerigee = FastMath.sqrt(mu * (2.0 / r1 - 1.0 / aTransfer));
    double vTransferApogee = FastMath.sqrt(mu * (2.0 / r2 - 1.0 / aTransfer));
    double vCircTarget = FastMath.sqrt(mu / r2);

    double dv1Raw = vTransferPerigee - v1;
    double dv2Raw = vCircTarget - vTransferApogee;

    // Branch on the orbit's ACTUAL apoapsis, not on the sign of dv1Raw. The raising plan below
    // burns prograde at the entry point on the documented premise that the entry is the periapsis
    // of a sub-orbital ellipse whose apoapsis is below the target. A gravity turn still climbing at
    // hand-off breaks that premise, and dv1Raw cannot see it: computed as vTransferPerigee − |v| it
    // reads the entry as a periapsis, so it stays positive even when the orbit already reaches the
    // target altitude — sending a hand-over whose real periapsis is sub-surface down the raising
    // path, which leaves the parking orbit itself sub-orbital (BUG-26; the GEO profile hands off at
    // FPA 6.83°, apoapsis 428 km ≥ the 400 km target, periapsis −1378 km, and the raising plan then
    // parks at −372 km). The plan from the apoapsis takes both burns to an apside instead, which is
    // correct from any phase and flies the sub-orbital hand-over and the descent with one
    // arithmetic (its own javadoc). At a true periapsis the two criteria coincide — dv1Raw < 0 ⟺
    // apoapsis > target — so a near-periapsis hand-over keeps its branch unchanged.
    // The apoapsis alone is not enough: the ascent aims it at the target, so the same climbing
    // hand-over lands a few kilometres on either side of it. Under the target, the periapsis the
    // burn would leave is what gives it away.
    KeplerianOrbit entryOrbit = new KeplerianOrbit(state.getOrbit());
    double entryApoapsis = entryOrbit.getA() * (1.0 + entryOrbit.getE());
    if (entryApoapsis > r2 + DV_SIGN_TOLERANCE
        || periapsisLeftByBurningNow(state, FastMath.max(0.0, dv1Raw)) < LOWEST_PERIAPSIS) {
      return computePlanFromApoapsis(state, vehicle, context, r1);
    }
    // A retrograde ΔV2 is a different geometry again: the target below the entry radius, leaving
    // the transfer no far apsis to circularize at. Nothing here expresses it, so it is refused.
    if (dv2Raw < -DV_SIGN_TOLERANCE) {
      throw new OrbitlabException(
          String.format(
              "[%s] cannot plan the insertion to a %.0f km circular orbit from an entry at %.0f "
                  + "km: circularizing would need a retrograde ΔV2 of %.1f m/s, so the target "
                  + "sits below the entry radius and the transfer has no far apsis to burn at",
              getName(), targetAltitude / 1000.0, (r1 - EARTH_RADIUS) / 1000.0, dv2Raw));
    }
    // Within tolerance the entry apoapsis is level with the target: the correct response is no
    // burn at all, not a retrograde one.
    double dv1 = FastMath.max(0.0, dv1Raw);
    double dv2 = FastMath.max(0.0, dv2Raw);

    ActiveStageInfo stage1 = vehicle.resolveActiveStage(state.getMass());
    PropulsionSystem propulsion1 = stage1.propulsion();
    double fuelAtBurn1 = stage1.remainingFuel(state.getMass());
    double dt1 =
        Physics.computeBurnDurationCapped(
            dv1, state.getMass(), propulsion1.isp(), propulsion1.thrust(), fuelAtBurn1);
    requireDeliverable("transfer injection", dv1, dt1, state.getMass(), propulsion1, fuelAtBurn1);

    double g0Ve = propulsion1.isp() * Constants.G0_STANDARD_GRAVITY;
    double massAfterBurn1 = state.getMass() * FastMath.exp(-dv1 / g0Ve);

    // Both burns are flown by the SAME stage — this phase contains no jettison, and only a
    // jettison can change the active one (invariant on VehicleStack#resolveActiveStage). Only the
    // mass moves between them.
    double fuelAtBurn2 = stage1.remainingFuel(massAfterBurn1);
    double dt2 =
        Physics.computeBurnDurationCapped(
            dv2, massAfterBurn1, propulsion1.isp(), propulsion1.thrust(), fuelAtBurn2);
    requireDeliverable("circularization", dv2, dt2, massAfterBurn1, propulsion1, fuelAtBurn2);

    double transferPeriod =
        2.0 * FastMath.PI * FastMath.sqrt(aTransfer * aTransfer * aTransfer / mu);
    double dtCoastImpulsive = transferPeriod / 2.0;
    double dtCoast = FastMath.max(0.0, dtCoastImpulsive - dt1 / 2.0 - dt2 / 2.0);

    double totalDuration = dt1 + dtCoast + dt2;

    logger.log(
        planLevel,
        "Analytic parking plan: dv1={} m/s, dt1={}s, dtCoast={}s, dv2={} m/s, dt2={}s",
        dv1,
        dt1,
        dtCoast,
        dv2,
        dt2);

    return new BurnPlan(0.0, dt1, dtCoast, dt2, dv1, dv2, 0.0, totalDuration);
  }

  /** The periapsis altitude (m) an impulsive prograde burn at the entry would leave. */
  private static double periapsisLeftByBurningNow(SpacecraftState state, double dv) {
    PVCoordinates entry = state.getPVCoordinates();
    double scale = 1.0 + dv / entry.getVelocity().getNorm();
    PVCoordinates afterBurn =
        new PVCoordinates(entry.getPosition(), entry.getVelocity().scalarMultiply(scale));
    return periapsisAltitude(
        new KeplerianOrbit(afterBurn, state.getFrame(), state.getDate(), state.getOrbit().getMu()));
  }

  /**
   * The plan for a hand-over that is not at its periapsis, or that already carries more energy than
   * the target parking orbit.
   *
   * <p><b>Both burns move to an apsis</b>, which is the whole difference with the raising plan. The
   * vehicle coasts to its own apoapsis and brings the opposite apsis to the target there; it then
   * coasts to that apsis — which is at the target radius — and circularizes. Two apsidal burns,
   * each acting on the apsis opposite it, exactly as a Hohmann does in the other direction.
   *
   * <p><b>The apoapsis may sit on either side of the target.</b> Above it, the opposite apsis is
   * the new periapsis and the second burn brakes; below it, that apsis is the new apoapsis and the
   * second burn pushes. The signs come out of the speeds, and nothing else tells the two apart.
   *
   * <p><b>Why not simply negate burn 1 of the raising plan.</b> That plan burns at the entry point
   * on the documented assumption that the entry <em>is</em> the periapsis. A hand-over with excess
   * energy is nowhere near one — measured at a flight path angle of 7.39° and vRad = 1 085.6 m/s on
   * the Falcon Heavy lunar cells — so braking along that velocity drops the periapsis underground
   * and the following coast flies into the planet. It was tried, and the integrator refused it.
   *
   * <p>This mirrors the descending branch {@code AnalyticHohmannTransferStage} gained at {@code
   * PHY-8 / L4}, and it exists for the same reason: a launcher whose core outlives its boosters
   * hands over higher and faster than one whose block flames out in a single event.
   *
   * <p><b>The apoapsis can also be too close to burn around, or already behind.</b> An upper stage
   * of 0.4 g takes 40 to 100 s over the first burn, and a hand-over on top of an arc that falls
   * back to the ground leaves no other apoapsis to wait for. Such an entry burns at once (see
   * {@link #planBurningAtOnce}).
   *
   * @param state the hand-over state
   * @param vehicle the stack, for the active stage and its propellant
   * @param context the flight context the apsis detection propagates in
   * @param r1 the entry radius (m), for the refusal messages
   * @return the plan, never null — an unreachable geometry throws
   */
  private BurnPlan computePlanFromApoapsis(
      SpacecraftState state, Vehicle vehicle, FlightContext context, double r1) {
    KeplerianOrbit entryOrbit = new KeplerianOrbit(state.getOrbit());
    if (periapsisAltitude(entryOrbit) < LOWEST_PERIAPSIS) {
      ActiveStageInfo entryStage = vehicle.resolveActiveStage(state.getMass());
      LevelingBurn burn = levelingBurn(state, entryStage.propulsion());
      if (timeToApoapsis(entryOrbit) < burn.duration() / 2.0) {
        return planBurningAtOnce(state, entryStage, burn);
      }
    }
    SpacecraftState atApogee = AnalyticTrimBurnStage.detectStateAtApogee(state, context);
    if (atApogee == null) {
      throw new OrbitlabException(
          String.format(
              "[%s] cannot plan the insertion to a %.0f km circular orbit: the entry at %.0f km "
                  + "is no periapsis to raise the orbit from, and no apoapsis is reached within one "
                  + "period to burn at either — the arc is re-entering",
              getName(), targetAltitude / 1000.0, (r1 - EARTH_RADIUS) / 1000.0));
    }

    double mu = state.getOrbit().getMu();
    double rTarget = EARTH_RADIUS + targetAltitude;
    double ra = atApogee.getPosition().getNorm();

    // Burn 1, at apoapsis: SET the opposite apsis to the target, in whichever direction that takes.
    // Prograde on a sub-orbital hand-over, whose periapsis is below the target; retrograde when the
    // entry is a circle above it, which is the same manoeuvre read the other way. The sign is the
    // comparison of the two speeds and nothing else, so neither case is special-cased.
    double aTransfer = 0.5 * (ra + rTarget);
    double vTransferApogee = FastMath.sqrt(mu * (2.0 / ra - 1.0 / aTransfer));
    double dv1 = vTransferApogee - atApogee.getPVCoordinates().getVelocity().getNorm();

    ActiveStageInfo stage = vehicle.resolveActiveStage(atApogee.getMass());
    PropulsionSystem propulsion = stage.propulsion();
    double fuelAtBurn1 = stage.remainingFuel(atApogee.getMass());
    double dt1 =
        Physics.computeBurnDurationCapped(
            FastMath.abs(dv1),
            atApogee.getMass(),
            propulsion.isp(),
            propulsion.thrust(),
            fuelAtBurn1);
    requireDeliverable(
        dv1 < 0 ? "periapsis lowering" : "periapsis raise",
        FastMath.abs(dv1),
        dt1,
        atApogee.getMass(),
        propulsion,
        fuelAtBurn1);

    double g0Ve = propulsion.isp() * Constants.G0_STANDARD_GRAVITY;
    double massAfterBurn1 = atApogee.getMass() * FastMath.exp(-FastMath.abs(dv1) / g0Ve);

    Circularization burn2 = circularizationAfter(mu, aTransfer, massAfterBurn1, stage);
    double dv2 = burn2.dv();
    double dt2 = burn2.duration();
    double dtCoast = FastMath.max(0.0, burn2.halfTransfer() - dt1 / 2.0 - dt2 / 2.0);
    double dtToApogee = atApogee.getDate().durationFrom(state.getDate());
    double dtLead = FastMath.max(0.0, dtToApogee - dt1 / 2.0);

    logger.log(
        planLevel,
        "Analytic parking plan (from the apoapsis): {} km reached in {}s, opposite apsis to target"
            + " dv1={} m/s over {}s, coast {}s, circularize dv2={} m/s over {}s",
        (float) ((ra - EARTH_RADIUS) / 1000.0),
        (float) dtToApogee,
        (float) dv1,
        (float) dt1,
        (float) dtCoast,
        (float) dv2,
        (float) dt2);

    double angle1 = dv1 < 0 ? FastMath.PI : 0.0;
    return new BurnPlan(dtLead, dt1, dtCoast, dt2, dv1, dv2, angle1, dtLead + dt1 + dtCoast + dt2);
  }

  /**
   * The plan for a hand-over on top of an arc that falls back to the ground: the first burn starts
   * at the entry and ends level, at the speed whose opposite apsis is the target; the second one
   * circularizes there, as in the plan from the apoapsis.
   */
  private BurnPlan planBurningAtOnce(
      SpacecraftState state, ActiveStageInfo stage, LevelingBurn burn) {
    double mu = state.getOrbit().getMu();
    double r1 = state.getPosition().getNorm();
    double mass = state.getMass();
    PropulsionSystem propulsion = stage.propulsion();
    double fuelAtBurn1 = stage.remainingFuel(mass);
    double dt1 =
        Physics.computeBurnDurationCapped(
            burn.dv(), mass, propulsion.isp(), propulsion.thrust(), fuelAtBurn1);
    requireDeliverable("leveling burn", burn.dv(), dt1, mass, propulsion, fuelAtBurn1);

    double g0Ve = propulsion.isp() * Constants.G0_STANDARD_GRAVITY;
    double massAfterBurn1 = mass * FastMath.exp(-burn.dv() / g0Ve);
    double aTransfer = 0.5 * (r1 + EARTH_RADIUS + targetAltitude);
    Circularization burn2 = circularizationAfter(mu, aTransfer, massAfterBurn1, stage);
    double dt2 = burn2.duration();
    // The first burn ends level, so the transfer starts at its cutoff and not at its middle.
    double dtCoast = FastMath.max(0.0, burn2.halfTransfer() - dt2 / 2.0);

    logger.log(
        planLevel,
        "Analytic parking plan (burning at once): entry at {} km, dv1={} m/s over {}s at {} deg from"
            + " the velocity, coast {}s, circularize dv2={} m/s over {}s",
        (float) ((r1 - EARTH_RADIUS) / 1000.0),
        (float) burn.dv(),
        (float) dt1,
        (float) FastMath.toDegrees(burn.angle()),
        (float) dtCoast,
        (float) burn2.dv(),
        (float) dt2);

    return new BurnPlan(
        0.0, dt1, dtCoast, dt2, burn.dv(), burn2.dv(), burn.angle(), dt1 + dtCoast + dt2);
  }

  /**
   * A burn that ends level.
   *
   * @param dv the ΔV (m/s)
   * @param duration the time it takes with all the propellant it wants (s)
   * @param angle the in-plane angle of its thrust from the velocity at the entry (rad)
   */
  private record LevelingBurn(double dv, double duration, double angle) {}

  /**
   * The burn that takes the entry to level flight at the speed whose opposite apsis is the target.
   *
   * <p>Below orbital speed the vehicle falls while it burns, by the part of its weight its speed
   * does not carry yet, so the burn also has to cancel that fall: 75 m/s over the 104 s of the
   * slowest Ariane 64 hand-over. The duration depends on the ΔV and the fall on the duration, hence
   * the iteration.
   */
  private LevelingBurn levelingBurn(SpacecraftState state, PropulsionSystem propulsion) {
    double mu = state.getOrbit().getMu();
    Vector3D position = state.getPosition();
    Vector3D velocity = state.getPVCoordinates().getVelocity();
    double r = position.getNorm();
    double vRad = velocity.dotProduct(position) / r;
    double vTan = FastMath.sqrt(FastMath.max(0.0, velocity.getNormSq() - vRad * vRad));
    double vApsis =
        FastMath.sqrt(mu * (2.0 / r - 1.0 / (0.5 * (r + EARTH_RADIUS + targetAltitude))));
    double meanSquaredSpeed = (vTan * vTan + vTan * vApsis + vApsis * vApsis) / 3.0;
    double meanFallRate = mu / (r * r) - meanSquaredSpeed / r;

    double dvTan = vApsis - vTan;
    double dvRad = -vRad;
    double duration = 0.0;
    for (int i = 0; i < LEVELING_ITERATIONS; i++) {
      duration =
          Physics.computeBurnDuration(
              FastMath.hypot(dvTan, dvRad), state.getMass(), propulsion.isp(), propulsion.thrust());
      dvRad = -vRad + meanFallRate * duration;
    }
    double climb = FastMath.atan2(vRad, vTan);
    // The normal axis of the TNW frame points down, so a thrust above the velocity has a negative
    // angle.
    double angle = climb - FastMath.atan2(dvRad, dvTan);
    return new LevelingBurn(FastMath.hypot(dvTan, dvRad), duration, angle);
  }

  /** Seconds to the apoapsis on the osculating orbit, negative once the vehicle is past it. */
  private static double timeToApoapsis(KeplerianOrbit orbit) {
    double sincePeriapsis = MathUtils.normalizeAngle(orbit.getMeanAnomaly(), FastMath.PI);
    return (FastMath.PI - sincePeriapsis) / orbit.getKeplerianMeanMotion();
  }

  /**
   * The burn that ends the insertion, at the target end of a transfer.
   *
   * @param dv the signed ΔV (m/s)
   * @param duration the burn duration (s)
   * @param halfTransfer the time from one apsis of the transfer to the other (s)
   */
  private record Circularization(double dv, double duration, double halfTransfer) {}

  private Circularization circularizationAfter(
      double mu, double aTransfer, double mass, ActiveStageInfo stage) {
    double rTarget = EARTH_RADIUS + targetAltitude;
    PropulsionSystem propulsion = stage.propulsion();
    double vTransferAtTarget = FastMath.sqrt(mu * (2.0 / rTarget - 1.0 / aTransfer));
    double dv = FastMath.sqrt(mu / rTarget) - vTransferAtTarget;

    double fuel = stage.remainingFuel(mass);
    double duration =
        Physics.computeBurnDurationCapped(
            FastMath.abs(dv), mass, propulsion.isp(), propulsion.thrust(), fuel);
    requireDeliverable("circularization", FastMath.abs(dv), duration, mass, propulsion, fuel);

    double transferPeriod =
        2.0 * FastMath.PI * FastMath.sqrt(aTransfer * aTransfer * aTransfer / mu);
    return new Circularization(dv, duration, transferPeriod / 2.0);
  }

  /**
   * Refuses a burn the active stage cannot deliver, distinguishing a propellant-capped capability
   * limit from a planning failure — the verdict the mission optimizer and the outer propellant loop
   * read as a clean infeasibility. See {@link #BURN_CAPACITY_TOLERANCE} for why a capped burn is
   * refused here rather than flown short.
   *
   * @param burnLabel which burn of the transfer this is, for the message
   * @param dv the ΔV the plan asks this burn for (m/s)
   * @param cappedDuration the burn duration after propellant capping (s)
   * @param mass the spacecraft mass at ignition (kg)
   * @param propulsion the burning stage's propulsion
   * @param remainingFuel the propellant left in the burning stage at ignition (kg)
   */
  private void requireDeliverable(
      String burnLabel,
      double dv,
      double cappedDuration,
      double mass,
      PropulsionSystem propulsion,
      double remainingFuel) {
    if (!(dv > 0)) {
      return; // nothing to deliver — the burn is a deliberate no-op
    }
    double required = Physics.computeBurnDuration(dv, mass, propulsion.isp(), propulsion.thrust());
    if (cappedDuration >= required * (1.0 - BURN_CAPACITY_TOLERANCE)) {
      return;
    }
    double ve = propulsion.isp() * Constants.G0_STANDARD_GRAVITY;
    double burnt =
        FastMath.min(propulsion.thrust() / ve * cappedDuration, FastMath.max(0.0, remainingFuel));
    double delivered = burnt > 0 ? ve * FastMath.log(mass / (mass - burnt)) : 0.0;
    throw new OrbitlabException(
        String.format(
            "[%s] %s out of reach: burning all %.0f kg left in the active stage (%.2f s at full "
                + "thrust, Δv %.0f m/s) falls %.0f m/s short of the %.0f m/s this burn needs to "
                + "reach a %.0f km circular orbit — the stage cannot fly the plan it just computed",
            getName(),
            burnLabel,
            FastMath.max(0.0, remainingFuel),
            cappedDuration,
            delivered,
            dv - delivered,
            dv,
            targetAltitude / 1000.0));
  }

  private void addBurns(
      NumericalPropagator propagator, SpacecraftState state, BurnPlan plan, Vehicle vehicle) {
    AbsoluteDate epoch = state.getDate();
    LofOffset attitude = new LofOffset(state.getFrame(), LOFType.TNW);
    Vector3D progradeTNW = Physics.buildThrustDirectionTNW(0.0, 0.0);
    Vector3D retrogradeTNW = Physics.buildThrustDirectionTNW(FastMath.PI, 0.0);

    ActiveStageInfo stage1 = vehicle.resolveActiveStage(state.getMass());
    PropulsionSystem propulsion1 = stage1.propulsion();
    // The loud guard, unlike the sibling analytic stages: both burns here go through
    // requireDeliverable, so a propellant-capped one never reaches this propagator and the floor is
    // unreachable by construction.
    DepletionGuard.arm(propagator, stage1.depletionFloor(), getName());
    // The settling epsilon is what separates a raising burn from the phase boundary; the other plan
    // is already separated by its lead coast to the apoapsis, and adding it there would shift
    // the burn off the apsis the plan centred it on.
    AbsoluteDate burn1Start =
        plan.dtLead() > 0 ? epoch.shiftedBy(plan.dtLead()) : epoch.shiftedBy(1.0e-3);
    propagator.addForceModel(
        new ConstantThrustManeuver(
            burn1Start,
            plan.dt1(),
            propulsion1.thrust(),
            propulsion1.isp(),
            attitude,
            Physics.buildThrustDirectionTNW(plan.angle1(), 0.0)));

    // Burn 2 fires the same stage as burn 1 (no jettison in this phase, see
    // VehicleStack#resolveActiveStage), so it reuses propulsion1.
    // Off the EPOCH and not off burn 1's start, which carries a 1 ms settling offset on the
    // raising path. Hanging burn 2 off that offset would shift it by the same millisecond and
    // move every pinned GEO and MEO boundary by ~10 cm and ~0.3 kg — measured, when this was
    // written the other way.
    AbsoluteDate burn2Start = epoch.shiftedBy(plan.dtLead() + plan.dt1() + plan.dtCoast());
    propagator.addForceModel(
        new ConstantThrustManeuver(
            burn2Start,
            plan.dt2(),
            propulsion1.thrust(),
            propulsion1.isp(),
            attitude,
            plan.dv2() < 0 ? retrogradeTNW : progradeTNW));
  }
}
