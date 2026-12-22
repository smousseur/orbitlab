package com.smousseur.orbitlab.ui.timeline.mission;

import com.smousseur.orbitlab.simulation.mission.ephemeris.PhaseRun;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.orekit.time.AbsoluteDate;

/**
 * Where the "previous phase" and "next phase" buttons stop: the transitions of a mission, those
 * less than a second apart being one stop.
 *
 * <p>The clock shows whole seconds. A flight has transitions a millisecond apart, such as a
 * separation and the burn it opens, and going from one to the other would change nothing on screen:
 * the button would look broken.
 *
 * <p>A stop is reached at its first transition, and a clock anywhere from its first transition to
 * its last is on it: the row of a list can put it on any of them.
 */
record PhaseStops(List<Stop> stops) {

  /** Below this gap from the first transition of a stop, in seconds, a transition belongs to it. */
  static final double MERGE_SECONDS = 1.0;

  /** Before the first transition of any mission. */
  static final PhaseStops NONE = new PhaseStops(List.of());

  /**
   * @param first the date of its first transition, where the clock is sent
   * @param last the date of its last transition, equal to the first when it has only one
   */
  record Stop(AbsoluteDate first, AbsoluteDate last) {}

  PhaseStops {
    stops = List.copyOf(Objects.requireNonNull(stops, "stops"));
  }

  /**
   * The stops of a trajectory. Its first run is left out: the start of the mission is not a
   * transition.
   */
  static PhaseStops of(TrajectoryPolyline trail) {
    return ofTransitions(
        trail.runs().stream()
            .skip(1)
            .map(PhaseRun::firstVertex)
            .map(vertex -> trail.timeAt(vertex))
            .toList());
  }

  /**
   * @param transitions the dates of the transitions, in chronological order
   */
  static PhaseStops ofTransitions(List<AbsoluteDate> transitions) {
    List<Stop> stops = new ArrayList<>();
    for (AbsoluteDate date : transitions) {
      Stop open = stops.isEmpty() ? null : stops.getLast();
      if (open != null && date.durationFrom(open.first()) < MERGE_SECONDS) {
        stops.set(stops.size() - 1, new Stop(open.first(), date));
      } else {
        stops.add(new Stop(date, date));
      }
    }
    return new PhaseStops(stops);
  }

  /**
   * @param now the date of the clock
   * @return where "next phase" goes, or empty after the last transition
   */
  Optional<AbsoluteDate> after(AbsoluteDate now) {
    return stops.stream().map(Stop::first).filter(first -> first.isAfter(now)).findFirst();
  }

  /**
   * @param now the date of the clock
   * @return where "previous phase" goes, or empty up to the first transition
   */
  Optional<AbsoluteDate> before(AbsoluteDate now) {
    return stops.reversed().stream()
        .filter(stop -> stop.last().isBefore(now))
        .map(Stop::first)
        .findFirst();
  }
}
