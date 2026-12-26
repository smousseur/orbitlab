package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import java.util.Objects;

/**
 * A mission of the grid that flew: what was asked, what was flown, and what the application says of
 * it.
 *
 * @param cell the mission as it was asked for
 * @param flight the statistics of the trajectory it flew
 * @param report the report the application displays
 */
public record FlownCell(GridCell cell, FlightStatistics flight, MissionPerformanceReport report) {

  public FlownCell {
    Objects.requireNonNull(cell, "cell");
    Objects.requireNonNull(flight, "flight");
    Objects.requireNonNull(report, "report");
  }
}
