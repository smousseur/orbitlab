package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticHohmannTransferStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticParkingInsertionStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticPlaneTrimAtNodeStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import java.util.List;
import org.hipparchus.analysis.UnivariateFunction;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.optim.MaxEval;
import org.hipparchus.optim.nonlinear.scalar.GoalType;
import org.hipparchus.optim.univariate.BrentOptimizer;
import org.hipparchus.optim.univariate.SearchInterval;
import org.hipparchus.optim.univariate.UnivariateObjectiveFunction;
import org.hipparchus.util.FastMath;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.utils.Constants;

/**
 * What the upper stage flies from the end of the ascent to the first orbit of the mission, read for
 * the propellant it keeps. That is what one ascent is preferred to another for.
 *
 * <p><b>Why it is flown and not estimated.</b> The cost of an insertion as two impulses ranks the
 * ascents of an Ariane 64 wrongly: its upper stage starts at 0.4 g, and spends on a long burn what
 * the impulse does not see.
 *
 * <p>The stages flown here are its own and not those of the mission: the candidates of a search are
 * flown side by side, and a stage of the mission keeps the plan of its last flight.
 *
 * <p>Immutable, and flown from several threads at once.
 */
public final class UpperStageInsertion {
  private static final double EARTH_RADIUS = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;

  /**
   * How far (m) an apsis may be from its target at no charge. The trim that follows corrects that
   * much.
   */
  private static final double FREE_MISS = 40_000.0;

  /**
   * Propellant charged per metre of apsis beyond {@link #FREE_MISS} (kg/m). Far more than closing
   * the gap takes, so that an ascent never saves propellant by falling short of the orbit.
   */
  private static final double MISS_CHARGE = 0.05;

  /**
   * How far (m) above the target the top of a climb may lie. The best ascents end within a few
   * hundred kilometres of it, and coming back from higher takes hours of coast: one start of a
   * Falcon Heavy with 3 t aboard ended on an orbit whose top the insertion waited for endlessly.
   */
  private static final double MAX_OVERSHOOT = 3_000_000.0;

  /** Step of the scan that brackets the cheapest two-impulse transfer (m/s). */
  private static final double SPEED_STEP = 2.0;

  /** How far that scan looks (m/s). */
  private static final double SPEED_REACH = 2_500.0;

  private final List<MissionStage> stages;
  private final double perigeeAltitude;
  private final double apogeeAltitude;
  private final boolean parking;

  private UpperStageInsertion(
      List<MissionStage> stages, double perigeeAltitude, double apogeeAltitude, boolean parking) {
    this.stages = List.copyOf(stages);
    this.perigeeAltitude = perigeeAltitude;
    this.apogeeAltitude = apogeeAltitude;
    this.parking = parking;
  }

  /**
   * An insertion into the orbit of the mission itself.
   *
   * @param perigeeAltitude the target perigee altitude (m)
   * @param apogeeAltitude the target apogee altitude (m)
   * @param plane the target orbital plane
   * @param launchLatitudeDeg the launch site latitude (<b>degrees</b>), which tells whether that
   *     plane is commanded and has to be trimmed
   * @return the insertion
   */
  public static UpperStageInsertion direct(
      double perigeeAltitude, double apogeeAltitude, LaunchPlane plane, double launchLatitudeDeg) {
    MissionStage transfer =
        new AnalyticHohmannTransferStage(
            "Transfer estimate", perigeeAltitude, apogeeAltitude, plane.targetInclination(), false);
    List<MissionStage> stages =
        plane.commands(FastMath.toRadians(launchLatitudeDeg))
            ? List.of(
                transfer,
                new AnalyticPlaneTrimAtNodeStage(
                    "Plane trim estimate", plane.targetInclination(), false))
            : List.of(transfer);
    return new UpperStageInsertion(stages, perigeeAltitude, apogeeAltitude, false);
  }

  /**
   * An insertion into a circular parking orbit, which the upper stage leaves later on.
   *
   * @param altitude the altitude of the parking orbit (m)
   * @return the insertion
   */
  public static UpperStageInsertion parking(double altitude) {
    return new UpperStageInsertion(
        List.of(new AnalyticParkingInsertionStage("Parking estimate", altitude, false)),
        altitude,
        altitude,
        true);
  }

  /**
   * Flies the insertion and returns the propellant the upper stage keeps, less what the orbit it
   * reached still lacks. Negative when the ascent leaves too little to reach it.
   *
   * @param handOff the state at the end of the ascent
   * @param mission the parent mission, read for its vehicle and what it flies through
   * @return the propellant left (kg)
   * @throws RuntimeException if no insertion can be flown from that state, or if it climbs more
   *     than {@link #MAX_OVERSHOOT} above the target
   */
  public double propellantLeft(SpacecraftState handOff, Mission mission) {
    refuseOvershoot(handOff);
    ActiveStageInfo upperStage = mission.getVehicle().resolveActiveStage(handOff.getMass());
    SpacecraftState state = handOff;
    for (MissionStage stage : stages) {
      state = stage.propagateStandalone(state, mission);
    }
    if (parking) {
      // The upper stage pays for the defects of a parking orbit when it leaves it.
      double exhaustVelocity = upperStage.propulsion().isp() * Constants.G0_STANDARD_GRAVITY;
      double massOnceCircular =
          state.getMass()
              * FastMath.exp(
                  -circularizationDeltaV(state, EARTH_RADIUS + apogeeAltitude) / exhaustVelocity);
      return massOnceCircular - upperStage.depletionFloor();
    }
    return state.getMass() - upperStage.depletionFloor() - MISS_CHARGE * chargedMiss(state);
  }

  private void refuseOvershoot(SpacecraftState handOff) {
    KeplerianOrbit orbit = new KeplerianOrbit(handOff.getOrbit());
    double top = orbit.getA() * (1.0 + orbit.getE()) - EARTH_RADIUS;
    if (orbit.getE() >= 1.0 || top > apogeeAltitude + MAX_OVERSHOOT) {
      throw new OrbitlabException(
          "The ascent climbs too far above its orbit: a = "
              + orbit.getA()
              + " m, e = "
              + orbit.getE());
    }
  }

  private double chargedMiss(SpacecraftState state) {
    KeplerianOrbit orbit = new KeplerianOrbit(state.getOrbit());
    double perigee = orbit.getA() * (1.0 - orbit.getE()) - EARTH_RADIUS;
    double apogee = orbit.getA() * (1.0 + orbit.getE()) - EARTH_RADIUS;
    return FastMath.max(0.0, FastMath.abs(perigee - perigeeAltitude) - FREE_MISS)
        + FastMath.max(0.0, FastMath.abs(apogee - apogeeAltitude) - FREE_MISS);
  }

  /**
   * The cheapest two impulses that lead from {@code state} to the circular orbit of radius {@code
   * targetRadius} in the same plane (m/s): one now, onto an orbit that touches that radius, and one
   * on reaching it.
   */
  static double circularizationDeltaV(SpacecraftState state, double targetRadius) {
    double mu = state.getOrbit().getMu();
    Vector3D position = state.getPosition();
    Vector3D velocity = state.getPVCoordinates().getVelocity();
    double radius = position.getNorm();
    double radial = velocity.dotProduct(position.normalize());
    double horizontal = FastMath.sqrt(velocity.getNormSq() - radial * radial);
    double circular = FastMath.sqrt(mu / targetRadius);

    UnivariateFunction cost =
        speed -> {
          double speedOnArrival = radius * speed / targetRadius;
          double radialSquared =
              speedOnArrival * speedOnArrival
                  - speed * speed
                  + 2.0 * mu / radius
                  - 2.0 * mu / targetRadius;
          double departureRadial = FastMath.sqrt(FastMath.max(0.0, radialSquared));
          return FastMath.hypot(departureRadial - FastMath.abs(radial), speed - horizontal)
              + FastMath.abs(circular - speedOnArrival);
        };

    // The horizontal speed that leaves on an apsis bounds those that touch the target radius. The
    // cost falls towards it with a vertical slope, so the scan starts from it instead of passing
    // by.
    double tangent = FastMath.sqrt(2.0 * mu * targetRadius / (radius * (radius + targetRadius)));
    double step = radius < targetRadius ? -SPEED_STEP : SPEED_STEP;
    double best = tangent;
    double cheapest = cost.value(tangent);
    for (double reach = SPEED_STEP; reach < SPEED_REACH; reach += SPEED_STEP) {
      double speed = tangent + FastMath.copySign(reach, step);
      double candidate = cost.value(speed);
      if (candidate < cheapest) {
        cheapest = candidate;
        best = speed;
      }
    }
    double before = best == tangent ? tangent : best - step;
    double after = best + step;
    return FastMath.min(
        cheapest,
        new BrentOptimizer(1.0e-10, 1.0e-6)
            .optimize(
                new MaxEval(200),
                new UnivariateObjectiveFunction(cost),
                GoalType.MINIMIZE,
                new SearchInterval(FastMath.min(before, after), FastMath.max(before, after)))
            .getValue());
  }
}
