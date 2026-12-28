package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.tools.missiongrid.GridRow.Outcome;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Where a grid stands while it flies: how many missions are done and how they ended, which are in
 * the air, and when the last one should land.
 *
 * <p>The estimate gives each mission still to fly the time it took in the grid this one is compared
 * with, when there is one, times how much slower or faster its launcher has been than that grid so
 * far: a change of code rarely costs both launchers the same. Otherwise it takes the mean of the
 * missions already flown that look most like it: same launcher and type, else same type, else all
 * of them. The total is shared between the processes. Without an earlier grid it is rough until
 * each launcher has flown a few types.
 *
 * <p>The clock is handed in with every call, which makes the estimate a function of its inputs.
 * Every method may be called from any of the threads that fly the grid.
 */
final class GridProgress {

  private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

  private final int jobs;
  private final Instant start;
  private final List<GridCell> waiting;
  private final Map<GridCell, Instant> flying = new LinkedHashMap<>();
  private final Map<String, Duration> known;
  private final Map<GridCell, Duration> flown = new LinkedHashMap<>();
  private final Map<Outcome, Integer> outcomes = new EnumMap<>(Outcome.class);
  private final int total;

  /**
   * Prepares the progress of a grid.
   *
   * @param cells the missions of the grid
   * @param jobs how many processes share them
   * @param known how long missions took in an earlier grid, by id; empty for none
   * @param start when the grid starts
   */
  GridProgress(List<GridCell> cells, int jobs, Map<String, Duration> known, Instant start) {
    this.known = Map.copyOf(known);
    this.waiting = new ArrayList<>(cells);
    this.total = cells.size();
    this.jobs = jobs;
    this.start = start;
  }

  /** Records that a mission starts. */
  synchronized void started(GridCell cell, Instant now) {
    waiting.remove(cell);
    flying.put(cell, now);
  }

  /** Records that a mission is over, however it ended. */
  synchronized void finished(GridCell cell, Outcome outcome, Instant now) {
    Instant departure = flying.remove(cell);
    outcomes.merge(outcome, 1, Integer::sum);
    if (outcome != Outcome.REFUSED) {
      flown.put(cell, Duration.between(departure, now));
    }
  }

  /**
   * How long the missions left should take.
   *
   * @param now the current time
   * @return the estimate, or {@code null} while there is nothing to base it on
   */
  synchronized Duration remaining(Instant now) {
    if (flown.isEmpty()
        && !Stream.concat(waiting.stream(), flying.keySet().stream())
            .allMatch(cell -> known.containsKey(cell.id()))) {
      return null;
    }
    Duration work = Duration.ZERO;
    for (GridCell cell : waiting) {
      work = work.plus(expected(cell, now));
    }
    Duration longest = Duration.ZERO;
    for (Map.Entry<GridCell, Instant> mission : flying.entrySet()) {
      Duration left =
          expected(mission.getKey(), now).minus(Duration.between(mission.getValue(), now));
      if (left.isPositive()) {
        work = work.plus(left);
        longest = left.compareTo(longest) > 0 ? left : longest;
      }
    }
    Duration shared = work.dividedBy(jobs);
    return shared.compareTo(longest) > 0 ? shared : longest;
  }

  private Duration expected(GridCell cell, Instant now) {
    Duration earlier = known.get(cell.id());
    if (earlier != null) {
      double pace =
          paceOf(other -> other.launcher() == cell.launcher(), now)
              .orElseGet(() -> paceOf(other -> true, now).orElse(1.0));
      return Duration.ofNanos(Math.round(earlier.toNanos() * pace));
    }
    return meanOf(other -> other.profile() == cell.profile() && other.launcher() == cell.launcher())
        .or(() -> meanOf(other -> other.profile() == cell.profile()))
        .or(() -> meanOf(other -> true))
        .orElseThrow();
  }

  /**
   * How long the matching missions took over how long they took in the earlier grid, if any of them
   * can tell. A mission still flying tells once it overruns: one that never lands must delay the
   * estimate too.
   */
  private OptionalDouble paceOf(Predicate<GridCell> like, Instant now) {
    Map<GridCell, Duration> taken = new LinkedHashMap<>(flown);
    flying.forEach((cell, departure) -> taken.put(cell, Duration.between(departure, now)));
    double spent = 0.0;
    double earlier = 0.0;
    for (Map.Entry<GridCell, Duration> mission : taken.entrySet()) {
      Duration before = known.get(mission.getKey().id());
      boolean overrun = before != null && mission.getValue().compareTo(before) > 0;
      if (before != null
          && like.test(mission.getKey())
          && (overrun || flown.containsKey(mission.getKey()))) {
        spent += mission.getValue().toNanos();
        earlier += before.toNanos();
      }
    }
    return earlier > 0.0 ? OptionalDouble.of(spent / earlier) : OptionalDouble.empty();
  }

  /** The mean duration of the missions flown that match, if any does. */
  private Optional<Duration> meanOf(Predicate<GridCell> like) {
    List<Duration> durations =
        flown.entrySet().stream()
            .filter(mission -> like.test(mission.getKey()))
            .map(Map.Entry::getValue)
            .toList();
    return durations.stream()
        .reduce(Duration::plus)
        .map(total -> total.dividedBy(durations.size()));
  }

  /**
   * The state of the grid in one line.
   *
   * @param now the current time
   * @param zone the time zone the end is announced in
   * @return the line
   */
  synchronized String line(Instant now, ZoneId zone) {
    int done = total - waiting.size() - flying.size();
    Duration left = remaining(now);
    String end =
        left == null
            ? "ETA pas encore connue"
            : "reste ~" + clock(left) + ", fin vers " + CLOCK.format(now.plus(left).atZone(zone));
    List<String> inTheAir = flying.keySet().stream().map(GridCell::id).toList();
    return String.format(
        Locale.ROOT,
        "%d/%d (%d %%) | volées %d, refusées %d, échecs %d | écoulé %s, %s | en cours : %s",
        done,
        total,
        100 * done / total,
        outcomes.getOrDefault(Outcome.FLOWN, 0),
        outcomes.getOrDefault(Outcome.REFUSED, 0),
        outcomes.getOrDefault(Outcome.FAILED, 0),
        clock(Duration.between(start, now)),
        end,
        inTheAir.isEmpty() ? "aucune" : String.join(", ", inTheAir));
  }

  private static String clock(Duration duration) {
    return String.format(
        Locale.ROOT, "%d min %02d s", duration.toMinutes(), duration.toSecondsPart());
  }
}
