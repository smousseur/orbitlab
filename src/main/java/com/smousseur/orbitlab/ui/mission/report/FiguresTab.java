package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.MassBalance;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Table;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tank;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tanks;
import java.util.List;

/** The last tab: every phase of the flight, the tanks, and where the mass went. */
final class FiguresTab {

  private FiguresTab() {}

  static ReportPage.Tab of(ReportFigures figures) {
    FlightStatistics flight = figures.flight();
    return new ReportPage.Tab(
        "figures",
        "FIGURES",
        List.of(List.of(phases(flight)), List.of(tanks(flight), balance(flight.mass()))));
  }

  private static Table phases(FlightStatistics flight) {
    return new Table(
        "Phases of the flight",
        List.of(
            "Phase",
            "Start",
            "Duration",
            "\u0394V",
            "Propellant",
            "Altitude at end",
            "Speed at end"),
        flight.phases().stream().map(FiguresTab::rowOf).toList(),
        null);
  }

  private static Row rowOf(FlightPhase phase) {
    return Row.of(
        Cell.of(phase.name()),
        Cell.of(ReportText.at(phase.startSeconds())),
        Cell.of(ReportText.duration(phase.seconds())),
        Cell.value(ReportText.deltaV(phase.deltaV()).text()),
        Cell.of(
            phase.propellant() > 0.0
                ? ReportText.mass(phase.propellant()).text()
                : ReportText.NONE),
        Cell.of(ReportText.altitude(phase.endAltitude()).text()),
        Cell.of(ReportText.speed(phase.endSpeed()).text()));
  }

  private static Tanks tanks(FlightStatistics flight) {
    return new Tanks(
        "Tanks",
        flight.tanks().stream()
            .filter(tank -> tank.loaded() > 0.0)
            .map(FiguresTab::tankOf)
            .toList());
  }

  private static Tank tankOf(StageTank tank) {
    return new Tank(
        ReportText.stage(tank.role()),
        100.0 * tank.burnt() / tank.loaded(),
        ReportText.mass(tank.burnt()).text()
            + " burnt of "
            + ReportText.mass(tank.loaded()).text());
  }

  private static Table balance(MassBalance mass) {
    return new Table(
        "Mass balance",
        List.of("", "Mass"),
        List.of(
            Row.of(Cell.of("At lift-off"), Cell.value(ReportText.mass(mass.liftoff()).text())),
            Row.of("Propellant burnt", ReportText.mass(mass.burnt()).text()),
            Row.of("Dropped with the stages", ReportText.mass(mass.dropped()).text()),
            Row.of(
                Cell.of("At the end of the flight"),
                Cell.value(ReportText.mass(mass.remaining()).text()))),
        null);
  }
}
