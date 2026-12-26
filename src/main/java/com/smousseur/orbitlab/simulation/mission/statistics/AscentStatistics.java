package com.smousseur.orbitlab.simulation.mission.statistics;

/**
 * The ascent of a flight: from lift-off to the end of the first burn of the upper stage.
 *
 * <p>The losses are counted with the speed relative to the ground, which is how published tables
 * count them: the inertial speed starts at the few hundred m/s of the launch site and would credit
 * them to the launcher.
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
 * @param deltaV the velocity its burns deliver (m/s)
 * @param gravityLoss the part of it spent against gravity (m/s)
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
    double deltaV,
    double gravityLoss) {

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
   * The velocity the burns delivered and the vehicle did not gain (m/s).
   *
   * @return every loss of the ascent, gravity included
   */
  public double totalLoss() {
    return deltaV - endGroundSpeed;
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
