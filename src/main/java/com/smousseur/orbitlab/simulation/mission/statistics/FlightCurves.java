package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.ToDoubleFunction;
import org.hipparchus.util.FastMath;
import org.orekit.models.earth.atmosphere.Atmosphere;

/**
 * What the flight went through second by second, from lift-off to its end, or over a part of it.
 *
 * <p>Read by the same reader as {@link FlightStatistics}, so the top of a curve is the figure the
 * statistics give, to the bit.
 *
 * @param runs the curves cut where one of them jumps, in flight order
 */
public record FlightCurves(List<Run> runs) {

  /** How far a thinned curve may pass from a sample, as a share of its range over the run. */
  private static final double TOLERANCE = 1e-3;

  /**
   * The same as a share of its highest value. A steady thrust is only steady to the rounding of the
   * masses it is measured from, and a thousandth of that range would keep every sample of it.
   */
  private static final double LEAST_TOLERANCE = 1e-6;

  /**
   * A run a part cuts to less than this (s) is not in it: the two dates of a burn, added up, fall a
   * rounding away from those its curves are cut at.
   */
  private static final double SHORTEST_PART = 1e-3;

  private static final List<ToDoubleFunction<Sample>> FIGURES =
      List.of(
          Sample::altitude,
          Sample::height,
          Sample::speed,
          Sample::groundSpeed,
          Sample::thrust,
          Sample::loadFactor,
          Sample::dynamicPressure);

  /**
   * One point of every curve.
   *
   * @param seconds the time since lift-off (s)
   * @param altitude the altitude above the ellipsoid of the body flown around (m)
   * @param height the height above the radius of its equator, as {@link FlownOrbit} counts it (m)
   * @param speed the inertial speed (m/s)
   * @param groundSpeed the speed over the rotating ground of the Earth (m/s), which means nothing
   *     around another body
   * @param thrust the thrust, zero while nothing fires (N)
   * @param loadFactor the thrust over the weight at sea level of the vehicle (g)
   * @param dynamicPressure the dynamic pressure (Pa), {@code NaN} for a flight without an
   *     atmosphere
   */
  public record Sample(
      double seconds,
      double altitude,
      double height,
      double speed,
      double groundSpeed,
      double thrust,
      double loadFactor,
      double dynamicPressure) {

    private static Sample between(Sample a, Sample b, double at) {
      double share = (at - a.seconds) / (b.seconds - a.seconds);
      return new Sample(
          at,
          a.altitude + share * (b.altitude - a.altitude),
          a.height + share * (b.height - a.height),
          a.speed + share * (b.speed - a.speed),
          a.groundSpeed + share * (b.groundSpeed - a.groundSpeed),
          a.thrust + share * (b.thrust - a.thrust),
          a.loadFactor + share * (b.loadFactor - a.loadFactor),
          a.dynamicPressure + share * (b.dynamicPressure - a.dynamicPressure));
    }
  }

  /**
   * A stretch no curve jumps in: one burn or one coast, around one body. Its samples are meant to
   * be joined by straight lines.
   *
   * @param body the body flown around
   * @param samples its points, in flight order, never empty
   */
  public record Run(SolarSystemBody body, List<Sample> samples) {
    public Run {
      Objects.requireNonNull(body, "body");
      samples = List.copyOf(samples);
      if (samples.isEmpty()) {
        throw new IllegalArgumentException("a run has at least one sample");
      }
    }

    public double startSeconds() {
      return samples.getFirst().seconds();
    }

    public double endSeconds() {
      return samples.getLast().seconds();
    }

    private boolean isInside(double from, double to) {
      return startSeconds() >= from && endSeconds() <= to;
    }

    private double secondsBetween(double from, double to) {
      return FastMath.min(endSeconds(), to) - FastMath.max(startSeconds(), from);
    }

    private Run between(double from, double to) {
      List<Sample> part = new ArrayList<>();
      for (int i = 0; i < samples.size(); i++) {
        Sample sample = samples.get(i);
        if (i > 0) {
          addCut(part, samples.get(i - 1), sample, from);
          addCut(part, samples.get(i - 1), sample, to);
        }
        if (sample.seconds() >= from && sample.seconds() <= to) {
          part.add(sample);
        }
      }
      return new Run(body, part);
    }

    private static void addCut(List<Sample> part, Sample before, Sample after, double at) {
      if (before.seconds() < at && at < after.seconds()) {
        part.add(Sample.between(before, after, at));
      }
    }

    private Run thinned() {
      double[] dates = samples.stream().mapToDouble(Sample::seconds).toArray();
      double[][] values = new double[FIGURES.size()][];
      double[] tolerances = new double[values.length];
      for (int i = 0; i < values.length; i++) {
        values[i] = samples.stream().mapToDouble(FIGURES.get(i)).toArray();
        tolerances[i] = toleranceOf(values[i]);
      }
      return new Run(
          body, Thinning.keep(dates, values, tolerances).stream().map(samples::get).toList());
    }

    private static double toleranceOf(double[] values) {
      double lowest = Double.POSITIVE_INFINITY;
      double highest = Double.NEGATIVE_INFINITY;
      for (double value : values) {
        lowest = FastMath.min(lowest, value);
        highest = FastMath.max(highest, value);
      }
      return FastMath.max(
          TOLERANCE * (highest - lowest),
          LEAST_TOLERANCE * FastMath.max(FastMath.abs(lowest), FastMath.abs(highest)));
    }
  }

  /**
   * The time spent around a body.
   *
   * @param fromSeconds when the flight enters its sphere of influence (s since lift-off)
   * @param toSeconds when it leaves it, or ends inside it
   * @param leaves whether it leaves it
   */
  public record Stay(double fromSeconds, double toSeconds, boolean leaves) {}

  public FlightCurves {
    runs = List.copyOf(runs);
  }

  /**
   * Reads the curves of a computed mission, against the atmosphere it was flown in.
   *
   * @param mission the mission that was flown
   * @param ephemeris the raw ephemeris it flew
   * @return the curves of the whole flight, with every sample of it
   */
  public static FlightCurves of(Mission mission, MissionEphemeris ephemeris) {
    return of(ephemeris, mission.getVehicle(), FlightStatistics.atmosphereOf(mission));
  }

  static FlightCurves of(MissionEphemeris ephemeris, Vehicle vehicle, Atmosphere atmosphere) {
    return new FlightReader(ephemeris, vehicle, atmosphere).readCurves();
  }

  /**
   * The points of the curves. Two of them share a date where a curve jumps.
   *
   * @return the samples of every run, in flight order
   */
  public List<Sample> samples() {
    return runs.stream().flatMap(run -> run.samples().stream()).toList();
  }

  /**
   * A part of the curves.
   *
   * @param from its first second (s since lift-off)
   * @param to its last one
   * @return the runs flown between the two dates, without those that only touch one
   */
  public FlightCurves between(double from, double to) {
    return new FlightCurves(
        runs.stream()
            .filter(run -> run.isInside(from, to) || run.secondsBetween(from, to) > SHORTEST_PART)
            .map(run -> run.between(from, to))
            .toList());
  }

  /**
   * The same curves with fewer points: a coast is sampled every minute for days.
   *
   * @return curves that pass within a thousandth of their range of every sample taken out, and that
   *     keep both ends of each run and the highest and lowest value of each figure over it
   */
  public FlightCurves thinned() {
    return new FlightCurves(runs.stream().map(Run::thinned).toList());
  }

  /**
   * Whether the flight met an atmosphere.
   *
   * @return {@code false} when a sample has no dynamic pressure
   */
  public boolean hasDynamicPressure() {
    return runs.stream()
        .flatMap(run -> run.samples().stream())
        .noneMatch(sample -> Double.isNaN(sample.dynamicPressure()));
  }

  /**
   * The time the flight spends around a body.
   *
   * @param body the body
   * @return its first stay there, or empty when it never comes
   */
  public Optional<Stay> stayAround(SolarSystemBody body) {
    int first = 0;
    while (first < runs.size() && runs.get(first).body() != body) {
      first++;
    }
    if (first == runs.size()) {
      return Optional.empty();
    }
    int next = first;
    while (next < runs.size() && runs.get(next).body() == body) {
      next++;
    }
    boolean leaves = next < runs.size();
    return Optional.of(
        new Stay(
            runs.get(first).startSeconds(),
            leaves ? runs.get(next).startSeconds() : runs.getLast().endSeconds(),
            leaves));
  }
}
