package com.smousseur.orbitlab.simulation.mission.optimizer.problems;

import static com.smousseur.orbitlab.simulation.Physics.sq;
import static org.orekit.utils.Constants.WGS84_EARTH_EQUATORIAL_RADIUS;

import com.smousseur.orbitlab.simulation.mission.detector.ReentryGuard;
import com.smousseur.orbitlab.simulation.mission.maneuver.GravityTurnManeuver;
import com.smousseur.orbitlab.simulation.mission.optimizer.SimplexOptimizer;
import com.smousseur.orbitlab.simulation.mission.optimizer.StageProblem;
import com.smousseur.orbitlab.simulation.mission.optimizer.TrajectoryOptimizer;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentJettison;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentPropagation;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.ToDoubleFunction;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.util.FastMath;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.utils.Constants;

/**
 * Trajectory problem of the gravity turn, the part of the ascent that has a shape to choose.
 *
 * <p>Two variables:
 *
 * <ul>
 *   <li><b>transitionTime</b> -- time at which the gravity turn ends (MECO)
 *   <li><b>exponent</b> -- pitch program exponent controlling the gravity turn profile
 * </ul>
 *
 * <p>An ascent costs what it leaves the upper stage once the first orbit is reached, in tonnes of
 * propellant and with a minus sign. The charges added to it are limits rather than preferences: a
 * dynamic pressure the launcher does not stand, a hand-off in the air, a booster or core dropped on
 * an orbit that does not reach the ground. All three are zero on the ascents retained, or nearly.
 *
 * <p>The state at the end of the ascent is deliberately not graded for itself. Asked to end level
 * and near the target apogee, the ascents of an Ariane 64 to a sun-synchronous orbit left 2 t less
 * than ones that end lower and still climbing.
 */
public class GravityTurnProblem implements StageProblem {
  private static final Logger logger = LogManager.getLogger(GravityTurnProblem.class);

  private static final double KG_PER_TONNE = 1_000.0;

  /**
   * Tonnes charged per unit of relative excess over the dynamic pressure the launcher stands: 2 t
   * for one percent, which no ascent earns back by crossing the dense air faster.
   */
  private static final double PRESSURE_CHARGE = 200.0;

  /**
   * Altitude (m) an ascent has to end above. The upper stage coasts from there to the apogee it
   * aims at and climbs all the way, so that is the lowest altitude it ever flies: at 100 km the
   * density is four orders of magnitude under that of 40 km, where the drag of a stage alone keeps
   * it from its apogee. The ten kilometres above are margin.
   */
  private static final double HAND_OFF_FLOOR = 110_000.0;

  /** Tonnes charged per metre under {@link #HAND_OFF_FLOOR}. */
  private static final double LOW_HAND_OFF_CHARGE = 0.5e-3;

  /** Altitude (m) under which an ascent has failed, and nothing is flown from its end. */
  private static final double FAILED_HAND_OFF = 95_000.0;

  /**
   * Tonnes charged for a dropped stage that is not an orbital stage left on an orbit whose perigee
   * clears {@link ReentryGuard#SUBSURFACE_FLOOR}, per {@link #DROPPED_STAGE_PERIGEE_SCALE} of
   * perigee above it, squared.
   *
   * <p><b>Why the cost has to look at the dropped stages at all.</b> The upper stage keeps the more
   * propellant the longer the core burns, all the way to orbit if it can, and nothing in the state
   * of the payload tells a core that falls back from one that does not. Measured on an Ariane 64
   * bound for 400 km with a nearly empty upper stage: the core was dropped on a 202 × 386 km orbit
   * and was still aloft at the horizon.
   *
   * <p><b>Why that floor.</b> A perigee 50 km under the equatorial radius intersects the ground at
   * every latitude despite the 21.4 km flattening, so the stage falls within half a revolution
   * whether or not the mission flies an atmosphere. A perigee aimed at 100 km was measured to take
   * from 12 hours to more than 3 days to re-enter.
   */
  private static final double DROPPED_STAGE_CHARGE = 100.0;

  /** Perigee scale of {@link #DROPPED_STAGE_CHARGE} (m). */
  private static final double DROPPED_STAGE_PERIGEE_SCALE = 200_000.0;

  /** Roles of the dropped stages {@link #DROPPED_STAGE_CHARGE} looks at: those not to orbit. */
  private static final Set<StageRole> NON_ORBITAL_ROLES =
      Collections.unmodifiableSet(EnumSet.of(StageRole.BOOSTER, StageRole.CORE));

  /** Cost of an ascent whose end the upper stage cannot fly an insertion from. */
  private static final double FAILED_INSERTION_COST = 1_000.0;

  /** Cost of an ascent that fails before its end, or ends too low. */
  private static final double FAILED_ASCENT_COST = 2_000.0;

  /** How far into the turn (s) the search reads the pitch. See {@link #variables}. */
  private static final double EARLY_SECONDS = 30.0;

  /**
   * MECO dates the search starts from, as fractions of the burn of the upper stage. The best ascent
   * lies in a different region from one mission to the next, a Falcon Heavy even having two, and a
   * descent does not cross from one to the other. Fractions are what the two launchers have in
   * common: the best ascents of one end 220 to 410 s after lift-off, those of the other 480 to 840.
   */
  private static final double[] START_BURN_FRACTIONS = {0.03, 0.16, 0.29, 0.42, 0.55};

  /** First step of the descent along the MECO date, as a fraction of the upper stage's burn. */
  private static final double STEP_BURN_FRACTION = 0.075;

  /**
   * Early pitch the search starts from. The best ascents lie between 1.06 and 1.22, whatever the
   * launcher, the site and the orbit.
   */
  private static final double START_EARLY_PITCH = 1.17;

  /** First step of the descent along the early pitch. */
  private static final double EARLY_PITCH_STEP = 0.02;

  /** Difference (t) between the ascents compared under which the search ends. */
  private static final double COST_TOLERANCE = 0.04;

  /**
   * Flights past which the search ends, whatever it was given. It takes 20 to 55 of them, and those
   * past the thirtieth are worth less than 50 kg.
   */
  private static final int MAX_FLIGHTS = 60;

  private static final double MIN_EXPONENT = 0.15;
  private static final double MAX_EXPONENT = 1.5;

  private final GravityTurnManeuver maneuver;
  private final SpacecraftState initialState;
  private final AscentPropagation propagation;
  private final ToDoubleFunction<SpacecraftState> propellantLeft;
  private final double maxDynamicPressure;

  /**
   * Creates the problem of one gravity turn.
   *
   * @param maneuver the gravity turn maneuver, read for when the stages of the launcher burn
   * @param initialState the spacecraft state at the beginning of the gravity turn
   * @param propagation how a candidate is flown from gravity-turn entry to MECO
   * @param propellantLeft the propellant (kg) the upper stage keeps once it has reached the first
   *     orbit from the state it is given, called from several threads at once; it throws when no
   *     insertion can be flown from there
   * @param maxDynamicPressure the dynamic pressure the launcher may climb through (Pa), infinite
   *     when it is not limited
   */
  public GravityTurnProblem(
      GravityTurnManeuver maneuver,
      SpacecraftState initialState,
      AscentPropagation propagation,
      ToDoubleFunction<SpacecraftState> propellantLeft,
      double maxDynamicPressure) {
    this.maneuver = maneuver;
    this.initialState = initialState;
    this.propagation = propagation;
    this.propellantLeft = propellantLeft;
    this.maxDynamicPressure = maxDynamicPressure;
  }

  /** Before the first of these dates the core never fires; an earlier MECO changes nothing. */
  @Override
  public double[] getLowerBounds() {
    return new double[] {maneuver.getStagingFloor(), MIN_EXPONENT};
  }

  /** After the last of these dates the upper stage has run dry. */
  @Override
  public double[] getUpperBounds() {
    return new double[] {
      maneuver.getStagingCompleteTime() + maneuver.getUpperStageBurnCapacity(), MAX_EXPONENT
    };
  }

  /**
   * {@inheritDoc}
   *
   * <p>The seed is ignored: this search draws nothing at random.
   */
  @Override
  public TrajectoryOptimizer optimizer(
      int maxEvaluations, long seed, MissionProgressListener progress) {
    double burn = maneuver.getUpperStageBurnCapacity();
    List<double[]> starts =
        Arrays.stream(START_BURN_FRACTIONS)
            .mapToObj(
                fraction ->
                    new double[] {
                      maneuver.getStagingCompleteTime() + fraction * burn, START_EARLY_PITCH
                    })
            .toList();
    return new SimplexOptimizer(
        this,
        GravityTurnProblem::variables,
        starts,
        new double[] {-STEP_BURN_FRACTION * burn, EARLY_PITCH_STEP},
        COST_TOLERANCE,
        FastMath.min(maxEvaluations, MAX_FLIGHTS),
        progress);
  }

  /**
   * The variables of the ascent ending at a given date with a given early pitch.
   *
   * <p>A turn has made the fraction {@code (t / transitionTime)^exponent} of its pitch at the time
   * {@code t}. The early pitch is minus the logarithm of that fraction at {@link #EARLY_SECONDS}.
   * It decides alone how steeply the vehicle crosses the dense air, hence the dynamic pressure it
   * meets, which leaves the MECO date free to move without going over the limit.
   *
   * @param point the MECO date (s after the start of the turn) and the early pitch
   * @return transitionTime and exponent
   */
  static double[] variables(double[] point) {
    return new double[] {point[0], point[1] / FastMath.log(point[0] / EARLY_SECONDS)};
  }

  @Override
  public SpacecraftState propagate(double[] variables) {
    return propagation.propagate(initialState, variables);
  }

  @Override
  public double computeCost(SpacecraftState state) {
    double altitude = state.getPosition().getNorm() - WGS84_EARTH_EQUATORIAL_RADIUS;
    // A propagation that failed hands back the state it started from.
    boolean flown = state.getDate().durationFrom(initialState.getDate()) >= 1.0;
    if (!flown || altitude < FAILED_HAND_OFF) {
      return FAILED_ASCENT_COST + FastMath.max(0.0, FAILED_HAND_OFF - altitude) / 1_000.0;
    }

    double left;
    try {
      left = propellantLeft.applyAsDouble(state);
    } catch (CancellationException stop) {
      throw stop;
    } catch (RuntimeException e) {
      logger.debug("No insertion from this ascent: {}", e.getMessage());
      return FAILED_INSERTION_COST;
    }

    double excess = propagation.lastPeakDynamicPressure() / maxDynamicPressure - 1.0;
    return -left / KG_PER_TONNE
        + PRESSURE_CHARGE * FastMath.max(0.0, excess)
        + LOW_HAND_OFF_CHARGE * FastMath.max(0.0, HAND_OFF_FLOOR - altitude)
        + droppedStageCharge();
  }

  /**
   * The {@link #DROPPED_STAGE_CHARGE} of the candidate just flown on this thread: one term per
   * booster or core dropped on an orbit whose perigee clears the floor, zero otherwise.
   */
  private double droppedStageCharge() {
    double charge = 0.0;
    for (AscentJettison jettison : propagation.lastJettisons()) {
      if (!NON_ORBITAL_ROLES.contains(jettison.role())) {
        continue;
      }
      double perigee = perigeeAltitude(jettison.preJettisonState());
      if (perigee > ReentryGuard.SUBSURFACE_FLOOR) {
        charge +=
            DROPPED_STAGE_CHARGE
                * sq((perigee - ReentryGuard.SUBSURFACE_FLOOR) / DROPPED_STAGE_PERIGEE_SCALE);
      }
    }
    return charge;
  }

  /**
   * Osculating perigee of {@code state} above the WGS84 equatorial radius (m). Finite on a
   * hyperbola as well, where {@code a < 0}.
   */
  private static double perigeeAltitude(SpacecraftState state) {
    KeplerianOrbit orbit =
        new KeplerianOrbit(
            state.getPVCoordinates(), state.getFrame(), state.getDate(), Constants.WGS84_EARTH_MU);
    return orbit.getA() * (1.0 - orbit.getE()) - WGS84_EARTH_EQUATORIAL_RADIUS;
  }
}
