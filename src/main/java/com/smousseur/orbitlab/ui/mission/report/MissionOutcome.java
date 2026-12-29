package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Verdict;
import java.util.List;
import java.util.Optional;

/**
 * What the application says of a computed mission. These are the words and the figures of the first
 * tab of its report, so that the two never disagree, in the only characters the bitmap fonts have.
 *
 * @param verdict whether the objective is reached, and why not
 * @param reached the orbit reached, over a whole revolution, or the perilune; empty when nothing
 *     was measured
 * @param columns the titles of the columns of the criteria
 * @param criteria one row for each thing the mission is held against
 * @param figures the main figures of the flight
 */
public record MissionOutcome(
    Verdict verdict, String reached, List<String> columns, List<Row> criteria, List<Tile> figures) {

  /** What to say of a computed mission that has no outcome. */
  public static final String UNREADABLE =
      "The flight could not be read: there is no verdict to give.";

  /**
   * Reads the outcome of a mission.
   *
   * @param entry the mission
   * @return its outcome, or empty when it is not computed, or when its flight could not be read
   */
  public static Optional<MissionOutcome> of(MissionEntry entry) {
    MissionSpec spec = entry.spec().orElse(null);
    FlightStatistics flight = entry.getFlightStatistics().orElse(null);
    if (entry.mission().getStatus() != MissionStatus.READY || spec == null || flight == null) {
      return Optional.empty();
    }
    return Optional.of(of(MissionVerdict.of(spec, flight), flight, spec.type()));
  }

  private static MissionOutcome of(
      MissionVerdict judged, FlightStatistics flight, MissionType type) {
    Verdict verdict = VerdictText.of(judged, type);
    return new MissionOutcome(
        new Verdict(
            verdict.text(), verdict.tone(), verdict.reasons().stream().map(AsciiText::of).toList()),
        AsciiText.of(VerdictText.reached(judged)),
        VerdictText.COLUMNS,
        judged.criteria().stream().map(VerdictText::rowOf).map(MissionOutcome::ascii).toList(),
        MainFigures.of(flight, type).stream().map(MissionOutcome::ascii).toList());
  }

  /**
   * The outcome on one line.
   *
   * @return the verdict, and what was reached when it was measured
   */
  public String summary() {
    return reached.isEmpty() ? verdict.text() : verdict.text() + "   " + reached;
  }

  private static Row ascii(Row row) {
    return new Row(
        row.cells().stream().map(cell -> new Cell(AsciiText.of(cell.text()), cell.tone())).toList(),
        null);
  }

  private static Tile ascii(Tile tile) {
    return new Tile(
        AsciiText.of(tile.label()),
        AsciiText.of(tile.value()),
        AsciiText.of(tile.unit()),
        AsciiText.of(tile.note()));
  }
}
