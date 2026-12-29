package com.smousseur.orbitlab.simulation.mission.runtime;

import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.List;
import java.util.Map;

/** The result of a computation nobody ran, for the tests of what is done with one. */
public final class MadeUpComputation {

  private MadeUpComputation() {}

  public static MissionComputeResult of(Mission mission) {
    return new MissionComputeResult(
        new MissionOptimizerResult(Map.of()),
        SyntheticFlight.overOneMinute(),
        new MissionPerformanceReport(List.of(), 0.0, 0.0, 0.0),
        mission,
        AchievedOrbit.UNAVAILABLE,
        List.of(new DebrisTrack(SyntheticFlight.overOneMinute(), StageRole.BOOSTER, 1)));
  }
}
