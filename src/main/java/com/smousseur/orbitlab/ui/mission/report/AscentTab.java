package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.AscentCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.AscentCurves.Sample;
import com.smousseur.orbitlab.simulation.mission.statistics.AscentStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Burn;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Chart;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Curves;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Mark;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Series;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Table;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tiles;
import com.smousseur.orbitlab.ui.mission.report.ReportText.Quantity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;
import org.hipparchus.util.FastMath;

/** The tab of the ascent: its peaks, its curves, its separations and where its velocity went. */
final class AscentTab {

  static final String ID = "ascent";

  private AscentTab() {}

  static ReportPage.Tab of(ReportFigures figures) {
    FlightStatistics flight = figures.flight();
    AscentStatistics ascent = flight.ascent();
    List<FlightJettison> separations =
        flight.jettisons().stream()
            .filter(jettison -> jettison.seconds() < ascent.endSeconds())
            .toList();
    List<ReportBlock> tables = new ArrayList<>();
    if (!separations.isEmpty()) {
      tables.add(separationTable(separations));
    }
    if (ascent.hasLosses()) {
      tables.add(losses(ascent));
    }
    List<List<ReportBlock>> rows = new ArrayList<>();
    rows.add(List.of(tiles(flight)));
    rows.add(List.of(curves(figures, separations)));
    if (!tables.isEmpty()) {
      rows.add(tables);
    }
    return new ReportPage.Tab(ID, "ASCENT", rows);
  }

  private static Tiles tiles(FlightStatistics flight) {
    AscentStatistics ascent = flight.ascent();
    List<Tile> tiles = new ArrayList<>();
    if (ascent.hasDynamicPressure()) {
      tiles.add(
          new Tile(
              "MAX Q",
              ReportText.number(ascent.peakDynamicPressure() / 1_000.0, 1),
              "kPa",
              ReportText.at(ascent.peakPressureSeconds())
                  + ", "
                  + ReportText.altitude(ascent.peakPressureAltitude()).text()));
    }
    tiles.add(peakAcceleration(flight));
    if (ascent.hasSoundBarrier()) {
      tiles.add(new Tile("MACH 1", ReportText.at(ascent.soundBarrierSeconds()), null, null));
    }
    tiles.add(
        new Tile(
            "THRUST / WEIGHT", ReportText.number(ascent.thrustToWeight(), 2), null, "at lift-off"));
    tiles.add(
        new Tile(
            "END OF ASCENT",
            ReportText.at(ascent.endSeconds()),
            null,
            ReportText.altitude(ascent.endAltitude()).text()
                + ", "
                + ReportText.speed(ascent.endSpeed()).text()));
    return new Tiles(tiles);
  }

  private static Tile peakAcceleration(FlightStatistics flight) {
    FlightBurn hardest =
        burnsOf(flight).stream()
            .max(Comparator.comparingDouble(FlightBurn::peakLoadFactor))
            .orElseThrow();
    String name = BurnNames.of(flight).get(flight.burns().indexOf(hardest));
    Quantity peak = ReportText.loadFactor(hardest.peakLoadFactor());
    return OverviewTab.tile(
        "PEAK ACCELERATION", peak, ReportText.at(hardest.peakSeconds()) + ", " + name);
  }

  /** The burns of the ascent, which are the first ones of the flight. */
  private static List<FlightBurn> burnsOf(FlightStatistics flight) {
    return flight.burns().stream().filter(burn -> BurnNames.isOfTheAscent(burn, flight)).toList();
  }

  private static Curves curves(ReportFigures figures, List<FlightJettison> separations) {
    FlightStatistics flight = figures.flight();
    AscentCurves curves = figures.curves();
    List<Sample> samples = curves.samples();
    List<Chart> charts = new ArrayList<>();
    charts.add(chart(samples, "Thrust", "MN", 2, 1e-6, Sample::thrust));
    charts.add(chart(samples, "Acceleration", "g", 2, 1.0, Sample::loadFactor));
    if (curves.hasDynamicPressure()) {
      charts.add(chart(samples, "Dynamic pressure", "kPa", 1, 1e-3, Sample::dynamicPressure));
    }
    charts.add(chart(samples, "Altitude", "km", 1, 1e-3, Sample::altitude));
    charts.add(
        new Chart(
            "Speed",
            "m/s",
            0,
            List.of(
                new Series("inertial", values(samples, 0, 1.0, Sample::speed)),
                new Series("over the ground", values(samples, 0, 1.0, Sample::groundSpeed)))));

    List<String> names = BurnNames.of(flight);
    List<Burn> burns = new ArrayList<>();
    for (FlightBurn burn : burnsOf(flight)) {
      burns.add(
          new Burn(
              names.get(burns.size()),
              toMillisecond(burn.startSeconds()),
              toMillisecond(burn.endSeconds())));
    }
    return new Curves(
        "Curves",
        toMillisecond(samples.getFirst().seconds()),
        toMillisecond(samples.getLast().seconds()),
        samples.stream().mapToDouble(sample -> toMillisecond(sample.seconds())).toArray(),
        charts,
        marks(flight.ascent(), separations),
        burns);
  }

  private static Chart chart(
      List<Sample> samples,
      String title,
      String unit,
      int decimals,
      double scale,
      ToDoubleFunction<Sample> figure) {
    return new Chart(
        title, unit, decimals, List.of(new Series(null, values(samples, decimals, scale, figure))));
  }

  /** Every date of the curves goes through here: the page compares them with one another. */
  private static double toMillisecond(double seconds) {
    return FastMath.rint(seconds * 1_000.0) / 1_000.0;
  }

  /** The values of a curve, two decimals finer than they are read: finer would only weigh. */
  private static double[] values(
      List<Sample> samples, int decimals, double scale, ToDoubleFunction<Sample> figure) {
    double precision = FastMath.pow(10.0, decimals + 2);
    return samples.stream()
        .mapToDouble(
            sample -> FastMath.rint(figure.applyAsDouble(sample) * scale * precision) / precision)
        .toArray();
  }

  private static List<Mark> marks(AscentStatistics ascent, List<FlightJettison> separations) {
    List<Mark> marks = new ArrayList<>();
    if (ascent.hasSoundBarrier()) {
      marks.add(new Mark(ascent.soundBarrierSeconds(), "Mach 1"));
    }
    if (ascent.hasDynamicPressure()) {
      marks.add(new Mark(ascent.peakPressureSeconds(), "Max Q"));
    }
    for (FlightJettison separation : separations) {
      String stage =
          separation.role() == StageRole.BOOSTER ? "Booster" : ReportText.stage(separation.role());
      marks.add(new Mark(separation.seconds(), stage + " separation"));
    }
    marks.sort(Comparator.comparingDouble(Mark::seconds));
    return marks;
  }

  private static Table separationTable(List<FlightJettison> separations) {
    return new Table(
        "Separations",
        List.of("Stage", "Time", "Altitude", "Speed", "Propellant lost"),
        separations.stream()
            .map(
                separation ->
                    Row.of(
                        ReportText.stage(separation.role()),
                        ReportText.at(separation.seconds()),
                        ReportText.altitude(separation.altitude()).text(),
                        ReportText.speed(separation.speed()).text(),
                        ReportText.mass(separation.propellantLeft()).text()))
            .toList(),
        null);
  }

  private static Table losses(AscentStatistics ascent) {
    return new Table(
        "Where the \u0394V went",
        List.of("", "\u0394V"),
        List.of(
            Row.of(
                Cell.of("Delivered by the engines"),
                Cell.value(ReportText.speed(ascent.deltaV()).text())),
            Row.of("Lost to gravity", ReportText.speed(ascent.gravityLoss()).text()),
            Row.of(
                "Lost to drag and steering", ReportText.speed(ascent.dragAndSteeringLoss()).text()),
            Row.of(
                "Speed gained over the ground",
                ReportText.speed(ascent.referenceGroundSpeed()).text())),
        "Counted at "
            + ReportText.number(AscentStatistics.REFERENCE_ALTITUDE / 1_000.0, 0)
            + " km, as published tables do.");
  }
}
