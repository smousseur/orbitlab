package com.smousseur.orbitlab.simulation.mission.verdict;

import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion.Result;
import java.util.List;
import java.util.Objects;

/**
 * Whether a mission reached its objective: what was asked for, held against what was flown.
 *
 * <p>It says nothing of the computation, which can end well on a mission that missed. It carries no
 * sentence either: the application and the mission grid read the same verdict, and each words it in
 * its own language.
 *
 * @param outcome the answer
 * @param criteria what it was judged on, the trajectory first
 */
public record MissionVerdict(Outcome outcome, List<Criterion> criteria) {

  /** Whether the objective was reached. */
  public enum Outcome {
    /** Every criterion judged is met. */
    REACHED,
    /** At least one is missed, whatever becomes of the others. */
    MISSED,
    /** None is missed, but the flight ends too early to measure one. */
    NOT_JUDGED
  }

  public MissionVerdict {
    Objects.requireNonNull(outcome, "outcome");
    criteria = List.copyOf(criteria);
  }

  /**
   * Judges a flight.
   *
   * @param spec the mission as it was asked for
   * @param flight the statistics of what it flew
   * @return its verdict
   */
  public static MissionVerdict of(MissionSpec spec, FlightStatistics flight) {
    List<Criterion> criteria = new MissionJudge(flight).judge(spec);
    return new MissionVerdict(outcomeOf(criteria), criteria);
  }

  private static Outcome outcomeOf(List<Criterion> criteria) {
    List<Result> results = criteria.stream().map(Criterion::result).toList();
    if (results.contains(Result.MISSED)) {
      return Outcome.MISSED;
    }
    return results.contains(Result.UNMEASURED) ? Outcome.NOT_JUDGED : Outcome.REACHED;
  }
}
