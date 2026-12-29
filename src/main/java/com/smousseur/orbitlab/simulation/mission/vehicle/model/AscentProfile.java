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
 * @param coreThrottle how the core is held back while the boosters burn alongside it, {@link
 *     CoreThrottle#FULL_THRUST} when it is not. It lives here rather than on the stage because a
 *     throttle held during a shared phase is a flight program, not an engine property.
 * @param maxDynamicPressure the dynamic pressure this launcher may climb through (Pa), {@link
 *     #NO_PRESSURE_LIMIT} when it declares none. The search of the ascent pays for exceeding it, so
 *     it is held to about one percent rather than exactly.
 * @param maxSideLoad the dynamic pressure this launcher may climb through times the angle between
 *     its thrust and the wind (Pa·rad), {@link #NO_SIDE_LOAD_LIMIT} when it declares none. Paid for
 *     by the search like the pressure.
 * @param throttle how the lower stages reduce their thrust while they climb, {@link
 *     ThrottleProgram#FULL_THRUST} when they do not. Neither this reduction nor the one of the core
 *     may start before the vertical ascent ends, which is flown at full thrust.
 */
public record AscentProfile(
    double verticalAscentDuration,
    double pitchKickAngleDeg,
    double interstageCoastDuration,
    CoreThrottle coreThrottle,
    double maxDynamicPressure,
    double maxSideLoad,
    ThrottleProgram throttle) {

  /** Dynamic pressure of a launcher whose ascent is not limited by it (Pa). */
  public static final double NO_PRESSURE_LIMIT = Double.POSITIVE_INFINITY;

  /** Side load of a launcher whose ascent is not limited by it (Pa·rad). */
  public static final double NO_SIDE_LOAD_LIMIT = Double.POSITIVE_INFINITY;

  /** A flight profile whose core is not throttled and whose ascent is not limited in pressure. */
  public AscentProfile(
      double verticalAscentDuration, double pitchKickAngleDeg, double interstageCoastDuration) {
    this(
        verticalAscentDuration,
        pitchKickAngleDeg,
        interstageCoastDuration,
        CoreThrottle.FULL_THRUST);
  }

  /** A flight profile whose ascent is not limited in dynamic pressure. */
  public AscentProfile(
      double verticalAscentDuration,
      double pitchKickAngleDeg,
      double interstageCoastDuration,
      CoreThrottle coreThrottle) {
    this(
        verticalAscentDuration,
        pitchKickAngleDeg,
        interstageCoastDuration,
        coreThrottle,
        NO_PRESSURE_LIMIT);
  }

  /** A flight profile whose lower stages never reduce their thrust. */
  public AscentProfile(
      double verticalAscentDuration,
      double pitchKickAngleDeg,
      double interstageCoastDuration,
      CoreThrottle coreThrottle,
      double maxDynamicPressure) {
    this(
        verticalAscentDuration,
        pitchKickAngleDeg,
        interstageCoastDuration,
        coreThrottle,
        maxDynamicPressure,
        ThrottleProgram.FULL_THRUST);
  }

  /** A flight profile whose ascent is not limited in side load. */
  public AscentProfile(
      double verticalAscentDuration,
      double pitchKickAngleDeg,
      double interstageCoastDuration,
      CoreThrottle coreThrottle,
      double maxDynamicPressure,
      ThrottleProgram throttle) {
    this(
        verticalAscentDuration,
        pitchKickAngleDeg,
        interstageCoastDuration,
        coreThrottle,
        maxDynamicPressure,
        NO_SIDE_LOAD_LIMIT,
        throttle);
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
    if (!(maxDynamicPressure > 0)) {
      throw new IllegalArgumentException(
          "maxDynamicPressure must be positive: " + maxDynamicPressure);
    }
    if (!(maxSideLoad > 0)) {
      throw new IllegalArgumentException("maxSideLoad must be positive: " + maxSideLoad);
    }
    Objects.requireNonNull(coreThrottle, "coreThrottle");
    Objects.requireNonNull(throttle, "throttle");
    if (throttle.hasReduction() && throttle.reductionStart() < verticalAscentDuration) {
      throw new IllegalArgumentException(
          "the thrust reduction starts at "
              + throttle.reductionStart()
              + " s, inside the vertical ascent");
    }
    if (!coreThrottle.isFullThrust() && coreThrottle.start() < verticalAscentDuration) {
      throw new IllegalArgumentException(
          "the core is held back from " + coreThrottle.start() + " s, inside the vertical ascent");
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
    return !coreThrottle.isFullThrust();
  }

  /** Flight profile of the historical default launcher (legacy vehicle path). */
  public static final AscentProfile LEGACY = new AscentProfile(10.0, 3.0, 0.0);
}
