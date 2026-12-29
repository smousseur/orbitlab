package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Stay;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Mark;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import java.util.ArrayList;
import java.util.List;

/** The tab of the way to the Moon and of what is flown there, a pass or an orbit. */
final class MoonTab {

  private MoonTab() {}

  static ReportPage.Tab of(Phase phase) {
    boolean flyby = phase.figures().spec().type() == MissionType.LUNAR_FLYBY;
    Stay stay = phase.figures().curves().stayAround(SolarSystemBody.MOON).orElseThrow();
    return phase.tab(
        flyby ? flybyTiles(phase, stay) : orbitTiles(phase, stay),
        phase.burnsTable(),
        phase.curves("Near the Moon", Sample::height, flyby ? perilune(phase) : List.of()));
  }

  private static List<Tile> flybyTiles(Phase phase, Stay stay) {
    List<Tile> tiles = new ArrayList<>();
    ClosestApproach closest = phase.flight().closestApproach();
    if (closest != null) {
      tiles.add(
          Phase.time(
              "TRAVEL TIME",
              closest.seconds() - phase.lastCutoffBefore(),
              "from the injection to the perilune"));
    }
    tiles.add(entry(stay));
    if (closest != null) {
      tiles.add(
          OverviewTab.tile(
              "PERILUNE",
              ReportText.altitude(closest.altitude()),
              "at " + ReportText.at(closest.seconds())));
    }
    tiles.add(
        Phase.time(
            "TIME NEAR THE MOON",
            stay.toSeconds() - stay.fromSeconds(),
            stay.leaves()
                ? "leaves its sphere at " + ReportText.at(stay.toSeconds())
                : "until the end of the flight"));
    return tiles;
  }

  private static List<Tile> orbitTiles(Phase phase, Stay stay) {
    if (!phase.hasBurns()) {
      return List.of(entry(stay));
    }
    List<FlightBurn> burns = phase.burns();
    List<Tile> tiles = new ArrayList<>();
    tiles.add(
        Phase.time(
            "TRAVEL TIME",
            burns.getFirst().startSeconds() - phase.lastCutoffBefore(),
            "from the injection to the insertion"));
    tiles.add(entry(stay));
    tiles.add(
        phase.deltaVTile(
            "INSERTION \u0394V",
            Phase.thrustFor(burns.stream().mapToDouble(FlightBurn::seconds).sum())));
    phase
        .orbitTile(
            "ORBIT REACHED", phase.lastBurn(), AskedOrbit.finalOrbitOf(phase.figures().spec()))
        .ifPresent(tiles::add);
    return tiles;
  }

  private static Tile entry(Stay stay) {
    return new Tile("ENTERS THE MOON'S SPHERE", ReportText.at(stay.fromSeconds()), null, null);
  }

  private static List<Mark> perilune(Phase phase) {
    ClosestApproach closest = phase.flight().closestApproach();
    return closest == null ? List.of() : List.of(new Mark(closest.seconds(), "Perilune"));
  }
}
