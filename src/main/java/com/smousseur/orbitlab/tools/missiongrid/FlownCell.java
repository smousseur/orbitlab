package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import java.util.Objects;

/**
 * A mission of the grid that flew: what was asked, and what the application knows of the flight.
 *
 * @param cell the mission as it was asked for
 * @param flight the statistics the application holds for it, and shows
 */
public record FlownCell(GridCell cell, FlightStatistics flight) {

  public FlownCell {
    Objects.requireNonNull(cell, "cell");
    Objects.requireNonNull(flight, "flight");
  }
}
