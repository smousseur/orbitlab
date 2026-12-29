package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import java.util.ArrayList;
import java.util.List;

/** The tab of what the upper stage does from the end of the ascent to the orbit asked for. */
final class TransferTab {

  private TransferTab() {}

  static ReportPage.Tab of(Phase phase) {
    List<Tile> tiles = new ArrayList<>();
    phase
        .orbitTile(
            "ORBIT REACHED", phase.lastBurn(), AskedOrbit.finalOrbitOf(phase.figures().spec()))
        .ifPresent(tiles::add);
    if (phase.hasBurns()) {
      tiles.add(
          Phase.time(
              "TIME TO REACH IT",
              phase.burns().getLast().endSeconds() - phase.leg().from(),
              "from the end of the ascent"));
      tiles.add(phase.deltaVTile("\u0394V OF THE TRANSFER", phase.count()));
    }
    phase.separationTile().ifPresent(tiles::add);
    return phase.tab(
        tiles,
        phase.burnsTableFromTheAscent(),
        phase.curves("Curves", Sample::height, phase.separationMark()));
  }
}
