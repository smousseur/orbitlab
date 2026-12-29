package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.statistics.MassBalance;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import java.util.List;

/**
 * A small flight that keeps every rule, one field of which a test can break at a time: a burn and a
 * coast, one jettison, one tank.
 */
final class FlownCells {

  static final GridCell LOW_ORBIT = cell("FH_Kourou_LEO");
  static final GridCell LOW_ORBIT_WITH_DISPOSAL = cell("FH_Kourou_LEO_DEORBIT");
  static final GridCell FLYBY = cell("FH_Kourou_LUNAR");
  static final GridCell GEOSTATIONARY = cell("FH_Kourou_GEO");

  boolean complete = true;
  double flightSeconds = 700.0;
  double endAltitude = 550_000.0;
  double remaining = 10_000.0;
  double jettisoned = 5_500.0;
  double loaded = 95_000.0;
  double burnt = 94_500.0;
  boolean revolving = true;
  double lowestHeight = 548_000.0;
  double highestHeight = 552_000.0;
  double inclinationDeg;
  SolarSystemBody cutOrbitBody;
  ClosestApproach approach;
  double ascentDeltaV = 9_000.0;
  double ascentPropellant = 94_500.0;

  static GridCell cell(String id) {
    return GridCell.all().stream().filter(cell -> cell.id().equals(id)).findFirst().orElseThrow();
  }

  FlownCell on(GridCell cell) {
    FlightStatistics flight =
        new FlightStatistics(
            flightSeconds,
            complete,
            new MassBalance(110_000.0, 94_500.0, 5_500.0, remaining),
            List.of(
                new FlightPhase(
                    "Ascent", 0.0, 100.0, ascentDeltaV, ascentPropellant, 550_000.0, 7_600.0),
                new FlightPhase("Coasting", 100.0, 600.0, 0.0, 0.0, endAltitude, 7_600.0)),
            List.of(
                new FlightBurn(
                    "Ascent",
                    0.0,
                    100.0,
                    0,
                    StageRole.CORE,
                    9_000.0,
                    94_500.0,
                    3_000_000.0,
                    5.0,
                    100.0)),
            List.of(
                new FlightJettison(
                    100.0, 0, StageRole.CORE, jettisoned, 5_000.0, 500.0, 550_000.0, 7_600.0)),
            List.of(new StageTank(0, StageRole.CORE, 100_000.0, loaded, burnt)),
            null,
            revolving ? orbit() : null,
            cutOrbitBody,
            approach);
    MissionSpec spec =
        MissionScheduler.unplannedSpec(cell.wizardValues(), cell.profile().missionType());
    return new FlownCell(cell, flight, MissionVerdict.of(spec, flight));
  }

  private FlownOrbit orbit() {
    return new FlownOrbit(
        SolarSystemBody.EARTH,
        100.0,
        600.0,
        lowestHeight,
        highestHeight,
        lowestHeight,
        highestHeight,
        inclinationDeg,
        0.0);
  }
}
