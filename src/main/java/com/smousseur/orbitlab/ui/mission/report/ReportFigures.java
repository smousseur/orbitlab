package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPath;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FreeOrbit;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.orekit.time.AbsoluteDate;

/**
 * Everything a report says of a flight, before it is put in words.
 *
 * @param spec the mission as it was asked for
 * @param flight the statistics of what it flew
 * @param curves its curves, from lift-off to its end
 * @param orbits the orbit each of its burns leaves it on, in flight order
 * @param path its trajectory, seen from above
 * @param verdict whether it reached its objective
 * @param liftoff when it left the ground
 * @param computedAt when its computation ended
 */
record ReportFigures(
    MissionSpec spec,
    FlightStatistics flight,
    FlightCurves curves,
    List<FreeOrbit> orbits,
    FlightPath path,
    MissionVerdict verdict,
    AbsoluteDate liftoff,
    Instant computedAt) {

  ReportFigures {
    Objects.requireNonNull(spec, "spec");
    Objects.requireNonNull(flight, "flight");
    Objects.requireNonNull(curves, "curves");
    Objects.requireNonNull(path, "path");
    orbits = List.copyOf(orbits);
    if (orbits.size() != flight.burns().size()) {
      throw new IllegalArgumentException("one orbit is asked for each burn");
    }
    Objects.requireNonNull(verdict, "verdict");
    Objects.requireNonNull(liftoff, "liftoff");
    Objects.requireNonNull(computedAt, "computedAt");
  }
}
