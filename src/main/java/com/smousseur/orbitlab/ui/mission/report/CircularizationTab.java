package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.util.FastMath;

/** The tab of the burns a satellite makes by itself, from its transfer orbit to its final one. */
final class CircularizationTab {

  private CircularizationTab() {}

  static ReportPage.Tab of(Phase phase) {
    int last = phase.lastBurn();
    int injection = phase.leg().burns().getFirst() - 1;
    double planeChange =
        FastMath.abs(
            phase.orbitAfter(last).inclinationDeg() - phase.orbitAfter(injection).inclinationDeg());
    List<Tile> tiles = new ArrayList<>();
    phase
        .orbitTile("ORBIT REACHED", last, AskedOrbit.finalOrbitOf(phase.figures().spec()))
        .ifPresent(tiles::add);
    tiles.add(phase.deltaVTile("\u0394V OF THE PAYLOAD", phase.count()));
    tiles.add(new Tile("PLANE CHANGE", ReportText.degrees(planeChange, 1), null, null));
    tiles.add(phase.propellantTile());
    return phase.tab(tiles, phase.burnsTable(), phase.curves("Curves", Sample::height, List.of()));
  }
}
