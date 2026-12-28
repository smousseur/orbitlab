package com.smousseur.orbitlab.simulation.mission.vehicle.model;

import java.util.Arrays;

/**
 * The thrust of a solid motor over time, relative to its mean over the burn. A solid burns as its
 * grain was cast: nothing throttles it, and its thrust and its flow follow the same curve.
 *
 * <p>Between two knots the curve is a cubic that never leaves their range and that joins the next
 * one with no corner, a corner in the thrust being what makes an adaptive integrator shorten its
 * steps. A knot where the thrust turns back is flat.
 */
public final class ThrustCurve {

  private final double[] seconds;
  private final double[] levels;
  private final double[] slopes;
  private final double[] burnt;

  /**
   * Creates the curve going through a few readings.
   *
   * @param knots pairs of a time since ignition (s) and a thrust, in any unit; the first at zero,
   *     the last at the end of the burn
   */
  public ThrustCurve(double[][] knots) {
    if (knots.length < 2 || knots[0][0] != 0.0) {
      throw new IllegalArgumentException("a thrust curve goes from ignition to burnout");
    }
    int count = knots.length;
    seconds = new double[count];
    levels = new double[count];
    for (int i = 0; i < count; i++) {
      seconds[i] = knots[i][0];
      levels[i] = knots[i][1];
      if (!(levels[i] >= 0.0) || (i > 0 && !(seconds[i] > seconds[i - 1]))) {
        throw new IllegalArgumentException(
            "a thrust curve takes increasing times and no negative thrust: "
                + Arrays.toString(knots[i]));
      }
    }
    slopes = slopes(seconds, levels);
    burnt = new double[count];
    for (int i = 1; i < count; i++) {
      burnt[i] = burnt[i - 1] + (seconds[i] - seconds[i - 1]) * segmentBurnt(i, 1.0);
    }
    double mean = burnt[count - 1] / seconds[count - 1];
    if (!(mean > 0.0)) {
      throw new IllegalArgumentException("a thrust curve needs some thrust");
    }
    for (int i = 0; i < count; i++) {
      levels[i] /= mean;
      slopes[i] /= mean;
      burnt[i] /= mean;
    }
  }

  /** The slopes of Fritsch and Carlson: zero at an extremum, a weighted harmonic mean elsewhere. */
  private static double[] slopes(double[] seconds, double[] levels) {
    double[] slopes = new double[seconds.length];
    for (int i = 1; i < seconds.length - 1; i++) {
      double before = seconds[i] - seconds[i - 1];
      double after = seconds[i + 1] - seconds[i];
      double slopeBefore = (levels[i] - levels[i - 1]) / before;
      double slopeAfter = (levels[i + 1] - levels[i]) / after;
      if (slopeBefore * slopeAfter > 0.0) {
        double weightBefore = 2.0 * after + before;
        double weightAfter = after + 2.0 * before;
        slopes[i] =
            (weightBefore + weightAfter) / (weightBefore / slopeBefore + weightAfter / slopeAfter);
      }
    }
    int last = seconds.length - 1;
    slopes[0] = (levels[1] - levels[0]) / (seconds[1] - seconds[0]);
    slopes[last] = (levels[last] - levels[last - 1]) / (seconds[last] - seconds[last - 1]);
    return slopes;
  }

  /**
   * How long the motor burns.
   *
   * @return the time of the last knot (s)
   */
  public double burnSeconds() {
    return seconds[seconds.length - 1];
  }

  /**
   * The thrust at an instant, over the mean thrust.
   *
   * @param time the time since ignition (s)
   * @return the thrust level, zero once the motor is burnt out
   */
  public double level(double time) {
    if (time > burnSeconds()) {
      return 0.0;
    }
    int i = segmentEndingAfter(time);
    double width = seconds[i] - seconds[i - 1];
    double x = Math.max(0.0, time - seconds[i - 1]) / width;
    double rise = levels[i] - levels[i - 1];
    double opening = width * slopes[i - 1];
    double closing = width * slopes[i];
    return levels[i - 1]
        + x
            * (opening
                + x
                    * (3.0 * rise
                        - 2.0 * opening
                        - closing
                        + x * (opening + closing - 2.0 * rise)));
  }

  /**
   * What the motor has burnt at an instant, counted in seconds of burn at the mean thrust.
   *
   * @param time the time since ignition (s)
   * @return the sum of the levels so far (s), {@link #burnSeconds()} once burnt out
   */
  public double burnt(double time) {
    if (time >= burnSeconds()) {
      return burnt[burnt.length - 1];
    }
    int i = segmentEndingAfter(time);
    double width = seconds[i] - seconds[i - 1];
    return burnt[i - 1] + width * segmentBurnt(i, Math.max(0.0, time - seconds[i - 1]) / width);
  }

  /** The integral of the cubic ending at a knot, over a fraction of its width. */
  private double segmentBurnt(int i, double x) {
    double width = seconds[i] - seconds[i - 1];
    double rise = levels[i] - levels[i - 1];
    double opening = width * slopes[i - 1];
    double closing = width * slopes[i];
    return x
        * (levels[i - 1]
            + x
                * (opening / 2.0
                    + x
                        * ((3.0 * rise - 2.0 * opening - closing) / 3.0
                            + x * (opening + closing - 2.0 * rise) / 4.0)));
  }

  private int segmentEndingAfter(double time) {
    int found = Arrays.binarySearch(seconds, time);
    int next = found >= 0 ? found : -found - 1;
    return Math.clamp(next, 1, seconds.length - 1);
  }
}
