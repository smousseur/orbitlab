package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import java.util.ArrayList;
import java.util.List;

/**
 * The figures that go with a verdict: the velocity delivered, when the objective was reached, and
 * the propellant left. One that does not exist is left out.
 */
final class MainFigures {

  private MainFigures() {}

  static List<Tile> of(FlightStatistics flight, MissionType type) {
    List<Tile> tiles = new ArrayList<>();
    tiles.add(OverviewTab.tile("TOTAL \u0394V", ReportText.deltaV(flight.deltaV()), null));
    if (type == MissionType.LUNAR_FLYBY) {
      if (flight.hasClosestApproach()) {
        ClosestApproach closest = flight.closestApproach();
        tiles.add(
            OverviewTab.tile(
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
                OverviewTab.tile(
                    "UPPER STAGE LEFT",
                    ReportText.mass(tank.left()),
                    ReportText.number(100.0 * tank.left() / tank.loaded(), 1) + " % of its load"))
        .forEach(tiles::add);
    StageTank payload = flight.tanks().getLast();
    if (payload.role() == StageRole.KICK && payload.loaded() > 0.0) {
      tiles.add(
          OverviewTab.tile(
              "PAYLOAD LEFT",
              ReportText.mass(payload.left()),
              "of " + ReportText.mass(payload.loaded()).text()));
    }
    return List.copyOf(tiles);
  }
}
