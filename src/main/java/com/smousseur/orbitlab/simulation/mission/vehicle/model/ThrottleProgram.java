package com.smousseur.orbitlab.simulation.mission.vehicle.model;

import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import org.orekit.utils.Constants;

/**
 * How a launcher reduces the thrust of its lower stages while it climbs: a fixed reduction while
 * the air is at its thickest, and a ceiling on the load factor as the tanks empty.
 *
 * <p>The reduction is dated from lift-off rather than triggered by the dynamic pressure it is there
 * to hold down. Every date of an ascent is known before it is flown, and a reduction depending on
 * the trajectory would make the flame-out dates depend on it too.
 *
 * <p>It lives beside {@link AscentProfile#coreThrottle()} and does not replace it: the core
 * throttle shares the thrust between the boosters and the core, this program scales their sum.
 *
 * @param reducedLevel the fraction of the thrust held during the reduction, within (0, 1]; 1 means
 *     there is none
 * @param reductionStart when the thrust starts going down (s since lift-off)
 * @param reductionEnd when it is back to full (s since lift-off)
 * @param maxLoadFactor the thrust over weight the engines are throttled to stay under, in standard
 *     gravities, {@link Double#POSITIVE_INFINITY} for none; drag is not deducted, so the load felt
 *     in the air is a little lower
 */
public record ThrottleProgram(
    double reducedLevel, double reductionStart, double reductionEnd, double maxLoadFactor) {

  /**
   * How long the thrust takes to go down, and to come back up (s). Both ramps are inside the
   * reduction: the reduced level is reached this long after its start.
   *
   * <p>They open and end with no slope and no curvature. A corner in the thrust makes the adaptive
   * integrator reject and shorten its steps around it: with straight ramps an ascent evaluated the
   * atmosphere 2 160 times, against 1 350 with these and 700 at full thrust.
   */
  public static final double RAMP_SECONDS = 4.0;

  /** Step of the burn integration (s): the flow changes by about 0.2 % over it at 6 g. */
  private static final double STEP_SECONDS = 0.1;

  /** Closest a step boundary may be to the end of a ramp without counting as on it (s). */
  private static final double CORNER_EPSILON = 1.0e-9;

  /** The program of a launcher that never reduces its thrust. */
  public static final ThrottleProgram FULL_THRUST =
      new ThrottleProgram(1.0, 0.0, 0.0, Double.POSITIVE_INFINITY);

  public ThrottleProgram {
    if (!(reducedLevel > 0 && reducedLevel <= 1)) {
      throw new IllegalArgumentException("reducedLevel must be within (0, 1]: " + reducedLevel);
    }
    if (reducedLevel < 1 && !(reductionStart >= 0)) {
      throw new IllegalArgumentException("reductionStart cannot be negative: " + reductionStart);
    }
    if (reducedLevel < 1 && !(reductionEnd - reductionStart >= 2 * RAMP_SECONDS)) {
      throw new IllegalArgumentException(
          "the reduction must leave room for its two ramps: "
              + reductionStart
              + " to "
              + reductionEnd);
    }
    if (!(maxLoadFactor > 0)) {
      throw new IllegalArgumentException("maxLoadFactor must be positive: " + maxLoadFactor);
    }
  }

  /**
   * Whether this program holds the thrust down for a while, whatever the mass.
   *
   * @return {@code true} when it declares a reduction
   */
  public boolean hasReduction() {
    return reducedLevel < 1.0;
  }

  /**
   * Whether this program never reduces anything.
   *
   * @return {@code true} at full thrust from lift-off to flame-out
   */
  public boolean isFullThrust() {
    return !hasReduction() && maxLoadFactor == Double.POSITIVE_INFINITY;
  }

  /**
   * The fraction of its thrust the engine applies at an instant.
   *
   * @param secondsSinceLiftoff the time since lift-off (s)
   * @param mass the mass of the whole vehicle (kg)
   * @param thrust the full thrust of the stage (N)
   * @return the fraction, within (0, 1]
   */
  public double fraction(double secondsSinceLiftoff, double mass, double thrust) {
    double scheduled = 1.0 - (1.0 - reducedLevel) * reductionShare(secondsSinceLiftoff);
    return Math.min(scheduled, maxLoadFactor * Constants.G0_STANDARD_GRAVITY * mass / thrust);
  }

  /** How far into the reduction the thrust is: 0 at full thrust, 1 at the reduced level. */
  private double reductionShare(double secondsSinceLiftoff) {
    if (!hasReduction()) {
      return 0.0;
    }
    double down = (secondsSinceLiftoff - reductionStart) / RAMP_SECONDS;
    double up = (reductionEnd - secondsSinceLiftoff) / RAMP_SECONDS;
    double ramp = Math.clamp(Math.min(down, up), 0.0, 1.0);
    return ramp * ramp * ramp * (10.0 + ramp * (-15.0 + 6.0 * ramp));
  }

  /**
   * How long a stage takes to burn a given propellant under this program.
   *
   * <p>At full thrust this is the propellant over the flow, and not an integration that would come
   * close to it: the dates of an ascent hang off this duration to the last bit.
   *
   * @param secondsSinceLiftoff the time of ignition since lift-off (s)
   * @param mass the mass of the whole vehicle at ignition (kg)
   * @param propellant the propellant to burn (kg)
   * @param propulsion the propulsion of the stage
   * @return the duration (s)
   */
  public double burnDuration(
      double secondsSinceLiftoff, double mass, double propellant, PropulsionSystem propulsion) {
    double fullFlow = propulsion.thrust() / (propulsion.isp() * Constants.G0_STANDARD_GRAVITY);
    if (isFullThrust()) {
      return propellant / fullFlow;
    }
    double seconds = secondsSinceLiftoff;
    double currentMass = mass;
    double left = propellant;
    while (true) {
      double step = Math.min(STEP_SECONDS, nextCorner(seconds) - seconds);
      double openingFlow = fullFlow * fraction(seconds, currentMass, propulsion.thrust());
      double flow =
          fullFlow
              * fraction(
                  seconds + 0.5 * step,
                  currentMass - 0.5 * step * openingFlow,
                  propulsion.thrust());
      if (flow * step >= left) {
        double closingFlow =
            fullFlow
                * fraction(
                    seconds + 0.5 * left / flow, currentMass - 0.5 * left, propulsion.thrust());
        return seconds - secondsSinceLiftoff + left / closingFlow;
      }
      seconds += step;
      currentMass -= flow * step;
      left -= flow * step;
    }
  }

  /** The next instant a ramp of the reduction opens or ends, infinity when none is left. */
  private double nextCorner(double seconds) {
    if (hasReduction()) {
      double[] corners = {
        reductionStart, reductionStart + RAMP_SECONDS, reductionEnd - RAMP_SECONDS, reductionEnd
      };
      for (double corner : corners) {
        if (corner > seconds + CORNER_EPSILON) {
          return corner;
        }
      }
    }
    return Double.POSITIVE_INFINITY;
  }
}
