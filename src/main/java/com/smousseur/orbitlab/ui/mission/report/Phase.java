package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FreeOrbit;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Leg;
import com.smousseur.orbitlab.ui.mission.report.FlightLegs.Window;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Burn;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Chart;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Curves;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Mark;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Table;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tiles;
import com.smousseur.orbitlab.ui.mission.report.ReportText.Quantity;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.ToDoubleFunction;

/**
 * One phase of a flight that has a tab, and what the tabs share: the figures of its burns, their
 * table and their curves.
 */
final class Phase {

  private static final List<String> BURNS_HEAD =
      List.of(
          "Burn",
          "Ignition",
          "Duration",
          "\u0394V",
          "Propellant",
          "Thrust",
          "Orbit after",
          "Inclination");

  private final ReportFigures figures;
  private final FlightLegs legs;
  private final Leg leg;

  Phase(ReportFigures figures, FlightLegs legs, Leg leg) {
    this.figures = figures;
    this.legs = legs;
    this.leg = leg;
  }

  ReportFigures figures() {
    return figures;
  }

  FlightStatistics flight() {
    return figures.flight();
  }

  Leg leg() {
    return leg;
  }

  ReportPage.Tab tab(List<List<ReportBlock>> rows) {
    return new ReportPage.Tab(leg.kind().tab(), leg.kind().title().toUpperCase(Locale.ROOT), rows);
  }

  /**
   * The tab of a phase that is told by its tiles, the table of its burns and its curves.
   *
   * @param tiles its main figures
   * @param burns its burns, or {@code null} when it has none to show
   * @param curves its curves
   * @return the tab
   */
  ReportPage.Tab tab(List<Tile> tiles, Table burns, Curves curves) {
    List<List<ReportBlock>> rows = new ArrayList<>();
    if (!tiles.isEmpty()) {
      rows.add(List.of(new Tiles(tiles)));
    }
    if (burns != null) {
      rows.add(List.of(burns));
    }
    rows.add(List.of(curves));
    return tab(rows);
  }

  boolean hasBurns() {
    return !leg.burns().isEmpty();
  }

  /** Its burns, in flight order. */
  List<FlightBurn> burns() {
    return leg.burns().stream().map(flight().burns()::get).toList();
  }

  /**
   * The burn that leaves the parking orbit.
   *
   * @return its index among the burns of the flight, or empty when it is not in this phase
   */
  OptionalInt injection() {
    return leg.burns().stream()
        .mapToInt(Integer::intValue)
        .filter(i -> FlightLegs.INJECTIONS.contains(flight().burns().get(i).phase()))
        .reduce((first, second) -> second);
  }

  /**
   * The last burn flown by the end of the phase, one of the phase before when it has none itself.
   *
   * @return its index among the burns of the flight
   */
  int lastBurn() {
    return hasBurns() ? leg.burns().getLast() : legs.lastBurnBefore(leg.from());
  }

  /** When the last engine to fire before the phase cut off. */
  double lastCutoffBefore() {
    return flight().burns().get(legs.lastBurnBefore(leg.from())).endSeconds();
  }

  FreeOrbit orbitAfter(int burn) {
    return figures.orbits().get(burn);
  }

  /**
   * The tile of an orbit, which there is none of when the vehicle is on no closed one.
   *
   * @param label what it is
   * @param burn the index of the burn that reaches it
   * @param asked what was asked for
   * @return the tile
   */
  Optional<Tile> orbitTile(String label, int burn, String asked) {
    FreeOrbit orbit = orbitAfter(burn);
    return orbit.isOpen() || orbit.isSuborbital()
        ? Optional.empty()
        : Optional.of(
            OverviewTab.tile(
                label, ReportText.orbit(orbit.lowestHeight(), orbit.highestHeight()), asked));
  }

  Tile deltaVTile(String label, String note) {
    double deltaV = burns().stream().mapToDouble(FlightBurn::deltaV).sum();
    return OverviewTab.tile(label, ReportText.deltaV(deltaV), note);
  }

  Tile propellantTile() {
    double propellant = burns().stream().mapToDouble(FlightBurn::propellant).sum();
    return OverviewTab.tile("PROPELLANT USED", ReportText.mass(propellant), null);
  }

  Optional<Tile> separationTile() {
    OptionalDouble separation = separation();
    return separation.isEmpty()
        ? Optional.empty()
        : Optional.of(
            new Tile("UPPER STAGE DROPPED", ReportText.at(separation.getAsDouble()), null, null));
  }

  List<Mark> separationMark() {
    OptionalDouble separation = separation();
    return separation.isEmpty()
        ? List.of()
        : List.of(new Mark(separation.getAsDouble(), "Upper stage separation"));
  }

  private OptionalDouble separation() {
    return flight().jettisons().stream()
        .filter(jettison -> jettison.role() == StageRole.UPPER)
        .mapToDouble(jettison -> jettison.seconds())
        .filter(seconds -> seconds >= leg.from() && seconds <= leg.to())
        .findFirst();
  }

  String count() {
    return ReportText.burns(leg.burns().size());
  }

  /** How long its engines fire, in words. */
  static String thrustFor(double seconds) {
    return ReportText.duration(seconds) + " of thrust";
  }

  /**
   * The burns of the phase, which each open their curves.
   *
   * @return their table, or {@code null} when there is none
   */
  Table burnsTable() {
    return burnsTable(List.of());
  }

  /** The same, under the orbit the phase starts from. */
  Table burnsTableFromTheAscent() {
    FreeOrbit start = orbitAfter(legs.lastBurnBefore(leg.from()));
    return burnsTable(
        List.of(
            Row.of("End of the ascent", "", "", "", "", "", inWords(start), inclination(start))));
  }

  private Table burnsTable(List<Row> before) {
    if (!hasBurns()) {
      return null;
    }
    List<String> names = BurnNames.of(flight());
    List<Row> rows = new ArrayList<>(before);
    for (int i : leg.burns()) {
      FlightBurn burn = flight().burns().get(i);
      FreeOrbit orbit = orbitAfter(i);
      boolean toTheMoon = FlightLegs.TO_THE_MOON.equals(burn.phase());
      rows.add(
          Row.of(
                  Cell.of(names.get(i)),
                  Cell.of(ReportText.at(burn.startSeconds())),
                  Cell.of(ReportText.duration(burn.seconds())),
                  Cell.value(ReportText.deltaV(burn.deltaV()).text()),
                  Cell.of(ReportText.mass(burn.propellant()).text()),
                  Cell.of(ReportText.thrust(burn.thrust()).text()),
                  Cell.of(toTheMoon ? "towards the Moon" : inWords(orbit)),
                  Cell.of(toTheMoon ? "" : inclination(orbit)))
              .leadingTo(legs.linkTo(i)));
    }
    return new Table("Burns", BURNS_HEAD, rows, null);
  }

  private static String inWords(FreeOrbit orbit) {
    if (orbit.isOpen()) {
      return "no closed orbit";
    }
    return orbit.isSuborbital()
        ? "suborbital"
        : ReportText.orbit(orbit.lowestHeight(), orbit.highestHeight()).text();
  }

  private static String inclination(FreeOrbit orbit) {
    return ReportText.degrees(orbit.inclinationDeg(), 2);
  }

  /** The samples its curves are made of, every one of them. */
  FlightCurves samples() {
    Window window = leg.curves();
    return figures.curves().between(window.from(), window.to());
  }

  /** Its burns as its curves name them, in the order the links count them in. */
  List<Burn> drawnBurns() {
    List<String> names = BurnNames.of(flight());
    return leg.burns().stream()
        .map(i -> PhaseCurves.burn(names.get(i), flight().burns().get(i)))
        .toList();
  }

  /**
   * The curves of a phase: its altitude and its speed, under what its engines do when they fire.
   *
   * @param title the title of the block
   * @param altitude what the altitude is counted from
   * @param marks what happens at a date
   * @return the curves
   */
  Curves curves(String title, ToDoubleFunction<Sample> altitude, List<Mark> marks) {
    List<Sample> samples = samples().thinned().samples();
    List<Chart> charts = new ArrayList<>();
    if (hasBurns()) {
      charts.add(PhaseCurves.thrust(samples));
      charts.add(PhaseCurves.acceleration(samples));
    }
    charts.add(PhaseCurves.altitude(samples, altitude));
    charts.add(PhaseCurves.chart(samples, "Speed", "m/s", 0, 1.0, Sample::speed));
    return PhaseCurves.over(title, samples, charts, marks, drawnBurns());
  }

  /** What a quantity counted from lift-off or from another date reads like in a tile. */
  static Tile time(String label, double seconds, String note) {
    return OverviewTab.tile(label, new Quantity(ReportText.duration(seconds), null), note);
  }
}
