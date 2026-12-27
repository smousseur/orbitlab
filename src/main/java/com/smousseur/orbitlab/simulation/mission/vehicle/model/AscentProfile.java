package com.smousseur.orbitlab.simulation.mission.vehicle.model;

import java.util.Objects;

/**
 * Flight-profile parameters imposed by the launcher (launcher-driven profile). These are
 * operational constraints of the vehicle (tower clearance, staging sequence), not optimization
 * variables.
 *
 * @param verticalAscentDuration the duration of the purely vertical ascent after lift-off (s)
 * @param pitchKickAngleDeg the initial pitch kick angle starting the gravity turn (degrees)
 * @param interstageCoastDuration the unpowered coast between MECO and next-stage ignition (s)
 * @param coreThrottle the fraction of its thrust the core stage applies while the boosters burn
 *     alongside it, within (0, 1]; 1 means the core is not throttled. It lives here rather than on
 *     the stage because a throttle held during a shared phase is a flight program, not an engine
 *     property, and it is read by nothing but the parallel block: at booster jettison the core
 *     recovers full thrust without anything writing it.
 * @param dragHandoffAngleDeg the steepest flight path angle this launcher's best ascent through air
 *     ends at (degrees), margin included. It decides when the search of the ascent may stop, not
 *     which ascent is the better one: an ascent that costs more than ending at this angle is worth
 *     searching past. Set above what the launcher needs, it lets a failed ascent through; set
 *     below, the search spends its whole budget and settles on the same ascent.
 * @param maxDynamicPressure the dynamic pressure this launcher may climb through (Pa), {@link
 *     #NO_PRESSURE_LIMIT} when it declares none. The search of the ascent pays for exceeding it, so
 *     it is held to about one percent rather than exactly.
 * @param throttle how the lower stages reduce their thrust while they climb, {@link
 *     ThrottleProgram#FULL_THRUST} when they do not. A reduction may not start before the vertical
 *     ascent ends, which is flown at full thrust.
 */
public record AscentProfile(
    double verticalAscentDuration,
    double pitchKickAngleDeg,
    double interstageCoastDuration,
    double coreThrottle,
    double dragHandoffAngleDeg,
    double maxDynamicPressure,
    ThrottleProgram throttle) {

  /**
   * Angle of an ascent that ends level (degrees). It is what a profile declares by default because
   * the two errors are not alike: too low, the search is slow and logs a warning; too high, it
   * silently keeps an ascent that does not reach orbit.
   */
  public static final double LEVEL_HANDOFF_ANGLE_DEG = 2.5;

  /** Dynamic pressure of a launcher whose ascent is not limited by it (Pa). */
  public static final double NO_PRESSURE_LIMIT = Double.POSITIVE_INFINITY;

  /** A flight profile whose core is not throttled and whose ascent ends level. */
  public AscentProfile(
      double verticalAscentDuration, double pitchKickAngleDeg, double interstageCoastDuration) {
    this(verticalAscentDuration, pitchKickAngleDeg, interstageCoastDuration, 1.0);
  }

  /** A flight profile whose ascent ends level. */
  public AscentProfile(
      double verticalAscentDuration,
      double pitchKickAngleDeg,
      double interstageCoastDuration,
      double coreThrottle) {
    this(
        verticalAscentDuration,
        pitchKickAngleDeg,
        interstageCoastDuration,
        coreThrottle,
        LEVEL_HANDOFF_ANGLE_DEG);
  }

  /** A flight profile whose ascent is not limited in dynamic pressure. */
  public AscentProfile(
      double verticalAscentDuration,
      double pitchKickAngleDeg,
      double interstageCoastDuration,
      double coreThrottle,
      double dragHandoffAngleDeg) {
    this(
        verticalAscentDuration,
        pitchKickAngleDeg,
        interstageCoastDuration,
        coreThrottle,
        dragHandoffAngleDeg,
        NO_PRESSURE_LIMIT);
  }

  /** A flight profile whose lower stages never reduce their thrust. */
  public AscentProfile(
      double verticalAscentDuration,
      double pitchKickAngleDeg,
      double interstageCoastDuration,
      double coreThrottle,
      double dragHandoffAngleDeg,
      double maxDynamicPressure) {
    this(
        verticalAscentDuration,
        pitchKickAngleDeg,
        interstageCoastDuration,
        coreThrottle,
        dragHandoffAngleDeg,
        maxDynamicPressure,
        ThrottleProgram.FULL_THRUST);
  }

  public AscentProfile {
    if (!(verticalAscentDuration > 0)) {
      throw new IllegalArgumentException("verticalAscentDuration must be positive");
    }
    if (!(pitchKickAngleDeg > 0 && pitchKickAngleDeg < 90)) {
      throw new IllegalArgumentException("pitchKickAngleDeg must be within (0, 90)");
    }
    if (!(interstageCoastDuration >= 0)) {
      throw new IllegalArgumentException("interstageCoastDuration cannot be negative");
    }
    if (!(coreThrottle > 0 && coreThrottle <= 1)) {
      throw new IllegalArgumentException("coreThrottle must be within (0, 1]: " + coreThrottle);
    }
    if (!(dragHandoffAngleDeg > 0 && dragHandoffAngleDeg < 90)) {
      throw new IllegalArgumentException(
          "dragHandoffAngleDeg must be within (0, 90): " + dragHandoffAngleDeg);
    }
    if (!(maxDynamicPressure > 0)) {
      throw new IllegalArgumentException(
          "maxDynamicPressure must be positive: " + maxDynamicPressure);
    }
    Objects.requireNonNull(throttle, "throttle");
    if (throttle.hasReduction() && throttle.reductionStart() < verticalAscentDuration) {
      throw new IllegalArgumentException(
          "the thrust reduction starts at "
              + throttle.reductionStart()
              + " s, inside the vertical ascent");
    }
  }

  /**
   * Whether this profile throttles its core during the shared phase. A launcher declaring one
   * without a booster stage to share that phase with is refused by {@code LauncherModel}: the value
   * would be read by nothing and silently ignored.
   *
   * @return {@code true} when the core flies below full thrust while the boosters burn
   */
  public boolean throttlesCore() {
    return coreThrottle < 1.0;
  }

  /** Flight profile of the historical default launcher (legacy vehicle path). */
  public static final AscentProfile LEGACY = new AscentProfile(10.0, 3.0, 0.0);
}
