package com.smousseur.orbitlab.simulation.mission.vehicle.model;

/**
 * How a launcher holds its core back while the boosters burn beside it: it leaves the pad at full
 * thrust, comes down to a level of its own, and keeps it until the boosters are gone. It then
 * recovers its full thrust without anything writing it.
 *
 * <p>The propellant the core spares that way is what it burns once alone. It is dated from lift-off
 * for the same reason as {@link ThrottleProgram}, whose reduction it does not follow: that one is
 * the boosters'.
 *
 * @param level the fraction of its thrust the core comes down to, within (0, 1]; 1 means it is not
 *     held back
 * @param start when its thrust starts going down (s since lift-off)
 */
public record CoreThrottle(double level, double start) {

  /** A core that burns at full thrust from lift-off to flame-out. */
  public static final CoreThrottle FULL_THRUST = new CoreThrottle(1.0, 0.0);

  public CoreThrottle {
    if (!(level > 0 && level <= 1)) {
      throw new IllegalArgumentException("level must be within (0, 1]: " + level);
    }
    if (!(start >= 0)) {
      throw new IllegalArgumentException("start cannot be negative: " + start);
    }
  }

  /**
   * Whether the core is never held back.
   *
   * @return {@code true} at full thrust from lift-off to flame-out
   */
  public boolean isFullThrust() {
    return level == 1.0;
  }

  /**
   * The fraction of its thrust the core applies at an instant, beside the boosters.
   *
   * @param secondsSinceLiftoff the time since lift-off (s)
   * @return the fraction, within (0, 1]
   */
  public double fraction(double secondsSinceLiftoff) {
    return 1.0 - heldBack(secondsSinceLiftoff);
  }

  /** The fraction of its thrust the core does not apply at an instant. */
  double heldBack(double secondsSinceLiftoff) {
    return (1.0 - level) * ThrottleProgram.ramp(secondsSinceLiftoff - start);
  }
}
