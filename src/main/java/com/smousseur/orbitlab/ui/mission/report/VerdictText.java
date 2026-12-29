package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion.Kind;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion.Result;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Tone;
import java.util.List;
import java.util.stream.Collectors;
import org.hipparchus.util.FastMath;

/** Puts the verdict of a mission in words: the answer, its reasons, and one row per criterion. */
final class VerdictText {

  /** The titles of the columns {@link #rowOf} fills. */
  static final List<String> COLUMNS =
      List.of("Criterion", "Flown", "Target", "Deviation", "Allowed", "");

  private VerdictText() {}

  static ReportPage.Verdict of(MissionVerdict verdict, MissionType type) {
    return switch (verdict.outcome()) {
      case REACHED -> new ReportPage.Verdict("OBJECTIVE REACHED", Tone.GOOD, List.of());
      case MISSED ->
          new ReportPage.Verdict(
              "OBJECTIVE MISSED",
              Tone.BAD,
              verdict.criteria().stream()
                  .filter(criterion -> criterion.result() == Result.MISSED)
                  .map(criterion -> reasonOf(criterion, type))
                  .distinct()
                  .toList());
      case NOT_JUDGED ->
          new ReportPage.Verdict(
              "NOT JUDGED",
              Tone.WARNING,
              List.of("The flight ends before a full revolution of its final orbit."));
    };
  }

  private static String reasonOf(Criterion criterion, MissionType type) {
    return switch (criterion.kind()) {
      case TRAJECTORY -> "The trajectory stops before its planned end.";
      case REENTRY ->
          "The flight ends at "
              + ReportText.kilometers(criterion.flown())
              + ", reentry asks for less than "
              + ReportText.number(criterion.asked() / 1_000.0, 0)
              + " km.";
      case PERILUNE ->
          criterion.hasFlown() ? gapOf(criterion) : "The flight never reaches the Moon.";
      case LOWEST_ALTITUDE, HIGHEST_ALTITUDE, INCLINATION, RAAN ->
          criterion.hasFlown()
              ? gapOf(criterion)
              : "The flight does not end on an orbit around the "
                  + (type == MissionType.LUNAR_ORBIT ? "Moon" : "Earth")
                  + ".";
    };
  }

  private static String gapOf(Criterion criterion) {
    double gap = criterion.deviation();
    return nameOf(criterion.kind())
        + " is "
        + figure(criterion.kind(), FastMath.abs(gap))
        + (gap > 0.0 ? " above" : " below")
        + " the target, "
        + tolerance(criterion)
        + " allowed.";
  }

  /**
   * The heights the mission is judged on: the two of its orbit, or its perilune.
   *
   * @return them in kilometers, or an empty text when none was measured
   */
  static String reached(MissionVerdict verdict) {
    List<Criterion> flown =
        verdict.criteria().stream()
            .filter(VerdictText::isHeight)
            .filter(Criterion::hasFlown)
            .toList();
    if (flown.isEmpty()) {
      return "";
    }
    return (flown.getFirst().kind() == Kind.PERILUNE ? "perilune " : "")
        + flown.stream()
            .map(criterion -> ReportText.number(criterion.flown() / 1_000.0, 1))
            .collect(Collectors.joining(" \u00d7 "))
        + " km";
  }

  private static boolean isHeight(Criterion criterion) {
    return switch (criterion.kind()) {
      case LOWEST_ALTITUDE, HIGHEST_ALTITUDE, PERILUNE -> true;
      case TRAJECTORY, INCLINATION, RAAN, REENTRY -> false;
    };
  }

  static Row rowOf(Criterion criterion) {
    Kind kind = criterion.kind();
    return Row.of(
        Cell.of(nameOf(kind)),
        Cell.value(flown(criterion)),
        Cell.of(asked(criterion)),
        Cell.of(deviation(criterion)),
        Cell.of(Double.isNaN(criterion.tolerance()) ? "" : "\u00b1" + tolerance(criterion)),
        result(criterion.result()));
  }

  private static String flown(Criterion criterion) {
    if (criterion.kind() == Kind.TRAJECTORY) {
      return criterion.result() == Result.MET ? "complete" : "stopped";
    }
    return criterion.hasFlown() ? figure(criterion.kind(), criterion.flown()) : ReportText.NONE;
  }

  private static String asked(Criterion criterion) {
    return switch (criterion.kind()) {
      case TRAJECTORY -> "complete";
      case REENTRY -> "< " + figure(criterion.kind(), criterion.asked());
      default -> figure(criterion.kind(), criterion.asked());
    };
  }

  private static String deviation(Criterion criterion) {
    return switch (criterion.kind()) {
      case TRAJECTORY, REENTRY -> "";
      case INCLINATION, RAAN ->
          criterion.hasFlown()
              ? ReportText.signed(criterion.deviation(), decimals(criterion.kind())) + "\u00b0"
              : "";
      case LOWEST_ALTITUDE, HIGHEST_ALTITUDE, PERILUNE ->
          criterion.hasFlown() ? ReportText.signed(criterion.deviation() / 1_000.0, 1) + " km" : "";
    };
  }

  private static String tolerance(Criterion criterion) {
    return criterion.kind() == Kind.INCLINATION
        ? ReportText.degrees(criterion.tolerance(), 2)
        : ReportText.kilometers(criterion.tolerance());
  }

  private static String figure(Kind kind, double value) {
    return kind == Kind.INCLINATION || kind == Kind.RAAN
        ? ReportText.degrees(value, decimals(kind))
        : ReportText.kilometers(value);
  }

  private static int decimals(Kind angle) {
    return angle == Kind.RAAN ? 2 : 3;
  }

  private static String nameOf(Kind kind) {
    return switch (kind) {
      case TRAJECTORY -> "Trajectory";
      case LOWEST_ALTITUDE -> "Lowest altitude";
      case HIGHEST_ALTITUDE -> "Highest altitude";
      case INCLINATION -> "Inclination";
      case RAAN -> "RAAN";
      case PERILUNE -> "Perilune";
      case REENTRY -> "End altitude";
    };
  }

  private static Cell result(Result result) {
    return switch (result) {
      case MET -> new Cell("\u2713 OK", Tone.GOOD);
      case MISSED -> new Cell("\u2717 Missed", Tone.BAD);
      case UNMEASURED -> new Cell("Not measured", Tone.WARNING);
      case SHOWN -> Cell.of("Shown only");
    };
  }
}
