package com.smousseur.orbitlab.simulation.mission.vehicle.model;

import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import java.util.Objects;
import org.orekit.utils.Constants;

/**
 * How a launcher reduces the thrust of its lower stages while it climbs: a fixed reduction while
 * the air is at its thickest, and a ceiling on the load factor as the tanks empty.
 *
 * <p>The reduction is dated from lift-off rather than triggered by the dynamic pressure it is there
 * to hold down. Every date of an ascent is known before it is flown, and a reduction depending on
 * the trajectory would make the flame-out dates depend on it too.
 *
 * <p><b>The reduction is the one of the boosters.</b> A core burning beside them holds a level of
 * its own, {@link AscentProfile#coreThrottle()}, and {@link #besideCore} makes one program of the
 * two; once alone, or on a launcher without boosters, the core follows the reduction itself. The
 * ceiling on the load factor holds every engine back in the same proportion.
 *
 * @param reducedLevel the fraction of the thrust held during the reduction, within (0, 1]; 1 means
 *     there is none
 * @param reductionStart when the thrust starts going down (s since lift-off)
 * @param reductionEnd when it is back to full (s since lift-off)
 * @param maxLoadFactor the thrust over weight the engines are throttled to stay under, in standard
 *     gravities, {@link Double#POSITIVE_INFINITY} for none; drag is not deducted, so the load felt
 *     in the air is a little lower
 * @param core how the core burning beside the boosters is held back, {@link
 *     CoreThrottle#FULL_THRUST} when there is none
 * @param coreShare the part of that core in the full thrust of the block, within [0, 1), zero when
 *     there is none
 */
public record ThrottleProgram(
    double reducedLevel,
    double reductionStart,
    double reductionEnd,
    double maxLoadFactor,
    CoreThrottle core,
    double coreShare) {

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

  /** A program every engine of the stage follows. */
  public ThrottleProgram(
      double reducedLevel, double reductionStart, double reductionEnd, double maxLoadFactor) {
    this(reducedLevel, reductionStart, reductionEnd, maxLoadFactor, CoreThrottle.FULL_THRUST, 0.0);
  }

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
    Objects.requireNonNull(core, "core");
    if (!(coreShare >= 0 && coreShare < 1)) {
      throw new IllegalArgumentException("coreShare must be within [0, 1): " + coreShare);
    }
  }

  /**
   * The program of a block whose boosters follow this one beside a core.
   *
   * @param core how that core is held back
   * @param coreShare the part of the core in the full thrust of the block, within [0, 1)
   * @return the program of the block
   */
  public ThrottleProgram besideCore(CoreThrottle core, double coreShare) {
    return new ThrottleProgram(
        reducedLevel, reductionStart, reductionEnd, maxLoadFactor, core, coreShare);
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
   * Whether the core takes more of the thrust of its block at some instants than at others, so that
   * how the block shares its propellant depends on when it burns it.
   *
   * @return {@code true} when the boosters or the core are held back without the other
   */
  public boolean sharesUnevenly() {
    return coreShare > 0 && (hasReduction() || !core.isFullThrust());
  }

  /**
   * Whether this program never reduces anything.
   *
   * @return {@code true} at full thrust from lift-off to flame-out
   */
  public boolean isFullThrust() {
    return !hasReduction() && core.isFullThrust() && maxLoadFactor == Double.POSITIVE_INFINITY;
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
    return Math.min(
        scheduled(secondsSinceLiftoff),
        maxLoadFactor * Constants.G0_STANDARD_GRAVITY * mass / thrust);
  }

  /** The fraction of its thrust the stage applies as long as the load factor allows it. */
  private double scheduled(double secondsSinceLiftoff) {
    double boosters = (1.0 - reducedLevel) * reductionShare(secondsSinceLiftoff);
    return 1.0 - (1.0 - coreShare) * boosters - coreShare * core.heldBack(secondsSinceLiftoff);
  }

  /** The part of the core in what the block burns at an instant, whatever the load factor. */
  private double corePart(double secondsSinceLiftoff) {
    return coreShare * core.fraction(secondsSinceLiftoff) / scheduled(secondsSinceLiftoff);
  }

  /** How far into the reduction the thrust is: 0 at full thrust, 1 at the reduced level. */
  private double reductionShare(double secondsSinceLiftoff) {
    if (!hasReduction()) {
      return 0.0;
    }
    return ramp(Math.min(secondsSinceLiftoff - reductionStart, reductionEnd - secondsSinceLiftoff));
  }

  /** How far a ramp has gone, from 0 to 1, a while after it opened (s). */
  static double ramp(double seconds) {
    double ramp = Math.clamp(seconds / RAMP_SECONDS, 0.0, 1.0);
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
    if (isFullThrust()) {
      return propellant / propulsion.massFlow();
    }
    return burn(secondsSinceLiftoff, mass, propellant, false, propulsion).seconds();
  }

  /**
   * What the core of a block has burnt, from lift-off, by the time its boosters have burnt a given
   * propellant.
   *
   * @param mass the mass of the whole vehicle at lift-off (kg)
   * @param byTheBoosters the propellant burnt by the boosters (kg)
   * @param block the engine of the block at full thrust, whose boosters and core burn at the same
   *     specific impulse
   * @return the propellant burnt by the core (kg)
   */
  public double burntByTheCore(double mass, double byTheBoosters, PropulsionSystem block) {
    return burn(0.0, mass, byTheBoosters, true, block).byTheCore();
  }

  /**
   * What the boosters of a block have burnt, from lift-off, out of what the whole block has.
   *
   * @param mass the mass of the whole vehicle at lift-off (kg)
   * @param byTheBlock the propellant burnt by the boosters and the core together (kg)
   * @param block the engine of the block at full thrust, whose boosters and core burn at the same
   *     specific impulse
   * @return the propellant burnt by the boosters (kg)
   */
  public double burntByTheBoosters(double mass, double byTheBlock, PropulsionSystem block) {
    return burn(0.0, mass, byTheBlock, false, block).byTheBoosters();
  }

  /** What a burn has come to: how long it lasted (s), and what it and its core burnt (kg). */
  private record Burnt(double seconds, double total, double byTheCore) {

    private double byTheBoosters() {
      return total - byTheCore;
    }
  }

  /** Follows a burn from an instant until it, or its boosters alone, have burnt a propellant. */
  private Burnt burn(
      double from,
      double mass,
      double propellant,
      boolean byTheBoosters,
      PropulsionSystem propulsion) {
    double seconds = from;
    double total = 0.0;
    double core = 0.0;
    while (true) {
      double left = propellant - (byTheBoosters ? total - core : total);
      double step = Math.min(STEP_SECONDS, nextCorner(seconds) - seconds);
      double flow = flowOver(step, seconds, mass - total, propulsion);
      double part = corePart(seconds + 0.5 * step);
      double counted = byTheBoosters ? flow * (1.0 - part) : flow;
      boolean last = counted * step >= left;
      if (last) {
        double estimate = left / counted;
        flow = flowOver(estimate, seconds, mass - total, propulsion);
        part = corePart(seconds + 0.5 * estimate);
        step = left / (byTheBoosters ? flow * (1.0 - part) : flow);
      }
      seconds += step;
      total += flow * step;
      core += part * flow * step;
      if (last) {
        return new Burnt(seconds - from, total, core);
      }
    }
  }

  /** The mean flow over a step, taken at its middle (kg/s). */
  private double flowOver(double step, double seconds, double mass, PropulsionSystem propulsion) {
    double fullFlow = propulsion.massFlow();
    double openingFlow = fullFlow * fraction(seconds, mass, propulsion.thrust());
    return fullFlow
        * fraction(seconds + 0.5 * step, mass - 0.5 * step * openingFlow, propulsion.thrust());
  }

  /** The next instant a ramp opens or ends, infinity when none is left. */
  private double nextCorner(double seconds) {
    double next = Double.POSITIVE_INFINITY;
    if (hasReduction()) {
      next = nextEnd(reductionStart, seconds, next);
      next = nextEnd(reductionEnd - RAMP_SECONDS, seconds, next);
    }
    return core.isFullThrust() ? next : nextEnd(core.start(), seconds, next);
  }

  /** The first end still ahead of the ramp opening at an instant, unless another comes sooner. */
  private static double nextEnd(double opening, double seconds, double sooner) {
    if (opening > seconds + CORNER_EPSILON) {
      return Math.min(sooner, opening);
    }
    double end = opening + RAMP_SECONDS;
    return end > seconds + CORNER_EPSILON ? Math.min(sooner, end) : sooner;
  }
}
