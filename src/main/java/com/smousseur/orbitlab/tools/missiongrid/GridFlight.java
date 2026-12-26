package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.planner.MissionPlanOptimizer;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/**
 * Flies one mission of the grid down the path the application takes: the wizard's values, the
 * launch window, the production planner.
 */
public final class GridFlight {

  private static final Logger logger = LogManager.getLogger(GridFlight.class);

  /** Decimals a metric is written with beyond those it is shown with, so small moves show. */
  private static final int EXTRA_DECIMALS = 2;

  private GridFlight() {}

  /**
   * Flies a mission, and turns whatever happens into a row.
   *
   * @param cell the mission
   * @return its row
   */
  static GridRow fly(GridCell cell) {
    long start = System.nanoTime();
    Map<String, Object> values = cell.wizardValues();
    MissionEntry entry;
    try {
      entry = compose(cell, values);
    } catch (IllegalArgumentException | OrbitlabException e) {
      return GridRow.grounded(cell.id(), Outcome.REFUSED, e.getMessage(), "", 0.0, 0.0);
    } catch (RuntimeException e) {
      logger.error("{} could not be composed", cell.id(), e);
      return GridRow.grounded(cell.id(), Outcome.FAILED, e.toString(), "", 0.0, 0.0);
    }

    AbsoluteDate requested = requestedDate(cell);
    double searchSeconds = 0.0;
    String launchDate = "";
    try {
      MissionScheduler.Schedule schedule = MissionScheduler.schedule(entry, values, requested);
      searchSeconds = secondsSince(start);
      if (schedule.refused()) {
        return GridRow.grounded(
            cell.id(), Outcome.REFUSED, schedule.refusal(), "", searchSeconds, 0.0);
      }
      launchDate = schedule.date().toString(TimeScalesFactory.getUTC());

      long computeStart = System.nanoTime();
      MissionComputeResult result =
          new MissionPlanOptimizer(entry, schedule.date()).compute().computation();
      double computeSeconds = secondsSince(computeStart);
      return rowOf(measure(cell, entry, result), launchDate, searchSeconds, computeSeconds);
    } catch (RuntimeException e) {
      logger.error("{} failed", cell.id(), e);
      return GridRow.grounded(
          cell.id(),
          Outcome.FAILED,
          e.toString(),
          launchDate,
          searchSeconds,
          secondsSince(start) - searchSeconds);
    }
  }

  /**
   * Flies a mission at a given date, without looking for a window.
   *
   * @param cell the mission
   * @param date its launch date
   * @return what it flew
   */
  public static FlownCell flyAt(GridCell cell, AbsoluteDate date) {
    MissionEntry entry = compose(cell, cell.wizardValues());
    return measure(cell, entry, new MissionPlanOptimizer(entry, date).compute().computation());
  }

  private static MissionEntry compose(GridCell cell, Map<String, Object> values) {
    MissionSpec spec = MissionScheduler.unplannedSpec(values, cell.profile().missionType());
    MissionEntry entry = new MissionEntry(spec);
    entry.setOptimizationType(cell.mode());
    return entry;
  }

  /** Records the result as the application does, and takes the figures it then holds. */
  private static FlownCell measure(GridCell cell, MissionEntry entry, MissionComputeResult result) {
    entry.computationSucceeded(result);
    return new FlownCell(
        cell,
        entry
            .getFlightStatistics()
            .orElseThrow(() -> new IllegalStateException("le vol est illisible")));
  }

  /**
   * The dates are fixed so that two grids fly the same missions. A lunar one is a floor, from which
   * the window is searched.
   */
  private static AbsoluteDate requestedDate(GridCell cell) {
    return switch (cell.profile().domain()) {
      case EARTH -> new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
      case LUNAR -> new AbsoluteDate(2026, 12, 26, 0, 0, 0.0, TimeScalesFactory.getUTC());
    };
  }

  private static GridRow rowOf(
      FlownCell flown, String launchDate, double searchSeconds, double computeSeconds) {
    Map<Metric, String> metrics = new EnumMap<>(Metric.class);
    for (Metric metric : Metric.values()) {
      double value = metric.read(flown.flight());
      if (Double.isFinite(value)) {
        metrics.put(metric, written(value, metric.decimals() + EXTRA_DECIMALS));
      }
    }
    Map<ExactRule, String> breaches = new EnumMap<>(ExactRule.class);
    for (ExactRule rule : ExactRule.values()) {
      rule.breach(flown).ifPresent(breach -> breaches.put(rule, breach));
    }
    return new GridRow(
        flown.cell().id(),
        Outcome.FLOWN,
        "",
        launchDate,
        searchSeconds,
        computeSeconds,
        metrics,
        breaches);
  }

  /** Rounds a value to its decimals, a tiny negative one to zero and not to minus zero. */
  private static String written(double value, int decimals) {
    return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).toPlainString();
  }

  private static double secondsSince(long start) {
    return (System.nanoTime() - start) / (double) TimeUnit.SECONDS.toNanos(1);
  }
}
