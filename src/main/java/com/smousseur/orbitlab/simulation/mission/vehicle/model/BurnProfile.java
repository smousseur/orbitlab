package com.smousseur.orbitlab.simulation.mission.vehicle.model;

import java.util.Objects;

/**
 * How an engine departs from its mean thrust and flow over its burn. Most do not; a solid follows
 * its curve; and solids burning beside a steady core, resolved as one engine, vary by their part of
 * the thrust and by their part of the flow, which differ since their specific impulses do.
 *
 * @param curve the curve of the solids, or {@code null} for an engine that holds its thrust;
 *     callers test {@link #isSteady()} rather than the value
 * @param thrustPart the part of the mean thrust that follows the curve, within [0, 1]
 * @param flowPart the part of the mean flow that follows it, within [0, 1]
 */
public record BurnProfile(ThrustCurve curve, double thrustPart, double flowPart) {

  /** The profile of an engine that holds its thrust from ignition to cutoff. */
  public static final BurnProfile STEADY = new BurnProfile(null, 0.0, 0.0);

  /** Halvings of the burn that locate an instant: well below a nanosecond. */
  private static final int BISECTIONS = 50;

  public BurnProfile {
    if (!(thrustPart >= 0.0 && thrustPart <= 1.0 && flowPart >= 0.0 && flowPart <= 1.0)) {
      throw new IllegalArgumentException(
          "the parts must be within [0, 1]: " + thrustPart + ", " + flowPart);
    }
  }

  /**
   * The profile of a solid motor on its own.
   *
   * @param curve its thrust curve
   * @return the profile, all of it on the curve
   */
  public static BurnProfile of(ThrustCurve curve) {
    return new BurnProfile(Objects.requireNonNull(curve, "curve"), 1.0, 1.0);
  }

  /**
   * Whether the engine holds its thrust.
   *
   * @return {@code true} when no curve moves it
   */
  public boolean isSteady() {
    return curve == null;
  }

  /**
   * The thrust at an instant, over the mean thrust.
   *
   * @param seconds the time since ignition (s)
   * @return the thrust level
   */
  public double thrustLevel(double seconds) {
    return isSteady() ? 1.0 : 1.0 + thrustPart * (curve.level(seconds) - 1.0);
  }

  /**
   * The flow at an instant, over the mean flow.
   *
   * @param seconds the time since ignition (s)
   * @return the flow level
   */
  public double flowLevel(double seconds) {
    return isSteady() ? 1.0 : 1.0 + flowPart * (curve.level(seconds) - 1.0);
  }

  /**
   * How long the engine takes to burn a given propellant.
   *
   * @param ignition the time since the ignition of the curve at which this burn starts (s)
   * @param propellant the propellant to burn (kg)
   * @param meanFlow the mean flow (kg/s)
   * @return the duration (s)
   */
  public double burnDuration(double ignition, double propellant, double meanFlow) {
    double wanted = propellant / meanFlow;
    return isSteady() ? wanted : timeAt(meanSeconds(ignition) + wanted) - ignition;
  }

  /**
   * What the solids gave of a total burnt since their ignition.
   *
   * @param meanSeconds what the engine burnt, counted in seconds at its mean flow
   * @return the part of it that came from the solids, counted likewise; zero for a steady engine
   */
  public double burntByTheCurve(double meanSeconds) {
    return isSteady() ? 0.0 : flowPart * curve.burnt(timeAt(meanSeconds));
  }

  /** What the engine has burnt at an instant, counted in seconds at its mean flow. */
  private double meanSeconds(double time) {
    return (1.0 - flowPart) * time + flowPart * curve.burnt(time);
  }

  private double timeAt(double meanSeconds) {
    double end = curve.burnSeconds();
    double afterTheSolids = meanSeconds - meanSeconds(end);
    if (afterTheSolids >= 0.0) {
      return afterTheSolids == 0.0 ? end : end + afterTheSolids / (1.0 - flowPart);
    }
    double low = 0.0;
    double high = end;
    for (int i = 0; i < BISECTIONS; i++) {
      double middle = 0.5 * (low + high);
      if (meanSeconds(middle) < meanSeconds) {
        low = middle;
      } else {
        high = middle;
      }
    }
    return 0.5 * (low + high);
  }
}
