package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.AscentCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import java.time.Instant;
import java.util.Objects;
import org.orekit.time.AbsoluteDate;

/**
 * Everything a report says of a flight, before it is put in words.
 *
 * @param spec the mission as it was asked for
 * @param flight the statistics of what it flew
 * @param curves the curves of its ascent, or {@code null} for a flight without one
 * @param verdict whether it reached its objective
 * @param liftoff when it left the ground
 * @param computedAt when its computation ended
 */
record ReportFigures(
    MissionSpec spec,
    FlightStatistics flight,
    AscentCurves curves,
    MissionVerdict verdict,
    AbsoluteDate liftoff,
    Instant computedAt) {

  ReportFigures {
    Objects.requireNonNull(spec, "spec");
    Objects.requireNonNull(flight, "flight");
    Objects.requireNonNull(verdict, "verdict");
    Objects.requireNonNull(liftoff, "liftoff");
    Objects.requireNonNull(computedAt, "computedAt");
  }

  /**
   * Whether the ascent can be told.
   *
   * @return {@code false} when the flight has no ascent, or no curves of it
   */
  boolean hasAscent() {
    return flight.hasAscent() && curves != null;
  }
}
