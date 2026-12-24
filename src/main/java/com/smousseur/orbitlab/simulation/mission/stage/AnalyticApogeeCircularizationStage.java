package com.smousseur.orbitlab.simulation.mission.stage;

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
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.RotationConvention;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.ode.events.Action;
import org.hipparchus.util.FastMath;
import org.orekit.attitudes.FrameAlignedProvider;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.events.DateDetector;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Apogee circularization + plane change executed by a low-thrust kick motor. The burn is centered
 * on the detected apogee, but an hours-long finite burn still inflates the apogee while it executes
 * — and a subsequent apogee trim can only set the opposite side of the orbit, so that drift would
 * be locked in. The plan therefore iterates (secant) on a <em>scale of the target velocity</em>:
 * simulate the centered finite burn, measure the post-burn osculating apogee, and shave the target
 * speed until it lands on the target radius — the energy is the only knob with real authority over
 * the far apside. A vector feedback on the aimed plane normal simultaneously absorbs the plane
 * smear of the long arc, whatever its direction. The residual perigee deficit is left to the
 * downstream trim stage, whose short burn drifts negligibly.
 *
 * <p><b>A burn too long for one apogee is split over several</b>, see {@link #MAX_BURN_ARC}. Each
 * partial burn gives an equal share of what is left to deliver, centered on its own apogee, and the
 * iteration above plans the last one, which starts from where the partial ones actually lead.
 */
public class AnalyticApogeeCircularizationStage extends MissionStage {
  private static final Logger logger =
      LogManager.getLogger(AnalyticApogeeCircularizationStage.class);
  private static final double EARTH_RADIUS = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;

  /**
   * Convergence threshold on the post-burn apogee radius (m). Loose on purpose: the empirical
   * apogee-vs-β slope is ~10× weaker than the impulsive estimate, so a tight threshold makes the
   * secant crawl and β drift far (each extra % of β digs the perigee ~1 000 km deeper for the trim
   * to refill). 5 km is well inside the mission tolerance.
   */
  private static final double APOGEE_BIAS_THRESHOLD = 5_000.0;

  /**
   * Safety cap of the secant, which breaks as soon as it converges. Close to a circular orbit the
   * apogee hardly moves with β, then climbs all at once: the secant bounces between both slopes and
   * may never converge, which is why the plan is its closest iterate and not its last one.
   */
  private static final int MAX_ITERATIONS = 12;

  /**
   * Longest arc of the target orbit one burn may span (rad). Off its apogee a burn wastes
   * propellant, and the waste outgrows the reserve of the budget: a 2 t satellite on 400 N ran dry
   * over 77° on its way to 20 200 km, and one of 1.5 t over 55° on its way from 45.9° of latitude
   * to the geostationary orbit. A fuller tank does not help, since the longer burn misses the
   * orbit.
   *
   * <p>Measured from 2 500 km to the geostationary orbit, with satellites of 500 kg to 3 t: at 60°
   * some still run dry; at 50° none does, but the one whose full tank holds 1 % more than the ideal
   * burn. At 40° the burns cost 3 % less at best, and each more apogee delays the arrival by 2 to
   * 15 hours.
   */
  private static final double MAX_BURN_ARC = FastMath.toRadians(50.0);

  private final double targetAltitude;
  private final double targetInclination;

  /**
   * Creates an apogee circularization stage.
   *
   * @param name the human-readable name of this stage
   * @param targetAltitude the target circular orbit altitude (m)
   * @param targetInclination the target orbital plane inclination (rad)
   */
  public AnalyticApogeeCircularizationStage(
      String name, double targetAltitude, double targetInclination) {
    super(name);
    this.targetAltitude = targetAltitude;
    this.targetInclination = targetInclination;
  }

  @Override
  public void configure(NumericalPropagator propagator, Mission mission) {
    SpacecraftState state = mission.getCurrentState();
    List<Burn> burns = computeBurns(state, mission.getVehicle(), flightContext(state, mission));

    addBurns(propagator, state, burns, mission.getVehicle());

    AbsoluteDate endDate = burns.getLast().end();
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
    FlightContext context = flightContext(currentState, mission);
    List<Burn> burns = computeBurns(currentState, mission.getVehicle(), context);

    // Same gravity model as the plan simulation and the ephemeris generation: the hours-long
    // burn is planned against its own finite-burn drift, a Newtonian standalone flight would
    // diverge from that plan by tens of km.
    NumericalPropagator propagator =
        OrekitService.get()
            .createBurnAwarePropagator(
                context, burnAwareMaxStep(currentState, mission.getVehicle()));
    propagator.setInitialState(currentState);
    ReentryGuard.armQuiet(propagator, context.gravity());
    addBurns(propagator, currentState, burns, mission.getVehicle());
    return propagator.propagate(burns.getLast().end());
  }

  /** One scheduled burn: an inertial-fixed direction over a window. */
  private record Burn(AbsoluteDate start, double dt, Vector3D directionInertial) {
    private AbsoluteDate end() {
      return start.shiftedBy(dt);
    }
  }

  /** The burns this stage flies, in order: the partial ones, if any, then the corrected one. */
  private List<Burn> computeBurns(SpacecraftState entry, Vehicle vehicle, FlightContext context) {
    List<Burn> burns = new ArrayList<>();
    SpacecraftState state = entry;
    SpacecraftState stateAtApogee = nextApogee(state, context);
    int burnCount = burnCount(stateAtApogee, vehicle);
    for (int left = burnCount; left > 1; left--) {
      Burn partial = computePartialBurn(state, stateAtApogee, vehicle, left);
      burns.add(partial);
      state = simulateBurn(state, partial, vehicle, context);
      stateAtApogee = nextApogee(state, context);
    }
    burns.add(computeCorrectedBurn(state, stateAtApogee, vehicle, context));
    return burns;
  }

  private static SpacecraftState nextApogee(SpacecraftState state, FlightContext context) {
    SpacecraftState stateAtApogee = AnalyticTrimBurnStage.detectStateAtApogee(state, context);
    if (stateAtApogee == null) {
      throw new IllegalStateException("No apogee found for the circularization burn");
    }
    return stateAtApogee;
  }

  /** How many apogees it takes to keep each burn within {@link #MAX_BURN_ARC}. */
  private int burnCount(SpacecraftState stateAtApogee, Vehicle vehicle) {
    double dt = burnDuration(impulsiveDeltaV(stateAtApogee).getNorm(), stateAtApogee, vehicle);
    double rTarget = EARTH_RADIUS + targetAltitude;
    double meanMotion =
        FastMath.sqrt(stateAtApogee.getOrbit().getMu() / (rTarget * rTarget * rTarget));
    double arc = dt * meanMotion;
    int count = FastMath.max(1, (int) FastMath.ceil(arc / MAX_BURN_ARC));
    logger.info(
        "Circularization spans {}° of the target orbit: {} burn(s)",
        FastMath.round(FastMath.toDegrees(arc)),
        count);
    return count;
  }

  /** An equal share of what is left to deliver, when {@code burnsLeft} burns remain to fly. */
  private Burn computePartialBurn(
      SpacecraftState state, SpacecraftState stateAtApogee, Vehicle vehicle, int burnsLeft) {
    Vector3D deltaV = impulsiveDeltaV(stateAtApogee);
    double dt = burnDuration(deltaV.getNorm(), stateAtApogee, vehicle) / burnsLeft;
    return new Burn(centeredStart(state, stateAtApogee, dt), dt, deltaV.normalize());
  }

  /** The ΔV that would circularize at once from this apogee, in the target plane. */
  private Vector3D impulsiveDeltaV(SpacecraftState stateAtApogee) {
    Vector3D position = stateAtApogee.getPVCoordinates().getPosition();
    Vector3D velocity = stateAtApogee.getPVCoordinates().getVelocity();
    double speed = targetSpeed(position.getNorm(), stateAtApogee.getOrbit().getMu());
    return targetDirection(targetPlaneNormal(position, velocity), position, velocity)
        .scalarMultiply(speed)
        .subtract(velocity);
  }

  /** The speed at this radius of the orbit whose other apsis is on target. */
  private double targetSpeed(double radius, double mu) {
    double aTransfer = 0.5 * (EARTH_RADIUS + targetAltitude + radius);
    return FastMath.sqrt(mu * (2.0 / radius - 1.0 / aTransfer));
  }

  /** The horizontal direction in the plane of this normal, on the side the spacecraft flies to. */
  private static Vector3D targetDirection(
      Vector3D planeNormal, Vector3D position, Vector3D velocity) {
    Vector3D direction = Vector3D.crossProduct(planeNormal, position).normalize();
    return direction.dotProduct(velocity) < 0 ? direction.negate() : direction;
  }

  /**
   * Ideal target plane normal: the pole rotated toward the current plane by the target inclination
   * (same convention as {@code AnalyticHohmannTransferStage.computeTargetVelocityAtApogee}).
   */
  private Vector3D targetPlaneNormal(Vector3D position, Vector3D velocity) {
    Vector3D zHat = Vector3D.PLUS_K;
    if (targetInclination < 1e-10) {
      return zHat;
    }
    Vector3D wCurrent = Vector3D.crossProduct(position, velocity).normalize();
    Vector3D rotAxis = Vector3D.crossProduct(zHat, wCurrent);
    rotAxis = rotAxis.getNorm() < 1e-10 ? position.normalize() : rotAxis.normalize();
    return new Rotation(rotAxis, targetInclination, RotationConvention.VECTOR_OPERATOR)
        .applyTo(zHat);
  }

  private static double burnDuration(double dv, SpacecraftState stateAtApogee, Vehicle vehicle) {
    ActiveStageInfo stageInfo = vehicle.resolveActiveStage(stateAtApogee.getMass());
    return Physics.computeBurnDurationCapped(
        dv,
        stateAtApogee.getMass(),
        stageInfo.propulsion().isp(),
        stageInfo.propulsion().thrust(),
        stageInfo.remainingFuel(stateAtApogee.getMass()));
  }

  private static AbsoluteDate centeredStart(
      SpacecraftState state, SpacecraftState stateAtApogee, double dt) {
    AbsoluteDate start = stateAtApogee.getDate().shiftedBy(-dt / 2.0);
    return start.isBefore(state.getDate()) ? state.getDate().shiftedBy(1.0e-3) : start;
  }

  private Burn computeCorrectedBurn(
      SpacecraftState state,
      SpacecraftState stateAtApogee,
      Vehicle vehicle,
      FlightContext context) {
    double mu = stateAtApogee.getOrbit().getMu();
    Vector3D rApo = stateAtApogee.getPVCoordinates().getPosition();
    Vector3D vCurrentApo = stateAtApogee.getPVCoordinates().getVelocity();
    double rTarget = EARTH_RADIUS + targetAltitude;

    // The finite burn smears both targets while it executes: the apogee inflates (energy added
    // off-apogee) and the plane rotation delivered over a ~40° arc misses the aimed plane — as a
    // VECTOR, about an arbitrary axis (RAAN twist included), so no scalar inclination aim can
    // cancel it. Both are compensated by simulate-and-correct on the SAME simulation: a secant
    // on the target velocity scale (β) lands the post-burn apogee on target — the energy is the
    // only knob with real authority over the far apside — and a vector feedback on the aimed
    // plane normal (rotate the aim by the rotation taking the measured post-burn normal onto the
    // ideal one) absorbs the plane smear whatever its direction. The residual perigee deficit
    // goes to the trim stage, whose short burn does not drift.
    double vMagRef = FastMath.sqrt(mu / rTarget);
    double impulsiveSlope = -2.0 * rTarget * rTarget * vMagRef * vMagRef / mu;

    Vector3D nIdeal = targetPlaneNormal(rApo, vCurrentApo);
    double vMagPlan = targetSpeed(rApo.getNorm(), mu);

    Burn closestBurn = null;
    double closestBias = Double.POSITIVE_INFINITY;
    double beta = 0.0;
    double betaPrev = 0.0;
    double biasPrev = Double.NaN;
    Vector3D nAim = nIdeal;
    for (int iter = 0; iter < MAX_ITERATIONS; iter++) {
      Vector3D vTarget =
          targetDirection(nAim, rApo, vCurrentApo).scalarMultiply(vMagPlan * (1.0 - beta));
      Vector3D deltaV = vTarget.subtract(vCurrentApo);
      double dv = deltaV.getNorm();
      double dt = burnDuration(dv, stateAtApogee, vehicle);
      Burn burn = new Burn(centeredStart(state, stateAtApogee, dt), dt, deltaV.normalize());

      SpacecraftState endState = simulateBurn(state, burn, vehicle, context);
      KeplerianOrbit postBurn =
          new KeplerianOrbit(
              endState.getPVCoordinates(), endState.getFrame(), endState.getDate(), mu);
      double apogeePost = postBurn.getA() * (1.0 + postBurn.getE());
      double bias = rTarget - apogeePost;
      Vector3D wPost =
          Vector3D.crossProduct(
                  endState.getPVCoordinates().getPosition(),
                  endState.getPVCoordinates().getVelocity())
              .normalize();
      double planeError = Vector3D.angle(wPost, nIdeal);
      logger.info(
          "Circularization iter {}: beta={}, dv={} m/s, dt={}s, post-burn apogee alt={} km"
              + " (bias {} km), inclination {}°, plane error {}°",
          iter,
          beta,
          FastMath.round(dv),
          FastMath.round(dt),
          FastMath.round((apogeePost - EARTH_RADIUS) / 1000.0),
          FastMath.round(bias / 1000.0),
          FastMath.toDegrees(postBurn.getI()),
          FastMath.toDegrees(planeError));
      if (FastMath.abs(bias) < FastMath.abs(closestBias)) {
        closestBurn = burn;
        closestBias = bias;
      }
      // Apogee-only stop criterion. The plane residual (~0.25°) is a physical floor of a single
      // hours-long burn: at the burn point the plane can only rotate about the radius vector, the
      // orthogonal smear component is only correctable at a NODE (future node-targeted plane
      // trim). The vector feedback below recovers what little is reachable (~0.03°); demanding
      // more would just spin the loop and drift β.
      if (FastMath.abs(bias) < APOGEE_BIAS_THRESHOLD) {
        break;
      }

      double nextBeta;
      if (Double.isNaN(biasPrev) || FastMath.abs(bias - biasPrev) < 1.0) {
        nextBeta = beta + bias / impulsiveSlope;
      } else {
        nextBeta = beta - bias * (beta - betaPrev) / (bias - biasPrev);
      }
      betaPrev = beta;
      biasPrev = bias;
      beta = FastMath.max(-0.05, FastMath.min(0.05, nextBeta));
      // Vector feedback: rotate the aimed normal by the rotation taking the measured post-burn
      // normal onto the ideal one (gain 1 — the smear is nearly constant between iterations).
      nAim = new Rotation(wPost, nIdeal).applyTo(nAim);
    }

    logger.info(
        "Circularization plan: dt={}s, post-burn apogee bias {} km",
        FastMath.round(closestBurn.dt()),
        FastMath.round(closestBias / 1000.0));

    return closestBurn;
  }

  /** Mirrors the centered finite burn the mission will fly and returns the state at burn end. */
  private static SpacecraftState simulateBurn(
      SpacecraftState state, Burn burn, Vehicle vehicle, FlightContext context) {
    NumericalPropagator propagator =
        OrekitService.get().createBurnAwarePropagator(context, burnAwareMaxStep(state, vehicle));
    propagator.setInitialState(state);
    ReentryGuard.armQuiet(propagator, context.gravity());
    PropulsionSystem propulsion = vehicle.resolveActiveStage(state.getMass()).propulsion();
    propagator.addForceModel(maneuver(burn, propulsion, state));
    return propagator.propagate(burn.end());
  }

  private void addBurns(
      NumericalPropagator propagator, SpacecraftState state, List<Burn> burns, Vehicle vehicle) {
    ActiveStageInfo stageInfo = vehicle.resolveActiveStage(state.getMass());
    DepletionGuard.armCappedBurn(propagator, stageInfo.depletionFloor(), getName());
    for (Burn burn : burns) {
      propagator.addForceModel(maneuver(burn, stageInfo.propulsion(), state));
    }
  }

  private static ConstantThrustManeuver maneuver(
      Burn burn, PropulsionSystem propulsion, SpacecraftState state) {
    Rotation inertialToBody = new Rotation(burn.directionInertial(), Vector3D.PLUS_I);
    FrameAlignedProvider attitude = new FrameAlignedProvider(inertialToBody, state.getFrame());
    return new ConstantThrustManeuver(
        burn.start(), burn.dt(), propulsion.thrust(), propulsion.isp(), attitude, Vector3D.PLUS_I);
  }
}
