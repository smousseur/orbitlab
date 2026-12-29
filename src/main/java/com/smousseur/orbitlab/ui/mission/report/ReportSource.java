package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPath;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FreeOrbit;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * What a mission held when its report was asked for. It is taken at once, and composed later: the
 * mission can be edited or computed again meanwhile, and the report still tells the flight that was
 * on the screen.
 *
 * @param spec the mission as it was asked for
 * @param flown the mission as it was flown
 * @param ephemeris the trajectory it flew
 * @param flight the statistics of that trajectory
 * @param verdict whether it reached its objective
 * @param computedAt when its computation ended
 */
public record ReportSource(
    MissionSpec spec,
    Mission flown,
    MissionEphemeris ephemeris,
    FlightStatistics flight,
    MissionVerdict verdict,
    Instant computedAt) {

  public ReportSource {
    Objects.requireNonNull(spec, "spec");
    Objects.requireNonNull(flown, "flown");
    Objects.requireNonNull(ephemeris, "ephemeris");
    Objects.requireNonNull(flight, "flight");
    Objects.requireNonNull(verdict, "verdict");
    Objects.requireNonNull(computedAt, "computedAt");
  }

  /**
   * Takes what a report needs of a mission.
   *
   * @param entry the mission
   * @return what it holds, or empty while there is nothing to report: it is not computed, or its
   *     flight could not be read
   */
  public static Optional<ReportSource> of(MissionEntry entry) {
    Mission flown = entry.mission();
    MissionSpec spec = entry.spec().orElse(null);
    MissionEphemeris ephemeris = entry.getEphemeris().orElse(null);
    FlightStatistics flight = entry.getFlightStatistics().orElse(null);
    Instant computedAt = entry.computedAt().orElse(null);
    if (flown.getStatus() != MissionStatus.READY
        || spec == null
        || ephemeris == null
        || flight == null
        || computedAt == null) {
      return Optional.empty();
    }
    return Optional.of(
        new ReportSource(
            spec, flown, ephemeris, flight, MissionVerdict.of(spec, flight), computedAt));
  }

  /**
   * Composes the report. It reads the whole trajectory again, and flies a revolution after each
   * burn: not for the thread that draws.
   *
   * @return the text of its file
   */
  public String toHtml() {
    return ReportHtml.of(FlightReport.of(figures()));
  }

  private ReportFigures figures() {
    return new ReportFigures(
        spec,
        flight,
        FlightCurves.of(flown, ephemeris),
        FreeOrbit.afterEachBurn(ephemeris, flight),
        FlightPath.of(ephemeris, flight),
        verdict,
        ephemeris.startDate(),
        computedAt);
  }
}
