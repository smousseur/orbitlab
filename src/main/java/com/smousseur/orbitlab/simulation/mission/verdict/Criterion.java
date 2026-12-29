package com.smousseur.orbitlab.simulation.mission.verdict;

import java.util.Objects;
import org.hipparchus.util.FastMath;

/**
 * One thing a mission is judged on: what was asked, what was flown, and what comes of comparing
 * them.
 *
 * <p>Altitudes are in meters and angles in degrees. A figure that has no meaning for a criterion,
 * or that the flight does not give, is {@code NaN}.
 *
 * @param kind what is compared
 * @param asked the value that was asked for
 * @param flown the value that was flown, read through {@link #hasFlown()}
 * @param tolerance how far from the asked value the flown one may be
 * @param result what comes of the comparison
 */
public record Criterion(Kind kind, double asked, double flown, double tolerance, Result result) {

  /** What a criterion compares. */
  public enum Kind {
    /** The trajectory was flown to its planned end. It has no figure. */
    TRAJECTORY,
    /** The lowest height of the final orbit above the equatorial radius of its body. */
    LOWEST_ALTITUDE,
    /** The highest height of the final orbit above the equatorial radius of its body. */
    HIGHEST_ALTITUDE,
    /** The mean inclination of the final orbit. */
    INCLINATION,
    /** The mean right ascension of the ascending node of the final orbit. */
    RAAN,
    /** The altitude of the closest approach to the Moon. */
    PERILUNE,
    /** The altitude the flight ends at, against the top of the atmosphere it has to be below. */
    REENTRY
  }

  /** What comes of a comparison. */
  public enum Result {
    /** What was asked for was flown. */
    MET,
    /** It was not. */
    MISSED,
    /** The flight ends before a full revolution of its final orbit, too early to tell. */
    UNMEASURED,
    /** The figures are given and decide nothing. */
    SHOWN
  }

  public Criterion {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(result, "result");
  }

  /**
   * Whether the flight gives a figure to compare.
   *
   * @return {@code false} when {@link #flown()} is {@code NaN}
   */
  public boolean hasFlown() {
    return !Double.isNaN(flown);
  }

  /**
   * How far the flown value is from the asked one, the short way round for a node.
   *
   * @return the flown value less the asked one, {@code NaN} when either is missing
   */
  public double deviation() {
    double gap = flown - asked;
    return kind == Kind.RAAN ? FastMath.IEEEremainder(gap, 360.0) : gap;
  }
}
