package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Names the burns of a flight.
 *
 * <p>During the ascent a burn has the name of the stage that flies it: its phase is that of the
 * sample it starts at, which calls the whole burn of the boosters a vertical ascent. Afterwards it
 * has the name of its phase, which says what it is for. A name that comes back is numbered.
 */
final class BurnNames {

  private BurnNames() {}

  /**
   * @param flight the flight
   * @return the names of its burns, in flight order
   */
  static List<String> of(FlightStatistics flight) {
    List<String> names =
        flight.burns().stream()
            .map(burn -> isOfTheAscent(burn, flight) ? stageName(burn) : burn.phase())
            .toList();
    List<String> numbered = new ArrayList<>(names.size());
    for (int i = 0; i < names.size(); i++) {
      String name = names.get(i);
      int rank = Collections.frequency(names.subList(0, i + 1), name);
      numbered.add(Collections.frequency(names, name) > 1 ? name + " " + rank : name);
    }
    return numbered;
  }

  /**
   * The ascent ends with the cutoff of the upper stage: whatever ignites from there is not of it.
   */
  static boolean isOfTheAscent(FlightBurn burn, FlightStatistics flight) {
    return flight.hasAscent() && burn.startSeconds() < flight.ascent().endSeconds();
  }

  private static String stageName(FlightBurn burn) {
    return burn.role() == StageRole.BOOSTER ? "Boosters and core" : ReportText.stage(burn.role());
  }
}
