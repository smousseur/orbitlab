package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import java.util.ArrayList;
import java.util.List;

/** The tab of the burns that bring the payload down, and of its fall. */
final class DeorbitTab {

  private DeorbitTab() {}

  static ReportPage.Tab of(Phase phase) {
    double first = phase.burns().getFirst().startSeconds();
    List<Tile> tiles = new ArrayList<>();
    tiles.add(phase.deltaVTile("\u0394V OF THE DEORBIT", phase.count()));
    tiles.add(new Tile("FIRST BURN", ReportText.at(first), null, null));
    if (phase.flight().complete()) {
      tiles.add(Phase.time("TIME TO THE GROUND", phase.flight().flightSeconds() - first, null));
    }
    tiles.add(phase.propellantTile());
    return phase.tab(
        tiles, phase.burnsTable(), phase.curves("Curves", Sample::altitude, List.of()));
  }
}
