package com.smousseur.orbitlab.simulation.mission.statistics;

/**
 * The ascent of a flight: from lift-off to the end of the first burn of the upper stage.
 *
 * <p>The losses are counted with the speed relative to the ground, which is how published tables
 * count them: the inertial speed starts at the few hundred m/s of the launch site and would credit
 * them to the launcher.
 *
 * <p>They are also counted as if every ascent ended at {@link #REFERENCE_ALTITUDE}. One launcher
 * reaches orbit at 108 km on one mission and at 560 km on another, and the speed it trades for that
 * height, about 1 m/s per kilometre, is not lost: it comes back on the way down. Counted as a loss,
 * it hides what the ascents cost and keeps them from being compared with each other.
 *
 * @param thrustToWeight the thrust at lift-off over the weight at lift-off
 * @param soundBarrierSeconds when the ground speed first exceeds the speed of sound, counted from
 *     lift-off (s), or {@code NaN} when it never does
 * @param peakDynamicPressure the highest dynamic pressure (Pa), or {@code NaN} for a flight without
 *     atmosphere
 * @param peakPressureSeconds when it is reached, counted from lift-off (s), or {@code NaN} likewise
 * @param peakPressureAltitude where it is reached (m), or {@code NaN} likewise
 * @param endSeconds when the ascent ends, counted from lift-off (s)
 * @param endAltitude the altitude it ends at (m)
 * @param endSpeed the inertial speed it ends at (m/s)
 * @param endGroundSpeed the ground speed it ends at (m/s)
 * @param referenceGroundSpeed that ground speed, plus what trading the height for speed down to
 *     {@link #REFERENCE_ALTITUDE} would add, or take when the ascent ends below it (m/s), or {@code
 *     NaN} when the vehicle is too slow to reach that altitude
 * @param deltaV the velocity its burns deliver (m/s)
 * @param gravityLoss the part of it lost to gravity, height traded for speed likewise (m/s), or
 *     {@code NaN} likewise
 */
public record AscentStatistics(
    double thrustToWeight,
    double soundBarrierSeconds,
    double peakDynamicPressure,
    double peakPressureSeconds,
    double peakPressureAltitude,
    double endSeconds,
    double endAltitude,
    double endSpeed,
    double endGroundSpeed,
    double referenceGroundSpeed,
    double deltaV,
    double gravityLoss) {

  /**
   * The altitude the losses are counted at, above the equatorial radius (m). Published tables count
   * theirs at the insertion into orbits whose perigee lies between 149 and 196 km.
   */
  public static final double REFERENCE_ALTITUDE = 175_000.0;

  /**
   * Whether the flight went through the speed of sound.
   *
   * @return {@code false} when {@link #soundBarrierSeconds()} is {@code NaN}
   */
  public boolean hasSoundBarrier() {
    return !Double.isNaN(soundBarrierSeconds);
  }

  /**
   * Whether the flight met an atmosphere.
   *
   * @return {@code false} when the three dynamic pressure figures are {@code NaN}
   */
  public boolean hasDynamicPressure() {
    return !Double.isNaN(peakDynamicPressure);
  }

  /**
   * Whether the losses can be told.
   *
   * @return {@code false} when {@link #referenceGroundSpeed()}, and with it every loss, is {@code
   *     NaN}
   */
  public boolean hasLosses() {
    return !Double.isNaN(referenceGroundSpeed);
  }

  /**
   * The velocity the burns delivered and the vehicle gained neither as speed nor as height (m/s).
   *
   * @return every loss of the ascent, gravity included
   */
  public double totalLoss() {
    return deltaV - referenceGroundSpeed;
  }

  /**
   * What drag and steering cost together (m/s). The trajectory does not tell them apart.
   *
   * @return the losses gravity does not explain
   */
  public double dragAndSteeringLoss() {
    return totalLoss() - gravityLoss;
  }
}
