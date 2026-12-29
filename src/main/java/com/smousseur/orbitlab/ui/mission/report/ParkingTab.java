package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/** The tab of the parking orbit, and of the injection that leaves it for a higher one. */
final class ParkingTab {

  private ParkingTab() {}

  static ReportPage.Tab of(Phase phase) {
    OptionalInt injection = phase.injection();
    int parked = injection.isPresent() ? injection.getAsInt() - 1 : phase.lastBurn();
    List<Tile> tiles = new ArrayList<>();
    phase
        .orbitTile("PARKING ORBIT", parked, AskedOrbit.parkingOrbitOf(phase.figures().spec()))
        .ifPresent(tiles::add);
    if (injection.isPresent()) {
      addInjection(tiles, phase, injection.getAsInt());
    }
    phase.separationTile().ifPresent(tiles::add);
    return phase.tab(
        tiles,
        phase.burnsTableFromTheAscent(),
        phase.curves("Curves", Sample::height, phase.separationMark()));
  }

  private static void addInjection(List<Tile> tiles, Phase phase, int index) {
    List<FlightBurn> burns = phase.flight().burns();
    FlightBurn injection = burns.get(index);
    tiles.add(
        Phase.time(
            "TIME ON PARKING", injection.startSeconds() - burns.get(index - 1).endSeconds(), null));
    tiles.add(
        OverviewTab.tile(
            "INJECTION \u0394V",
            ReportText.deltaV(injection.deltaV()),
            Phase.thrustFor(injection.seconds())));
    if (!FlightLegs.TO_THE_MOON.equals(injection.phase()) && !phase.orbitAfter(index).isOpen()) {
      tiles.add(
          OverviewTab.tile(
              "TRANSFER APOGEE",
              ReportText.altitude(phase.orbitAfter(index).highestHeight()),
              null));
    }
  }
}
