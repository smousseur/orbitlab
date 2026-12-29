package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPath;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Kind;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Leg;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Box;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Dot;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Globe;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Line;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.stream.LongStream;
import org.hipparchus.util.FastMath;

/** Draws the flight from above, each phase in its colour and each burn a dot. */
final class Trajectory {

  private Trajectory() {}

  /**
   * Draws a flight.
   *
   * @param figures the flight
   * @param legs its phases
   * @return the drawing, in kilometers from the center of the Earth
   */
  static Path of(ReportFigures figures, FlightLegs legs) {
    FlightPath path = figures.path();
    List<Line> lines =
        legs.legs().stream()
            .map(
                leg -> {
                  List<FlightPath.Point> part =
                      path.between(leg.from(), endOf(leg, figures.flight()));
                  return new Line(
                      leg.kind().colour(),
                      kilometers(part, FlightPath.Point::x),
                      kilometers(part, FlightPath.Point::y));
                })
            .toList();
    List<Globe> globes = globes(path);
    List<Dot> dots = dots(figures, legs);
    return new Path(
        "Trajectory",
        boxAround(lines, globes),
        globes,
        lines,
        dots,
        note(figures, !dots.isEmpty()));
  }

  /** An orbit is drawn once, and one around the Moon not at all: it is a knot from this far. */
  private static double endOf(Leg leg, FlightStatistics flight) {
    FlownOrbit orbit = flight.finalOrbit();
    if (orbit == null) {
      return leg.to();
    }
    if (leg.kind() == Kind.ON_ORBIT) {
      return FastMath.min(leg.to(), orbit.startSeconds() + orbit.seconds());
    }
    return leg.kind() == Kind.MOON && orbit.body() == SolarSystemBody.MOON
        ? orbit.startSeconds()
        : leg.to();
  }

  private static List<Globe> globes(FlightPath path) {
    List<Globe> globes = new ArrayList<>();
    globes.add(globe(GravitationalContext.earth(), 0.0, 0.0, null));
    if (path.hasMoon()) {
      FlightPath.Moon moon = path.moon();
      globes.add(
          globe(GravitationalContext.moon(), moon.x(), moon.y(), kilometers(moon.sphereRadius())));
    }
    return globes;
  }

  private static Globe globe(GravitationalContext body, double x, double y, Long sphere) {
    return new Globe(
        body.body().displayName(),
        kilometers(x),
        kilometers(y),
        kilometers(body.equatorialRadius()),
        sphere);
  }

  private static List<Dot> dots(ReportFigures figures, FlightLegs legs) {
    FlightStatistics flight = figures.flight();
    List<String> names = BurnNames.of(flight);
    List<Dot> dots = new ArrayList<>();
    for (int i = 0; i < names.size(); i++) {
      if (legs.of(i).kind() == Kind.ASCENT) {
        continue;
      }
      FlightBurn burn = flight.burns().get(i);
      FlightPath.Point middle = figures.path().at(burn.startSeconds() + burn.seconds() / 2.0);
      dots.add(
          new Dot(names.get(i), kilometers(middle.x()), kilometers(middle.y()), legs.linkTo(i)));
    }
    return dots;
  }

  private static Box boxAround(List<Line> lines, List<Globe> globes) {
    LongStream.Builder x = LongStream.builder();
    LongStream.Builder y = LongStream.builder();
    for (Line line : lines) {
      LongStream.of(line.x()).forEach(x);
      LongStream.of(line.y()).forEach(y);
    }
    for (Globe globe : globes) {
      long radius = globe.sphere() == null ? globe.radius() : globe.sphere();
      x.add(globe.x() - radius).add(globe.x() + radius);
      y.add(globe.y() - radius).add(globe.y() + radius);
    }
    var across = x.build().summaryStatistics();
    var up = y.build().summaryStatistics();
    return new Box(
        across.getMin(), up.getMin(), across.getMax() - across.getMin(), up.getMax() - up.getMin());
  }

  private static String note(ReportFigures figures, boolean hasDots) {
    String seen;
    if (figures.path().hasMoon()) {
      seen = "To scale, seen from above the path to the Moon, around a still Earth.";
    } else if (figures.flight().hasFinalOrbit()) {
      seen = "To scale, seen from above the final orbit. One revolution of it is drawn.";
    } else {
      seen = "To scale, seen from above.";
    }
    return hasDots ? seen + " Each dot is a burn." : seen;
  }

  private static long[] kilometers(
      List<FlightPath.Point> points, ToDoubleFunction<FlightPath.Point> axis) {
    return points.stream().mapToLong(point -> kilometers(axis.applyAsDouble(point))).toArray();
  }

  private static long kilometers(double meters) {
    return FastMath.round(meters / 1_000.0);
  }
}
