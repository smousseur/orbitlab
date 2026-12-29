package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.AscentStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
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

/** The tab of the ascent: its peaks, its curves, its separations and where its velocity went. */
final class AscentTab {

  private AscentTab() {}

  static ReportPage.Tab of(Phase phase) {
    FlightStatistics flight = phase.flight();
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
    rows.add(List.of(tiles(phase)));
    rows.add(List.of(curves(phase, separations)));
    if (!tables.isEmpty()) {
      rows.add(tables);
    }
    return phase.tab(rows);
  }

  private static Tiles tiles(Phase phase) {
    AscentStatistics ascent = phase.flight().ascent();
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
    tiles.add(peakAcceleration(phase));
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

  private static Tile peakAcceleration(Phase phase) {
    FlightBurn hardest =
        phase.burns().stream()
            .max(Comparator.comparingDouble(FlightBurn::peakLoadFactor))
            .orElseThrow();
    FlightStatistics flight = phase.flight();
    String name = BurnNames.of(flight).get(flight.burns().indexOf(hardest));
    Quantity peak = ReportText.loadFactor(hardest.peakLoadFactor());
    return OverviewTab.tile(
        "PEAK ACCELERATION", peak, ReportText.at(hardest.peakSeconds()) + ", " + name);
  }

  private static Curves curves(Phase phase, List<FlightJettison> separations) {
    FlightCurves curves = phase.samples();
    List<Sample> samples = curves.samples();
    List<Chart> charts = new ArrayList<>();
    charts.add(PhaseCurves.thrust(samples));
    charts.add(PhaseCurves.acceleration(samples));
    if (curves.hasDynamicPressure()) {
      charts.add(
          PhaseCurves.chart(samples, "Dynamic pressure", "kPa", 1, 1e-3, Sample::dynamicPressure));
    }
    charts.add(PhaseCurves.altitude(samples, Sample::altitude));
    charts.add(
        new Chart(
            "Speed",
            "m/s",
            0,
            List.of(
                new Series("inertial", PhaseCurves.values(samples, 0, 1.0, Sample::speed)),
                new Series(
                    "over the ground", PhaseCurves.values(samples, 0, 1.0, Sample::groundSpeed)))));
    return PhaseCurves.over(
        "Curves", samples, charts, marks(phase.flight().ascent(), separations), phase.drawnBurns());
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
