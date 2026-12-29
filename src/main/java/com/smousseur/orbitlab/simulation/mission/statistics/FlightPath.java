package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.gravity.SphereOfInfluence;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.orekit.time.AbsoluteDate;

/**
 * The flight as it is seen from above, around a still Earth.
 *
 * <p>A flight around the Earth is seen from above the orbit it was flown for, the first apogee that
 * is nearly as far as it ever goes being on the right. A flight to the Moon is seen from above its
 * way there, the Moon being on the right.
 *
 * <p>The points are meant to be joined by straight lines, and are no more than it takes to draw
 * them.
 *
 * @param points the path, in flight order, from the center of the Earth
 * @param moon where the Moon is when it is passed the closest, or {@code null} when the flight
 *     never comes near it
 */
public record FlightPath(List<Point> points, Moon moon) {

  /**
   * How far the path may pass from a sample, as a share of the farthest it goes: a quarter of a
   * pixel on a drawing 500 pixels wide.
   */
  private static final double TOLERANCE = 1e-3;

  /** An apogee that reaches this share of the farthest point is that of the orbit looked for. */
  private static final double NEARLY_THE_FARTHEST = 0.99;

  /**
   * A point of the path.
   *
   * @param seconds the time since lift-off (s)
   * @param x its distance to the right of the Earth (m)
   * @param y its distance above it (m)
   */
  public record Point(double seconds, double x, double y) {}

  /**
   * The Moon.
   *
   * @param x its distance to the right of the Earth (m)
   * @param y its distance above it (m)
   * @param sphereRadius the radius of its sphere of influence (m)
   */
  public record Moon(double x, double y, double sphereRadius) {}

  public FlightPath {
    points = List.copyOf(points);
    if (points.isEmpty()) {
      throw new IllegalArgumentException("a path has at least one point");
    }
  }

  /**
   * Looks at a flight from above.
   *
   * @param ephemeris the raw ephemeris that was flown
   * @param flight its statistics
   * @return its path
   */
  public static FlightPath of(MissionEphemeris ephemeris, FlightStatistics flight) {
    return new Projection(ephemeris, flight).path();
  }

  /**
   * Whether the flight comes near the Moon.
   *
   * @return {@code false} when there is no Moon to draw
   */
  public boolean hasMoon() {
    return moon != null;
  }

  /**
   * Where the vehicle is at a date.
   *
   * @param seconds the date (s since lift-off)
   * @return the point of the path, the first or the last one outside of it
   */
  public Point at(double seconds) {
    int next = 0;
    while (next < points.size() && points.get(next).seconds() < seconds) {
      next++;
    }
    if (next == points.size()) {
      return points.getLast();
    }
    Point b = points.get(next);
    if (next == 0 || b.seconds() == seconds) {
      return b;
    }
    Point a = points.get(next - 1);
    double share = (seconds - a.seconds()) / (b.seconds() - a.seconds());
    return new Point(seconds, a.x() + share * (b.x() - a.x()), a.y() + share * (b.y() - a.y()));
  }

  /**
   * A part of the path.
   *
   * @param from its first second (s since lift-off)
   * @param to its last one
   * @return its points, both ends included
   */
  public List<Point> between(double from, double to) {
    List<Point> part = new ArrayList<>();
    part.add(at(from));
    points.stream()
        .filter(point -> point.seconds() > from && point.seconds() < to)
        .forEach(part::add);
    part.add(at(to));
    return part;
  }

  /** The samples of a flight in the frame of the Earth, and where to look at them from. */
  private static final class Projection {

    private final MissionEphemeris ephemeris;
    private final FlightStatistics flight;
    private final List<MissionEphemerisPoint> samples;
    private final double[] seconds;
    private final Vector3D[] positions;
    private final double farthest;

    private Projection(MissionEphemeris ephemeris, FlightStatistics flight) {
      this.ephemeris = ephemeris;
      this.flight = flight;
      this.samples = ephemeris.allPoints();
      this.seconds = new double[samples.size()];
      this.positions = new Vector3D[samples.size()];
      double farthest = 0.0;
      for (int i = 0; i < seconds.length; i++) {
        MissionEphemerisPoint sample = samples.get(i);
        seconds[i] = sample.time().durationFrom(ephemeris.startDate());
        positions[i] =
            sample.arc().convertPosition(sample.position(), sample.time(), TrajectoryArc.earth());
        farthest = FastMath.max(farthest, positions[i].getNorm());
      }
      this.farthest = farthest;
    }

    private FlightPath path() {
      boolean toTheMoon = flight.hasClosestApproach();
      MissionEphemerisPoint seenFlat = samples.get(toTheMoon ? wayThere() : orbitFlownFor());
      Vector3D up = Vector3D.crossProduct(seenFlat.position(), seenFlat.velocity()).normalize();
      Vector3D moon = toTheMoon ? moonAtItsClosest() : null;
      Vector3D side = toTheMoon ? moon : firstApogee();
      Vector3D right = side.subtract(up.scalarMultiply(side.dotProduct(up))).normalize();
      Vector3D top = up.crossProduct(right);

      double[] x = new double[positions.length];
      double[] y = new double[positions.length];
      for (int i = 0; i < positions.length; i++) {
        x[i] = positions[i].dotProduct(right);
        y[i] = positions[i].dotProduct(top);
      }
      double tolerance = TOLERANCE * farthest;
      List<Point> points =
          Thinning.keep(seconds, new double[][] {x, y}, new double[] {tolerance, tolerance})
              .stream()
              .map(i -> new Point(seconds[i], x[i], y[i]))
              .toList();
      return new FlightPath(
          points,
          toTheMoon
              ? new Moon(moon.dotProduct(right), moon.dotProduct(top), sphereRadius())
              : null);
    }

    /** The last sample of the first revolution of the final orbit, or of the flight. */
    private int orbitFlownFor() {
      double end =
          flight.hasFinalOrbit()
              ? flight.finalOrbit().startSeconds() + flight.finalOrbit().seconds()
              : flight.flightSeconds();
      int last = 0;
      while (last + 1 < seconds.length && seconds[last + 1] <= end) {
        last++;
      }
      return last;
    }

    /** The first sample after the burn that sends the flight to the Moon. */
    private int wayThere() {
      int arrival = 0;
      while (samples.get(arrival).arc().body() == SolarSystemBody.EARTH) {
        arrival++;
      }
      double entry = seconds[arrival];
      double cutoff =
          flight.burns().stream()
              .mapToDouble(FlightBurn::endSeconds)
              .filter(end -> end < entry)
              .max()
              .orElse(0.0);
      int first = 0;
      while (first + 1 < arrival && seconds[first] < cutoff) {
        first++;
      }
      return first;
    }

    private Vector3D firstApogee() {
      for (int i = 1; i + 1 < positions.length; i++) {
        double distance = positions[i].getNorm();
        if (distance >= NEARLY_THE_FARTHEST * farthest
            && distance >= positions[i - 1].getNorm()
            && distance > positions[i + 1].getNorm()) {
          return positions[i];
        }
      }
      return positions[positions.length - 1];
    }

    private Vector3D moonAtItsClosest() {
      return TrajectoryArc.forBody(SolarSystemBody.MOON)
          .convertPosition(Vector3D.ZERO, closest(), TrajectoryArc.earth());
    }

    private double sphereRadius() {
      return SphereOfInfluence.of(SolarSystemBody.MOON).radiusAt(closest());
    }

    private AbsoluteDate closest() {
      return ephemeris.startDate().shiftedBy(flight.closestApproach().seconds());
    }
  }
}
