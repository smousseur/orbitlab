package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.runtime.StagePerformance;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.statistics.MassBalance;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.List;

/**
 * A small flight that keeps every rule, one field of which a test can break at a time: a burn and a
 * coast, one jettison, one tank.
 */
final class FlownCells {

  static final GridCell LOW_ORBIT = cell("FH_Kourou_LEO");
  static final GridCell FLYBY = cell("FH_Kourou_LUNAR");
  static final GridCell GEOSTATIONARY = cell("FH_Kourou_GEO");

  boolean complete = true;
  double flightSeconds = 700.0;
  double remaining = 10_000.0;
  double jettisoned = 5_500.0;
  double burnt = 94_500.0;
  double lowestHeight = 548_000.0;
  double highestHeight = 552_000.0;
  ClosestApproach approach;
  double shownDeltaV = 9_000.0;
  double shownCoast = 600.0;
  String shownCoastName = "Coasting";

  static GridCell cell(String id) {
    return GridCell.base().stream().filter(cell -> cell.id().equals(id)).findFirst().orElseThrow();
  }

  FlownCell on(GridCell cell) {
    FlightStatistics flight =
        new FlightStatistics(
            flightSeconds,
            complete,
            new MassBalance(110_000.0, 94_500.0, 5_500.0, remaining),
            List.of(
                new FlightPhase("Ascent", 0.0, 100.0, 9_000.0, 94_500.0, 550_000.0, 7_600.0),
                new FlightPhase("Coasting", 100.0, 600.0, 0.0, 0.0, 550_000.0, 7_600.0)),
            List.of(),
            List.of(
                new FlightJettison(
                    100.0, 0, StageRole.CORE, jettisoned, 5_000.0, 500.0, 550_000.0, 7_600.0)),
            List.of(new StageTank(0, StageRole.CORE, 100_000.0, 95_000.0, burnt)),
            null,
            new FlownOrbit(
                SolarSystemBody.EARTH,
                100.0,
                600.0,
                lowestHeight,
                highestHeight,
                lowestHeight,
                highestHeight),
            approach);
    MissionPerformanceReport report =
        new MissionPerformanceReport(
            List.of(
                new StagePerformance("Ascent", 110_000.0, 15_500.0, 94_500.0, shownDeltaV, 100.0),
                new StagePerformance(shownCoastName, 10_000.0, 10_000.0, 0.0, 0.0, shownCoast)),
            shownDeltaV,
            95_000.0,
            500.0,
            List.of());
    return new FlownCell(cell, flight, report);
  }
}
