package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Column;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Parameter;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Parameters;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Table;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tiles;
import com.smousseur.orbitlab.ui.mission.report.ReportText.Quantity;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/**
 * The first tab: the verdict in detail and the main figures beside the trajectory, then the phases,
 * every burn, and what was asked for.
 */
final class OverviewTab {

  private OverviewTab() {}

  static ReportPage.Tab of(ReportFigures figures, FlightLegs legs) {
    List<List<ReportBlock>> rows = new ArrayList<>();
    rows.add(
        List.of(
            new Column(List.of(objective(figures), tiles(figures))), Trajectory.of(figures, legs)));
    if (figures.flight().hasAscent()) {
      rows.add(List.of(FlightBar.of(figures.flight(), legs)));
    }
    rows.add(List.of(burns(figures, legs)));
    rows.add(List.of(mission(figures)));
    return new ReportPage.Tab("overview", "OVERVIEW", rows);
  }

  private static Table objective(ReportFigures figures) {
    return new Table(
        "Objective: " + MissionProfile.of(figures.spec()).subtitle(),
        List.of("Criterion", "Flown", "Target", "Deviation", "Allowed", ""),
        figures.verdict().criteria().stream().map(VerdictText::rowOf).toList(),
        null);
  }

  private static Tiles tiles(ReportFigures figures) {
    FlightStatistics flight = figures.flight();
    List<Tile> tiles = new ArrayList<>();
    tiles.add(tile("TOTAL \u0394V", ReportText.deltaV(flight.deltaV()), null));
    if (figures.spec().type() == MissionType.LUNAR_FLYBY) {
      if (flight.hasClosestApproach()) {
        ClosestApproach closest = flight.closestApproach();
        tiles.add(
            tile(
                "PERILUNE",
                ReportText.altitude(closest.altitude()),
                "at " + ReportText.at(closest.seconds())));
      }
    } else if (flight.hasFinalOrbit()) {
      String reached = ReportText.at(flight.finalOrbit().startSeconds());
      tiles.add(new Tile("ORBIT REACHED", reached, null, null));
    }
    flight.tanks().stream()
        .filter(tank -> tank.role() == StageRole.UPPER && tank.loaded() > 0.0)
        .map(
            tank ->
                tile(
                    "UPPER STAGE LEFT",
                    ReportText.mass(tank.left()),
                    ReportText.number(100.0 * tank.left() / tank.loaded(), 1) + " % of its load"))
        .forEach(tiles::add);
    StageTank payload = flight.tanks().getLast();
    if (payload.role() == StageRole.KICK && payload.loaded() > 0.0) {
      tiles.add(
          tile(
              "PAYLOAD LEFT",
              ReportText.mass(payload.left()),
              "of " + ReportText.mass(payload.loaded()).text()));
    }
    return new Tiles(tiles);
  }

  static Tile tile(String label, Quantity quantity, String note) {
    return new Tile(label, quantity.value(), quantity.unit(), note);
  }

  private static Table burns(ReportFigures figures, FlightLegs legs) {
    FlightStatistics flight = figures.flight();
    List<String> names = BurnNames.of(flight);
    List<Row> rows = new ArrayList<>();
    for (int i = 0; i < names.size(); i++) {
      FlightBurn burn = flight.burns().get(i);
      Row row =
          Row.of(
              Cell.of(names.get(i)),
              Cell.of(legs.of(i).kind().title()),
              Cell.of(ReportText.at(burn.startSeconds())),
              Cell.of(ReportText.duration(burn.seconds())),
              Cell.value(ReportText.deltaV(burn.deltaV()).text()),
              Cell.of(ReportText.thrust(burn.thrust()).text()),
              Cell.of(ReportText.loadFactor(burn.peakLoadFactor()).text()));
      rows.add(row.leadingTo(legs.linkTo(i)));
    }
    return new Table(
        "Burns",
        List.of("Burn", "Phase", "Ignition", "Duration", "\u0394V", "Thrust", "Peak acceleration"),
        rows,
        flight.hasAscent() ? "Click a burn to see its curves." : null);
  }

  private static Parameters mission(ReportFigures figures) {
    MissionSpec spec = figures.spec();
    LaunchConfiguration configuration = spec.configuration();
    List<Parameter> parameters = new ArrayList<>();
    parameters.add(
        new Parameter(
            "Launcher",
            configuration.launcher().displayName()
                + ", "
                + ReportText.mass(figures.flight().mass().liftoff()).text()
                + " at lift-off"));
    parameters.add(new Parameter("Payload", payload(configuration)));
    parameters.add(
        new Parameter(
            "Launch site",
            (spec.hasSiteName() ? spec.siteName() + ", " : "") + FlightReport.coordinatesOf(spec)));
    parameters.add(new Parameter("Lift-off", FlightReport.liftoffOf(figures)));
    parkingAltitudeOf(spec)
        .ifPresent(
            altitude ->
                parameters.add(
                    new Parameter(
                        "Parking orbit asked", ReportText.number(altitude / 1_000.0, 0) + " km")));
    parameters.add(new Parameter("Atmosphere", nameOf(spec.atmosphere())));
    return new Parameters("Mission", parameters);
  }

  private static String payload(LaunchConfiguration configuration) {
    Spacecraft payload = configuration.payload();
    double propellant = payload.getMass() - payload.dryMass();
    return (configuration.hasPayloadId()
            ? Payloads.byId(configuration.payloadId()).displayName() + ", "
            : "")
        + ReportText.mass(payload.dryMass()).text()
        + (propellant > 0.0
            ? " dry, " + ReportText.mass(propellant).text() + " of propellant"
            : "");
  }

  private static OptionalDouble parkingAltitudeOf(MissionSpec spec) {
    return switch (spec) {
      case MissionSpec.EarthOrbit ignored -> OptionalDouble.empty();
      case MissionSpec.Geo geo -> OptionalDouble.of(geo.parkingAltitude());
      case MissionSpec.Lunar flyby -> OptionalDouble.of(flyby.parkingAltitude());
      case MissionSpec.LunarOrbit orbit -> OptionalDouble.of(orbit.parkingAltitude());
    };
  }

  private static String nameOf(AtmosphereModel atmosphere) {
    return switch (atmosphere) {
      case NONE -> "none";
      case HARRIS_PRIESTER -> "Harris-Priester";
      case NRLMSISE -> "NRLMSISE-00";
    };
  }
}
